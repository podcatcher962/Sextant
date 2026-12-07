/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 远程浏览：列目录、进目录、下载、上传、新建、删除、改名。 */
public class NetBrowseActivity extends Activity {

    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int REQ_UPLOAD = 4101;

    private final ExecutorService pool = Executors.newSingleThreadExecutor();

    private Remote remote;
    private Store store;
    private String cur = "/";
    private final ArrayList<Entry> items = new ArrayList<Entry>();
    private EntryAdapter adapter;
    private boolean selecting;
    private final HashSet<String> sel = new HashSet<String>();

    private TextView tvTitle, tvPath, tvCount;
    private ImageView btnBack;
    private FrameLayout stage;
    private ListView list;
    private LinearLayout status;      // 连接中 / 出错 / 空
    private TextView statusText;
    private Button statusBtn;
    private LinearLayout bottomBar;
    private TextView btnRename;

    private AlertDialog progDlg;
    private ProgressBar progBar;
    private TextView progText;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        L.load(this);
        Ui.applyTheme(this);   // 颜色要在建界面之前定下
        long id = getIntent() == null ? 0 : getIntent().getLongExtra(NetActivity.EXTRA_ID, 0);
        remote = Remote.byId(this, id);
        if (remote == null) {
            Toast.makeText(this, L.t("这条存储已经不在了", "This storage is gone"), Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        setContentView(build());
        String start = getIntent() == null ? null : getIntent().getStringExtra("open");
        startAt = start == null || start.length() == 0 ? "/" : start;
        selfTest = getIntent() != null && getIntent().getBooleanExtra("selftest", false);
        connect();
    }

    private String startAt = "/";
    private boolean selfTest;

    @Override
    protected void onDestroy() {
        super.onDestroy();
        pool.shutdownNow();
        if (store != null) {
            try {
                store.close();
            } catch (Exception ignored) {
            }
        }
    }

    // ------------------------------------------------------------ 界面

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

        btnBack = iconBtn("back", Ui.INK, new View.OnClickListener() {
            public void onClick(View v) {
                onBack();
            }
        });
        bar.addView(btnBack);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WC, 1f);
        clp.leftMargin = Ui.dp(this, 6);
        col.setLayoutParams(clp);

        tvTitle = new TextView(this);
        tvTitle.setText(remote.name);
        tvTitle.setTextSize(17f);
        tvTitle.setTextColor(Ui.INK);
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(tvTitle);

        tvPath = new TextView(this);
        tvPath.setTextSize(11f);
        tvPath.setTextColor(Ui.DIM);
        tvPath.setSingleLine(true);
        tvPath.setEllipsize(TextUtils.TruncateAt.START);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(WC, WC);
        plp.topMargin = Ui.dp(this, 2);
        tvPath.setLayoutParams(plp);
        col.addView(tvPath);
        bar.addView(col);

        bar.addView(iconBtn("sort", Ui.SUB, new View.OnClickListener() {
            public void onClick(View v) {
                reload();
            }
        }));
        bar.addView(iconBtn("more", Ui.SUB, new View.OnClickListener() {
            public void onClick(View v) {
                showMore(v);
            }
        }));
        bar.addView(Ui.langPill(this));
        root.addView(bar);
        root.addView(hairline());

        stage = new FrameLayout(this);
        stage.setLayoutParams(new LinearLayout.LayoutParams(MP, 0, 1f));

        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setCacheColorHint(0);
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.setPadding(0, Ui.dp(this, 8), 0, 0);
        adapter = new EntryAdapter(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int i, long id) {
                tap(items.get(i));
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> p, View v, int i, long id) {
                enterSelect();
                toggle(items.get(i));
                return true;
            }
        });
        stage.addView(list, new FrameLayout.LayoutParams(MP, MP));

        status = new LinearLayout(this);
        status.setOrientation(LinearLayout.VERTICAL);
        status.setGravity(Gravity.CENTER);
        status.setPadding(Ui.dp(this, 32), 0, Ui.dp(this, 32), 0);
        statusText = new TextView(this);
        statusText.setTextSize(14f);
        statusText.setTextColor(Ui.DIM);
        statusText.setGravity(Gravity.CENTER);
        statusText.setLineSpacing(Ui.dp(this, 4), 1f);
        status.addView(statusText);
        statusBtn = new Button(this);
        statusBtn.setText(L.t("重试", "Retry"));
        statusBtn.setTextSize(13f);
        statusBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(WC, WC);
        blp.topMargin = Ui.dp(this, 16);
        statusBtn.setLayoutParams(blp);
        status.addView(statusBtn);
        stage.addView(status, new FrameLayout.LayoutParams(MP, MP));
        root.addView(stage);

        tvCount = new TextView(this);
        tvCount.setTextSize(11.5f);
        tvCount.setTextColor(Ui.DIM);
        tvCount.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 10));
        tvCount.setBackgroundColor(Ui.BG2);
        root.addView(tvCount);

        bottomBar = buildBottom();
        bottomBar.setVisibility(View.GONE);
        root.addView(bottomBar);
        return root;
    }

    private LinearLayout buildBottom() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Ui.BG2);
        bar.setPadding(0, 0, 0, Ui.dp(this, 2));

        btnRename = barBtn(L.t("改名", "Rename"), Ui.INK, new View.OnClickListener() {
            public void onClick(View v) {
                doRename();
            }
        });
        bar.addView(btnRename);
        bar.addView(barBtn(L.t("下载", "Download"), Ui.ACCENT, new View.OnClickListener() {
            public void onClick(View v) {
                doDownload();
            }
        }));
        bar.addView(barBtn(L.t("删除", "Delete"), Ui.INK, new View.OnClickListener() {
            public void onClick(View v) {
                doDelete();
            }
        }));
        bar.addView(barBtn(L.t("取消", "Cancel"), Ui.SUB, new View.OnClickListener() {
            public void onClick(View v) {
                exitSelect();
            }
        }));
        return bar;
    }

    private void showMore(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, L.t("新建文件夹", "New folder"));
        m.getMenu().add(0, 2, 1, L.t("上传文件", "Upload file"));
        m.getMenu().add(0, 3, 2, L.t("刷新", "Refresh"));
        m.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(android.view.MenuItem it) {
                switch (it.getItemId()) {
                    case 1:
                        doMkdir();
                        return true;
                    case 2:
                        pickUpload();
                        return true;
                    case 3:
                        reload();
                        return true;
                }
                return false;
            }
        });
        m.show();
    }

    // ------------------------------------------------------------ 连接与列目录

    private void connect() {
        setStatus(L.t("正在连接 " + remote.url() + " …", "Connecting to " + remote.url() + " …"), false);
        list.setVisibility(View.GONE);
        status.setVisibility(View.VISIBLE);
        statusBtn.setVisibility(View.GONE);

        pool.execute(new Runnable() {
            public void run() {
                try {
                    final Store s = Store.Open.of(remote);
                    store = s;
                    ui(new Runnable() {
                        public void run() {
                            loadNow(startAt);
                            if (selfTest) runSelfTest();
                        }
                    });
                } catch (final Exception e) {
                    ui(new Runnable() {
                        public void run() {
                            setStatus(L.t("连不上：\n", "Can't connect:\n") + msg(e), true);
                        }
                    });
                }
            }
        });
    }

    private void reload() {
        if (store == null) {
            connect();
            return;
        }
        loadNow(cur);
    }

    private void loadNow(final String dir) {
        setStatus(L.t("正在读取 …", "Reading …"), false);
        list.setVisibility(View.GONE);
        status.setVisibility(View.VISIBLE);
        statusBtn.setVisibility(View.GONE);
        pool.execute(new Runnable() {
            public void run() {
                try {
                    final List<Entry> got = store.list(dir);
                    Collections.sort(got, new Comparator<Entry>() {
                        public int compare(Entry a, Entry b) {
                            if (a.dir != b.dir) return a.dir ? -1 : 1;
                            return a.name.compareToIgnoreCase(b.name);
                        }
                    });
                    ui(new Runnable() {
                        public void run() {
                            cur = dir;
                            items.clear();
                            items.addAll(got);
                            adapter.setData(items);
                            updateHeader();
                            if (got.isEmpty()) {
                                setStatus(L.t("这个目录是空的", "This folder is empty"), false);
                                list.setVisibility(View.VISIBLE);
                                status.setVisibility(View.GONE);
                            } else {
                                list.setVisibility(View.VISIBLE);
                                status.setVisibility(View.GONE);
                            }
                            tvCount.setText(L.t(got.size() + " 项", got.size() + " items"));
                        }
                    });
                } catch (final Exception e) {
                    ui(new Runnable() {
                        public void run() {
                            setStatus(L.t("读不了这个目录：\n", "Can't read this folder:\n") + msg(e), true);
                        }
                    });
                }
            }
        });
    }

    /**
     * 自测：把六个动作全走一遍，结果写 logcat（tag=SextantSelfTest）。
     * MIUI 不让 adb 注入触摸，只能这样验协议实现对不对。
     */
    private void runSelfTest() {
        pool.execute(new Runnable() {
            public void run() {
                StringBuilder log = new StringBuilder();
                File tmp = new File(getCacheDir(), "st_src.txt");
                File back = new File(getCacheDir(), "st_back.txt");
                try {
                    java.io.FileOutputStream fo = new java.io.FileOutputStream(tmp);
                    fo.write("hello sextant 中文\n".getBytes("UTF-8"));
                    fo.close();

                    List<Entry> ls = store.list("/");
                    log.append("list=").append(ls.size()).append(" ");

                    store.mkdir("/_st");
                    log.append("mkdir=ok ");

                    store.put(tmp, "/_st/st.txt", null);
                    log.append("put=ok ");

                    store.get("/_st/st.txt", back, null);
                    long a = tmp.length(), b = back.length();
                    log.append("get=").append(b).append("B ");
                    if (a != b) throw new Exception(L.t("下载大小不符 " + a + " vs " + b, "Size mismatch " + a + " vs " + b));

                    store.mv("/_st/st.txt", "/_st/st2.txt");
                    log.append("mv=ok ");

                    List<Entry> ls2 = store.list("/_st");
                    boolean found = false;
                    for (Entry e : ls2) if ("st2.txt".equals(e.name)) found = true;
                    if (!found) throw new Exception(L.t("改名后没找到 st2.txt", "st2.txt missing after rename"));
                    log.append("verify=ok ");

                    store.rm("/_st/st2.txt", false);
                    store.rm("/_st", true);
                    log.append("rm=ok ");

                    List<Entry> ls3 = store.list("/");
                    for (Entry e : ls3) if ("_st".equals(e.name)) throw new Exception(L.t("_st 没删掉", "_st was not deleted"));

                    log.append("ALL PASS");
                } catch (Exception e) {
                    log.append("FAIL: ").append(msg(e));
                } finally {
                    tmp.delete();
                    back.delete();
                }
                android.util.Log.i("SextantSelfTest", log.toString());
                final String r = log.toString();
                ui(new Runnable() {
                    public void run() {
                        Ui.dlg(NetBrowseActivity.this)
                                .setTitle(L.t("自测结果", "Self-test result"))
                                .setMessage(r)
                                .setPositiveButton(L.t("好", "OK"), null)
                                .show();
                        reload();
                    }
                });
            }
        });
    }

    private void updateHeader() {
        // 标题已经是配置名了，第二行就给真路径，根目录就是「/」
        tvPath.setText(cur);
        btnBack.setAlpha("/".equals(cur) ? 0.3f : 1f);
    }

    private void setStatus(String text, boolean retry) {
        statusText.setText(text);
        statusBtn.setVisibility(retry ? View.VISIBLE : View.GONE);
        statusBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                connect();
            }
        });
    }

    private void onBack() {
        if (selecting) {
            exitSelect();
            return;
        }
        if ("/".equals(cur)) {
            finish();
            return;
        }
        int i = cur.lastIndexOf('/');
        String up = i <= 0 ? "/" : cur.substring(0, i);
        loadNow(up);
    }

    @Override
    public void onBackPressed() {
        if (selecting) {
            exitSelect();
            return;
        }
        if (!"/".equals(cur)) {
            onBack();
            return;
        }
        super.onBackPressed();
    }

    private void tap(Entry e) {
        if (selecting) {
            toggle(e);
            return;
        }
        if (e.dir) {
            loadNow(e.path);
        } else {
            sel.clear();
            sel.add(e.path);
            selecting = true;
            adapter.setSelection(sel, true);
            bottomBar.setVisibility(View.VISIBLE);
            tvTitle.setText(L.t("已选 1 项", "1 selected"));
            doDownload();
        }
    }

    // ------------------------------------------------------------ 多选

    private void enterSelect() {
        selecting = true;
        sel.clear();
        bottomBar.setVisibility(View.VISIBLE);
    }

    private void toggle(Entry e) {
        if (sel.contains(e.path)) sel.remove(e.path);
        else sel.add(e.path);
        if (sel.isEmpty()) {
            exitSelect();
            return;
        }
        adapter.setSelection(sel, true);
        tvTitle.setText(L.t("已选 " + sel.size() + " 项", sel.size() + " selected"));
        boolean one = sel.size() == 1;
        btnRename.setEnabled(one);
        btnRename.setAlpha(one ? 1f : 0.35f);
    }

    private void exitSelect() {
        selecting = false;
        sel.clear();
        adapter.setSelection(sel, false);
        bottomBar.setVisibility(View.GONE);
        updateHeader();
    }

    private Entry byPath(String p) {
        for (Entry e : items) if (e.path.equals(p)) return e;
        return null;
    }

    // ------------------------------------------------------------ 动作

    private void doDownload() {
        if (sel.isEmpty()) return;
        final List<Entry> want = new ArrayList<Entry>();
        for (String p : sel) {
            Entry e = byPath(p);
            if (e != null && !e.dir) want.add(e);
        }
        if (want.isEmpty()) {
            toast(L.t("只选了文件夹，文件夹要进去再选文件", "Only folders picked; open them and pick files inside"));
            return;
        }
        final File dir = new File(Environment.getExternalStorageDirectory(),
                "Download/Sextant/" + safe(remote.name));
        if (!dir.exists() && !dir.mkdirs()) {
            toast(L.t("建不了下载目录，检查存储权限", "Can't create the download folder, check storage permission"));
            return;
        }
        showProgress(L.t("下载", "Download"), want.size());
        pool.execute(new Runnable() {
            public void run() {
                int ok = 0, fail = 0;
                String lastErr = "";
                for (int i = 0; i < want.size(); i++) {
                    final Entry e = want.get(i);
                    final int idx = i;
                    ui(new Runnable() {
                        public void run() {
                            progText.setText(L.t("正在下载 " + (idx + 1) + "/" + want.size(),
                                            "Downloading " + (idx + 1) + "/" + want.size())
                                    + "\n" + e.name);
                        }
                    });
                    try {
                        store.get(e.path, new File(dir, e.name), new Store.Prog() {
                            public void at(final long done, final long total) {
                                ui(new Runnable() {
                                    public void run() {
                                        if (total > 0) {
                                            progBar.setIndeterminate(false);
                                            progBar.setProgress((int) (done * 100 / total));
                                        } else {
                                            progBar.setIndeterminate(true);
                                        }
                                    }
                                });
                            }
                        });
                        ok++;
                    } catch (Exception ex) {
                        fail++;
                        lastErr = msg(ex);
                    }
                }
                final int fok = ok, ffail = fail;
                final String ferr = lastErr;
                ui(new Runnable() {
                    public void run() {
                        hideProgress();
                        exitSelect();
                        reload();
                        String s = L.t("下载完成 " + fok + " 个\n保存在 " + dir.getAbsolutePath(),
                                "Downloaded " + fok + " files\nSaved to " + dir.getAbsolutePath());
                        if (ffail > 0) s += L.t("\n失败 " + ffail + " 个：" + ferr, "\nFailed " + ffail + ": " + ferr);
                        Ui.dlg(NetBrowseActivity.this)
                                .setTitle(ffail > 0 ? L.t("有失败", "Some failed") : L.t("下载完成", "Download complete"))
                                .setMessage(s)
                                .setPositiveButton(L.t("好", "OK"), null)
                                .show();
                    }
                });
            }
        });
    }

    private void doDelete() {
        if (sel.isEmpty()) return;
        Ui.dlg(this)
                .setTitle(L.t("删除选中的 " + sel.size() + " 项？", "Delete " + sel.size() + " selected?"))
                .setMessage(L.t("远程服务器上的东西会真的删掉，不进回收站。", "Items on the server are deleted for good, not moved to a trash bin."))
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .setPositiveButton(L.t("删除", "Delete"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) {
                        reallyDelete();
                    }
                })
                .show();
    }

    private void reallyDelete() {
        final List<Entry> want = new ArrayList<Entry>();
        for (String p : sel) {
            Entry e = byPath(p);
            if (e != null) want.add(e);
        }
        showProgress(L.t("删除", "Delete"), want.size());
        pool.execute(new Runnable() {
            public void run() {
                int ok = 0, fail = 0;
                String lastErr = "";
                for (Entry e : want) {
                    try {
                        store.rm(e.path, e.dir);
                        ok++;
                    } catch (Exception ex) {
                        fail++;
                        lastErr = msg(ex);
                    }
                }
                final int fok = ok, ffail = fail;
                final String ferr = lastErr;
                ui(new Runnable() {
                    public void run() {
                        hideProgress();
                        exitSelect();
                        reload();
                        toast(L.t("删掉 " + fok + " 项" + (ffail > 0 ? "，失败 " + ffail + "：" + ferr : ""),
                                "Deleted " + fok + " items" + (ffail > 0 ? ", failed " + ffail + ": " + ferr : "")));
                    }
                });
            }
        });
    }

    private void doRename() {
        if (sel.size() != 1) return;
        final Entry e = byPath(sel.iterator().next());
        if (e == null) return;

        final EditText ed = new EditText(this);
        ed.setText(e.name);
        ed.setTextSize(16f);
        ed.setSelectAllOnFocus(true);
        ed.setSingleLine(true);
        ed.setInputType(InputType.TYPE_CLASS_TEXT);
        ed.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 12));
        // 只选中主名，扩展名不动
        String n = e.name;
        int dot = n.lastIndexOf('.');
        if (!e.dir && dot > 0) ed.setSelection(0, dot);

        Ui.dlg(this)
                .setTitle(L.t("改名", "Rename"))
                .setView(ed)
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .setPositiveButton(L.t("确定", "OK"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) {
                        String nn = ed.getText().toString().trim();
                        if (nn.length() == 0 || nn.equals(e.name)) return;
                        if (nn.contains("/")) {
                            toast(L.t("名字里不能有斜杠", "Names can't contain a slash"));
                            return;
                        }
                        final String to = ("/".equals(parentOf(e.path)) ? ""
                                : parentOf(e.path)) + "/" + nn;
                        pool.execute(new Runnable() {
                            public void run() {
                                try {
                                    store.mv(e.path, to);
                                    ui(new Runnable() {
                                        public void run() {
                                            exitSelect();
                                            reload();
                                        }
                                    });
                                } catch (final Exception ex) {
                                    ui(new Runnable() {
                                        public void run() {
                                            toast(L.t("改名失败：", "Rename failed: ") + msg(ex));
                                        }
                                    });
                                }
                            }
                        });
                    }
                })
                .show();
    }

    private void doMkdir() {
        final EditText ed = new EditText(this);
        ed.setHint(L.t("文件夹名", "Folder name"));
        ed.setTextSize(16f);
        ed.setSingleLine(true);
        ed.setInputType(InputType.TYPE_CLASS_TEXT);
        ed.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 12));

        Ui.dlg(this)
                .setTitle(L.t("新建文件夹", "New folder"))
                .setView(ed)
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .setPositiveButton(L.t("创建", "Create"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) {
                        String nm = ed.getText().toString().trim();
                        if (nm.length() == 0) return;
                        if (nm.contains("/")) {
                            toast(L.t("名字里不能有斜杠", "Names can't contain a slash"));
                            return;
                        }
                        final String p = ("/".equals(cur) ? "" : cur) + "/" + nm;
                        showProgress(L.t("新建", "New"), 1);
                        pool.execute(new Runnable() {
                            public void run() {
                                try {
                                    store.mkdir(p);
                                    ui(new Runnable() {
                                        public void run() {
                                            hideProgress();
                                            reload();
                                        }
                                    });
                                } catch (final Exception ex) {
                                    ui(new Runnable() {
                                        public void run() {
                                            hideProgress();
                                            toast(L.t("建不了：", "Can't create: ") + msg(ex));
                                        }
                                    });
                                }
                            }
                        });
                    }
                })
                .show();
    }

    // ------------------------------------------------------------ 上传

    private void pickUpload() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(i, REQ_UPLOAD);
        } catch (Exception e) {
            toast(L.t("系统没有文件选择器", "No system file picker"));
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_UPLOAD || res != RESULT_OK || data == null) return;
        final ArrayList<Uri> uris = new ArrayList<Uri>();
        ClipData cd = data.getClipData();
        if (cd != null) {
            for (int i = 0; i < cd.getItemCount(); i++) uris.add(cd.getItemAt(i).getUri());
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty()) return;
        doUpload(uris);
    }

    private void doUpload(final ArrayList<Uri> uris) {
        showProgress(L.t("上传", "Upload"), uris.size());
        pool.execute(new Runnable() {
            public void run() {
                int ok = 0, fail = 0;
                String lastErr = "";
                for (int i = 0; i < uris.size(); i++) {
                    Uri u = uris.get(i);
                    final int idx = i;
                    String name = nameOf(u);
                    final String showName = name;
                    ui(new Runnable() {
                        public void run() {
                            progText.setText(L.t("正在上传 " + (idx + 1) + "/" + uris.size(),
                                            "Uploading " + (idx + 1) + "/" + uris.size())
                                    + "\n" + showName);
                        }
                    });
                    File tmp = null;
                    try {
                        tmp = new File(getCacheDir(), "up_" + System.currentTimeMillis());
                        copyFrom(u, tmp);
                        final String dest = ("/".equals(cur) ? "" : cur) + "/" + name;
                        store.put(tmp, dest, new Store.Prog() {
                            public void at(final long done, final long total) {
                                ui(new Runnable() {
                                    public void run() {
                                        if (total > 0) {
                                            progBar.setIndeterminate(false);
                                            progBar.setProgress((int) (done * 100 / total));
                                        } else {
                                            progBar.setIndeterminate(true);
                                        }
                                    }
                                });
                            }
                        });
                        ok++;
                    } catch (Exception ex) {
                        fail++;
                        lastErr = msg(ex);
                    } finally {
                        if (tmp != null) tmp.delete();
                    }
                }
                final int fok = ok, ffail = fail;
                final String ferr = lastErr;
                ui(new Runnable() {
                    public void run() {
                        hideProgress();
                        reload();
                        toast(L.t("上传完成 " + fok + " 个"
                                + (ffail > 0 ? "，失败 " + ffail + "：" + ferr : ""),
                                "Uploaded " + fok + " files"
                                + (ffail > 0 ? ", failed " + ffail + ": " + ferr : "")));
                    }
                });
            }
        });
    }

    private String nameOf(Uri u) {
        String s = u.getLastPathSegment();
        if (s == null) return L.t("上传文件", "Upload file");
        int i = s.lastIndexOf('/');
        if (i >= 0) s = s.substring(i + 1);
        int c = s.indexOf(':');
        if (c >= 0 && c < s.length() - 1) s = s.substring(c + 1);
        return s.length() == 0 ? L.t("上传文件", "Upload file") : s;
    }

    private void copyFrom(Uri u, File dst) throws Exception {
        InputStream in = getContentResolver().openInputStream(u);
        if (in == null) throw new Exception(L.t("读不到这个文件", "Can't read this file"));
        FileOutputStream fo = new FileOutputStream(dst);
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
    }

    // ------------------------------------------------------------ 进度

    private void showProgress(String what, int n) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 24), Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 4));

        progText = new TextView(this);
        progText.setTextSize(13.5f);
        progText.setTextColor(Ui.INK);
        progText.setLineSpacing(Ui.dp(this, 3), 1f);
        progText.setText(what + " 1/" + n);
        box.addView(progText);

        progBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progBar.setMax(100);
        progBar.setIndeterminate(true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(MP, WC);
        blp.topMargin = Ui.dp(this, 14);
        progBar.setLayoutParams(blp);
        box.addView(progBar);

        progDlg = Ui.dlg(this)
                .setView(box)
                .setNegativeButton(L.t("后台继续", "Keep running in background"), null)
                .setCancelable(false)
                .create();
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

    // ------------------------------------------------------------ 小件

    private void ui(Runnable r) {
        runOnUiThread(r);
    }

    private static String msg(Throwable t) {
        if (t == null) return L.t("未知错误", "Unknown error");
        String s = t.getMessage();
        if (s == null || s.length() == 0) s = t.getClass().getSimpleName();
        return s;
    }

    private static String parentOf(String p) {
        int i = p.lastIndexOf('/');
        return i <= 0 ? "/" : p.substring(0, i);
    }

    private static String safe(String s) {
        if (s == null || s.length() == 0) return "remote";
        return s.replaceAll("[\\\\/:*?\"<>|]", "_");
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
