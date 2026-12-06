package cn.lanlan.sextant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Locale;

/**
 * Sextant 主界面。一个 ListView 装下全部浏览功能，
 * 顶栏放路径与菜单，底栏只在多选时出现。
 */
public class MainActivity extends Activity {

    private static final int REQ_PERM = 11;
    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;

    private final Handler ui = new Handler(Looper.getMainLooper());

    private File cur;
    private final ArrayList<Entry> items = new ArrayList<Entry>();
    private final HashSet<String> sel = new HashSet<String>();
    private boolean selecting;
    private int sortMode;
    private boolean asc = true;
    private boolean showHidden;

    private LinearLayout permBanner;
    private LinearLayout bottomBar;
    private LinearLayout normalGroup, searchGroup, crumbRow;
    private HorizontalScrollView crumbScroll;
    private EditText searchEdit;
    private TextView tvTitle, tvCrumb, btnRename, btnProps, searchStatus;
    private ImageView btnBack, btnSort;
    private ListView list;
    private TextView empty;
    private EntryAdapter adapter;

    /** 搜索态：真值表示顶栏被输入框接管，列表里放的是搜索结果。 */
    private boolean inSearch;
    private String lastQuery = "";
    /** 每次搜索自增，回来时对不上号就丢掉，防止旧结果盖新结果。 */
    private volatile int searchGen;
    /** 当前目录的项数，-1 表示还没数出来。 */
    private int lastCount = -1;

    private final Runnable searchTick = new Runnable() {
        public void run() { runSearch(lastQuery); }
    };

    private interface Once { void on(String v); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        L.load(this);
        // 自测入口：--es lang en|zh 直接定语言。MIUI 没开「USB 调试（安全设置）」时
        // input tap 会被拦，只能靠参数切换，截图也靠它
        String lg = getIntent() == null ? null : getIntent().getStringExtra("lang");
        if (lg != null) L.save(this, "en".equals(lg));
        Ui.init(this);
        if (Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        buildUi();
        requestPerm();
        // 自测入口：--es dir /sdcard/Download/Samples 直接落到某个目录
        String d = getIntent() == null ? null : getIntent().getStringExtra("dir");
        if (d != null && new File(d).isDirectory()) open(new File(d));
        // 演示/截图入口：--es search 关键词 直接落到搜索态（MIUI 拦 input tap，敲不进字）
        String q = getIntent() == null ? null : getIntent().getStringExtra("search");
        if (q != null && q.length() > 0 && cur != null) {
            enterSearch();
            searchEdit.setText(q);
            try {
                getWindow().setSoftInputMode(
                        android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            } catch (Throwable t) { }
            hideKeyboard();
        }
        // 自测入口：adb shell am start -n cn.lanlan.sextant/.MainActivity --es page about
        // InfoActivity 不对外导出，靠主界面转发，省得为调试开一个口子
        String p = getIntent() == null ? null : getIntent().getStringExtra(InfoActivity.PAGE);
        if ("net".equals(p)) {
            // 自测入口：--es page net [--es quick "type|host|port|path|user|pass"]
            Intent n = new Intent(this, NetActivity.class);
            n.putExtra("quick", getIntent() == null ? null : getIntent().getStringExtra("quick"));
            startActivity(n);
        } else if ("zip".equals(p)) {
            // 自测入口：--es page zip --es path /sdcard/xxx.zip
            Intent a = new Intent(this, ArchiveActivity.class);
            a.putExtra(ArchiveActivity.EXTRA_PATH,
                    getIntent() == null ? null : getIntent().getStringExtra("path"));
            a.putExtra("selftest", getIntent() != null && getIntent().getBooleanExtra("selftest", false));
            startActivity(a);
        } else if (p != null) {
            Intent i = new Intent(this, InfoActivity.class);
            i.putExtra(InfoActivity.PAGE, p);
            i.putExtra("check", getIntent().getBooleanExtra("check", false));
            startActivity(i);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!canRead()) {
            if (permBanner != null) permBanner.setVisibility(View.VISIBLE);
            return;
        }
        if (permBanner != null) permBanner.setVisibility(View.GONE);
        if (cur == null) open(Environment.getExternalStorageDirectory());
    }

    // ---------------------------------------------------------------- 权限

    private boolean canRead() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        if (Build.VERSION.SDK_INT >= 23) {
            return checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private void requestPerm() {
        if (canRead()) return;
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivityForResult(i, REQ_PERM);
            } catch (Throwable t) {
                try {
                    startActivityForResult(
                            new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), REQ_PERM);
                } catch (Throwable t2) {
                    toast(L.t("请到系统设置里给 Sextant 开「所有文件访问权限」", "Please give Sextant 'All files access' in system settings"));
                }
            }
        } else if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{
                    android.Manifest.permission.READ_EXTERNAL_STORAGE,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_PERM);
        }
    }

    // ---------------------------------------------------------------- 界面

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        root.addView(makeTopBar());
        root.addView(hairline());

        // 搜索时用一条细状态条报结果数，不去挤顶栏那两行
        searchStatus = new TextView(this);
        searchStatus.setTextSize(11f);
        searchStatus.setTextColor(Ui.DIM);
        searchStatus.setBackgroundColor(Ui.BG2);
        searchStatus.setPadding(Ui.dp(this, 16), Ui.dp(this, 7),
                Ui.dp(this, 16), Ui.dp(this, 7));
        searchStatus.setVisibility(View.GONE);
        root.addView(searchStatus);

        permBanner = makePermBanner();
        root.addView(permBanner);

        adapter = new EntryAdapter(this);
        list = new ListView(this);
        list.setAdapter(adapter);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(new ColorDrawable(0x00000000));
        list.setCacheColorHint(0);
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        // 首行跟标题栏之间留一点气，不加的话紧贴着分割线
        list.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        list.setClipToPadding(false);

        empty = new TextView(this);
        empty.setText(L.t("这个文件夹是空的", "This folder is empty"));
        empty.setTextColor(Ui.DIM);
        empty.setTextSize(14f);
        empty.setGravity(Gravity.CENTER);

        FrameLayout wrap = new FrameLayout(this);
        wrap.setLayoutParams(new LinearLayout.LayoutParams(MP, 0, 1f));
        wrap.addView(list, new FrameLayout.LayoutParams(MP, MP));
        wrap.addView(empty, new FrameLayout.LayoutParams(MP, MP));
        list.setEmptyView(empty);
        root.addView(wrap);

        bottomBar = makeBottomBar();
        root.addView(bottomBar);
        bottomBar.setVisibility(View.GONE);

        setContentView(root);

        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                Entry e = adapter.getItem(pos);
                if (selecting) { toggle(e); return; }
                if (e.dir) open(e.file);
                else openFile(e.file);
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                Entry e = adapter.getItem(pos);
                if (!selecting) enterSelect();
                toggle(e);
                return true;
            }
        });
    }

    private LinearLayout makeTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.BG2);
        bar.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));

        // 顶栏有两副面孔：平常是「返回 + 标题/路径 + 搜索/排序/更多」，
        // 搜索时整条换成输入框 + 取消。两副都占满宽度，靠显隐切换。
        normalGroup = new LinearLayout(this);
        normalGroup.setOrientation(LinearLayout.HORIZONTAL);
        normalGroup.setGravity(Gravity.CENTER_VERTICAL);
        normalGroup.setLayoutParams(new LinearLayout.LayoutParams(0, WC, 1f));

        btnBack = iconBtn("back", Ui.INK, new View.OnClickListener() {
            public void onClick(View v) { onBack(); }
        });
        normalGroup.addView(btnBack);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WC, 1f);
        clp.leftMargin = Ui.dp(this, 6);
        col.setLayoutParams(clp);

        tvTitle = new TextView(this);
        tvTitle.setTextSize(17f);
        tvTitle.setTextColor(Ui.INK);
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(tvTitle);

        // 第二行是个盒子：浏览时放可点的面包屑，多选时放「已选 N 项 · 12 MB」这类状态
        FrameLayout holder = new FrameLayout(this);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(MP, WC);
        hlp.topMargin = Ui.dp(this, 1);
        holder.setLayoutParams(hlp);

        crumbScroll = new HorizontalScrollView(this);
        crumbScroll.setHorizontalScrollBarEnabled(false);
        crumbScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        crumbScroll.setLayoutParams(new FrameLayout.LayoutParams(MP, WC));
        crumbRow = new LinearLayout(this);
        crumbRow.setOrientation(LinearLayout.HORIZONTAL);
        crumbRow.setGravity(Gravity.CENTER_VERTICAL);
        crumbScroll.addView(crumbRow, new FrameLayout.LayoutParams(WC, WC));
        holder.addView(crumbScroll);

        tvCrumb = new TextView(this);
        tvCrumb.setTextSize(11f);
        tvCrumb.setTextColor(Ui.DIM);
        tvCrumb.setSingleLine(true);
        tvCrumb.setEllipsize(TextUtils.TruncateAt.START);
        tvCrumb.setVisibility(View.GONE);
        holder.addView(tvCrumb, new FrameLayout.LayoutParams(MP, WC));

        col.addView(holder);
        normalGroup.addView(col);

        normalGroup.addView(iconBtn("search", Ui.SUB, new View.OnClickListener() {
            public void onClick(View v) { enterSearch(); }
        }));

        btnSort = iconBtn("sort", Ui.SUB, new View.OnClickListener() {
            public void onClick(View v) { showSort(v); }
        });
        normalGroup.addView(btnSort);

        normalGroup.addView(iconBtn("more", Ui.SUB, new View.OnClickListener() {
            public void onClick(View v) { showMore(v); }
        }));

        // 语言开关放最右，浅蓝底 + 蓝字，比图标显眼：现在是中文就写 EN，反之写「中」
        normalGroup.addView(langBtn());

        bar.addView(normalGroup);

        searchGroup = new LinearLayout(this);
        searchGroup.setOrientation(LinearLayout.HORIZONTAL);
        searchGroup.setGravity(Gravity.CENTER_VERTICAL);
        searchGroup.setLayoutParams(new LinearLayout.LayoutParams(0, WC, 1f));
        searchGroup.setVisibility(View.GONE);

        searchEdit = new EditText(this);
        searchEdit.setSingleLine(true);
        searchEdit.setTextSize(16f);
        searchEdit.setTextColor(Ui.INK);
        searchEdit.setHintTextColor(Ui.DIM);
        searchEdit.setBackgroundColor(0x00000000);
        searchEdit.setHint(L.t("搜索当前文件夹", "Search this folder"));
        searchEdit.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchEdit.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        searchEdit.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        searchEdit.setLayoutParams(new LinearLayout.LayoutParams(0, WC, 1f));
        searchEdit.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                if (!inSearch) return;
                lastQuery = s.toString().trim();
                ui.removeCallbacks(searchTick);
                ui.postDelayed(searchTick, 260);   // 打字快的时候别每敲一下都扫盘
            }
        });
        searchGroup.addView(searchEdit);

        TextView cancel = new TextView(this);
        cancel.setText(L.t("取消", "Cancel"));
        cancel.setTextSize(14f);
        cancel.setTextColor(Ui.ACCENT);
        cancel.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { exitSearch(true); }
        });
        searchGroup.addView(cancel);

        bar.addView(searchGroup);

        return bar;
    }

    /** 顶栏最右的语言胶囊。点一下切到另一种语言，重建界面但留在当前目录。 */
    private TextView langBtn() {
        TextView tv = new TextView(this);
        tv.setText(L.toggleLabel());
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextColor(Ui.ACCENT);
        tv.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Ui.ACCENT_BG);
        g.setCornerRadius(Ui.dp(this, 11));
        tv.setBackground(g);
        tv.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WC, WC);
        lp.leftMargin = Ui.dp(this, 2);
        lp.rightMargin = Ui.dp(this, 3);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { switchLang(); }
        });
        return tv;
    }

    /** 切语言：记住选择，然后带着当前目录重开一次，看起来像原地换了一身字。 */
    private void switchLang() {
        L.save(this, !L.en);
        Intent i = new Intent(this, MainActivity.class);
        if (cur != null) i.putExtra("dir", cur.getAbsolutePath());
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        finish();
        startActivity(i);
        overridePendingTransition(0, 0);
    }

    private LinearLayout makePermBanner() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackgroundColor(0xFFFFF7E6);
        b.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        b.setVisibility(View.GONE);

        TextView t = new TextView(this);
        t.setText(L.t("需要「所有文件访问权限」才能看到文件", "'All files access' is needed to show your files"));
        t.setTextSize(13f);
        t.setTextColor(0xFF8A6D3B);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, WC, 1f));
        b.addView(t);

        TextView go = new TextView(this);
        go.setText(L.t("去开启", "Turn on"));
        go.setTextSize(13f);
        go.setTextColor(Ui.ACCENT);
        go.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), 0, Ui.dp(this, 6));
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { requestPerm(); }
        });
        b.addView(go);
        return b;
    }

    private LinearLayout makeBottomBar() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackgroundColor(Ui.BG2);

        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        wrap.addView(line, new LinearLayout.LayoutParams(MP, Math.max(1, Ui.dp(this, 0.7f))));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(0, 0, 0, Ui.dp(this, 6));

        btnRename = barBtn(L.t("重命名", "Rename"), Ui.INK, new View.OnClickListener() {
            public void onClick(View v) { doRename(); }
        });
        bar.addView(btnRename);
        btnProps = barBtn(L.t("属性", "Info"), Ui.INK, new View.OnClickListener() {
            public void onClick(View v) { doProps(); }
        });
        bar.addView(btnProps);
        bar.addView(barBtn(L.t("分享", "Share"), Ui.INK, new View.OnClickListener() {
            public void onClick(View v) { doShare(); }
        }));
        bar.addView(barBtn(L.t("删除", "Delete"), 0xFFD9534F, new View.OnClickListener() {
            public void onClick(View v) { doDelete(); }
        }));

        wrap.addView(bar);
        return wrap;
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

    // ---------------------------------------------------------------- 浏览

    private void open(File d) {
        if (d == null || !d.exists() || !d.isDirectory()) return;
        if (inSearch) exitSearch(false);
        // /sdcard 这类是软链，不转成真身的话面包屑会从 / 开始铺一长串
        try {
            d = d.getCanonicalFile();
        } catch (Throwable t) { }
        cur = d;
        lastCount = -1;
        exitSelect();
        updateHeader();
        load();
    }

    private void updateHeader() {
        if (cur == null) return;
        String n = cur.getName();
        if (n.length() == 0) n = cur.getAbsolutePath();
        if ("0".equals(n)) n = L.t("内部存储", "Internal storage");
        tvTitle.setText(n);
        btnBack.setAlpha(cur.getParentFile() == null ? 0.3f : 1f);
        boolean crumbs = !selecting && !inSearch;
        crumbScroll.setVisibility(crumbs ? View.VISIBLE : View.GONE);
        tvCrumb.setVisibility(crumbs ? View.GONE : View.VISIBLE);
        if (crumbs) rebuildCrumbs();
    }

    /** 面包屑：每一节都能点，点了直接跳到那一层，不用按返回一级级退。 */
    private void rebuildCrumbs() {
        if (crumbRow == null || cur == null) return;
        crumbRow.removeAllViews();
        ArrayList<File> ch = chain(cur);
        for (int i = 0; i < ch.size(); i++) {
            final File f = ch.get(i);
            boolean last = i == ch.size() - 1;
            if (i > 0) crumbRow.addView(crumbSep());
            TextView t = new TextView(this);
            t.setText(labelOf(f));
            t.setTextSize(11f);
            t.setSingleLine(true);
            t.setTextColor(last ? Ui.INK : Ui.SUB);
            t.setPadding(Ui.dp(this, 4), Ui.dp(this, 3), Ui.dp(this, 4), Ui.dp(this, 3));
            if (!last) {
                t.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { open(f); }
                });
            }
            crumbRow.addView(t);
        }
        if (lastCount >= 0) {
            TextView c = new TextView(this);
            c.setText(L.t("· " + lastCount + " 项", "· " + lastCount + " items"));
            c.setTextSize(11f);
            c.setTextColor(Ui.DIM);
            c.setSingleLine(true);
            c.setPadding(Ui.dp(this, 2), Ui.dp(this, 3), Ui.dp(this, 4), Ui.dp(this, 3));
            crumbRow.addView(c);
        }
        // 路径长了默认贴右，先看到的是当前目录
        crumbScroll.post(new Runnable() {
            public void run() { crumbScroll.fullScroll(View.FOCUS_RIGHT); }
        });
    }

    private View crumbSep() {
        TextView t = new TextView(this);
        t.setText("›");
        t.setTextSize(11f);
        t.setTextColor(Ui.DIM);
        t.setPadding(Ui.dp(this, 1), 0, Ui.dp(this, 1), 0);
        return t;
    }

    /** 从存储根（或 /）到当前目录的一串祖先，用来铺面包屑。 */
    private ArrayList<File> chain(File d) {
        ArrayList<File> out = new ArrayList<File>();
        File root = Environment.getExternalStorageDirectory();
        String rp = root.getAbsolutePath();
        String dp = d.getAbsolutePath();
        File stop = (dp.equals(rp) || dp.startsWith(rp + "/")) ? root : new File("/");
        File f = d;
        while (f != null) {
            out.add(0, f);
            if (f.equals(stop)) break;
            f = f.getParentFile();
        }
        return out;
    }

    private String labelOf(File f) {
        if (f.equals(Environment.getExternalStorageDirectory())) return L.t("内部存储", "Internal storage");
        String n = f.getName();
        return n.length() == 0 ? "/" : n;
    }

    private String prettyPath(File f) {
        String p = f.getAbsolutePath();
        String root = Environment.getExternalStorageDirectory().getAbsolutePath();
        if (p.startsWith(root)) p = L.t("内部存储", "Internal storage") + p.substring(root.length());
        return p.replace("/", " › ");
    }

    private void load() {
        final File d = cur;
        final int mode = sortMode;
        final boolean up = asc;
        new Thread(new Runnable() {
            public void run() {
                final ArrayList<Entry> out = new ArrayList<Entry>();
                try {
                    File[] fs = d.listFiles();
                    if (fs != null) {
                        for (File f : fs) {
                            try {
                                if (!showHidden && f.getName().startsWith(".")) continue;
                                out.add(new Entry(f));
                            } catch (Throwable t) { }
                        }
                    }
                } catch (Throwable t) { }
                sortList(out, mode, up);
                ui.post(new Runnable() {
                    public void run() {
                        if (cur == null || !cur.equals(d)) return;
                        // 已经在搜东西了，别让这批发霉的目录结果盖掉搜索结果
                        if (inSearch && lastQuery.length() > 0) return;
                        items.clear();
                        items.addAll(out);
                        adapter.setData(items);
                        empty.setText(L.t("这个文件夹是空的", "This folder is empty"));
                        lastCount = out.size();
                        if (!selecting) rebuildCrumbs();
                    }
                });
            }
        }).start();
    }

    /** 改完东西以后刷新：在搜索态就重搜，不然重读目录。 */
    private void reload() {
        if (inSearch) runSearch(lastQuery);
        else load();
    }

    // ---------------------------------------------------------------- 搜索

    private void enterSearch() {
        if (cur == null) return;
        if (selecting) exitSelect();   // 别让多选和搜索叠在一起
        inSearch = true;
        normalGroup.setVisibility(View.GONE);
        searchGroup.setVisibility(View.VISIBLE);
        searchStatus.setVisibility(View.VISIBLE);
        searchStatus.setText(L.t("输入关键词，在当前文件夹里连子文件夹一起找", "Type to search this folder and its subfolders"));
        searchEdit.setText("");
        lastQuery = "";
        lastCount = -1;
        tvCrumb.setText("");
        crumbScroll.setVisibility(View.GONE);
        tvCrumb.setVisibility(View.GONE);
        searchEdit.requestFocus();
        try {
            getWindow().setSoftInputMode(
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        } catch (Throwable t) { }
    }

    private void exitSearch(boolean refresh) {
        if (!inSearch) return;
        inSearch = false;
        searchGen++;
        ui.removeCallbacks(searchTick);
        searchGroup.setVisibility(View.GONE);
        normalGroup.setVisibility(View.VISIBLE);
        searchStatus.setVisibility(View.GONE);
        searchEdit.setText("");
        lastQuery = "";
        hideKeyboard();
        if (refresh) { updateHeader(); load(); }
    }

    private void hideKeyboard() {
        try {
            android.view.inputmethod.InputMethodManager im =
                    (android.view.inputmethod.InputMethodManager)
                            getSystemService(INPUT_METHOD_SERVICE);
            im.hideSoftInputFromWindow(searchEdit.getWindowToken(), 0);
        } catch (Throwable t) { }
    }

    private void runSearch(final String q) {
        if (!inSearch) return;
        if (q.length() == 0) {
            searchStatus.setText(L.t("输入关键词，在当前文件夹里连子文件夹一起找", "Type to search this folder and its subfolders"));
            load();
            return;
        }
        final int gen = ++searchGen;
        final File base = cur;
        final boolean hid = showHidden;
        searchStatus.setText(L.t("搜索中…", "Searching…"));
        new Thread(new Runnable() {
            public void run() {
                final ArrayList<Entry> out = new ArrayList<Entry>();
                walk(base, q.toLowerCase(Locale.US), out, hid, 0);
                sortList(out, sortMode, asc);
                ui.post(new Runnable() {
                    public void run() {
                        if (gen != searchGen || !inSearch) return;
                        items.clear();
                        items.addAll(out);
                        adapter.setData(items);
                        empty.setText(L.t("没有匹配的文件", "No matching files"));
                        lastCount = -1;
                        searchStatus.setText(out.isEmpty()
                                ? L.t("没有匹配的文件", "No matching files")
                                : L.t("找到 " + out.size() + " 项", out.size() + " found")
                                  + (out.size() >= 400 ? L.t("（只列前 400 项，再精确一点）", " (first 400 shown, try a narrower word)") : ""));
                    }
                });
            }
        }).start();
    }

    /** 递归找名字里含关键词的项。限深限数，别把整个盘扫穿。 */
    private void walk(File d, String q, ArrayList<Entry> out, boolean hid, int depth) {
        if (out.size() >= 400 || depth > 12) return;
        File[] fs;
        try {
            fs = d.listFiles();
        } catch (Throwable t) {
            return;
        }
        if (fs == null) return;
        for (File f : fs) {
            if (out.size() >= 400) return;
            String n = f.getName();
            if (!hid && n.startsWith(".")) continue;
            if (n.toLowerCase(Locale.US).contains(q)) {
                Entry e = new Entry(f);
                e.sub = relPath(f);
                out.add(e);
            }
            if (f.isDirectory()) walk(f, q, out, hid, depth + 1);
        }
    }

    /** 搜索结果第二行显示的相对位置，比整条绝对路径短得多。 */
    private String relPath(File f) {
        String parent = f.getParent();
        if (parent == null || cur == null) return "";
        String base = cur.getAbsolutePath();
        if (parent.equals(base)) return L.t("当前文件夹", "this folder");
        if (parent.startsWith(base + "/")) return parent.substring(base.length() + 1);
        return parent;
    }

    private void sortList(ArrayList<Entry> a, final int mode, final boolean up) {
        Collections.sort(a, new Comparator<Entry>() {
            public int compare(Entry x, Entry y) {
                if (x.dir != y.dir) return x.dir ? -1 : 1;
                int r;
                if (mode == 1) r = x.size < y.size ? -1 : (x.size > y.size ? 1 : 0);
                else if (mode == 2) r = x.mtime < y.mtime ? -1 : (x.mtime > y.mtime ? 1 : 0);
                else if (mode == 3) r = Ui.extOf(x.name).compareTo(Ui.extOf(y.name));
                else r = x.name.compareToIgnoreCase(y.name);
                if (!up) r = -r;
                if (r == 0) r = x.name.compareToIgnoreCase(y.name);
                return r;
            }
        });
    }

    private void openFile(File f) {
        String ext = Ui.extOf(f.getName()).toLowerCase(java.util.Locale.US);
        if ("zip".equals(ext) || "rar".equals(ext)) {
            // 压缩包自己有地方去：先看里面有什么，再决定解压到哪。
            Intent a = new Intent(this, ArchiveActivity.class);
            a.putExtra(ArchiveActivity.EXTRA_PATH, f.getAbsolutePath());
            startActivity(a);
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(FileBridge.uriFor(f), FileOp.mime(Ui.extOf(f.getName())));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(i);
        } catch (Throwable t) {
            toast(L.t("没有能打开这种文件的应用", "No app can open this file"));
        }
    }

    // ---------------------------------------------------------------- 选择

    private void enterSelect() {
        selecting = true;
        bottomBar.setVisibility(View.VISIBLE);
        btnSort.setVisibility(View.GONE);
    }

    private void exitSelect() {
        selecting = false;
        sel.clear();
        if (bottomBar != null) bottomBar.setVisibility(View.GONE);
        if (btnSort != null) btnSort.setVisibility(View.VISIBLE);
        if (adapter != null) adapter.setSelection(sel, false);
        if (cur != null) updateHeader();
    }

    private void toggle(Entry e) {
        if (sel.contains(e.path())) sel.remove(e.path());
        else sel.add(e.path());
        if (sel.isEmpty()) { exitSelect(); return; }
        adapter.setSelection(sel, true);
        updateSelectHeader();
    }

    private void selectAll() {
        for (Entry e : items) sel.add(e.path());
        if (sel.isEmpty()) { exitSelect(); return; }
        adapter.setSelection(sel, true);
        updateSelectHeader();
    }

    private void updateSelectHeader() {
        tvTitle.setText(L.t("已选 " + sel.size() + " 项", sel.size() + " selected"));
        // 多选时第二行让位给「路径 · 合计大小」，面包屑先收起来
        crumbScroll.setVisibility(View.GONE);
        tvCrumb.setVisibility(View.VISIBLE);
        long total = 0;
        for (String p : sel) {
            File f = new File(p);
            if (f.isFile()) total += f.length();
        }
        String path = cur == null ? "" : prettyPath(cur);
        tvCrumb.setText(total > 0 ? path + "  ·  " + Ui.size(total) : path);
        boolean one = sel.size() == 1;
        btnRename.setEnabled(one);
        btnRename.setAlpha(one ? 1f : 0.35f);
        btnProps.setEnabled(one);
        btnProps.setAlpha(one ? 1f : 0.35f);
    }

    // ---------------------------------------------------------------- 操作

    private void doRename() {
        if (sel.size() != 1) return;
        final File f = new File(sel.iterator().next());
        prompt(L.t("重命名", "Rename"), f.getName(), 2, new Once() {
            public void on(String v) {
                String name = v.trim();
                if (name.length() == 0 || name.equals(f.getName())) return;
                if (!FileOp.rename(f, name)) {
                    toast(L.t("改不了：可能重名，或者没有写权限", "Can't rename: name taken or no write permission"));
                    return;
                }
                exitSelect();
                reload();
            }
        });
    }

    private void doDelete() {
        if (sel.isEmpty()) return;
        final ArrayList<String> paths = new ArrayList<String>(sel);
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(L.t("删除 " + paths.size() + " 项", "Delete " + paths.size() + " items"))
                .setMessage(L.t("删掉就找不回来了。", "Deleted files can't be recovered."))
                .setPositiveButton(L.t("删除", "Delete"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { runDelete(paths); }
                })
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .create();
        dlg.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface d) {
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(0xFFD9534F);
            }
        });
        dlg.show();
    }

    private void runDelete(final ArrayList<String> paths) {
        toast(L.t("正在删除…", "Deleting…"));
        new Thread(new Runnable() {
            public void run() {
                int n = 0;
                for (String p : paths) n += FileOp.delete(new File(p));
                final int nn = n;
                ui.post(new Runnable() {
                    public void run() {
                        toast(L.t("已删除 " + nn + " 项", "Deleted " + nn + " items"));
                        exitSelect();
                        reload();
                    }
                });
            }
        }).start();
    }

    private void doShare() {
        if (sel.isEmpty()) return;
        ArrayList<Uri> uris = new ArrayList<Uri>();
        for (String p : sel) uris.add(FileBridge.uriFor(new File(p)));
        Intent i;
        if (uris.size() == 1) {
            i = new Intent(Intent.ACTION_SEND);
            i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
            i.setType(FileOp.mime(Ui.extOf(new File(sel.iterator().next()).getName())));
        } else {
            i = new Intent(Intent.ACTION_SEND_MULTIPLE);
            i.putExtra(Intent.EXTRA_STREAM, uris);
            i.setType("*/*");
        }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(i, L.t("分享到", "Share with")));
        } catch (Throwable t) {
            toast(L.t("没有可以接收的应用", "No app can receive this"));
        }
    }

    private void doMkdir() {
        if (cur == null) return;
        prompt(L.t("新建文件夹", "New folder"), L.t("新建文件夹", "New folder"), 1, new Once() {
            public void on(String v) {
                String name = v.trim();
                if (name.length() == 0) return;
                File d = new File(cur, name);
                if (d.exists()) { toast(L.t("这个名字已经有了", "That name is already taken")); return; }
                if (!d.mkdirs()) { toast(L.t("建不了，可能没有写权限", "Can't create: no write permission")); return; }
                reload();
            }
        });
    }

    // ---------------------------------------------------------------- 属性

    private void doProps() {
        if (sel.size() != 1) return;
        final File f = new File(sel.iterator().next());
        if (!f.exists()) { toast(L.t("这个文件已经不在了", "That file is gone")); return; }
        final boolean dir = f.isDirectory();
        String name = f.getName().length() == 0 ? f.getAbsolutePath() : f.getName();

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 6), p, Ui.dp(this, 2));

        box.addView(propLine(L.t("名称", "Name"), name));
        box.addView(propLine(L.t("类型", "Type"), Ui.typeName(Ui.extOf(name), dir)));
        box.addView(propLine(L.t("位置", "Location"), f.getParent() == null ? "—" : f.getParent()));
        final PRow sizeRow = propLine(L.t("大小", "Size"), dir ? L.t("正在统计…", "Calculating…") : Ui.size(f.length()));
        box.addView(sizeRow);
        final PRow countRow = dir ? propLine(L.t("包含", "Contains"), L.t("正在统计…", "Calculating…")) : null;
        if (countRow != null) box.addView(countRow);
        box.addView(propLine(L.t("修改", "Modified"), Ui.stamp(f.lastModified())));
        box.addView(propLine(L.t("权限", "Permissions"), (f.canRead() ? L.t("可读", "readable") : L.t("不可读", "not readable"))
                + " · " + (f.canWrite() ? L.t("可写", "writable") : L.t("不可写", "not writable"))));

        new AlertDialog.Builder(this)
                .setTitle(L.t("属性", "Info"))
                .setView(box)
                .setPositiveButton(L.t("好", "OK"), null)
                .show();

        if (!dir) return;
        // 文件夹得递归数，几万个小文件可能要一两秒，先在后台算再回填
        new Thread(new Runnable() {
            public void run() {
                final long[] r = FileOp.measure(f);
                ui.post(new Runnable() {
                    public void run() {
                        sizeRow.val.setText(Ui.size(r[1]));
                        if (countRow != null) countRow.val.setText(L.t(r[0] + " 个文件", r[0] + " files"));
                    }
                });
            }
        }).start();
    }

    private PRow propLine(String k, String v) {
        PRow r = new PRow(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.TOP);
        r.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));

        TextView kt = new TextView(this);
        kt.setText(k);
        kt.setTextSize(13f);
        kt.setTextColor(Ui.DIM);
        kt.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 46), WC));
        r.addView(kt);

        TextView vt = new TextView(this);
        vt.setText(v);
        vt.setTextSize(13f);
        vt.setTextColor(Ui.INK);
        vt.setTextIsSelectable(true);
        vt.setLayoutParams(new LinearLayout.LayoutParams(0, WC, 1f));
        r.addView(vt);

        r.val = vt;
        return r;
    }

    /** 属性表的一行：左边标签右边值，值要能长按选中复制。 */
    static class PRow extends LinearLayout {
        TextView val;
        PRow(android.content.Context c) { super(c); }
    }

    // ---------------------------------------------------------------- 菜单

    private void showSort(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        android.view.Menu m = pm.getMenu();
        m.add(0, 2, 0, L.t("按名称", "Name")).setCheckable(true).setChecked(sortMode == 0);
        m.add(0, 3, 1, L.t("按大小", "Size")).setCheckable(true).setChecked(sortMode == 1);
        m.add(0, 4, 2, L.t("按时间", "Date")).setCheckable(true).setChecked(sortMode == 2);
        m.add(0, 5, 3, L.t("按类型", "Type")).setCheckable(true).setChecked(sortMode == 3);
        m.add(0, 6, 4, asc ? L.t("改为倒序", "Reverse order") : L.t("改为正序", "Forward order"));
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(android.view.MenuItem it) {
                return onMenu(it.getItemId());
            }
        });
        pm.setGravity(Gravity.END);
        pm.show();
    }

    private void showMore(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        android.view.Menu m = pm.getMenu();
        if (selecting) {
            m.add(0, 100, 0, L.t("全选", "Select all"));
        } else {
            m.add(0, 12, 0, L.t("网络存储", "Network storage"));
            m.add(0, 1, 1, L.t("新建文件夹", "New folder"));
            m.add(0, 7, 2, L.t("刷新", "Refresh"));
            m.add(0, 9, 3, L.t("显示隐藏文件", "Show hidden files")).setCheckable(true).setChecked(showHidden);
            m.add(0, 10, 4, L.t("使用说明", "Help"));
            m.add(0, 11, 5, L.t("免责与许可", "Terms & license"));
            m.add(0, 8, 6, L.t("关于", "About"));
        }
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(android.view.MenuItem it) {
                return onMenu(it.getItemId());
            }
        });
        pm.setGravity(Gravity.END);
        pm.show();
    }

    private boolean onMenu(int id) {
        switch (id) {
            case 1: doMkdir(); break;
            case 2: setSort(0); break;
            case 3: setSort(1); break;
            case 4: setSort(2); break;
            case 5: setSort(3); break;
            case 6: asc = !asc; reload(); break;
            case 7: reload(); break;
            case 8: info(InfoActivity.ABOUT); break;
            case 9: showHidden = !showHidden; reload(); break;
            case 10: info(InfoActivity.HELP); break;
            case 11: info(InfoActivity.LEGAL); break;
            case 12: startActivity(new Intent(this, NetActivity.class)); break;
            case 100: selectAll(); break;
            default: break;
        }
        return true;
    }

    private void setSort(int m) {
        if (sortMode == m) return;
        sortMode = m;
        reload();
    }

    private void info(String page) {
        Intent i = new Intent(this, InfoActivity.class);
        i.putExtra(InfoActivity.PAGE, page);
        startActivity(i);
    }

    // ---------------------------------------------------------------- 杂项

    private void prompt(String title, String init, final int selMode, final Once cb) {
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setText(init);
        et.setTextSize(16f);
        et.setTextColor(Ui.INK);
        android.graphics.drawable.GradientDrawable gd =
                new android.graphics.drawable.GradientDrawable();
        gd.setColor(0xFFF4F5F7);
        gd.setCornerRadius(Ui.dp(this, 9));
        et.setBackground(gd);
        int eh = Ui.dp(this, 11), ev = Ui.dp(this, 9);
        et.setPadding(eh, ev, eh, ev);

        LinearLayout box = new LinearLayout(this);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 6), p, 0);
        box.addView(et, new LinearLayout.LayoutParams(MP, WC));

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(box)
                .setPositiveButton(L.t("确定", "OK"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { cb.on(et.getText().toString()); }
                })
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .create();
        dlg.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface d) {
                // 不主动要焦点的话，弹出来光标不在框里，键盘也不弹，得先点一下才能打字
                et.requestFocus();
                String s = et.getText().toString();
                if (selMode == 1) {
                    et.setSelection(0, s.length());          // 新建：整段替换
                } else if (selMode == 2) {
                    int dot = s.lastIndexOf('.');            // 改名：只选主名，扩展名留着
                    if (dot > 0 && dot < s.length() - 1) et.setSelection(0, dot);
                    else et.setSelection(0, s.length());
                } else {
                    et.setSelection(s.length());
                }
                dlg.getWindow().setSoftInputMode(
                        android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            }
        });
        dlg.show();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void onBack() {
        if (inSearch) { exitSearch(true); return; }
        if (selecting) { exitSelect(); return; }
        if (cur != null && cur.getParentFile() != null) {
            File p = cur.getParentFile();
            if (p.canRead()) { open(p); return; }
        }
        finish();
    }

    @Override
    public void onBackPressed() {
        onBack();
    }
}
