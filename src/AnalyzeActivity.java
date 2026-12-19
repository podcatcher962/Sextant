/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 存储分析。回答两件事：「哪个文件夹最占地方」和「哪些文件是重复的」。
 * 手机上空间不够时，光看列表是找不出原因的 —— 一个 Android/data 里的缓存
 * 能有十几个 G，但它只显示成一个文件夹。
 */
public class AnalyzeActivity extends Activity {

    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;

    /** 从「全部存储」或某个目录进来。 */
    static final String EXTRA_PATH = "root";
    /** 自测入口：--ez dup true 直接跑重复文件扫描 */
    static final String EXTRA_DUP = "dup";
    /** 自测入口：--ez atest true 跑一遍本页的操作项（回收站移进/还原、回收站不计入） */
    static final String EXTRA_ATEST = "atest";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ArrayList<File> trail = new ArrayList<File>();   // 往下钻的路径，返回键回上一层
    private final AtomicBoolean cancel = new AtomicBoolean(false);

    private File root;
    private LinearLayout body;
    private TextView tvSub;
    private LinearLayout progressBox;
    private TextView progressText;
    private ProgressBar progressBar;
    private TextView btnStop;

    private Scanner.Report report;
    private ArrayList<ArrayList<File>> dups;
    private boolean scanning;
    /** 截图/自测用：记住前两行和它们的行视图，--es amenu / --es adlg 时自己弹菜单或确认框。 */
    private Scanner.Row rDir, rFile;
    private View vDir, vFile;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        L.load(this);
        Ui.applyTheme(this);
        Ui.init(this);
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(
                    Ui.dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        String p = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_PATH);
        root = (p != null && new File(p).isDirectory()) ? new File(p)
                : Environment.getExternalStorageDirectory();
        Ui.wakeForTest(this, getIntent());
        buildUi();
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_ATEST, false)) selfTest();
        else if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_DUP, false)) scanDups();
        else scan();
    }

    // ------------------------------------------------------------ 界面

    private void buildUi() {
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setBackgroundColor(Ui.BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.BG2);
        bar.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));

        ImageView back = new ImageView(this);
        int s = Ui.dp(this, 44);
        back.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        back.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        back.setImageBitmap(Ui.glyph(this, "back", Ui.INK));
        int pad = Ui.dp(this, 10);
        back.setPadding(pad, pad, pad, pad);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { up(); }
        });
        bar.addView(back);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WC, 1f);
        clp.leftMargin = Ui.dp(this, 6);
        col.setLayoutParams(clp);

        TextView title = new TextView(this);
        title.setText(L.t("存储分析", "Storage analyzer"));
        title.setTextSize(17f);
        title.setTextColor(Ui.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(title);

        tvSub = new TextView(this);
        tvSub.setTextSize(11f);
        tvSub.setTextColor(Ui.DIM);
        tvSub.setSingleLine(true);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        tvSub.setText(shortName(root));
        col.addView(tvSub);
        bar.addView(col);

        TextView refresh = new TextView(this);
        refresh.setText(L.t("重新扫描", "Rescan"));
        refresh.setTextSize(13f);
        refresh.setTextColor(Ui.ACCENT);
        refresh.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { scan(); }
        });
        bar.addView(refresh);
        bar.addView(Ui.langPill(this));
        top.addView(bar);

        progressBox = new LinearLayout(this);
        progressBox.setOrientation(LinearLayout.VERTICAL);
        progressBox.setBackgroundColor(Ui.BG2);
        progressBox.setPadding(Ui.dp(this, 16), Ui.dp(this, 9), Ui.dp(this, 16), Ui.dp(this, 9));

        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);

        progressText = new TextView(this);
        progressText.setTextSize(12f);
        progressText.setTextColor(Ui.SUB);
        progressText.setText(L.t("正在统计…", "Measuring…"));
        progressText.setLayoutParams(new LinearLayout.LayoutParams(0, WC, 1f));
        line.addView(progressText);

        btnStop = new TextView(this);
        btnStop.setText(L.t("停止", "Stop"));
        btnStop.setTextSize(12f);
        btnStop.setTextColor(Ui.ACCENT);
        btnStop.setPadding(Ui.dp(this, 10), Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2));
        btnStop.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                cancel.set(true);
                setProgress(L.t("正在停下…", "Stopping…"));
            }
        });
        line.addView(btnStop);
        progressBox.addView(line);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setIndeterminate(true);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(MP, Ui.dp(this, 2));
        plp.topMargin = Ui.dp(this, 7);
        progressBar.setLayoutParams(plp);
        progressBox.addView(progressBar);
        top.addView(progressBox);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setLayoutParams(new LinearLayout.LayoutParams(MP, 0, 1f));
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 18));
        sv.addView(body, new ScrollView.LayoutParams(MP, WC));
        top.addView(sv);

        setContentView(top);
    }

    private void setProgress(String s) {
        progressText.setText(s);
    }

    // ------------------------------------------------------------ 扫描

    private void scan() {
        if (scanning) return;
        scanning = true;
        report = null;
        dups = null;
        cancel.set(false);
        progressBox.setVisibility(View.VISIBLE);
        btnStop.setVisibility(View.VISIBLE);
        body.removeAllViews();
        tvSub.setText(shortName(root) + " · " + L.t("正在统计…", "measuring…"));
        setProgress(L.t("正在统计…", "Measuring…"));

        final File r = root;
        new Thread(new Runnable() {
            public void run() {
                final Scanner.Report rep = Scanner.analyze(r, cancel, new Scanner.Tick() {
                    public void on(final long files, final long bytes) {
                        ui.post(new Runnable() {
                            public void run() {
                                setProgress(L.t("已扫 " + files + " 个文件 · " + Ui.size(bytes),
                                        files + " files · " + Ui.size(bytes)));
                            }
                        });
                    }
                });
                ui.post(new Runnable() {
                    public void run() {
                        scanning = false;
                        report = rep;
                        if (rep.canceled) setProgress(L.t("已停止", "Stopped"));
                        progressBox.setVisibility(View.GONE);
                        renderSize();
                    }
                });
            }
        }).start();
    }

    private void scanDups() {
        if (scanning) return;
        scanning = true;
        dups = null;
        cancel.set(false);
        body.removeAllViews();
        progressBox.setVisibility(View.VISIBLE);
        btnStop.setVisibility(View.VISIBLE);
        setProgress(L.t("正在比对文件内容…", "Comparing file contents…"));
        final File r = root;
        new Thread(new Runnable() {
            public void run() {
                final ArrayList<ArrayList<File>> g = Scanner.dups(r, cancel, new Scanner.Tick() {
                    public void on(final long files, long bytes) {
                        ui.post(new Runnable() {
                            public void run() {
                                setProgress(L.t("已处理 " + files + " 个文件", files + " files processed"));
                            }
                        });
                    }
                });
                ui.post(new Runnable() {
                    public void run() {
                        scanning = false;
                        dups = g;
                        progressBox.setVisibility(View.GONE);
                        renderDups();
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------------------------ 排版

    private void renderSize() {
        body.removeAllViews();
        if (report == null) return;
        tvSub.setText(shortName(root) + " · " + Ui.size(report.bytes));

        body.addView(summary(report));

        if (report.canceled) {
            body.addView(note(L.t("扫描被停掉了，下面的数字只到停下那一刻。",
                    "Scan was stopped, numbers below are partial.")));
        }

        long max = 0;
        for (Scanner.Row r : report.dirRows) max = Math.max(max, r.size);

        if (!report.dirRows.isEmpty()) {
            body.addView(head(L.t("最占地方的文件夹", "Biggest folders")));
            int n = 0;
            for (final Scanner.Row r : report.dirRows) {
                if (r.size <= 0) continue;
                View rowV = barRow(r, max, new View.OnClickListener() {
                    public void onClick(View v) {
                        File d = new File(r.path);
                        if (d.isDirectory()) {
                            trail.add(root);
                            root = d;
                            scan();
                        }
                    }
                });
                if (rDir == null) { rDir = r; vDir = rowV; }
                body.addView(rowV);
                if (++n >= 12) break;
            }
            if (report.rootFilesBytes > 0) {
                body.addView(note(L.t("另外，直接放在这里的文件共 " + Ui.size(report.rootFilesBytes),
                        Ui.size(report.rootFilesBytes) + " sits directly in this folder")));
            }
        }

        if (!report.topFiles.isEmpty()) {
            body.addView(head(L.t("最大的文件", "Largest files")));
            long fmax = report.topFiles.get(0).size;
            for (final Scanner.Row r : report.topFiles) {
                View rowV = barRow(r, fmax, new View.OnClickListener() {
                    public void onClick(View v) { openFile(new File(r.path)); }
                });
                if (rFile == null) { rFile = r; vFile = rowV; }
                body.addView(rowV);
            }
        }

        body.addView(head(L.t("重复文件", "Duplicates")));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 14));
        TextView t = new TextView(this);
        t.setText(L.t("内容一模一样的文件，删掉多余的能腾出地方。", "Files with identical contents. Removing extras frees space."));
        t.setTextSize(13f);
        t.setTextColor(Ui.SUB);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, WC, 1f));
        box.addView(t);
        Button b = new Button(this);
        b.setText(L.t("开始查找", "Find"));
        b.setAllCaps(false);
        b.setTextSize(13f);
        b.setTextColor(Ui.ACCENT);
        b.setBackground(Ui.pill(Ui.ACCENT_BG, Ui.dp(this, 16)));
        b.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 4));
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { scanDups(); }
        });
        box.addView(b);
        body.addView(box);

        // 截图 / 自测：--es amenu dir|file 自动弹操作菜单；--es adlg dir|file 自动弹删除确认。
        // 小目录扫得快，renderSize 可能在窗口挂上之前就跑完，所以延后一会儿再弹。
        final String am = getIntent() == null ? null : getIntent().getStringExtra("amenu");
        final String ad = getIntent() == null ? null : getIntent().getStringExtra("adlg");
        if (am != null || ad != null) {
            body.postDelayed(new Runnable() {
                public void run() {
                    if (isFinishing() || isDestroyed()) return;
                    if ("dir".equals(am) && rDir != null && vDir != null) rowMenu(rDir, vDir);
                    else if ("file".equals(am) && rFile != null && vFile != null) rowMenu(rFile, vFile);
                    if ("dir".equals(ad) && rDir != null) confirmTrash(rDir);
                    else if ("file".equals(ad) && rFile != null) confirmTrash(rFile);
                }
            }, 900);
        }
    }

    private void renderDups() {
        body.removeAllViews();
        tvSub.setText(shortName(root) + " · " + L.t("重复文件", "duplicates"));
        progressBox.setVisibility(View.GONE);

        long total = 0;
        int count = 0;
        if (dups != null) {
            for (ArrayList<File> g : dups) {
                if (g.size() > 1) { total += Scanner.wasted(g); count++; }
            }
        }

        if (dups == null || dups.isEmpty()) {
            body.addView(note(L.t("没有找到重复的文件。", "No duplicate files found.")));
            return;
        }

        body.addView(head(L.t(count + " 组重复 · 可以腾出 " + Ui.size(total),
                count + " groups · " + Ui.size(total) + " reclaimable")));

        for (final ArrayList<File> g : dups) {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(Ui.dp(this, 16), Ui.dp(this, 11), Ui.dp(this, 16), Ui.dp(this, 11));
            box.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { askGroup(g); }
            });

            TextView t = new TextView(this);
            t.setText(L.t(g.size() + " 份 · 每份 " + Ui.size(g.get(0).length()),
                    g.size() + " copies · " + Ui.size(g.get(0).length()) + " each"));
            t.setTextSize(15f);
            t.setTextColor(Ui.INK);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            box.addView(t);

            TextView nm = new TextView(this);
            nm.setText(g.get(0).getName());
            nm.setTextSize(12.5f);
            nm.setTextColor(Ui.SUB);
            nm.setSingleLine(true);
            nm.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(WC, WC);
            nlp.topMargin = Ui.dp(this, 3);
            nm.setLayoutParams(nlp);
            box.addView(nm);

            TextView p = new TextView(this);
            p.setText(labelOf(new File(g.get(0).getParent())));
            p.setTextSize(11f);
            p.setTextColor(Ui.DIM);
            p.setSingleLine(true);
            p.setEllipsize(TextUtils.TruncateAt.END);
            box.addView(p);
            body.addView(box);
            body.addView(hairline());
        }
    }

    /** 一组重复文件：列出来，可以选择「留一份，其余进回收站」。 */
    private void askGroup(final ArrayList<File> g) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < g.size() && i < 8; i++) {
            sb.append(i == 0 ? "• " : "• ").append(g.get(i).getAbsolutePath()).append('\n');
        }
        if (g.size() > 8) sb.append("… +").append(g.size() - 8).append('\n');
        sb.append('\n').append(L.t("删掉多余的，只留第一份。会先进回收站，7 天内能还原。",
                "Keep the first, move the rest to the recycle bin (restorable for 7 days)."));
        Ui.dlg(this)
                .setTitle(L.t("怎么处理", "What to do"))
                .setMessage(sb.toString())
                .setPositiveButton(L.t("留第一份", "Keep first"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { keepFirst(g); }
                })
                .setNeutralButton(L.t("打开第一份所在的文件夹", "Show folder"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        showInManager(g.get(0).getParentFile());
                    }
                })
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .show();
    }

    // ------------------------------------------------------------ 单项操作

    /**
     * 长按一行，或者点行尾的「⋮」：对这一个文件夹 / 文件做点事。
     * 文件夹可以「在文件管理器中打开」或整个移进回收站；
     * 文件可以打开、打开所在文件夹，或者移进回收站。
     */
    private void rowMenu(final Scanner.Row r, View anchor) {
        final File f = new File(r.path);
        final boolean dir = f.isDirectory();
        PopupMenu pm = new PopupMenu(this, anchor);
        if (dir) {
            pm.getMenu().add(0, 1, 0, L.t("在文件管理器中打开", "Open in file manager"));
            pm.getMenu().add(0, 2, 1, L.t("删除整个文件夹（进回收站）", "Delete folder (to recycle bin)"));
        } else {
            pm.getMenu().add(0, 1, 0, L.t("打开", "Open"));
            pm.getMenu().add(0, 2, 1, L.t("打开所在文件夹", "Show in folder"));
            pm.getMenu().add(0, 3, 2, L.t("删除（进回收站）", "Delete (to recycle bin)"));
        }
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(MenuItem it) {
                int id = it.getItemId();
                if (id == 1) {
                    if (dir) showInManager(f);
                    else openFile(f);
                } else if (id == 2) {
                    if (dir) confirmTrash(r);
                    else showInManager(f.getParentFile());
                } else if (id == 3) {
                    confirmTrash(r);
                }
                return true;
            }
        });
        pm.show();
    }

    /** 回到文件管理器并落到这个文件夹；manager 不在栈里就新开一个。 */
    private void showInManager(File dir) {
        if (dir == null) return;
        Intent i = new Intent(AnalyzeActivity.this, MainActivity.class);
        i.putExtra("dir", dir.getAbsolutePath());
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(i);
    }

    /** 删除前问一句：会进回收站，说清楚几天内能还原。 */
    private void confirmTrash(final Scanner.Row r) {
        final File f = new File(r.path);
        final String name = f.getName().length() == 0 ? r.path : f.getName();
        final boolean dir = f.isDirectory();
        String msg = dir
                ? L.t("「" + name + "」整个文件夹和里面的东西都会移进回收站，"
                                + Trash.KEEP_DAYS + " 天内都能还原。",
                        "“" + name + "” and everything inside it will move to the recycle bin — restorable for "
                                + Trash.KEEP_DAYS + " days.")
                : L.t("「" + name + "」会移进回收站，" + Trash.KEEP_DAYS + " 天内都能还原。",
                        "“" + name + "” will move to the recycle bin — restorable for "
                                + Trash.KEEP_DAYS + " days.");
        final AlertDialog dlg = Ui.dlg(this)
                .setTitle(dir ? L.t("删除文件夹", "Delete folder") : L.t("删除文件", "Delete file"))
                .setMessage(msg)
                .setPositiveButton(L.t("删除", "Delete"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { trashRow(r); }
                })
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .create();
        dlg.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface d) {
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Ui.DANGER);
            }
        });
        dlg.show();
    }

    /** 移进回收站，完事重扫一遍，列表里的数字和占比跟着变。 */
    private void trashRow(final Scanner.Row r) {
        toast(L.t("正在移进回收站…", "Moving to recycle bin…"));
        new Thread(new Runnable() {
            public void run() {
                final int n = Trash.moveIn(Collections.singletonList(r.path));
                ui.post(new Runnable() {
                    public void run() {
                        if (n > 0) {
                            toast(L.t("已移进回收站，可在回收站还原", "Moved to recycle bin — restorable there"));
                        } else {
                            toast(L.t("删不掉：可能没有写权限，或者它已经不在了",
                                    "Couldn't delete: no write permission, or it's already gone"));
                        }
                        scan();
                    }
                });
            }
        }).start();
    }

    private void keepFirst(final ArrayList<File> g) {
        final ArrayList<String> rm = new ArrayList<String>();
        for (int i = 1; i < g.size(); i++) rm.add(g.get(i).getAbsolutePath());
        new Thread(new Runnable() {
            public void run() {
                final int n = Trash.moveIn(rm);
                ui.post(new Runnable() {
                    public void run() {
                        toast(L.t("已移进回收站 " + n + " 份", n + " moved to the recycle bin"));
                        scanDups();
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------------------------ 小件

    private View summary(Scanner.Report r) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));

        box.addView(stat(L.t("总大小", "Total"), Ui.size(r.bytes)));
        box.addView(stat(L.t("文件", "Files"), String.valueOf(r.files)));
        box.addView(stat(L.t("文件夹", "Folders"), String.valueOf(r.dirs)));
        return box;
    }

    private View stat(String k, String v) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setLayoutParams(new LinearLayout.LayoutParams(0, WC, 1f));

        TextView t = new TextView(this);
        t.setText(v);
        t.setTextSize(19f);
        t.setTextColor(Ui.INK);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        c.addView(t);

        TextView s = new TextView(this);
        s.setText(k);
        s.setTextSize(11f);
        s.setTextColor(Ui.DIM);
        c.addView(s);
        return c;
    }

    private View head(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11.5f);
        t.setTextColor(Ui.DIM);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 7));
        return t;
    }

    private View note(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12f);
        t.setTextColor(Ui.DIM);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 10));
        return t;
    }

    /** 一行：图标 + 名字 + 大小，下面一条占比。 */
    private View barRow(final Scanner.Row r, long max, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 9), Ui.dp(this, 16), Ui.dp(this, 11));
        row.setOnClickListener(click);

        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);

        ImageView ic = new ImageView(this);
        int sz = Ui.dp(this, 30);
        ic.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
        ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ic.setImageBitmap(Ui.icon(this, r.name, r.dir, sz));
        line.addView(ic);

        TextView name = new TextView(this);
        name.setText(r.name.length() == 0 ? r.path : r.name);
        name.setTextSize(15f);
        name.setTextColor(Ui.INK);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, WC, 1f);
        nlp.leftMargin = Ui.dp(this, 11);
        name.setLayoutParams(nlp);
        line.addView(name);

        TextView size = new TextView(this);
        size.setText(Ui.size(r.size));
        size.setTextSize(13f);
        size.setTextColor(Ui.SUB);
        line.addView(size);

        // 行尾的「⋮」和长按整行都弹同一份操作菜单；点中间还是原来的「钻进去 / 打开文件」
        ImageView more = new ImageView(this);
        int msz = Ui.dp(this, 34);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(msz, msz);
        mlp.leftMargin = Ui.dp(this, 2);
        more.setLayoutParams(mlp);
        more.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        more.setImageBitmap(Ui.glyph(this, "more", Ui.DIM));
        int mp = Ui.dp(this, 5);
        more.setPadding(mp, mp, mp, mp);
        more.setContentDescription(L.t("操作", "Actions"));
        more.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { rowMenu(r, v); }
        });
        line.addView(more);
        row.addView(line);

        row.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                rowMenu(r, v);
                return true;
            }
        });

        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(MP, Ui.dp(this, 4));
        tlp.leftMargin = Ui.dp(this, 41);
        tlp.topMargin = Ui.dp(this, 7);
        track.setLayoutParams(tlp);
        GradientDrawable g = Ui.pill(Ui.LINE, Ui.dp(this, 2));
        track.setBackground(g);

        View fill = new View(this);
        fill.setBackground(Ui.pill(Ui.ACCENT, Ui.dp(this, 2)));
        long rest = Math.max(0, max - r.size);
        fill.setLayoutParams(new LinearLayout.LayoutParams(0, MP, Math.max(1, r.size)));
        track.addView(fill);
        if (rest > 0) {
            View gap = new View(this);
            gap.setLayoutParams(new LinearLayout.LayoutParams(0, MP, rest));
            track.addView(gap);
        }
        row.addView(track);
        return row;
    }

    private View hairline() {
        View v = new View(this);
        v.setBackgroundColor(Ui.LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(MP, Math.max(1, Ui.dp(this, 0.7f))));
        return v;
    }

    /** 顶栏那行空间有限，只留最后一级名字；根目录叫「内部存储」。 */
    private String shortName(File f) {
        String p = f.getAbsolutePath();
        if (p.equals(Environment.getExternalStorageDirectory().getAbsolutePath())
                || p.equals("/sdcard") || p.equals("/storage/emulated/0")) {
            return L.t("内部存储", "Internal storage");
        }
        String n = f.getName();
        return n.length() == 0 ? p : n;
    }

    /** 路径显示成「内部存储 › Download」这种，比 /storage/emulated/0/... 好读。 */
    private String labelOf(File f) {
        String p = f.getAbsolutePath();
        String[] roots = {Environment.getExternalStorageDirectory().getAbsolutePath(), "/sdcard"};
        for (String root : roots) {
            if (p.equals(root) || p.startsWith(root + "/")) {
                String rest = p.substring(root.length());
                return L.t("内部存储", "Internal storage") + rest.replace("/", " › ");
            }
        }
        return p;
    }

    private void openFile(File f) {
        if (ViewerActivity.open(this, f)) return;
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(FileBridge.uriFor(f), FileOp.mime(Ui.extOf(f.getName())));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Throwable t) {
            toast(L.t("没有能打开这种文件的应用", "No app can open this file"));
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    /** 返回键：钻进来过的先退到上一层，没有就关掉这页。 */
    private void up() {
        if (!trail.isEmpty()) {
            root = trail.remove(trail.size() - 1);
            scan();
            return;
        }
        finish();
    }

    @Override
    public void onBackPressed() {
        up();
    }

    // ------------------------------------------------------------ 自测

    /**
     * --ez atest true：造一小块测试目录，跑一遍「存储分析里那一行能做的事」。
     * 结果只写 logcat（SextantSelfTest），不碰当前界面。
     */
    private void selfTest() {
        progressBox.setVisibility(View.GONE);
        final File base = new File(Environment.getExternalStorageDirectory(), "Download/_st_an");
        new Thread(new Runnable() {
            public void run() {
                StringBuilder sb = new StringBuilder();
                int bad = 0;
                try {
                    FileOp.delete(base);
                    File big = new File(base, "big");
                    writeF(big, "a.bin", 102400);
                    writeF(big, "b.bin", 102400);
                    writeF(base, "big.bin", 307200);
                    writeF(base, "one.txt", 100);
                    // 放一个回收站样子的目录进去，确认它不计入
                    writeF(new File(base, ".sextant_trash"), "old.bin", 512000);

                    Scanner.Report rep = Scanner.analyze(base, new AtomicBoolean(false), null);
                    boolean noTrash = true;
                    for (Scanner.Row row : rep.dirRows) {
                        if (".sextant_trash".equals(row.name)) noTrash = false;
                    }
                    boolean totalOk = rep.bytes == 512100;
                    boolean topOk = rep.topFiles.size() > 0
                            && "big.bin".equals(rep.topFiles.get(0).name)
                            && rep.topFiles.get(0).size == 307200;
                    boolean dirOk = rep.dirRows.size() > 0 && "big".equals(rep.dirRows.get(0).name)
                            && rep.dirRows.get(0).size == 204800;
                    sb.append("an analyze total=").append(rep.bytes)
                      .append(" trashExcluded=").append(noTrash)
                      .append(" top=").append(rep.topFiles.isEmpty() ? "none" : rep.topFiles.get(0).name)
                      .append(" dirTop=").append(rep.dirRows.isEmpty() ? "none" : rep.dirRows.get(0).name)
                      .append('\n');
                    if (!noTrash || !totalOk || !topOk || !dirOk) bad++;

                    // 删文件 → 回收站 → 还原
                    File vf = new File(base, "big.bin");
                    int n1 = Trash.moveIn(Collections.singletonList(vf.getAbsolutePath()));
                    boolean gone1 = !vf.exists();
                    boolean listed = false;
                    ArrayList<Trash.Item> back1 = new ArrayList<Trash.Item>();
                    for (Trash.Item it : Trash.list()) {
                        if (it.origin.equals(vf.getAbsolutePath())) {
                            listed = true;
                            back1.add(it);
                        }
                    }
                    int r1 = Trash.restore(back1);
                    boolean came1 = vf.exists() && vf.length() == 307200;
                    sb.append("an file trash=").append(n1).append(" gone=").append(gone1)
                      .append(" listed=").append(listed).append(" restore=").append(r1)
                      .append(" back=").append(came1).append('\n');
                    if (n1 != 1 || !gone1 || !listed || r1 != 1 || !came1) bad++;

                    // 删整个文件夹 → 回收站 → 还原
                    File vd = new File(base, "big");
                    int n2 = Trash.moveIn(Collections.singletonList(vd.getAbsolutePath()));
                    boolean gone2 = !vd.exists();
                    ArrayList<Trash.Item> back2 = new ArrayList<Trash.Item>();
                    for (Trash.Item it : Trash.list()) {
                        if (it.origin.equals(vd.getAbsolutePath())) back2.add(it);
                    }
                    int r2 = Trash.restore(back2);
                    boolean came2 = vd.isDirectory() && new File(vd, "a.bin").exists()
                            && new File(vd, "b.bin").exists();
                    sb.append("an dir trash=").append(n2).append(" gone=").append(gone2)
                      .append(" restore=").append(r2).append(" back=").append(came2).append('\n');
                    if (n2 != 1 || !gone2 || r2 != 1 || !came2) bad++;

                    // 删完再分析一遍：两项都回来了，总数不变
                    Scanner.Report rep2 = Scanner.analyze(base, new AtomicBoolean(false), null);
                    boolean afterOk = rep2.bytes == 512100 && rep2.topFiles.size() > 0
                            && "big.bin".equals(rep2.topFiles.get(0).name);
                    sb.append("an rescan total=").append(rep2.bytes)
                      .append(" top=").append(rep2.topFiles.isEmpty() ? "none" : rep2.topFiles.get(0).name)
                      .append('\n');
                    if (!afterOk) bad++;
                } catch (Throwable t) {
                    bad++;
                    sb.append("an EX ").append(t.getClass().getSimpleName()).append('\n');
                }
                FileOp.delete(base);
                sb.append("an ").append(bad == 0 ? "ALL PASS" : ("FAIL " + bad));
                android.util.Log.i("SextantSelfTest", sb.toString());
            }
        }).start();
    }

    private static void writeF(File dir, String name, int bytes) throws java.io.IOException {
        dir.mkdirs();
        byte[] b = new byte[bytes];
        for (int i = 0; i < bytes; i++) b[i] = (byte) (i * 31 + name.length());
        java.io.FileOutputStream o = new java.io.FileOutputStream(new File(dir, name));
        try { o.write(b); } finally { o.close(); }
    }

    @Override
    protected void onDestroy() {
        cancel.set(true);
        super.onDestroy();
    }
}
