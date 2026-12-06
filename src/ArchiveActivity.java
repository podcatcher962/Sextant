package cn.lanlan.sextant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.github.junrar.Archive;
import com.github.junrar.rarfile.FileHeader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** 看 ZIP / RAR 里面有什么，解压到旁边。 */
public class ArchiveActivity extends Activity {

    static final String EXTRA_PATH = "zip_path";

    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final ExecutorService pool = Executors.newSingleThreadExecutor();

    private File src;
    private final ArrayList<Entry> items = new ArrayList<Entry>();
    private EntryAdapter adapter;
    private TextView tvTitle, tvCount;
    private ListView list;
    private TextView statusText;
    private LinearLayout status;

    private AlertDialog progDlg;
    private ProgressBar progBar;
    private TextView progText;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        L.load(this);
        String p = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_PATH);
        if (p == null) {
            finish();
            return;
        }
        src = new File(p);
        if (!src.exists() || !src.isFile()) {
            Toast.makeText(this, L.t("文件不在了", "File is gone"), Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        setContentView(build());
        openArchive();
        // 自测入口：--es page zip --es path <包> --es selftest 1
        // MIUI 拦 input tap，只能让界面自己把解压跑完再把结果写进 logcat
        if (getIntent() != null && getIntent().getBooleanExtra("selftest", false)) selfTest();
    }

    private void selfTest() {
        final File dest = new File(src.getParentFile(), "_selftest_out");
        pool.execute(new Runnable() {
            public void run() {
                String tag = "SextantSelfTest";
                String kind = src.getName().toLowerCase().endsWith(".rar") ? "rar" : "zip";
                try {
                    delTree(dest);
                    if (!dest.mkdirs() && !dest.exists()) throw new Exception(L.t("建不了目标目录", "Can't create the target folder"));
                    int n = "rar".equals(kind) ? unrar(dest) : unzip(dest);
                    long[] acc = new long[]{0, 0};   // 文件数 / 字节数
                    walk(dest, acc);
                    android.util.Log.i(tag, kind + " listed=" + items.size()
                            + " out=" + n + " files=" + acc[0] + " bytes=" + acc[1]
                            + (n == acc[0] ? " ALL PASS" : " COUNT MISMATCH"));
                } catch (Exception e) {
                    android.util.Log.i(tag, kind + " FAIL " + e);
                }
            }
        });
    }

    private static void walk(File d, long[] acc) {
        File[] fs = d.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) {
                walk(f, acc);
            } else {
                acc[0]++;
                acc[1] += f.length();
            }
        }
    }

    private static void delTree(File f) {
        if (f == null || !f.exists()) return;
        File[] fs = f.listFiles();
        if (fs != null) for (File c : fs) delTree(c);
        f.delete();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        pool.shutdownNow();
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setFitsSystemWindows(true);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.BG2);
        bar.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));

        bar.addView(iconBtn("back", Ui.INK, new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        }));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WC, 1f);
        clp.leftMargin = Ui.dp(this, 6);
        col.setLayoutParams(clp);

        tvTitle = new TextView(this);
        tvTitle.setText(src.getName());
        tvTitle.setTextSize(17f);
        tvTitle.setTextColor(Ui.INK);
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(tvTitle);

        TextView sub = new TextView(this);
        sub.setText(Ui.size(src.length()) + " · " + extName());
        sub.setTextSize(11f);
        sub.setTextColor(Ui.DIM);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(WC, WC);
        slp.topMargin = Ui.dp(this, 2);
        sub.setLayoutParams(slp);
        col.addView(sub);
        bar.addView(col);

        bar.addView(Ui.langPill(this));
        bar.addView(iconBtn("more", Ui.SUB, new View.OnClickListener() {
            public void onClick(View v) {
                showMore(v);
            }
        }));
        root.addView(bar);
        root.addView(hairline());

        FrameLayout stage = new FrameLayout(this);
        stage.setLayoutParams(new LinearLayout.LayoutParams(MP, 0, 1f));

        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setCacheColorHint(0);
        list.setVerticalScrollBarEnabled(false);
        list.setPadding(0, Ui.dp(this, 8), 0, 0);
        adapter = new EntryAdapter(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int i, long id) {
                toast(items.get(i).name);
            }
        });
        stage.addView(list, new FrameLayout.LayoutParams(MP, MP));

        status = new LinearLayout(this);
        status.setOrientation(LinearLayout.VERTICAL);
        status.setGravity(Gravity.CENTER);
        statusText = new TextView(this);
        statusText.setTextSize(14f);
        statusText.setTextColor(Ui.DIM);
        statusText.setGravity(Gravity.CENTER);
        statusText.setText(L.t("正在读取压缩包 …", "Reading archive …"));
        status.addView(statusText);
        stage.addView(status, new FrameLayout.LayoutParams(MP, MP));
        root.addView(stage);

        tvCount = new TextView(this);
        tvCount.setTextSize(11.5f);
        tvCount.setTextColor(Ui.DIM);
        tvCount.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 10));
        tvCount.setBackgroundColor(Ui.BG2);
        root.addView(tvCount);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setBackgroundColor(Ui.BG2);
        bottom.addView(barBtn(L.t("解压到旁边", "Extract here"), Ui.ACCENT, new View.OnClickListener() {
            public void onClick(View v) {
                askExtract();
            }
        }));
        bottom.addView(barBtn(L.t("用别的应用打开", "Open with…"), Ui.SUB, new View.OnClickListener() {
            public void onClick(View v) {
                handoff();
            }
        }));
        root.addView(bottom);
        return root;
    }

    private String extName() {
        String n = src.getName().toLowerCase();
        if (n.endsWith(".rar")) return "RAR";
        if (n.endsWith(".7z")) return "7Z";
        return "ZIP";
    }

    private void showMore(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, L.t("刷新", "Refresh"));
        m.getMenu().add(0, 2, 1, L.t("用别的应用打开", "Open with another app"));
        m.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(android.view.MenuItem it) {
                if (it.getItemId() == 1) {
                    openArchive();
                } else if (it.getItemId() == 2) {
                    handoff();
                }
                return true;
            }
        });
        m.show();
    }

    // ------------------------------------------------------------ 读取

    private void openArchive() {
        items.clear();
        adapter.setData(items);
        list.setVisibility(View.GONE);
        status.setVisibility(View.VISIBLE);
        statusText.setText(L.t("正在读取压缩包 …", "Reading archive …"));
        tvCount.setText("");

        pool.execute(new Runnable() {
            public void run() {
                final ArrayList<Entry> out = new ArrayList<Entry>();
                String err = null;
                try {
                    if (src.getName().toLowerCase().endsWith(".rar")) {
                        Archive a = new Archive(src);
                        try {
                            List<FileHeader> hs = a.getFileHeaders();
                            for (FileHeader h : hs) {
                                String nm = h.getFileName();
                                if (nm == null) continue;
                                nm = nm.replace('\\', '/');
                                boolean dir = h.isDirectory() || nm.endsWith("/");
                                long sz = h.getFullUnpackSize();
                                long mt = h.getMTime() == null ? 0 : h.getMTime().getTime();
                                out.add(Entry.of(nm, nm, dir, dir ? -1 : sz, mt));
                            }
                        } finally {
                            a.close();
                        }
                    } else if (src.getName().toLowerCase().endsWith(".zip")) {
                        ZipFile z = new ZipFile(src);
                        try {
                            Enumeration<? extends ZipEntry> en = z.entries();
                            while (en.hasMoreElements()) {
                                ZipEntry e = en.nextElement();
                                String nm = e.getName();
                                boolean dir = e.isDirectory() || nm.endsWith("/");
                                out.add(Entry.of(nm, nm, dir, dir ? -1 : e.getSize(),
                                        e.getTime()));
                            }
                        } finally {
                            z.close();
                        }
                    } else {
                        err = L.t("这一版只认 ZIP 和 RAR。7z 请用别的应用打开。", "This version reads ZIP and RAR only. Open 7z with another app.");
                    }
                } catch (final Exception e) {
                    err = msg(e);
                }
                final String ferr = err;
                ui(new Runnable() {
                    public void run() {
                        items.clear();
                        items.addAll(out);
                        adapter.setData(items);
                        list.setVisibility(View.VISIBLE);
                        status.setVisibility(out.isEmpty() && ferr != null ? View.VISIBLE : View.GONE);
                        if (ferr != null) statusText.setText(L.t("打不开：\n", "Can't open:\n") + ferr);
                        long total = 0;
                        int files = 0;
                        for (Entry e : out) {
                            if (!e.dir) {
                                files++;
                                if (e.size > 0) total += e.size;
                            }
                        }
                        tvCount.setText(L.t(out.size() + " 项 · " + files + " 个文件",
                                        out.size() + " items · " + files + " files")
                                + " · " + Ui.size(total));
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------ 解压

    private File defaultDest() {
        String n = src.getName();
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        return new File(src.getParentFile(), n);
    }

    private void askExtract() {
        final File dest = defaultDest();
        if (dest.exists()) {
            new AlertDialog.Builder(this)
                    .setTitle(L.t("文件夹已经有了", "Folder already exists"))
                    .setMessage(dest.getAbsolutePath() + L.t("\n\n里面的同名文件会被覆盖。", "\n\nSame-named files inside will be overwritten."))
                    .setNegativeButton(L.t("取消", "Cancel"), null)
                    .setPositiveButton(L.t("继续解压", "Extract anyway"), new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int i) {
                            extractTo(dest);
                        }
                    })
                    .show();
        } else {
            extractTo(dest);
        }
    }

    private void extractTo(final File dest) {
        showProgress(L.t("正在解压到 " + dest.getName() + " …", "Extracting to " + dest.getName() + " …"));
        pool.execute(new Runnable() {
            public void run() {
                final int[] res = new int[]{0, 0};   // 成功文件数 / 跳过数
                String err = null;
                try {
                    if (!dest.exists() && !dest.mkdirs()) throw new Exception(L.t("建不了目标文件夹", "Can't create the target folder"));
                    if (src.getName().toLowerCase().endsWith(".rar")) {
                        res[0] = unrar(dest);
                    } else {
                        res[0] = unzip(dest);
                    }
                } catch (final Exception e) {
                    err = msg(e);
                }
                final String ferr = err;
                ui(new Runnable() {
                    public void run() {
                        hideProgress();
                        if (ferr != null) {
                            new AlertDialog.Builder(ArchiveActivity.this)
                                    .setTitle(L.t("解压没完成", "Extraction incomplete"))
                                    .setMessage(ferr)
                                    .setPositiveButton(L.t("好", "OK"), null)
                                    .show();
                        } else {
                            new AlertDialog.Builder(ArchiveActivity.this)
                                    .setTitle(L.t("解压完成", "Extraction complete"))
                                    .setMessage(L.t("解出 " + res[0] + " 个文件", "Extracted " + res[0] + " files")
                                            + "\n" + dest.getAbsolutePath())
                                    .setNegativeButton(L.t("好", "OK"), null)
                                    .setPositiveButton(L.t("去看看", "Open folder"), new DialogInterface.OnClickListener() {
                                        public void onClick(DialogInterface d, int i) {
                                            go(dest);
                                        }
                                    })
                                    .show();
                        }
                    }
                });
            }
        });
    }

    private int unzip(File dest) throws Exception {
        ZipFile z = new ZipFile(src);
        int n = 0;
        try {
            String base = dest.getCanonicalPath() + File.separator;
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                File out = safeTarget(base, e.getName());
                if (out == null) continue;
                if (e.isDirectory()) {
                    out.mkdirs();
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                InputStream in = z.getInputStream(e);
                FileOutputStream fo = new FileOutputStream(out);
                try {
                    byte[] buf = new byte[32768];
                    int k;
                    while ((k = in.read(buf)) > 0) fo.write(buf, 0, k);
                } finally {
                    try {
                        in.close();
                    } catch (Exception ignored) {
                    }
                    try {
                        fo.close();
                    } catch (Exception ignored) {
                    }
                }
                n++;
            }
        } finally {
            z.close();
        }
        return n;
    }

    private int unrar(File dest) throws Exception {
        Archive a = new Archive(src);
        int n = 0;
        try {
            String base = dest.getCanonicalPath() + File.separator;
            List<FileHeader> hs = a.getFileHeaders();
            for (FileHeader h : hs) {
                String nm = h.getFileName();
                if (nm == null) continue;
                File out = safeTarget(base, nm.replace('\\', '/'));
                if (out == null) continue;
                if (h.isDirectory() || nm.endsWith("/")) {
                    out.mkdirs();
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                FileOutputStream fo = new FileOutputStream(out);
                try {
                    a.extractFile(h, fo);
                } finally {
                    try {
                        fo.close();
                    } catch (Exception ignored) {
                    }
                }
                n++;
            }
        } finally {
            a.close();
        }
        return n;
    }

    /** 挡掉 ../ 这类穿越，解压出来的东西不许跑到目标目录外面。 */
    private File safeTarget(String base, String name) throws Exception {
        String clean = name.replace('\\', '/');
        while (clean.startsWith("/")) clean = clean.substring(1);
        if (clean.length() == 0) return null;
        File out = new File(base + clean);
        if (!out.getCanonicalPath().startsWith(base)) return null;
        return out;
    }

    private void go(File dir) {
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.putExtra("dir", dir.getAbsolutePath());
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(i);
        } catch (Exception e) {
            toast(L.t("打不开文件管理器", "Can't open a file manager"));
        }
    }

    private void handoff() {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(Uri.fromFile(src), "application/octet-stream");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Exception e) {
            toast(L.t("系统里没有能打开它的应用", "No app on this device can open it"));
        }
    }

    // ------------------------------------------------------------ 进度与小件

    private void showProgress(String text) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 24), Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 4));
        progText = new TextView(this);
        progText.setText(text);
        progText.setTextSize(13.5f);
        progText.setTextColor(Ui.INK);
        box.addView(progText);
        progBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progBar.setIndeterminate(true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(MP, WC);
        blp.topMargin = Ui.dp(this, 14);
        progBar.setLayoutParams(blp);
        box.addView(progBar);
        progDlg = new AlertDialog.Builder(this).setView(box).setCancelable(false).create();
        progDlg.show();
    }

    private void hideProgress() {
        if (progDlg != null && progDlg.isShowing()) {
            try {
                progDlg.dismiss();
            } catch (Exception ignored) {
            }
        }
        progDlg = null;
    }

    private void ui(Runnable r) {
        runOnUiThread(r);
    }

    private static String msg(Throwable t) {
        if (t == null) return L.t("未知错误", "Unknown error");
        String s = t.getMessage();
        if (s == null || s.length() == 0) s = t.getClass().getSimpleName();
        return s;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private View hairline() {
        View v = new View(this);
        v.setBackgroundColor(Ui.LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(MP, Math.max(1, Ui.dp(this, 0.7f))));
        return v;
    }

    private ImageView iconBtn(String kind, int color, View.OnClickListener l) {
        ImageView iv = new ImageView(this);
        int s = Ui.dp(this, 44);
        iv.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setImageBitmap(Ui.glyph(this, kind, color));
        int p = Ui.dp(this, 10);
        iv.setPadding(p, p, p, p);
        iv.setOnClickListener(l);
        return iv;
    }

    private TextView barBtn(String text, int color, View.OnClickListener l) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(14f);
        tv.setTextColor(color);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 14));
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, WC, 1f));
        tv.setOnClickListener(l);
        return tv;
    }
}
