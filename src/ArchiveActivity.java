/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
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
    /** 压缩包里列出来的全部条目（名字已统一成正斜杠、带层级）。 */
    private final ArrayList<Entry> all = new ArrayList<Entry>();
    /** 当前看的是哪一层："" = 根，其余形如 "a/b/"。 */
    private String curDir = "";
    /** 调试/截图入口：--es sub "a/b/" 读完直接进到这一层（MIUI 拦 input tap，点不了）。 */
    private String pendingSub = "";
    private TextView tvSub;
    private EntryAdapter adapter;
    private TextView tvTitle, tvCount;
    private ListView list;
    private TextView statusText;
    private LinearLayout status;

    private AlertDialog progDlg;
    private ProgressBar progBar;
    private TextView progText;

    /** 这个包要密码。用户没输过、或者输错了，都走这条。 */
    private static class NeedPass extends Exception {
        NeedPass() { super("need password"); }
    }

    /** 用户输过的密码。同一个包只问一次。 */
    private String pass;
    /** 这次操作要不要带密码重来，用来避免反复弹同一个框。 */
    private boolean askingPass;
    /** 上一次给的密码解不开：再弹框时要说清是「密码不对」，不是「要密码」。 */
    private boolean passWrong;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        L.load(this);
        Ui.wakeForTest(this, getIntent());
        Ui.applyTheme(this);   // 颜色要在建界面之前定下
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
        pass = getIntent() == null ? null : getIntent().getStringExtra("pass");
        if (getIntent() != null && getIntent().getStringExtra("sub") != null) {
            pendingSub = normName(getIntent().getStringExtra("sub"));
            if (pendingSub.length() > 0 && !pendingSub.endsWith("/")) pendingSub = pendingSub + "/";
        }
        setContentView(build());
        openArchive();
        // 自测入口：--es page zip --es path <包> --es selftest 1
        // MIUI 拦 input tap，只能让界面自己把解压跑完再把结果写进 logcat
        if (getIntent() != null && getIntent().getBooleanExtra("selftest", false)) selfTest();
        // 自测入口：--ez exttest true 走正式的「解压到旁边」那条路，
        // 密码不对时才会弹密码框（selfTest 直接调 unzip，绕过了这层）
        if (getIntent() != null && getIntent().getBooleanExtra("exttest", false)) {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                public void run() { extractTo(new File(src.getParentFile(), "_exttest_out")); }
            }, 1200);
        }
    }

    @Override
    public void onBackPressed() {
        if (curDir.length() > 0) {
            goUp();
            return;
        }
        super.onBackPressed();
    }

    /** 上一层。 */
    private void goUp() {
        String p = curDir.substring(0, curDir.length() - 1);
        int k = p.lastIndexOf('/');
        showDir(k >= 0 ? p.substring(0, k + 1) : "");
    }

    private void selfTest() {
        final File dest = new File(src.getParentFile(), "_selftest_out");
        pool.execute(new Runnable() {
            public void run() {
                String tag = "SextantSelfTest";
                String kind = src.getName().toLowerCase().endsWith(".rar") ? "rar"
                        : (Tar.isTar(src.getName()) ? "tar" : "zip");
                try {
                    // 等列表先填上：列表更新是 post 到主线程的，跟这里抢时间
                    try { Thread.sleep(1200); } catch (InterruptedException ignored) { }
                    delTree(dest);
                    if (!dest.mkdirs() && !dest.exists()) throw new Exception(L.t("建不了目标目录", "Can't create the target folder"));
                    int n;
                    if ("rar".equals(kind)) n = unrar(dest);
                    else if ("tar".equals(kind)) n = Tar.extract(src, dest);
                    else n = unzip(dest);
                    long[] acc = new long[]{0, 0};   // 文件数 / 字节数
                    walk(dest, acc);
                    android.util.Log.i(tag, kind + " listed=" + all.size()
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
                if (curDir.length() > 0) goUp();
                else finish();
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

        tvSub = new TextView(this);
        tvSub.setText(Ui.size(src.length()) + " · " + extName());
        tvSub.setTextSize(11f);
        tvSub.setTextColor(Ui.DIM);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(WC, WC);
        slp.topMargin = Ui.dp(this, 2);
        tvSub.setLayoutParams(slp);
        col.addView(tvSub);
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
                Entry e = items.get(i);
                if (e.dir) showDir(e.path());
                else toast(e.name);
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
        if (Tar.isTar(n)) return Tar.label(n);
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
                        Archive a = new Archive(src, pass);
                        try {
                            List<FileHeader> hs = a.getFileHeaders();
                            for (FileHeader h : hs) {
                                String nm = normName(h.getFileName());
                                if (nm.length() == 0) continue;
                                boolean dir = h.isDirectory() || nm.endsWith("/");
                                if (dir && !nm.endsWith("/")) nm = nm + "/";
                                long sz = h.getFullUnpackSize();
                                long mt = h.getMTime() == null ? 0 : h.getMTime().getTime();
                                out.add(Entry.of(nm, nm, dir, dir ? -1 : sz, mt));
                            }
                        } finally {
                            a.close();
                        }
                    } else if (src.getName().toLowerCase().endsWith(".zip")) {
                        // 先自己读中央目录：Android 的 ZipFile 一见加密标志就整包拒绝
                        java.util.HashMap<String, ZipCrypt.Meta> meta = ZipCrypt.read(src);
                        if (!meta.isEmpty()) {
                            for (String raw : meta.keySet()) {
                                ZipCrypt.Meta m2 = meta.get(raw);
                                String nm = normName(raw);
                                if (nm.length() == 0) continue;
                                boolean dir = nm.endsWith("/");
                                out.add(Entry.of(nm, nm, dir, dir ? -1 : m2.size,
                                        ZipCrypt.mtime(m2.dosDate, m2.dosTime)));
                            }
                        } else {
                            listZipByJava(out);
                        }
                    } else if (Tar.isTar(src.getName())) {
                        // tar / tar.gz：自己解 512 字节头，不引 commons-compress
                        ArrayList<Tar.Item> ts = Tar.list(src);
                        for (int i = 0; i < ts.size(); i++) {
                            Tar.Item it = ts.get(i);
                            String nm = normName(it.name);
                            if (nm.length() == 0) continue;
                            boolean dir = it.dir || nm.endsWith("/");
                            if (dir && !nm.endsWith("/")) nm = nm + "/";
                            out.add(Entry.of(nm, nm, dir,
                                    dir ? -1 : it.size, it.mtime));
                        }
                    } else {
                        err = L.t("这一版认 ZIP、RAR、TAR、TAR.GZ。7z 请用别的应用打开。", "This version reads ZIP, RAR, TAR and TAR.GZ. Open 7z with another app.");
                    }
                } catch (final Exception e) {
                    if (looksLikePassword(e)) {
                        // 已经给过密码还是解不开，那就不是「要密码」而是「密码不对」
                        passWrong = pass != null && pass.length() > 0;
                        ui(new Runnable() {
                            public void run() {
                                askPass(new Runnable() {
                                    public void run() { openArchive(); }
                                });
                            }
                        });
                        return;
                    }
                    err = msg(e);
                }
                final String ferr = err;
                ui(new Runnable() {
                    public void run() {
                        all.clear();
                        all.addAll(out);
                        if (ferr != null && out.isEmpty()) {
                            list.setVisibility(View.GONE);
                            status.setVisibility(View.VISIBLE);
                            statusText.setText(L.t("打不开：\n", "Can't open:\n") + ferr);
                            tvCount.setText("");
                            return;
                        }
                        if (out.isEmpty()) {
                            list.setVisibility(View.GONE);
                            status.setVisibility(View.VISIBLE);
                            statusText.setText(L.t("压缩包是空的", "This archive is empty"));
                            tvCount.setText("");
                            return;
                        }
                        list.setVisibility(View.VISIBLE);
                        status.setVisibility(View.GONE);
                        showDir("");
                        if (pendingSub.length() > 0) {
                            String d = pendingSub;
                            pendingSub = "";
                            showDir(d);
                        }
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
            Ui.dlg(this)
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
                    } else if (Tar.isTar(src.getName())) {
                        res[0] = Tar.extract(src, dest);
                    } else {
                        res[0] = unzip(dest);
                    }
                } catch (final Exception e) {
                    if (looksLikePassword(e)) {
                        passWrong = pass != null && pass.length() > 0;
                        ui(new Runnable() {
                            public void run() {
                                hideProgress();
                                askPass(new Runnable() {
                                    public void run() { extractTo(dest); }
                                });
                            }
                        });
                        return;
                    }
                    err = msg(e);
                }
                final String ferr = err;
                ui(new Runnable() {
                    public void run() {
                        hideProgress();
                        if (ferr != null) {
                            Ui.dlg(ArchiveActivity.this)
                                    .setTitle(L.t("解压没完成", "Extraction incomplete"))
                                    .setMessage(ferr)
                                    .setPositiveButton(L.t("好", "OK"), null)
                                    .show();
                        } else {
                            passWrong = false;   // 解开了，下次再碰到加密包从头算
                            Ui.dlg(ArchiveActivity.this)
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
        java.util.HashMap<String, ZipCrypt.Meta> meta = ZipCrypt.read(src);
        if (meta.isEmpty()) return unzipByJava(dest);   // zip64 之类，退回系统实现

        boolean enc = false;
        for (ZipCrypt.Meta m : meta.values()) {
            if (ZipCrypt.encrypted(m)) { enc = true; break; }
        }
        if (enc && (pass == null || pass.length() == 0)) throw new NeedPass();

        String base = dest.getCanonicalPath() + File.separator;
        int n = 0;
        for (ZipCrypt.Meta m : meta.values()) {
            File out = safeTarget(base, m.name);
            if (out == null) continue;
            if (m.name.endsWith("/")) {
                out.mkdirs();
                continue;
            }
            File parent = out.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            FileOutputStream fo = new FileOutputStream(out);
            try {
                ZipCrypt.extractOne(src, m, pass, fo);
            } catch (java.io.IOException ioe) {
                if ("AES".equals(ioe.getMessage())) {
                    throw new Exception(L.t(
                            "这是 WinZip AES 加密的包，这一版解不开。",
                            "This is a WinZip AES encrypted archive, which this version can't open."));
                }
                throw ioe;
            } finally {
                try { fo.close(); } catch (Exception ignored) { }
            }
            n++;
        }
        return n;
    }

    /** 老路子：交给 java.util.zip。只在自己解析失败（zip64）时用。 */
    private int unzipByJava(File dest) throws Exception {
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
                    try { in.close(); } catch (Exception ignored) { }
                    try { fo.close(); } catch (Exception ignored) { }
                }
                n++;
            }
        } finally {
            z.close();
        }
        return n;
    }

    private void listZipByJava(ArrayList<Entry> out) throws Exception {
        // zip64 这种自己读不了的，退回系统实现。系统默认按 UTF-8 解名字，
        // 碰上没打 UTF-8 标志的 GBK 包会整批出 U+FFFD —— 那就换 GBK 再读一次。
        ZipFile z = new ZipFile(src);
        ArrayList<Entry> tmp = new ArrayList<Entry>();
        try {
            fillZip(z, tmp);
        } finally {
            z.close();
        }
        boolean bad = false;
        for (Entry e : tmp) {
            if (e.name.indexOf('\uFFFD') >= 0) { bad = true; break; }
        }
        if (bad) {
            ZipFile z2 = new ZipFile(src, java.nio.charset.Charset.forName("GBK"));
            try {
                tmp.clear();
                fillZip(z2, tmp);
            } finally {
                z2.close();
            }
        }
        out.addAll(tmp);
    }

    private void fillZip(ZipFile z, ArrayList<Entry> out) throws Exception {
        Enumeration<? extends ZipEntry> en = z.entries();
        while (en.hasMoreElements()) {
            ZipEntry e = en.nextElement();
            String nm = normName(e.getName());
            if (nm.length() == 0) continue;
            boolean dir = e.isDirectory() || nm.endsWith("/");
            if (dir && !nm.endsWith("/")) nm = nm + "/";
            out.add(Entry.of(nm, nm, dir, dir ? -1 : e.getSize(), e.getTime()));
        }
    }

    // ------------------------------------------------------------ 分层看

    /** 文件名统一成正斜杠、去掉开头的 ./ 和 /。 */
    static String normName(String nm) {
        if (nm == null) return "";
        nm = nm.replace('\\', '/');
        while (nm.startsWith("./")) nm = nm.substring(2);
        while (nm.startsWith("/")) nm = nm.substring(1);
        return nm;
    }

    private static void bump(java.util.HashMap<String, Integer> m, String k) {
        Integer v = m.get(k);
        m.put(k, v == null ? 1 : v + 1);
    }

    /** 登记一个文件夹（它自己），顺手给它父目录的项数 +1。 */
    private static void regDir(String d, java.util.HashSet<String> seen,
                               java.util.HashMap<String, Integer> cnt) {
        if (d.length() == 0 || !seen.add(d)) return;
        int k = d.lastIndexOf('/');
        bump(cnt, k >= 0 ? d.substring(0, k + 1) : "");
    }

    /**
     * 只列出 dir 这一层的直接子项：子文件夹在前、文件在后，各自按名字排。
     * 以前是把压缩包里所有条目连完整路径一起平铺出来，层级一深就是「一堆文件」；
     * 现在点文件夹下一层、按返回键上一层，文件夹行上带「N 项」。
     */
    private void showDir(String dir) {
        curDir = dir;
        java.util.HashSet<String> seen = new java.util.HashSet<String>();
        java.util.HashMap<String, Integer> cnt = new java.util.HashMap<String, Integer>();
        java.util.HashMap<String, Long> dmt = new java.util.HashMap<String, Long>();
        java.util.HashMap<String, Long> dmax = new java.util.HashMap<String, Long>();
        for (Entry e : all) {
            String noSlash = e.dir && e.name.endsWith("/")
                    ? e.name.substring(0, e.name.length() - 1) : e.name;
            if (noSlash.length() == 0) continue;
            int from = 0, idx;
            while ((idx = noSlash.indexOf('/', from)) > 0) {
                String anc = noSlash.substring(0, idx);
                regDir(anc, seen, cnt);
                Long cur = dmax.get(anc);
                if (cur == null || e.mtime > cur) dmax.put(anc, e.mtime);
                from = idx + 1;
            }
            if (e.dir) {
                regDir(noSlash, seen, cnt);
                if (e.mtime > 0) dmt.put(noSlash, e.mtime);
            } else {
                int k = noSlash.lastIndexOf('/');
                if (k >= 0) {
                    String par = noSlash.substring(0, k);
                    Long cur = dmax.get(par);
                    if (cur == null || e.mtime > cur) dmax.put(par, e.mtime);
                }
                bump(cnt, k >= 0 ? noSlash.substring(0, k + 1) : "");
            }
        }

        ArrayList<Entry> ds = new ArrayList<Entry>();
        ArrayList<Entry> fsList = new ArrayList<Entry>();
        for (String dpath : seen) {
            int k = dpath.lastIndexOf('/');
            String parent = k >= 0 ? dpath.substring(0, k + 1) : "";
            if (!parent.equals(dir)) continue;
            String base = dpath.substring(dir.length());
            Integer c = cnt.get(dpath + "/");
            Long mt = dmt.get(dpath);
            if (mt == null || mt <= 0) mt = dmax.get(dpath);   // 没有目录项时用里面最新的文件时间
            Entry e = Entry.of(base, dir + base + "/", true, -1, mt == null ? 0 : mt);
            e.count = c == null ? 0 : c;
            ds.add(e);
        }
        long total = 0;
        for (Entry e : all) {
            if (e.dir) continue;
            int k = e.name.lastIndexOf('/');
            String parent = k >= 0 ? e.name.substring(0, k + 1) : "";
            if (!parent.equals(dir)) continue;
            fsList.add(Entry.of(e.name.substring(dir.length()), e.name, false, e.size, e.mtime));
            if (e.size > 0) total += e.size;
        }
        java.util.Comparator<Entry> byName = new java.util.Comparator<Entry>() {
            public int compare(Entry a, Entry b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        };
        java.util.Collections.sort(ds, byName);
        java.util.Collections.sort(fsList, byName);

        items.clear();
        items.addAll(ds);
        items.addAll(fsList);
        adapter.setData(items);
        final ListView lv = list;
        lv.post(new Runnable() {
            public void run() { lv.setSelection(0); }
        });

        tvSub.setText(curDir.length() == 0
                ? Ui.size(src.length()) + " · " + extName()
                : curDir.substring(0, curDir.length() - 1).replace("/", " › "));
        if (items.isEmpty()) {
            tvCount.setText(L.t("这一层是空的", "This folder is empty"));
        } else {
            tvCount.setText(L.t(items.size() + " 项 · " + fsList.size() + " 个文件",
                            items.size() + " items · " + fsList.size() + " files")
                    + " · " + Ui.size(total));
        }
    }

    private int unrar(File dest) throws Exception {
        Archive a = new Archive(src, pass);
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
                    try { fo.close(); } catch (Exception ignored) { }
                }
                n++;
            }
        } finally {
            a.close();
        }
        return n;
    }

    // ------------------------------------------------------------ 密码

    /** 这个异常是不是「要密码 / 密码不对」引起的。 */
    private boolean looksLikePassword(Throwable t) {
        for (Throwable x = t; x != null; x = x.getCause()) {
            if (x instanceof NeedPass || x instanceof ZipCrypt.BadPassword) return true;
            String m = x.getMessage();
            if (m == null) continue;
            String l = m.toLowerCase(java.util.Locale.US);
            if (l.contains("password") || l.contains("decrypt")) return true;
            // 有密码的情况下 CRC 对不上，基本就是密码错了
            if (l.contains("crc") && pass != null && pass.length() > 0) return true;
        }
        return false;
    }

    /** 问一次密码，拿到就重跑刚才那步。 */
    private void askPass(final Runnable retry) {
        if (askingPass) return;
        askingPass = true;

        final android.widget.EditText et = new android.widget.EditText(this);
        et.setHint(L.t("压缩包的密码", "Archive password"));
        et.setSingleLine(true);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        et.setTextColor(Ui.INK);
        et.setHintTextColor(Ui.DIM);
        int pad = Ui.dp(this, 18);
        et.setPadding(pad, pad, pad, pad);

        final AlertDialog d = Ui.dlg(this)
                .setTitle(passWrong ? L.t("密码不对", "Wrong password")
                                  : L.t("需要密码", "Password required"))
                .setMessage(passWrong
                        ? L.t("刚才那个密码解不开，再输一次。密码只留在本机内存里，不上传。",
                              "That password did not work. Try again — it stays in memory on this device.")
                        : L.t("这个压缩包加密了，输入密码才能解开。密码只留在本机内存里，不上传。",
                              "This archive is encrypted. The password stays in memory on this device."))
                .setView(et)
                .setPositiveButton(L.t("解开", "Open"), null)
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface x) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String p2 = et.getText().toString();
                        if (p2.length() == 0) return;
                        pass = p2;
                        askingPass = false;
                        d.dismiss();
                        retry.run();
                    }
                });
            }
        });
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface x) { askingPass = false; }
        });
        d.show();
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
        progDlg = Ui.dlg(this).setView(box).setCancelable(false).create();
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
