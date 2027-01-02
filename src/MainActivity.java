/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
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
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Sextant 主界面。一个 ListView 装下全部浏览功能，
 * 顶栏放路径与菜单，底栏只在多选时出现。
 */
public class MainActivity extends Activity {

    private static final int REQ_PERM = 11;
    private static final int REQ_MEDIA = 12;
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
    /** 卷入口行：在存储卷根上显示「另一个卷」（内部存储 ↔ SD 卡），点一下切过去。 */
    private LinearLayout volBox;
    private LinearLayout bottomBar;
    private LinearLayout pasteBar;
    private TextView pasteInfo;
    private LinearLayout normalGroup, searchGroup, crumbRow;
    private HorizontalScrollView crumbScroll;
    private EditText searchEdit;
    private TextView tvTitle, tvCrumb, btnRename, searchStatus;
    private ImageView btnBack, btnSort;
    /** 「更多」那个 ⋮：留着给自测用（MIUI 拦 adb 点屏，只能让程序自己弹菜单）。 */
    private ImageView btnMore;
    private ListView list;
    private TextView empty;
    private EntryAdapter adapter;

    /** 标签页。每个页只记一条路径，切页就是换目录重读一次。 */
    private Tabs tabs;

    /**
     * 每个目录停留时的滚动位置：路径 → {第一个可见项, 它距顶部的偏移}。
     * 只存在内存里，进程被杀就当没记过——这不是导航栈，不需要持久化。
     */
    private final HashMap<String, int[]> scrollAt = new HashMap<String, int[]>();
    /** 从子目录按返回时，那个子目录的名字：回到上层要把它滚到可见处。 */
    private String pendingFocus;
    /** 外部传进来的「定位到这个文件」，把它的父目录打开后要把它滚到眼前。 */
    private String pendingShow;
    /** 已收藏的路径集合，列表画星标时用，避免每行都去读一次 SharedPreferences。 */
    private final HashSet<String> favSet = new HashSet<String>();
    private LinearLayout tabRow;
    /** 搜索范围：假 = 当前文件夹，真 = 整个内部存储。 */
    private boolean searchAll;
    private TextView searchScope;
    /** 这次搜索的根，用来算「藏在哪个子目录」。 */
    private File searchBase;
    /** 这次最多列多少条，范围不同上限不同。 */
    private int walkLimit = 400;

    /** 搜索态：真值表示顶栏被输入框接管，列表里放的是搜索结果。 */
    private boolean inSearch;
    private String lastQuery = "";
    /** 每次搜索自增，回来时对不上号就丢掉，防止旧结果盖新结果。 */
    private volatile int searchGen;
    /** 当前目录的项数，-1 表示还没数出来。 */
    private int lastCount = -1;

    // ---------------------------------------------------------------- 分类视图

    private static final int CAT_IMG = 0, CAT_VID = 1, CAT_AUD = 2, CAT_DOC = 3, CAT_DL = 4;
    private static final String[] CAT_ZH = {"图片", "视频", "音频", "文档", "下载"};
    private static final String[] CAT_EN = {"Images", "Videos", "Audio", "Documents", "Downloads"};
    /**
     * -1 = 照常按目录浏览；>=0 = 正在看某一类（图片/视频/音频/文档/下载）。
     *
     * 分类不走目录遍历，直接问系统的媒体库：几万张图也是毫秒级。
     * 这一层只是换了个列表源，长按多选、批量操作照旧能用。
     */
    private int catType = -1;
    /** 自测用：只构建弹出菜单、不真的显示，专门用来抓 order/资源一类的构建期异常 */
    private boolean menuDryRun = false;
    /** 等媒体权限回来之后要进哪一类。-1 表示没有在等。 */
    private int pendingCat = -1;
    private boolean pendingCatQuiet;

    /**
     * 剪贴板。放静态：切目录、切语言重建 Activity 之后还得在，
     * 不然「复制了忘了粘」这件事就没法做。进程被系统杀掉就没了，这是可以接受的。
     */
    private static final ArrayList<String> clip = new ArrayList<String>();
    private static boolean clipCut;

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
        // 自测入口：--es theme dark|light|auto 直接定外观
        String th = getIntent() == null ? null : getIntent().getStringExtra("theme");
        if ("dark".equals(th)) Ui.setThemeMode(this, Ui.THEME_DARK);
        else if ("light".equals(th)) Ui.setThemeMode(this, Ui.THEME_LIGHT);
        else if ("auto".equals(th)) Ui.setThemeMode(this, Ui.THEME_AUTO);
        Ui.applyTheme(this);   // 颜色要在建界面之前定下
        Ui.init(this);
        // 深色下状态栏要白字，浅色才要深字
        if (Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(
                    Ui.dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        tabs = Tabs.load(this, Environment.getExternalStorageDirectory().getAbsolutePath());
        loadHist();
        Ui.wakeForTest(this, getIntent());
        buildUi();
        requestPerm();
        // 外部入口：--es show /sdcard/x/y.mp3 —— 别的程序说「这个文件在哪」，
        // 打开它所在的目录并把它滚到眼前。夜车厢、墨吟这类自己找不到地方的，
        // 以后只要加一行跳转就能回来；文件、目录、已经不在，三种都有回话。
        String showPath = getIntent() == null ? null : getIntent().getStringExtra("show");
        if (showPath != null && showPath.length() > 0) {
            File sf = new File(showPath);
            if (sf.isDirectory()) {
                tabs.reset(sf.getAbsolutePath());
                open(sf);
            } else if (sf.isFile() && sf.getParentFile() != null) {
                File par = sf.getParentFile();
                tabs.reset(par.getAbsolutePath());
                pendingShow = sf.getName();
                open(par);
                toast(L.t("已定位到 " + sf.getName(), "Located " + sf.getName()));
            } else {
                toast(L.t("这个文件不在了", "That file is gone"));
            }
        }
        // 自测入口：--es dir /sdcard/Download/Samples 直接落到某个目录
        String d = getIntent() == null ? null : getIntent().getStringExtra("dir");
        if (showPath == null && d != null && new File(d).isDirectory()) {
            tabs.reset(d);
            open(new File(d));
        }
        // 自测入口：--ez share true 进「用浏览器看手机」；--ez shareon true 进去就开始共享
        // （MIUI 拦 input tap，点不了按钮，只能靠参数把界面推到某个状态再截图）
        if (getIntent() != null && getIntent().getBooleanExtra("share", false) && cur != null) {
            Intent si = new Intent(this, ShareActivity.class);
            si.putExtra(ShareActivity.EXTRA_PATH, cur.getAbsolutePath());
            si.putExtra("on", getIntent().getBooleanExtra("shareon", false));
            si.putExtra("off", getIntent().getBooleanExtra("shareoff", false));
            startActivity(si);
        }
        // 自测入口：--es sort 2 --ez asc false 定排序并落盘到当前目录
        // （MIUI 拦点屏，排序菜单点不了，只能靠参数；--ez sortdbg true 会把读到的值打进日志）
        if (getIntent() != null && getIntent().hasExtra("sort") && cur != null) {
            // adb 的 --es 传的是字符串，--ei 才是 int，两种都收
            String sm = getIntent().getStringExtra("sort");
            int m = sortMode;
            if (sm != null) { try { m = Integer.parseInt(sm.trim()); } catch (Throwable e) { } }
            else m = getIntent().getIntExtra("sort", sortMode);
            sortMode = Math.max(0, Math.min(3, m));
            asc = getIntent().getBooleanExtra("asc", asc);
            saveSort();
            reload();
        }
        // 自测入口：--ez hist true 直接弹历史记录；--ez histclear true 先清空再弹
        if (getIntent() != null && getIntent().getBooleanExtra("histclear", false)) {
            hist.clear();
            saveHist();
        }
        if (getIntent() != null && getIntent().getBooleanExtra("hist", false)) {
            ui.postDelayed(new Runnable() {
                public void run() { showHist(); }
            }, 800);
        }
        // 截图入口：--ei select 3 进来就选中前 3 项，用来看多选底栏
        final int selN = getIntent() == null ? 0 : getIntent().getIntExtra("select", 0);
        // 自测入口：--ei select 1 --ez selmenu true 选中第 1 项后直接弹出多选菜单
        // （MIUI 拦 adb 点屏，⋮ 点不了，只能让程序自己弹）
        final boolean selMenu = getIntent() != null && getIntent().getBooleanExtra("selmenu", false);
        if (selN > 0) {
            ui.postDelayed(new Runnable() {
                public void run() {
                    if (items.isEmpty()) return;
                    enterSelect();
                    for (int i = 0; i < Math.min(selN, items.size()); i++) sel.add(items.get(i).path());
                    adapter.setSelection(sel, true);
                    updateSelectHeader();
                    if (selMenu) {
                        ui.postDelayed(new Runnable() {
                            public void run() { if (btnMore != null) showMore(btnMore); }
                        }, 500);
                    }
                }
            }, 900);
        }
        // 自测入口：--ei ownsend 0 [--ei ownn 3] 选中前 N 个文件并直接递给自家程序
        // （0 LanSplice 直传 / 1 夜车厢 / 2 墨吟 / 3 言札）。MIUI 拦 adb 点屏，菜单点不出来
        final int ownSend = getIntent() == null ? -1 : getIntent().getIntExtra("ownsend", -1);
        final int ownN = getIntent() == null ? 1 : Math.max(1, getIntent().getIntExtra("ownn", 1));
        if (ownSend >= 0) {
            ui.postDelayed(new Runnable() {
                public void run() {
                    if (items.isEmpty()) return;
                    enterSelect();
                    for (int i = 0; i < ownN && i < items.size(); i++) {
                        File f = new File(items.get(i).path());
                        if (f.isFile()) sel.add(f.getAbsolutePath());
                    }
                    if (sel.isEmpty()) { exitSelect(); return; }
                    adapter.setSelection(sel, true);
                    updateSelectHeader();
                    sendToOwn(ownSend);
                }
            }, 1200);
        }
        // 自测入口：--ez ztest true 跑一遍复制/移动/回收站/压缩
        if (getIntent() != null && getIntent().getBooleanExtra("ztest", false)) selfTest();
        // 自测入口：--ez backpos true --ei at 6
        // 把列表滚到第 6 项，钻进第一个子目录，再按返回，看回来时是不是还停在第 6 项附近
        if (getIntent() != null && getIntent().getBooleanExtra("backpos", false)) {
            final int at = getIntent().getIntExtra("at", 6);
            final int[] tries = {0};
            ui.postDelayed(new Runnable() {
                public void run() {
                    if (items.isEmpty() && ++tries[0] < 6) {
                        ui.postDelayed(this, 600);
                        return;
                    }
                    android.util.Log.i("SextantSelfTest", "backpos items=" + items.size()
                            + " at=" + at + " tries=" + tries[0]);
                    StringBuilder dbg = new StringBuilder();
                    for (int i = 0; i < Math.min(4, items.size()); i++) {
                        dbg.append(items.get(i).name).append(':').append(items.get(i).dir).append(' ');
                    }
                    android.util.Log.i("SextantSelfTest", "backpos head=" + dbg);
                    list.setSelection(at);
                    ui.postDelayed(new Runnable() {
                        public void run() {
                            // 从 at 往前找最近的文件夹（列表前段是目录、后段是文件）；
                            // 记下它在列表里的位置，返回后 first 应该落回它附近
                            File kid = null;
                            int ki = -1;
                            for (int i = Math.min(at, items.size() - 1); i >= 0; i--) {
                                if (items.get(i).dir) { kid = items.get(i).file; ki = i; break; }
                            }
                            final int[] kidAt = {ki};
                            if (kid == null) {
                                android.util.Log.i("SextantSelfTest", "backpos NO CHILD");
                                return;
                            }
                            final String kidName = kid.getName();
                            open(kid);
                            ui.postDelayed(new Runnable() {
                                public void run() {
                                    onBack();
                                    ui.postDelayed(new Runnable() {
                                        public void run() {
                                            int f = list.getFirstVisiblePosition();
                                            boolean ok = Math.abs(f - (kidAt[0] - 1)) <= 1;
                                            android.util.Log.i("SextantSelfTest",
                                                    "backpos at=" + at + " kid=" + kidAt[0]
                                                            + " got=" + f + " ok=" + ok
                                                            + " focus=" + kidName
                                                            + " cur=" + (cur == null ? "-" : cur.getName()));
                                        }
                                    }, 1200);
                                }
                            }, 1200);
                        }
                    }, 500);
                }
            }, 900);
        }
        // 自测入口：--ez favadd true 把当前目录前三项收进收藏，看行上的星标
        if (getIntent() != null && getIntent().getBooleanExtra("favadd", false)) {
            ui.postDelayed(new Runnable() {
                public void run() {
                    ArrayList<String> ps = new ArrayList<String>();
                    for (int i = 0; i < Math.min(3, items.size()); i++) ps.add(items.get(i).path());
                    for (String p : ps) Fav.add(MainActivity.this, p);
                    loadFavs();
                    android.util.Log.i("SextantSelfTest", "favadd n=" + ps.size()
                            + " stored=" + Fav.load(MainActivity.this).size());
                }
            }, 900);
        }
        // 自测入口：--es cat img|vid|aud|doc|dl 直接进某一类，看条数与缩略图
        final String cat = getIntent() == null ? null : getIntent().getStringExtra("cat");
        if (cat != null) {
            ui.postDelayed(new Runnable() {
                public void run() {
                    int t = -1;
                    if ("img".equals(cat)) t = CAT_IMG;
                    else if ("vid".equals(cat)) t = CAT_VID;
                    else if ("aud".equals(cat)) t = CAT_AUD;
                    else if ("doc".equals(cat)) t = CAT_DOC;
                    else if ("dl".equals(cat)) t = CAT_DL;
                    if (t < 0) {
                        android.util.Log.i("SextantSelfTest", "cat 参数不对：" + cat);
                        return;
                    }
                    loadCat(t, true);
                    ui.postDelayed(new Runnable() {
                        public void run() {
                            StringBuilder sb = new StringBuilder();
                            for (int i = 0; i < Math.min(3, items.size()); i++) {
                                if (i > 0) sb.append(" | ");
                                sb.append(items.get(i).name);
                            }
                            android.util.Log.i("SextantSelfTest",
                                    "cat=" + cat + " n=" + items.size() + " first=" + sb);
                        }
                    }, 2500);
                }
            }, 900);
        }
        // 截图入口：--es tabsets "路径1|路径2|路径3" 直接摆好几页，--ei tabindex 选当前页
        String ts = getIntent() == null ? null : getIntent().getStringExtra("tabsets");
        if (ts != null) {
            ArrayList<String> tp = new ArrayList<String>();
            for (String x : ts.split("\\|")) if (x.length() > 0) tp.add(x);
            tabs.setAll(tp, getIntent().getIntExtra("tabindex", 0));
            tabs.save(this);
            refreshTabs();
            open(new File(tabs.current()));
        }
        // 截图入口：--ez tab true 多开两页，看标签条
        if (getIntent() != null && getIntent().getBooleanExtra("tab", false)) {
            ui.postDelayed(new Runnable() {
                public void run() {
                    addTab();
                    addTab();
                    if (cur != null) open(cur.getParentFile() == null ? cur : cur.getParentFile());
                }
            }, 800);
        }
        // 自测入口：--ez volopen true 直接走「从内部存储根点 SD 卡那一行进去」这条路
        if (getIntent() != null && getIntent().getBooleanExtra("volopen", false)) {
            ui.postDelayed(new Runnable() {
                public void run() {
                    ArrayList<File> ex = Volumes.external(MainActivity.this);
                    if (!ex.isEmpty()) open(ex.get(0));
                }
            }, 900);
        }
        // 截图入口：--ez hash true 对第一项算校验和
        if (getIntent() != null && getIntent().getBooleanExtra("hash", false)) {
            ui.postDelayed(new Runnable() {
                public void run() {
                    File f = null;
                    for (Entry e : items) {
                        if (!e.dir) { f = e.file; break; }
                    }
                    if (f != null) {
                        sel.clear();
                        sel.add(f.getAbsolutePath());
                        doChecksum();
                    }
                }
            }, 900);
        }
        // 截图入口：--ez favlist true 直接弹出收藏夹，方便截图核对
        if (getIntent() != null && getIntent().getBooleanExtra("favlist", false)) {
            ui.postDelayed(new Runnable() {
                public void run() { doFavList(); }
            }, 1200);
        }
        // 截图入口：--ez trashadd "路径1|路径2" 直接塞进回收站，方便看那页
        String ta = getIntent() == null ? null : getIntent().getStringExtra("trashadd");
        if (ta != null) {
            ArrayList<String> ps = new ArrayList<String>();
            for (String s : ta.split("\\|")) if (s.length() > 0) ps.add(s);
            final int tn = Trash.moveIn(ps);
            ui.postDelayed(new Runnable() {
                public void run() { toast(L.t("回收站测试：移入 " + tn + " 项", "trash test: " + tn)); }
            }, 600);
        }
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
            // 自测入口：--ez exttest 走正式解压那条路，密码不对才会弹框
            a.putExtra("exttest", getIntent() != null && getIntent().getBooleanExtra("exttest", false));
            // 自测入口：--es pass 密码，验证加密压缩包那条路
            a.putExtra("pass", getIntent() == null ? null : getIntent().getStringExtra("pass"));
            // 截图入口：--es sub "a/b/" 读完直接进到压缩包里的这一层（MIUI 拦 input tap）
            a.putExtra("sub", getIntent() == null ? null : getIntent().getStringExtra("sub"));
            startActivity(a);
        } else if ("text".equals(p)) {
            // 自测入口：--es page text --es path /sdcard/xxx.txt --ez selftest true
            // 文本查看器不对外导出，从主界面转进去；selftest 会追加一行再保存，看编码对不对
            Intent vi = new Intent(this, ViewerActivity.class);
            vi.putExtra(ViewerActivity.EXTRA_PATH,
                    getIntent() == null ? null : getIntent().getStringExtra("path"));
            vi.putExtra("selftest", getIntent() != null && getIntent().getBooleanExtra("selftest", false));
            startActivity(vi);
        } else if ("trash".equals(p)) {
            openTrash();        } else if ("analyze".equals(p)) {
            // 截图/自测入口：--es page analyze [--es path /sdcard/xxx]
            ui.postDelayed(new Runnable() {
                public void run() {
                    Intent i = new Intent(MainActivity.this, AnalyzeActivity.class);
                    String ap = getIntent().getStringExtra("path");
                    i.putExtra(AnalyzeActivity.EXTRA_PATH, ap != null ? ap
                            : (cur == null ? Environment.getExternalStorageDirectory().getAbsolutePath()
                                           : cur.getAbsolutePath()));
                    if (getIntent().getBooleanExtra("dup", false)) i.putExtra(AnalyzeActivity.EXTRA_DUP, true);
                    if (getIntent().getBooleanExtra("atest", false)) i.putExtra(AnalyzeActivity.EXTRA_ATEST, true);
                    if (getIntent().hasExtra("amenu")) i.putExtra("amenu", getIntent().getStringExtra("amenu"));
                    if (getIntent().hasExtra("adlg")) i.putExtra("adlg", getIntent().getStringExtra("adlg"));
                    startActivity(i);
                }
            }, 600);
        } else if ("view".equals(p)) {
            // 截图入口：--es page view --es path /sdcard/x.jpg
            final String vp = getIntent() == null ? null : getIntent().getStringExtra("path");
            ui.postDelayed(new Runnable() {
                public void run() {
                    if (vp != null) ViewerActivity.open(MainActivity.this, new File(vp));
                }
            }, 600);
        } else if (p != null) {
            Intent i = new Intent(this, InfoActivity.class);
            i.putExtra(InfoActivity.PAGE, p);
            i.putExtra("check", getIntent().getBooleanExtra("check", false));
            i.putExtra("atend", getIntent().getBooleanExtra("atend", false));
            i.putExtra("missing", getIntent().getBooleanExtra("missing", false));
            startActivity(i);
        }
        // 截图入口：--es clip "路径1|路径2" 预先塞好剪贴板，看底下那条
        String cp = getIntent() == null ? null : getIntent().getStringExtra("clip");
        if (cp != null) {
            for (String s : cp.split("\\|")) if (s.length() > 0) clip.add(s);
            clipCut = getIntent().getBooleanExtra("cut", false);
            refreshPasteBar();
        }
        // 截图入口：--es openwith /sdcard/x.jpg 直接弹「用其他应用打开」
        final String ow = getIntent() == null ? null : getIntent().getStringExtra("openwith");
        if (ow != null) {
            ui.postDelayed(new Runnable() {
                public void run() {
                    File f = new File(ow);
                    if (!f.isFile()) return;
                    sel.clear();
                    sel.add(ow);
                    doOpenWith();
                }
            }, 900);
        }
        // 截图入口：--es demo rename|delete|zip|theme 直接弹出对应的对话框
        final String dm = getIntent() == null ? null : getIntent().getStringExtra("demo");
        if (dm != null) {
            ui.postDelayed(new Runnable() {
                public void run() {
                    if (items.isEmpty()) return;
                    if ("rename".equals(dm)) {
                        enterSelect();
                        for (int i = 0; i < Math.min(3, items.size()); i++) sel.add(items.get(i).path());
                        adapter.setSelection(sel, true);
                        updateSelectHeader();
                        doBatchRename();
                    } else if ("delete".equals(dm)) {
                        enterSelect();
                        sel.add(items.get(0).path());
                        adapter.setSelection(sel, true);
                        updateSelectHeader();
                        doDelete();
                    } else if ("zip".equals(dm)) {
                        enterSelect();
                        for (int i = 0; i < Math.min(2, items.size()); i++) sel.add(items.get(i).path());
                        adapter.setSelection(sel, true);
                        updateSelectHeader();
                        doZip();
                    } else if ("theme".equals(dm)) {
                        doTheme();
                    }
                }
            }, 900);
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
        if (cur == null) {
            File start = new File(tabs == null
                    ? Environment.getExternalStorageDirectory().getAbsolutePath()
                    : tabs.current());
            open(start.isDirectory() ? start : Environment.getExternalStorageDirectory());
        }
        refreshTabs();
        refreshVolBox();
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

    /** 应用已在前台时再用 am start 推参数，走的是这里而不是 onCreate。
     *  自测要靠它把「用浏览器看手机」推到某个状态；真实使用里从别处跳回来也走这条。 */
    @Override
    protected void onNewIntent(Intent it) {
        super.onNewIntent(it);
        setIntent(it);
        if (it == null || !it.getBooleanExtra("share", false)) return;
        File d = cur != null ? cur : Environment.getExternalStorageDirectory();
        Intent si = new Intent(this, ShareActivity.class);
        si.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        si.putExtra(ShareActivity.EXTRA_PATH, d.getAbsolutePath());
        si.putExtra("on", it.getBooleanExtra("shareon", false));
        si.putExtra("off", it.getBooleanExtra("shareoff", false));
        startActivity(si);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        root.addView(makeTopBar());
        root.addView(hairline());
        root.addView(makeTabs());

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

        // 卷入口行放在列表上面（不用 ListView 的 header：header 会让每一项的
        // position 全部偏 1，多选、滚动还原、自测里的下标都要跟着改）。
        volBox = new LinearLayout(this);
        volBox.setOrientation(LinearLayout.VERTICAL);
        volBox.setVisibility(View.GONE);
        root.addView(volBox);

        adapter = new EntryAdapter(this);
        loadFavs();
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

        pasteBar = makePasteBar();
        root.addView(pasteBar);
        refreshPasteBar();

        setContentView(root);

        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                Entry e = adapter.getItem(pos);
                if (selecting) { toggle(e); return; }
                if (e.dir) {
                    if (catType >= 0) exitCat();   // 分类里点进文件夹，就回到正常浏览
                    open(e.file);
                } else openFile(e.file);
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

        btnMore = iconBtn("more", Ui.SUB, new View.OnClickListener() {
            public void onClick(View v) { showMore(v); }
        });
        normalGroup.addView(btnMore);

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

        searchScope = new TextView(this);
        searchScope.setTextSize(12f);
        searchScope.setTextColor(Ui.ACCENT);
        searchScope.setGravity(Gravity.CENTER);
        searchScope.setBackground(Ui.pill(Ui.ACCENT_BG, Ui.dp(this, 10)));
        searchScope.setPadding(Ui.dp(this, 9), Ui.dp(this, 4), Ui.dp(this, 9), Ui.dp(this, 4));
        searchScope.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                searchAll = !searchAll;
                syncScope();
                if (lastQuery.length() > 0) runSearch(lastQuery);
                changeStatus();
            }
        });
        searchGroup.addView(searchScope);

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
        restart();
    }

    // ---------------------------------------------------------------- 标签页

    /**
     * 标签条。放在顶栏下面，一直可见 —— 只有一个页的时候也显示，
     * 不然没人会想到「这里还能开第二页」，功能等于没做。
     */
    private View makeTabs() {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hs.setBackgroundColor(Ui.BG2);
        tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setGravity(Gravity.CENTER_VERTICAL);
        tabRow.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 5));
        hs.addView(tabRow, new FrameLayout.LayoutParams(WC, WC));
        refreshTabs();
        return hs;
    }

    private void refreshTabs() {
        if (tabRow == null || tabs == null) return;
        tabRow.removeAllViews();
        for (int i = 0; i < tabs.size(); i++) tabRow.addView(tabChip(i));
        tabRow.addView(plusChip());
    }

    private View tabChip(final int i) {
        final boolean on = i == tabs.index();
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setBackground(Ui.pill(on ? Ui.ACCENT_BG : 0x00000000, Ui.dp(this, 10)));
        chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 7), Ui.dp(this, 5));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WC, WC);
        lp.rightMargin = Ui.dp(this, 4);
        chip.setLayoutParams(lp);

        TextView t = new TextView(this);
        String tp = tabs.at(i);
        String name;
        if ("/sdcard".equals(tp) || "/storage/emulated/0".equals(tp)) {
            name = L.t("内部存储", "Internal storage");
        } else if (Volumes.isExternalRoot(new File(tp))) {
            name = L.t("SD 卡", "SD card");
        } else {
            name = labelOf(new File(tp));
        }
        t.setText(name);
        t.setTextSize(12f);
        t.setTextColor(on ? Ui.ACCENT : Ui.SUB);
        t.setTypeface(Typeface.create("sans-serif-medium", on ? Typeface.BOLD : Typeface.NORMAL));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setMaxWidth(Ui.dp(this, 112));
        chip.addView(t);

        if (tabs.size() > 1) {
            TextView x = new TextView(this);
            x.setText("×");
            x.setTextSize(14f);
            x.setTextColor(on ? Ui.ACCENT : Ui.DIM);
            x.setPadding(Ui.dp(this, 5), 0, Ui.dp(this, 2), Ui.dp(this, 1));
            x.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { closeTab(i); }
            });
            chip.addView(x);
        }

        chip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { switchTab(i); }
        });
        chip.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { tabMenu(i, v); return true; }
        });
        return chip;
    }

    private View plusChip() {
        TextView t = new TextView(this);
        t.setText("+");
        t.setTextSize(15f);
        t.setTextColor(Ui.SUB);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.pill(Ui.BG, Ui.dp(this, 10)));
        t.setPadding(Ui.dp(this, 9), 0, Ui.dp(this, 9), Ui.dp(this, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WC, WC);
        lp.leftMargin = Ui.dp(this, 1);
        t.setLayoutParams(lp);
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { addTab(); }
        });
        return t;
    }

    private void tabMenu(final int i, View v) {
        PopupMenu pm = new PopupMenu(this, v);
        pm.getMenu().add(0, 1, 0, L.t("新建标签页", "New tab"));
        pm.getMenu().add(0, 2, 1, L.t("关闭这一页", "Close this tab"));
        if (tabs.size() > 1) pm.getMenu().add(0, 3, 2, L.t("只留这一页", "Close the others"));
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(android.view.MenuItem it) {
                if (it.getItemId() == 1) addTab();
                else if (it.getItemId() == 2) closeTab(i);
                else if (it.getItemId() == 3) {
                    tabs.closeOthers(i);
                    tabs.save(MainActivity.this);
                    refreshTabs();
                    open(new File(tabs.current()));
                }
                return true;
            }
        });
        pm.show();
    }

    private void addTab() {
        String path = cur == null
                ? Environment.getExternalStorageDirectory().getAbsolutePath()
                : cur.getAbsolutePath();
        tabs.add(path);
        tabs.save(this);
        refreshTabs();
        toast(L.t("新开了一页", "New tab"));
    }

    private void switchTab(int i) {
        if (i == tabs.index()) {
            if (inSearch) exitSearch(true);
            return;
        }
        tabs.setIndex(i);
        File d = new File(tabs.current());
        if (!d.isDirectory()) {
            tabs.close(i, Environment.getExternalStorageDirectory().getAbsolutePath());
            d = new File(tabs.current());
        }
        if (inSearch) exitSearch(false);
        open(d);
    }

    private void closeTab(int i) {
        tabs.close(i, Environment.getExternalStorageDirectory().getAbsolutePath());
        tabs.save(this);
        refreshTabs();
        File d = new File(tabs.current());
        if (cur == null || !cur.getAbsolutePath().equals(d.getAbsolutePath())) {
            if (inSearch) exitSearch(false);
            open(d);
        }
    }

    private LinearLayout makePermBanner() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackgroundColor(Ui.WARN_BG);
        b.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        b.setVisibility(View.GONE);

        TextView t = new TextView(this);
        t.setText(Build.VERSION.SDK_INT >= 30
                ? L.t("需要「所有文件访问权限」才能看到文件", "'All files access' is needed to show your files")
                : L.t("需要「存储权限」才能看到文件", "Storage permission is needed to show your files"));
        t.setTextSize(13f);
        t.setTextColor(Ui.WARN_INK);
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

        // 六个等分。复制和移动是这一版新加的两个，放最左，最顺手的位置
        bar.addView(barBtn(L.t("复制", "Copy"), Ui.INK, new View.OnClickListener() {
            public void onClick(View v) { doClip(false); }
        }));
        bar.addView(barBtn(L.t("移动", "Move"), Ui.INK, new View.OnClickListener() {
            public void onClick(View v) { doClip(true); }
        }));
        btnRename = barBtn(L.t("重命名", "Rename"), Ui.INK, new View.OnClickListener() {
            public void onClick(View v) { doRename(); }
        });
        bar.addView(btnRename);
        bar.addView(barBtn(L.t("分享", "Share"), Ui.INK, new View.OnClickListener() {
            public void onClick(View v) { doShare(); }
        }));
        bar.addView(barBtn(L.t("删除", "Delete"), Ui.DANGER, new View.OnClickListener() {
            public void onClick(View v) { doDelete(); }
        }));
        bar.addView(barBtn(L.t("更多", "More"), Ui.SUB, new View.OnClickListener() {
            public void onClick(View v) { showMore(v); }
        }));

        wrap.addView(bar);
        return wrap;
    }

    /**
     * 剪贴板条。复制/剪切之后从底下浮出来，在任何目录都看得见，
     * 比藏进菜单里强 —— 不然复制完了不知道该去哪按粘贴。
     */
    private LinearLayout makePasteBar() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackgroundColor(Ui.ACCENT_BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));

        pasteInfo = new TextView(this);
        pasteInfo.setTextSize(13f);
        pasteInfo.setTextColor(Ui.ACCENT);
        pasteInfo.setSingleLine(true);
        pasteInfo.setEllipsize(TextUtils.TruncateAt.END);
        pasteInfo.setLayoutParams(new LinearLayout.LayoutParams(0, WC, 1f));
        bar.addView(pasteInfo);

        TextView go = new TextView(this);
        go.setText(L.t("粘贴到此处", "Paste here"));
        go.setTextSize(13f);
        go.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        go.setTextColor(Ui.ACCENT);
        go.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { doPaste(); }
        });
        bar.addView(go);

        TextView x = new TextView(this);
        x.setText("×");
        x.setTextSize(18f);
        x.setTextColor(Ui.SUB);
        x.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 8));
        x.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { clip.clear(); refreshPasteBar(); }
        });
        bar.addView(x);

        wrap.addView(bar);
        return wrap;
    }

    private void refreshPasteBar() {
        if (pasteBar == null) return;
        if (clip.isEmpty() || selecting) {
            pasteBar.setVisibility(View.GONE);
            return;
        }
        pasteBar.setVisibility(View.VISIBLE);
        pasteInfo.setText(clipCut
                ? L.t("待移动 " + clip.size() + " 项", "Moving " + clip.size() + " items")
                : L.t("已复制 " + clip.size() + " 项", "Copied " + clip.size() + " items"));
    }

    // ---------------------------------------------------------------- 存储卷（内部存储 / SD 卡）

    /**
     * 卷入口行。只在存储卷的根上出现：在内部存储根时列出手里的 SD 卡，
     * 在 SD 卡根时列出内部存储（多张卡彼此也列）。别的目录、搜索里、多选里、分类里都不显示。
     *
     * 1.8.3 之前只认内部存储这一个根，卡插着也进不去；现在从根上这一行切过去。
     */
    private void refreshVolBox() {
        if (volBox == null) return;
        volBox.removeAllViews();
        boolean atRoot = cur != null && !inSearch && !selecting && catType < 0
                && Volumes.isRoot(cur);
        if (!atRoot) { volBox.setVisibility(View.GONE); return; }
        ArrayList<File> others = new ArrayList<File>();
        String cp = cur.getAbsolutePath();
        String ip = Environment.getExternalStorageDirectory().getAbsolutePath();
        if (!cp.equals(ip)) others.add(new File(ip));
        others.addAll(Volumes.external(this));
        int added = 0;
        for (int i = 0; i < others.size(); i++) {
            File v = others.get(i);
            if (v.getAbsolutePath().equals(cp)) continue;
            if (added > 0) volBox.addView(hairline());
            volBox.addView(makeVolRow(v));
            added++;
        }
        if (added == 0) { volBox.setVisibility(View.GONE); return; }
        volBox.addView(hairline());
        volBox.setVisibility(View.VISIBLE);
    }

    /** 卷入口的一行：图标 + 卷名 + 一句说明 + ›。点一下切到那个卷的根。 */
    private View makeVolRow(final File vol) {
        final boolean ext = Volumes.isExternalRoot(vol);
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackgroundColor(Ui.BG2);
        r.setPadding(Ui.dp(this, 16), Ui.dp(this, 11), Ui.dp(this, 16), Ui.dp(this, 11));
        r.setMinimumHeight(Ui.dp(this, 64));

        ImageView ic = new ImageView(this);
        int isz = Ui.dp(this, 40);
        ic.setLayoutParams(new LinearLayout.LayoutParams(isz, isz));
        ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ic.setImageBitmap(Ui.icon(this, ext ? "SD" : "storage", true));
        r.addView(ic);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WC, 1f);
        clp.leftMargin = Ui.dp(this, 14);
        col.setLayoutParams(clp);

        TextView name = new TextView(this);
        name.setText(ext ? L.t("SD 卡", "SD card") : L.t("内部存储", "Internal storage"));
        name.setTextSize(16f);
        name.setTextColor(Ui.INK);
        name.setSingleLine(true);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(name);

        TextView meta = new TextView(this);
        meta.setText(ext
                ? vol.getName() + L.t(" · 点这里看存储卡里的文件", " · tap to browse the card")
                : L.t("点这里回到内部存储", "tap to go back to internal storage"));
        meta.setTextSize(12f);
        meta.setTextColor(Ui.SUB);
        meta.setSingleLine(true);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(WC, WC);
        mlp.topMargin = Ui.dp(this, 3);
        meta.setLayoutParams(mlp);
        col.addView(meta);
        r.addView(col);

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(18f);
        arrow.setTextColor(Ui.DIM);
        r.addView(arrow);

        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!vol.isDirectory() || !vol.canRead()) {
                    toast(L.t("这个存储卡现在读不了，检查一下有没有插好",
                            "That card cannot be read right now — check that it is seated"));
                    refreshVolBox();
                    return;
                }
                open(vol);
            }
        });
        return r;
    }

    /** 「全部存储」搜索以当前所在的卷为界：在 SD 卡里就搜整张卡，否则搜内部存储。 */
    private File searchRoot() {
        File r = cur == null ? null : Volumes.rootOf(cur);
        return r != null ? r : Environment.getExternalStorageDirectory();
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
        // 离开前把这一屏停在哪儿记下来，回来时按原样还原
        rememberScroll();
        // 回到上一层时，把刚离开的那个子目录滚到可见处——不然列表一重排就跳回开头
        pendingFocus = null;
        if (cur != null && d.equals(cur.getParentFile())) pendingFocus = cur.getName();
        else if (pendingShow != null) pendingFocus = pendingShow;   // 外部点名要定位的那一项
        pendingShow = null;
        cur = d;
        lastCount = -1;
        // 每个目录自己一套排序：进目录先读它的，没设过的沿用上次用的那套
        loadSortFor(d);
        pushHist(d.getAbsolutePath());
        exitSelect();
        if (tabs != null) {
            tabs.setCurrent(d.getAbsolutePath());
            tabs.save(this);
            refreshTabs();
        }
        updateHeader();
        load();
    }

    /** 记下当前列表的滚动位置。换目录、切标签、开搜索之前都先调一次。 */
    private void rememberScroll() {
        if (cur == null || list == null || inSearch) return;
        int first = list.getFirstVisiblePosition();
        View v0 = list.getChildAt(0);
        scrollAt.put(cur.getAbsolutePath(), new int[]{first, v0 == null ? 0 : v0.getTop()});
    }

    /**
     * 列表填好之后把位置摆回去：优先「刚从哪个子目录退回来」，其次「上次停在这一屏的哪儿」。
     * 都没有就保持顶部，跟以前一样。
     */
    private void restoreScroll(File d) {
        if (list == null || adapter == null || d == null) return;
        if (pendingFocus != null) {
            String want = pendingFocus;
            pendingFocus = null;
            for (int i = 0; i < items.size(); i++) {
                if (want.equals(items.get(i).name)) {
                    // 往上留一行，能看出它的上下文
                    list.setSelection(Math.max(0, i - 1));
                    return;
                }
            }
        }
        int[] p = scrollAt.get(d.getAbsolutePath());
        if (p != null) list.setSelectionFromTop(p[0], p[1]);
    }

    /** 当前这层是不是已经到顶了：卷根目录，或者上级是 /storage 这种系统目录。 */
    private boolean atTop() {
        return isStorageTop(cur);
    }

    static boolean isStorageTop(File d) {
        if (d == null) return true;
        String p = d.getAbsolutePath();
        if (p.equals("/") || p.equals("/storage") || p.equals("/storage/emulated")) return true;
        File par = d.getParentFile();
        if (par == null) return true;
        String pp = par.getAbsolutePath();
        return pp.equals("/") || pp.equals("/storage") || pp.equals("/storage/emulated");
    }

    private void updateHeader() {
        refreshVolBox();
        if (catType >= 0) {
            String t = L.t(CAT_ZH[catType], CAT_EN[catType]);
            if (lastCount >= 0) t = t + " · " + lastCount + L.t(" 项", " items");
            tvTitle.setText(t);
            btnBack.setVisibility(View.VISIBLE);
            crumbScroll.setVisibility(View.GONE);
            tvCrumb.setVisibility(View.VISIBLE);
            tvCrumb.setText(L.t("按类型看，不是按文件夹", "Grouped by type, not by folder"));
            return;
        }
        if (cur == null) return;
        String n;
        if (Volumes.isRoot(cur)) {
            n = Volumes.label(cur);
        } else {
            n = cur.getName();
            if (n.length() == 0) n = cur.getAbsolutePath();
            if ("0".equals(n)) n = L.t("内部存储", "Internal storage");
        }
        tvTitle.setText(n);
        // 到卷根就没有「上一层」了。这里不留一个能点退出的箭头——
        // 退应用交给系统回退键，跟大多数文件管理器一致，也不怕误触。
        btnBack.setVisibility(atTop() ? View.INVISIBLE : View.VISIBLE);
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
        final TextView count = new TextView(this);
        if (lastCount >= 0) {
            count.setText(L.t("· " + lastCount + " 项", "· " + lastCount + " items"));
            count.setTextSize(11f);
            count.setTextColor(Ui.DIM);
            count.setSingleLine(true);
            count.setPadding(Ui.dp(this, 2), Ui.dp(this, 3), Ui.dp(this, 4), Ui.dp(this, 3));
            crumbRow.addView(count);
        }
        // 路径长了默认贴右，先看到的是当前目录。
        // 要是连「内部存储 › …」都被挤掉半个字，先把「· N 项」去掉，字号一个都不缩。
        crumbScroll.post(new Runnable() {
            public void run() {
                if (count.getParent() != null && crumbRow.getWidth() > crumbScroll.getWidth()) {
                    crumbRow.removeView(count);
                }
                crumbScroll.fullScroll(View.FOCUS_RIGHT);
            }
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
        File root = Volumes.rootOf(d);
        if (root == null) root = new File("/");
        File f = d;
        while (f != null) {
            out.add(0, f);
            if (f.equals(root)) break;
            f = f.getParentFile();
        }
        return out;
    }

    private String labelOf(File f) {
        if (Volumes.isRoot(f)) return Volumes.label(f);
        String n = f.getName();
        return n.length() == 0 ? "/" : n;
    }

    private String prettyPath(File f) {
        String p = f.getAbsolutePath();
        String root = Environment.getExternalStorageDirectory().getAbsolutePath();
        if (p.startsWith(root)) {
            p = L.t("内部存储", "Internal storage") + p.substring(root.length());
        } else {
            File vr = Volumes.rootOf(f);
            if (vr != null) p = Volumes.label(vr) + p.substring(vr.getAbsolutePath().length());
        }
        return p.replace("/", " › ");
    }

    /** 文件夹里直接有多少项（不进子目录），列表里显示「N 项」；读不了给 -1。 */
    private static int countIn(File d) {
        try {
            String[] ns = d.list();
            return ns == null ? -1 : ns.length;
        } catch (Throwable t) {
            return -1;
        }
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
                                Entry e = new Entry(f);
                                if (e.dir) e.count = countIn(f);
                                out.add(e);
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
                        adapter.setFavs(favSet);
                        empty.setText(L.t("这个文件夹是空的", "This folder is empty"));
                        lastCount = out.size();
                        if (!selecting) rebuildCrumbs();
                        // 等这一帧量完高度再摆位置，否则 setSelectionFromTop 会被后到的布局顶回去
                        ui.post(new Runnable() {
                            public void run() {
                                if (cur != null && cur.equals(d)) restoreScroll(d);
                            }
                        });
                    }
                });
            }
        }).start();
    }

    /** 改完东西以后刷新：分类里就重查那一类，搜索态就重搜，不然重读目录。 */
    private void reload() {
        if (catType >= 0) { loadCat(catType, true); return; }
        if (inSearch) runSearch(lastQuery);
        else { rememberScroll(); load(); }
    }

    // ---------------------------------------------------------------- 分类视图

    private void doCategories() {
        if (inSearch) exitSearch(false);
        if (selecting) exitSelect();
        PopupMenu pm = buildCatMenu(btnMore);
        pm.show();
    }

    /** 只负责把分类菜单建出来（自测也要用，所以不带任何状态副作用）。 */
    private PopupMenu buildCatMenu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        for (int i = 0; i < CAT_ZH.length; i++) {
            pm.getMenu().add(0, 200 + i, i, L.t(CAT_ZH[i], CAT_EN[i]));
        }
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(android.view.MenuItem it) {
                loadCat(it.getItemId() - 200, false);
                return true;
            }
        });
        return pm;
    }

    /**
     * 切到某一类。数据来自系统媒体库（MediaStore），不遍历目录，所以几万张图也快。
     * 列出来的还是真实路径，点开、长按多选、批量删除压缩，走的是同一套代码。
     */
    private void loadCat(final int type, final boolean quiet) {
        if (type < 0 || type >= CAT_ZH.length) return;
        // Android 13 起，媒体库不吃「所有文件访问」那一套，得单独要权限。
        // 图片/视频/音频各一条，文档和下载不用（那两类是直接查表/列目录）。
        if (Build.VERSION.SDK_INT >= 33 && type != CAT_DOC && type != CAT_DL) {
            String p = type == CAT_IMG ? "android.permission.READ_MEDIA_IMAGES"
                    : type == CAT_VID ? "android.permission.READ_MEDIA_VIDEO"
                    : "android.permission.READ_MEDIA_AUDIO";
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                pendingCat = type;
                pendingCatQuiet = quiet;
                requestPermissions(new String[]{p}, REQ_MEDIA);
                return;
            }
        }
        catType = type;
        lastCount = -1;
        items.clear();
        adapter.setData(items);
        updateHeader();
        if (!quiet) {
            toast(L.t("正在找" + CAT_ZH[type] + "…", "Looking for " + CAT_EN[type].toLowerCase() + "…"));
        }
        new Thread(new Runnable() {
            public void run() {
                final ArrayList<Entry> out = new ArrayList<Entry>();
                try {
                    queryCat(type, out);
                } catch (Throwable t) {
                    // 媒体库偶尔会抛 SecurityException / SQLite 异常，空列表比崩掉好
                    android.util.Log.w("Sextant", "分类查询失败：" + t, t);
                }
                ui.post(new Runnable() {
                    public void run() {
                        if (catType != type) return;
                        items.clear();
                        items.addAll(out);
                        adapter.setData(items);
                        adapter.setFavs(favSet);
                        lastCount = out.size();
                        updateHeader();
                    }
                });
            }
        }).start();
    }

    private void queryCat(int type, ArrayList<Entry> out) {
        if (type == CAT_DL) {
            // 下载目录里的东西常常不进媒体库（别人传的文件），直接列目录更全
            File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            File[] fs = dl == null ? null : dl.listFiles();
            if (fs != null) {
                for (int i = 0; i < fs.length; i++) {
                    try {
                        if (fs[i].isDirectory()) continue;
                        if (!showHidden && fs[i].getName().startsWith(".")) continue;
                        out.add(new Entry(fs[i]));
                    } catch (Throwable t) { }
                }
            }
            sortList(out, 2, false);
            return;
        }

        Uri base;
        String sel = null;
        if (type == CAT_IMG) {
            base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        } else if (type == CAT_VID) {
            base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        } else if (type == CAT_AUD) {
            base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        } else {
            base = MediaStore.Files.getContentUri("external");
            // 文档不是一种 media_type，只能按 MIME 认。装不了 Office 也没关系，按类型名匹配
            sel = "media_type=0 AND (mime_type='application/pdf'"
                    + " OR mime_type LIKE 'text/%'"
                    + " OR mime_type LIKE 'application/vnd.openxmlformats%'"
                    + " OR mime_type LIKE 'application/msword%'"
                    + " OR mime_type LIKE 'application/vnd.ms-%'"
                    + " OR mime_type LIKE 'application/epub%'"
                    + " OR mime_type LIKE 'application/rtf%')";
        }

        String[] cols = {MediaStore.MediaColumns.DATA,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.DATE_MODIFIED};
        Cursor c = null;
        try {
            c = getContentResolver().query(base, cols, sel, null,
                    MediaStore.MediaColumns.DATE_MODIFIED + " DESC");
            if (c == null) return;
            int iData = c.getColumnIndex(MediaStore.MediaColumns.DATA);
            int iName = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
            while (c.moveToNext() && out.size() < 2000) {
                String p = iData >= 0 ? c.getString(iData) : null;
                String n = iName >= 0 ? c.getString(iName) : null;
                if (p == null || p.length() == 0) continue;
                File f = new File(p);
                // 媒体库里可能留着已经删掉、或者还在 .trashed 里的记录
                if (!f.isFile()) continue;
                if (!showHidden && n != null && n.startsWith(".")) continue;
                out.add(new Entry(f));
            }
        } finally {
            if (c != null) { try { c.close(); } catch (Throwable ig) { /* 忽略 */ } }
        }
    }

    /** 退出分类，回到原来的目录。 */
    private void exitCat() {
        if (catType < 0) return;
        catType = -1;
        items.clear();
        adapter.setData(items);
        lastCount = -1;
        empty.setText(L.t("这个文件夹是空的", "This folder is empty"));
        updateHeader();
        load();
    }

    // ---------------------------------------------------------------- 搜索

    private void enterSearch() {
        if (cur == null) return;
        if (selecting) exitSelect();   // 别让多选和搜索叠在一起
        rememberScroll();              // 搜完退出来还停在原来那一屏
        inSearch = true;
        refreshVolBox();
        normalGroup.setVisibility(View.GONE);
        searchGroup.setVisibility(View.VISIBLE);
        searchStatus.setVisibility(View.VISIBLE);
        syncScope();
        searchStatus.setText(searchAll
                ? L.t("输入关键词，在整个存储里找，可能要久一点", "Type to search all storage — may take a moment")
                : L.t("输入关键词，在当前文件夹里连子文件夹一起找", "Type to search this folder and its subfolders"));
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

    /** 搜索范围胶囊上的字，跟着 searchAll 走。 */
    private void syncScope() {
        if (searchScope == null) return;
        searchScope.setText(searchAll ? L.t("全部存储", "All") : L.t("当前", "Here"));
        searchEdit.setHint(searchAll
                ? L.t("搜索整个存储", "Search all storage")
                : L.t("搜索当前文件夹", "Search this folder"));
    }

    private void changeStatus() {
        if (!inSearch) return;
        if (lastQuery.length() > 0) return;
        searchStatus.setText(searchAll
                ? L.t("输入关键词，在整个存储里找，可能要久一点", "Type to search all storage — may take a moment")
                : L.t("输入关键词，在当前文件夹里连子文件夹一起找", "Type to search this folder and its subfolders"));
    }

    private void runSearch(final String q) {
        if (!inSearch) return;
        if (q.length() == 0) {
            changeStatus();
            load();
            return;
        }
        final int gen = ++searchGen;
        final File base = searchAll ? searchRoot() : cur;
        searchBase = base;
        walkLimit = searchAll ? 900 : 400;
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
                        adapter.setFavs(favSet);
                        empty.setText(L.t("没有匹配的文件", "No matching files"));
                        lastCount = -1;
                        searchStatus.setText(out.isEmpty()
                                ? L.t("没有匹配的文件", "No matching files")
                                : L.t("找到 " + out.size() + " 项", out.size() + " found")
                                  + (out.size() >= walkLimit
                                     ? L.t("（只列前 " + walkLimit + " 项，再精确一点）",
                                           " (first " + walkLimit + " shown, try a narrower word)") : ""));
                    }
                });
            }
        }).start();
    }

    /** 递归找名字里含关键词的项。限深限数，别把整个盘扫穿。 */
    private void walk(File d, String q, ArrayList<Entry> out, boolean hid, int depth) {
        if (out.size() >= walkLimit || depth > 16) return;
        File[] fs;
        try {
            fs = d.listFiles();
        } catch (Throwable t) {
            return;
        }
        if (fs == null) return;
        for (File f : fs) {
            if (out.size() >= walkLimit) return;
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
        if (parent == null || searchBase == null) return "";
        String base = searchBase.getAbsolutePath();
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
        // 图片和纯文本先用自己的查看器：点开一张照片不用跳出应用
        if (ViewerActivity.open(this, f)) return;
        String ext = Ui.extOf(f.getName()).toLowerCase(java.util.Locale.US);
        if ("zip".equals(ext) || "rar".equals(ext) || Tar.isTar(f.getName())) {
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
        refreshPasteBar();
        refreshVolBox();
    }

    private void exitSelect() {
        selecting = false;
        sel.clear();
        if (bottomBar != null) bottomBar.setVisibility(View.GONE);
        if (btnSort != null) btnSort.setVisibility(View.VISIBLE);
        if (adapter != null) adapter.setSelection(sel, false);
        if (cur != null) updateHeader();
        refreshPasteBar();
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
    }

    // ---------------------------------------------------------------- 复制 / 移动

    private void doClip(boolean cut) {
        if (sel.isEmpty()) return;
        clip.clear();
        clip.addAll(sel);
        clipCut = cut;
        exitSelect();
        refreshPasteBar();
        toast(cut ? L.t("已剪下 " + clip.size() + " 项", "Cut " + clip.size() + " items")
                : L.t("已复制 " + clip.size() + " 项", "Copied " + clip.size() + " items"));
    }

    private void doPaste() {
        if (cur == null || clip.isEmpty()) return;
        final ArrayList<File> srcs = new ArrayList<File>();
        for (String p : clip) {
            File f = new File(p);
            if (f.exists()) srcs.add(f);
        }
        if (srcs.isEmpty()) {
            clip.clear();
            refreshPasteBar();
            toast(L.t("原来的东西已经不在了", "The originals are gone"));
            return;
        }
        if (Ops.destInsideSources(srcs, cur)) {
            toast(L.t("不能把文件夹放进它自己里面", "Can't put a folder inside itself"));
            return;
        }
        final boolean cut = clipCut;
        ArrayList<File> cf = Ops.conflicts(srcs, cur);
        if (cf.isEmpty()) runPaste(srcs, cut, Ops.KEEP_BOTH);
        else askConflict(cf.size(), srcs, cut);
    }

    /** 同名时不替用户做主：三选一，选完再动手。 */
    private void askConflict(int n, final ArrayList<File> srcs, final boolean cut) {
        Ui.dlg(this)
                .setTitle(L.t("有 " + n + " 项重名", n + " items already exist"))
                .setItems(new String[]{
                        L.t("两份都留，新的自动改名", "Keep both, rename the new ones"),
                        L.t("覆盖原来的", "Replace the existing ones"),
                        L.t("跳过重名的那几项", "Skip those items")},
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                runPaste(srcs, cut, w == 0 ? Ops.KEEP_BOTH
                                        : (w == 1 ? Ops.OVERWRITE : Ops.SKIP));
                            }
                        })
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .show();
    }

    private void runPaste(final ArrayList<File> srcs, final boolean cut, final int mode) {
        final File dest = cur;
        final boolean[] stop = {false};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 14), p, Ui.dp(this, 6));

        final TextView msg = new TextView(this);
        msg.setTextSize(13f);
        msg.setTextColor(Ui.SUB);
        msg.setSingleLine(true);
        msg.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        msg.setText(L.t("准备中…", "Preparing…"));
        box.addView(msg);

        final ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(1000);
        pb.setProgress(0);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(MP, WC);
        plp.topMargin = Ui.dp(this, 10);
        pb.setLayoutParams(plp);
        box.addView(pb);

        final AlertDialog dlg = Ui.dlg(this)
                .setTitle(cut ? L.t("移动中", "Moving") : L.t("复制中", "Copying"))
                .setView(box)
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .create();
        dlg.setCancelable(false);
        dlg.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface d) {
                dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                stop[0] = true;
                                msg.setText(L.t("正在收尾…", "Finishing…"));
                            }
                        });
            }
        });
        dlg.show();

        new Thread(new Runnable() {
            public void run() {
                final int[] r = Ops.run(srcs, dest, cut, mode, new Ops.Cb() {
                    public boolean tick(String name, long done, long total) {
                        if (stop[0]) return false;
                        final int pct = (int) (done * 1000 / Math.max(1, total));
                        ui.post(new Runnable() {
                            public void run() {
                                pb.setProgress(pct);
                                msg.setText(name);
                            }
                        });
                        return true;
                    }
                });
                ui.post(new Runnable() {
                    public void run() {
                        try { dlg.dismiss(); } catch (Throwable t) {}
                        if (cut) {
                            clip.clear();
                            clipCut = false;
                            refreshPasteBar();
                        }
                        // 用户中途换了目录，就别拿旧结果去刷新的列表
                        boolean same = cur != null && cur.equals(dest);
                        String t;
                        if (stop[0]) t = L.t("已取消，完成 " + r[0] + " 项", "Cancelled after " + r[0]);
                        else if (r[2] > 0) t = L.t("完成 " + r[0] + " 项，" + r[2] + " 项失败",
                                r[0] + " done, " + r[2] + " failed");
                        else if (r[1] > 0) t = L.t("完成 " + r[0] + " 项，跳过 " + r[1] + " 项",
                                r[0] + " done, " + r[1] + " skipped");
                        else t = L.t("完成 " + r[0] + " 项", r[0] + " done");
                        toast(t);
                        if (same) reload();
                        else updateHeader();
                    }
                });
            }
        }).start();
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
        final AlertDialog dlg = Ui.dlg(this)
                .setTitle(L.t("删除 " + paths.size() + " 项", "Delete " + paths.size() + " items"))
                .setMessage(L.t("会先放进回收站，" + Trash.KEEP_DAYS + " 天之内都能还原。要一次删干净，"
                                + "去「更多 → 彻底删除」。",
                        "Moved to the recycle bin — restorable for " + Trash.KEEP_DAYS + " days. "
                                + "For a permanent delete use More → Delete forever."))
                .setPositiveButton(L.t("删除", "Delete"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { runTrash(paths); }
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

    /** 不经过回收站，直接抹掉。这是唯一一处真的删，所以确认话要说重一点。 */
    private void doDeleteForever() {
        if (sel.isEmpty()) return;
        final ArrayList<String> paths = new ArrayList<String>(sel);
        final AlertDialog d = Ui.dlg(this)
                .setTitle(L.t("彻底删除 " + paths.size() + " 项", "Delete " + paths.size() + " forever"))
                .setMessage(L.t("不进回收站，删掉就找不回来了。", "Skips the recycle bin. Gone for good."))
                .setPositiveButton(L.t("彻底删除", "Delete forever"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dlg, int w) { runDeleteNow(paths); }
                })
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface x) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Ui.DANGER);
            }
        });
        d.show();
    }

    /** 常规删除：搬进回收站，能还原。 */
    private void runTrash(final ArrayList<String> paths) {
        toast(L.t("正在移入回收站…", "Moving to recycle bin…"));
        new Thread(new Runnable() {
            public void run() {
                final int n = Trash.moveIn(paths);
                ui.post(new Runnable() {
                    public void run() {
                        toast(L.t("已移入回收站 " + n + " 项", "Moved " + n + " to recycle bin"));
                        exitSelect();
                        reload();
                    }
                });
            }
        }).start();
    }

    /** 用户明确要彻底删：不问第二遍，走了就不再回来。 */
    private void runDeleteNow(final ArrayList<String> paths) {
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

        Ui.dlg(this)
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

    // ---------------------------------------------------------------- 外观 / 收藏 / 回收站

    private void doTheme() {
        final String[] names = {Ui.themeName(Ui.THEME_AUTO),
                Ui.themeName(Ui.THEME_LIGHT), Ui.themeName(Ui.THEME_DARK)};
        Ui.dlg(this)
                .setTitle(L.t("外观", "Theme"))
                .setSingleChoiceItems(names, Ui.themeMode, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        d.dismiss();
                        if (w == Ui.themeMode) return;
                        Ui.setThemeMode(MainActivity.this, w);
                        restart();
                    }
                })
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .show();
    }

    /** 带当前目录重开一次界面。切语言、切主题都走这条路。 */
    private void restart() {
        Intent i = new Intent(this, MainActivity.class);
        if (cur != null) i.putExtra("dir", cur.getAbsolutePath());
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        finish();
        startActivity(i);
        overridePendingTransition(0, 0);
    }

    private void doFavToggle() {
        if (cur == null) return;
        boolean on = Fav.toggle(this, cur.getAbsolutePath());
        loadFavs();
        toast(on ? L.t("已收藏这个文件夹", "Added to favorites")
                : L.t("已取消收藏", "Removed from favorites"));
    }

    /** 把收藏列表读进内存，顺手让列表重画星标。收藏改动之后都要调一次。 */
    private void loadFavs() {
        favSet.clear();
        favSet.addAll(Fav.load(this));
        if (adapter != null) {
            adapter.setFavs(favSet);
            adapter.notifyDataSetChanged();
        }
    }

    /** 选中的这些是不是都已在收藏夹里，决定菜单显示「收藏」还是「移出」。 */
    private boolean allSelFav() {
        if (sel.isEmpty()) return false;
        for (String p : sel) if (!favSet.contains(p)) return false;
        return true;
    }

    /** 长按多选之后收藏：文件、文件夹一起收，已经全在里面就整体移出。 */
    private void doFavSelected() {
        if (sel.isEmpty()) return;
        boolean all = allSelFav();
        int n = sel.size();
        for (String p : sel) {
            if (all) Fav.remove(this, p);
            else Fav.add(this, p);
        }
        loadFavs();
        exitSelect();
        toast(all ? L.t("已移出收藏夹 · " + n + " 项", "Removed " + n)
                : L.t("已收藏 · " + n + " 项", "Added " + n + " to favorites"));
    }

    private void doFavList() {
        final ArrayList<String> fs = Fav.load(this);
        if (fs.isEmpty()) {
            toast(L.t("还没收藏过东西。长按一个文件或文件夹，右上角菜单里选「收藏到收藏夹」。",
                    "Nothing saved yet. Long-press a file or folder and pick 'Add to favorites'."));
            return;
        }
        final String[] rows = new String[fs.size()];
        for (int i = 0; i < fs.size(); i++) {
            File f = new File(fs.get(i));
            String name = f.getName();
            if (name.length() == 0) name = f.getAbsolutePath();
            File par = f.getParentFile();
            // 只写上一级目录名：整条路径会折成两行，把弹窗撑得很难看
            rows[i] = "★  " + name + "   ·   " + (par == null ? "" : labelOf(par));
        }
        AlertDialog d = Ui.dlg(this)
                .setTitle(L.t("收藏夹", "Favorites"))
                .setItems(rows, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dd, int w) {
                        File f = new File(fs.get(w));
                        if (!f.exists()) {
                            toast(L.t("这一项不在了，已帮你移出收藏夹",
                                    "That item is gone — removed from favorites"));
                            Fav.remove(MainActivity.this, fs.get(w));
                            loadFavs();
                            return;
                        }
                        if (f.isDirectory()) open(f);
                        else openFile(f);
                    }
                })
                .setPositiveButton(L.t("删除某项", "Remove one"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dd, int w) { removeFav(fs); }
                })
                .setNegativeButton(L.t("关闭", "Close"), null)
                .create();
        d.show();
    }

    private void removeFav(final ArrayList<String> fs) {
        final String[] rows = new String[fs.size()];
        for (int i = 0; i < fs.size(); i++) {
            File f = new File(fs.get(i));
            String name = f.getName();
            rows[i] = (name.length() == 0 ? fs.get(i) : name) + "   ·   " + fs.get(i);
        }
        Ui.dlg(this)
                .setTitle(L.t("删掉哪一项", "Remove which one"))
                .setItems(rows, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        Fav.remove(MainActivity.this, fs.get(w));
                        loadFavs();
                        toast(L.t("已移出收藏夹", "Removed"));
                    }
                })
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .show();
    }

    private void openTrash() {
        startActivity(new Intent(this, TrashActivity.class));
    }

    // ---------------------------------------------------------------- 批量改名 / 压缩 / 打开方式

    /** 规则里可用的三个占位符：{name} 原名、{n} 序号、{ext} 扩展名。 */
    private String expand(String pattern, String name, int idx) {
        String base = name, ext = "";
        int i = name.lastIndexOf('.');
        if (i > 0) {
            base = name.substring(0, i);
            ext = name.substring(i);
        }
        return pattern.replace("{name}", base)
                .replace("{n}", String.valueOf(idx))
                .replace("{ext}", ext);
    }

    private String cleanName(String s) {
        return s.replace('/', '_').replace('\\', '_').replace(':', '_')
                .replace('*', '_').replace('?', '_').replace('"', '_')
                .replace('<', '_').replace('>', '_').replace('|', '_').trim();
    }

    private void doBatchRename() {
        if (sel.isEmpty()) return;
        final ArrayList<File> list = new ArrayList<File>();
        for (String p : sel) list.add(new File(p));
        // 按名字排，序号才不会因为选择顺序不同而乱跳
        Collections.sort(list, new Comparator<File>() {
            public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 6), p, 0);

        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setText("{name}{ext}");
        et.setTextSize(16f);
        et.setTextColor(Ui.INK);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Ui.FIELD);
        gd.setCornerRadius(Ui.dp(this, 9));
        et.setBackground(gd);
        int eh = Ui.dp(this, 11), ev = Ui.dp(this, 9);
        et.setPadding(eh, ev, eh, ev);
        box.addView(et, new LinearLayout.LayoutParams(MP, WC));

        TextView hint = new TextView(this);
        hint.setTextSize(12f);
        hint.setTextColor(Ui.DIM);
        hint.setPadding(0, Ui.dp(this, 8), 0, 0);
        hint.setText(L.t("{name} 原名，{n} 序号，{ext} 扩展名。规则里不写 {ext} 就等于把扩展名去掉。例如 旅行_{n}{ext}",
                "{name} original, {n} number, {ext} extension. Leave {ext} out and the extension goes too. e.g. Trip_{n}{ext}"));
        box.addView(hint);

        final TextView prev = new TextView(this);
        prev.setTextSize(12f);
        prev.setTextColor(Ui.SUB);
        prev.setPadding(0, Ui.dp(this, 10), 0, 0);
        box.addView(prev);

        final Runnable upd = new Runnable() {
            public void run() {
                String pat = et.getText().toString();
                if (pat.trim().length() == 0) pat = "{name}{ext}";
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Math.min(3, list.size()); i++) {
                    if (i > 0) sb.append('\n');
                    sb.append("· ").append(expand(pat, list.get(i).getName(), i + 1));
                }
                if (list.size() > 3) {
                    sb.append('\n').append(L.t("… 共 " + list.size() + " 项", "… " + list.size() + " in total"));
                }
                prev.setText(sb.toString());
            }
        };
        et.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { upd.run(); }
        });
        upd.run();

        Ui.dlg(this)
                .setTitle(L.t("重命名 " + list.size() + " 项", "Rename " + list.size() + " items"))
                .setView(box)
                .setPositiveButton(L.t("改名", "Rename"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        runBatchRename(list, et.getText().toString());
                    }
                })
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .show();
    }

    private void runBatchRename(final ArrayList<File> list, String pattern) {
        final String pat = pattern.trim().length() == 0 ? "{name}{ext}" : pattern.trim();
        toast(L.t("正在改名…", "Renaming…"));
        new Thread(new Runnable() {
            public void run() {
                int ok = 0, same = 0, bad = 0;
                for (int i = 0; i < list.size(); i++) {
                    File f = list.get(i);
                    if (!f.exists()) { bad++; continue; }
                    String nn = cleanName(expand(pat, f.getName(), i + 1));
                    if (nn.length() == 0) { bad++; continue; }
                    if (nn.equals(f.getName())) { same++; continue; }
                    File dst = new File(f.getParentFile(), nn);
                    if (dst.exists()) dst = FileOp.uniq(f.getParentFile(), nn);
                    if (f.renameTo(dst)) ok++; else bad++;
                }
                final int a = ok, b = bad;
                ui.post(new Runnable() {
                    public void run() {
                        String t = L.t("改好 " + a + " 项", "Renamed " + a);
                        if (b > 0) t += L.t("，" + b + " 项没改成", ", " + b + " failed");
                        toast(t);
                        exitSelect();
                        reload();
                    }
                });
            }
        }).start();
    }

    private void doZip() {
        if (sel.isEmpty() || cur == null) return;
        String def;
        if (sel.size() == 1) {
            def = new File(sel.iterator().next()).getName() + ".zip";
        } else {
            def = (cur.getName().length() > 0 ? cur.getName() : "archive") + ".zip";
        }
        prompt(L.t("压缩成 ZIP", "Compress to ZIP"), def, 1, new Once() {
            public void on(String v) {
                String name = v.trim();
                if (name.length() == 0) return;
                if (!name.toLowerCase(Locale.US).endsWith(".zip")) name = name + ".zip";
                File out = new File(cur, name);
                if (out.exists()) {
                    toast(L.t("已经有这个名字了", "That name is already taken"));
                    return;
                }
                runZip(out);
            }
        });
    }

    private void runZip(final File out) {
        final ArrayList<File> srcs = new ArrayList<File>();
        for (String p : sel) srcs.add(new File(p));
        final boolean[] stop = {false};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 14), p, Ui.dp(this, 6));
        final TextView msg = new TextView(this);
        msg.setTextSize(13f);
        msg.setTextColor(Ui.SUB);
        msg.setSingleLine(true);
        msg.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        msg.setText(L.t("准备中…", "Preparing…"));
        box.addView(msg);
        final ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(1000);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(MP, WC);
        plp.topMargin = Ui.dp(this, 10);
        box.addView(pb, plp);

        final AlertDialog dlg = Ui.dlg(this)
                .setTitle(L.t("压缩中", "Compressing"))
                .setView(box)
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .create();
        dlg.setCancelable(false);
        dlg.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface d) {
                dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(
                        new View.OnClickListener() {
                            public void onClick(View v) { stop[0] = true; }
                        });
            }
        });
        dlg.show();

        new Thread(new Runnable() {
            public void run() {
                final int n = Ops.zip(srcs, out, new Ops.Cb() {
                    public boolean tick(String name, long done, long total) {
                        if (stop[0]) return false;
                        final int pct = (int) (done * 1000 / Math.max(1, total));
                        ui.post(new Runnable() {
                            public void run() {
                                pb.setProgress(pct);
                                msg.setText(name);
                            }
                        });
                        return true;
                    }
                });
                ui.post(new Runnable() {
                    public void run() {
                        try { dlg.dismiss(); } catch (Throwable t) {}
                        if (n < 0) {
                            toast(L.t("压缩没做完，文件已经删掉了", "Compression didn't finish, file removed"));
                            if (out.exists()) out.delete();
                        } else {
                            toast(L.t("已压好 " + out.getName() + "，" + Ui.size(out.length()),
                                    "Saved " + out.getName() + ", " + Ui.size(out.length())));
                        }
                        exitSelect();
                        reload();
                    }
                });
            }
        }).start();
    }

    /**
     * 把当前选中的文件递进自家程序。
     *
     * 送完就退出多选：用户本来就是要拿着这些文件去听、去转写、去发到电脑，
     * 留着一排勾选框没有意义。
     * 启动失败（对方被卸载、被停用、或者 Activity 名变了）要说一句，不能点了没动静。
     */
    private void sendToOwn(int idx) {
        if (idx < 0 || idx >= LanlanApps.ALL.length) return;
        LanlanApps.App a = LanlanApps.ALL[idx];
        ArrayList<File> files = pickedFiles();
        if (files.isEmpty()) return;
        if (files.size() > 1 && !a.takesMany()) return;
        if (LanlanApps.send(this, a, files)) {
            exitSelect();
        } else {
            toast(L.t("没能启动" + a.cn + "，可能是被停用了", "Couldn't start " + a.en));
        }
    }

    /**
     * 当前选中的、确实是文件的那些。
     *
     * 目录不能往别的程序里送（对方接的是文件流）；顺序按路径排一下，
     * 一批连拍照片发出去时电脑那边收到的次序才是按文件名来的。
     */
    private ArrayList<File> pickedFiles() {
        ArrayList<File> out = new ArrayList<File>();
        for (String p : sel) {
            File f = new File(p);
            if (f.isFile()) out.add(f);
        }
        Collections.sort(out, new Comparator<File>() {
            public int compare(File a, File b) {
                return a.getAbsolutePath().compareToIgnoreCase(b.getAbsolutePath());
            }
        });
        return out;
    }

    /** 自家软件的包名前缀，判断时用。 */
    private boolean isMine(String pkg) {
        return pkg.endsWith(".sextant") || pkg.startsWith("com.lanlan.") || pkg.startsWith("cn.lanlan.");
    }

    /**
     * 「用其他应用打开」。系统默认的打开方式是个隐式 chooser，看不出谁是谁；
     * 这里把能处理这个文件的应用列出来，自家的排最前 —— 长按一个 m4a 就能直接送进夜车厢。
     */
    private void doOpenWith() {
        if (sel.size() != 1) return;
        final File f = new File(sel.iterator().next());
        if (f.isDirectory()) {
            toast(L.t("文件夹没有「打开方式」", "Folders have no 'Open with'"));
            return;
        }
        final Intent base = new Intent(Intent.ACTION_VIEW);
        base.setDataAndType(FileBridge.uriFor(f), FileOp.mime(Ui.extOf(f.getName())));
        base.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        java.util.List<android.content.pm.ResolveInfo> all =
                getPackageManager().queryIntentActivities(base, 0);
        if (all == null || all.isEmpty()) {
            toast(L.t("没有应用能打开这种文件", "No app can open this file"));
            return;
        }
        final ArrayList<android.content.pm.ResolveInfo> rows =
                new ArrayList<android.content.pm.ResolveInfo>(all);
        final PackageManager pm = getPackageManager();
        Collections.sort(rows, new Comparator<android.content.pm.ResolveInfo>() {
            public int compare(android.content.pm.ResolveInfo a, android.content.pm.ResolveInfo b) {
                boolean x = isMine(a.activityInfo.packageName);
                boolean y = isMine(b.activityInfo.packageName);
                if (x != y) return x ? -1 : 1;
                return a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString());
            }
        });

        AppAdapter ad = new AppAdapter(rows, pm);
        Ui.dlg(this)
                .setTitle(L.t("用其他应用打开", "Open with"))
                .setAdapter(ad, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        android.content.pm.ResolveInfo ri = rows.get(w);
                        Intent i = new Intent(Intent.ACTION_VIEW);
                        i.setDataAndType(FileBridge.uriFor(f), FileOp.mime(Ui.extOf(f.getName())));
                        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        i.setClassName(ri.activityInfo.packageName, ri.activityInfo.name);
                        try {
                            startActivity(i);
                        } catch (Throwable t) {
                            toast(L.t("这个应用没能打开它", "That app couldn't open it"));
                        }
                    }
                })
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .show();
    }

    /** 「打开方式」那一列：图标 + 应用名，自家的加一个小标记。 */
    private class AppAdapter extends android.widget.BaseAdapter {
        private final ArrayList<android.content.pm.ResolveInfo> data;
        private final PackageManager pm;

        AppAdapter(ArrayList<android.content.pm.ResolveInfo> d, PackageManager p) {
            data = d;
            pm = p;
        }

        public int getCount() { return data.size(); }
        public Object getItem(int i) { return data.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int pos, View reuse, ViewGroup parent) {
            LinearLayout row;
            ImageView ic;
            TextView tv;
            if (reuse == null) {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                int ph = Ui.dp(MainActivity.this, 20), pv = Ui.dp(MainActivity.this, 10);
                row.setPadding(ph, pv, ph, pv);

                ic = new ImageView(MainActivity.this);
                int sz = Ui.dp(MainActivity.this, 28);
                ic.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
                row.addView(ic);

                tv = new TextView(MainActivity.this);
                tv.setTextSize(15f);
                tv.setTextColor(Ui.INK);
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(0, WC, 1f);
                lp.leftMargin = Ui.dp(MainActivity.this, 14);
                tv.setLayoutParams(lp);
                row.addView(tv);

                row.setTag(new View[]{ic, tv});
            } else {
                row = (LinearLayout) reuse;
                View[] v = (View[]) row.getTag();
                ic = (ImageView) v[0];
                tv = (TextView) v[1];
            }
            android.content.pm.ResolveInfo ri = data.get(pos);
            try {
                ic.setImageDrawable(ri.loadIcon(pm));
            } catch (Throwable t) {
                ic.setImageBitmap(Ui.icon(MainActivity.this, "x.bin", false));
            }
            String label = ri.loadLabel(pm).toString();
            tv.setText(isMine(ri.activityInfo.packageName) ? label + "  ·" : label);
            return row;
        }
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
        if (!menuDryRun) pm.show();
    }

    private void showMore(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        android.view.Menu m = pm.getMenu();
        if (selecting) {
            int o = 0;
            m.add(0, 100, o++, L.t("全选", "Select all"));
            // 「送进自家程序」这几条：拿这份文件去听、去转写、去读，或者直接发到电脑。
            // 选了一个按需列；选了多个只列能整批接的，并在后面标出数量。
            ArrayList<File> picked = pickedFiles();
            for (int i = 0; i < LanlanApps.ALL.length; i++) {
                LanlanApps.App a = LanlanApps.ALL[i];
                boolean ok = picked.size() == 1
                        ? LanlanApps.usable(this, a, picked.get(0).getName())
                        : LanlanApps.usableAll(this, a, picked);
                if (!ok) continue;
                String label = a.action();
                if (a.takesMany() && picked.size() > 1) {
                    label += L.t("（" + picked.size() + " 个）", " (" + picked.size() + ")");
                }
                m.add(0, 40 + i, o++, label);
            }
            m.add(0, 17, o++, L.t("属性", "Info"));
            m.add(0, 18, o++, L.t("批量重命名", "Batch rename"));
            m.add(0, 19, o++, L.t("压缩成 ZIP", "Compress to ZIP"));
            m.add(0, 20, o++, L.t("用其他应用打开", "Open with"));
            m.add(0, 22, o++, L.t("校验和（SHA-256）", "Checksum (SHA-256)"));
            // 长按选中之后，收藏就落在这里——文件和文件夹都能收
            m.add(0, 30, o++, allSelFav()
                    ? L.t("从收藏夹移出", "Remove from favorites")
                    : L.t("收藏到收藏夹", "Add to favorites"));
            m.add(0, 21, o, L.t("彻底删除", "Delete forever"));
        } else {
            int tn = Trash.count();
            // order 必须是非负的连续序号：MenuBuilder 用 order 的位做 category 分组，
            // 传 -1 会让整个菜单构造直接抛 IllegalArgumentException（1.6.0 就这么崩的）
            m.add(0, 24, 0, L.t("分类浏览", "Browse by type"));
            m.add(0, 12, 1, L.t("网络存储", "Network storage"));
            m.add(0, 14, 2, L.t("收藏夹", "Favorites"));
            m.add(0, 31, 3, L.t("历史记录", "History")
                    + (hist.size() > 0 ? " (" + hist.size() + ")" : ""));
            m.add(0, 15, 4, L.t("回收站", "Recycle bin") + (tn > 0 ? " (" + tn + ")" : ""));
            m.add(0, 1, 5, L.t("新建文件夹", "New folder"));
            m.add(0, 7, 6, L.t("刷新", "Refresh"));
            m.add(0, 9, 7, L.t("显示隐藏文件", "Show hidden files")).setCheckable(true).setChecked(showHidden);
            if (cur != null) {
                m.add(0, 16, 8, Fav.has(this, cur.getAbsolutePath())
                        ? L.t("取消收藏这个文件夹", "Unfavorite this folder")
                        : L.t("收藏这个文件夹", "Favorite this folder"));
            }
            m.add(0, 23, 9, L.t("存储分析", "Storage analyzer"));
            m.add(0, 32, 10, L.t("用浏览器看手机", "Open on computer"));
            m.add(0, 13, 11, L.t("外观：", "Theme: ") + Ui.themeName(Ui.themeMode));
            m.add(0, 10, 12, L.t("使用说明", "Help"));
            m.add(0, 11, 13, L.t("免责与许可", "Terms & license"));
            m.add(0, 8, 14, L.t("关于", "About"));
        }
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(android.view.MenuItem it) {
                return onMenu(it.getItemId());
            }
        });
        pm.setGravity(Gravity.END);
        if (!menuDryRun) pm.show();
    }

    private boolean onMenu(int id) {
        // 40..42 是「送进自家程序」那几条，下标对回 LanlanApps.ALL
        if (id >= 40 && id < 40 + LanlanApps.ALL.length) {
            sendToOwn(id - 40);
            return true;
        }
        switch (id) {
            case 1: doMkdir(); break;
            case 2: setSort(0); break;
            case 3: setSort(1); break;
            case 4: setSort(2); break;
            case 5: setSort(3); break;
            case 6: asc = !asc; saveSort(); reload(); break;
            case 7: reload(); break;
            case 8: info(InfoActivity.ABOUT); break;
            case 9: showHidden = !showHidden; reload(); break;
            case 10: info(InfoActivity.HELP); break;
            case 11: info(InfoActivity.LEGAL); break;
            case 12: startActivity(new Intent(this, NetActivity.class)); break;
            case 13: doTheme(); break;
            case 14: doFavList(); break;
            case 15: openTrash(); break;
            case 16: doFavToggle(); break;
            case 17: doProps(); break;
            case 18: doBatchRename(); break;
            case 19: doZip(); break;
            case 20: doOpenWith(); break;
            case 21: doDeleteForever(); break;
            case 22: doChecksum(); break;
            case 23: doAnalyze(); break;
            case 32: doShareWeb(); break;
            case 24: doCategories(); break;
            case 30: doFavSelected(); break;
            case 31: showHist(); break;
            case 100: selectAll(); break;
            default: break;
        }
        return true;
    }

    private void setSort(int m) {
        if (sortMode == m) return;
        sortMode = m;
        saveSort();
        reload();
    }

    // ---------------------------------------------------------------- 浏览历史

    /** 打开过的文件夹，最近的在最前。存本地，最多 40 条，菜单里可以一次清掉。 */
    private static final String PREF_HIST = "hist";
    private static final int HIST_MAX = 40;
    private final ArrayList<String> hist = new ArrayList<String>();

    private void loadHist() {
        hist.clear();
        String raw = prefs().getString(PREF_HIST, "");
        if (raw == null || raw.length() == 0) return;
        for (String s : raw.split("\\n")) {
            if (s.length() > 0) hist.add(s);
        }
    }

    private void saveHist() {
        prefs().edit().putString(PREF_HIST, join(hist, "\n")).apply();
    }

    private static String join(java.util.List<String> a, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.size(); i++) {
            if (i > 0) sb.append(sep);
            sb.append(a.get(i));
        }
        return sb.toString();
    }

    /** 记一条：已经在里面就挪到最前，不重复堆；超过上限砍尾巴。 */
    private void pushHist(String path) {
        if (path == null || path.length() == 0) return;
        hist.remove(path);
        hist.add(0, path);
        while (hist.size() > HIST_MAX) hist.remove(hist.size() - 1);
        saveHist();
        if (getIntent() != null && getIntent().getBooleanExtra("histdbg", false)) {
            android.util.Log.i("SextantHist", "n=" + hist.size() + " top=" + path);
        }
    }

    private void showHist() {
        final ArrayList<String> hs = new ArrayList<String>(hist);
        if (hs.isEmpty()) {
            toast(L.t("还没有浏览记录。进过的文件夹会记在这里，随时可以清掉。",
                    "No history yet. Folders you have opened show up here, removable at any time."));
            return;
        }
        final String[] rows = new String[hs.size()];
        for (int i = 0; i < hs.size(); i++) {
            File f = new File(hs.get(i));
            String name = f.getName();
            if (name.length() == 0) name = f.getAbsolutePath();
            File par = f.getParentFile();
            // 跟收藏夹一样只写上一级目录名，整条路径会把弹窗撑成两行
            rows[i] = name + "   ·   " + (par == null ? "" : labelOf(par));
        }
        AlertDialog d = Ui.dlg(this)
                .setTitle(L.t("历史记录", "History"))
                .setItems(rows, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dd, int w) {
                        File f = new File(hs.get(w));
                        if (!f.isDirectory()) {
                            toast(L.t("这个文件夹已经不在了，已从历史里去掉",
                                    "That folder is gone — removed from history"));
                            hist.remove(hs.get(w));
                            saveHist();
                            return;
                        }
                        open(f);
                    }
                })
                .setPositiveButton(L.t("清除历史", "Clear history"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dd, int w) {
                        hist.clear();
                        saveHist();
                        toast(L.t("历史记录已清空", "History cleared"));
                    }
                })
                .setNegativeButton(L.t("关闭", "Close"), null)
                .create();
        d.show();
    }

    // ---------------------------------------------------------------- 每个目录的排序

    /** 排序偏好存 SharedPreferences：路径 → "模式|正序"。退出应用、重装前都还在。 */
    private static final String PREF_SORT = "sort|";
    private static final String PREF_SORT_DEF = "sortDefault";

    private android.content.SharedPreferences prefs() {
        return getSharedPreferences("sextant", 0);
    }

    /** 进目录时按这个目录自己记住的排序摆列表；没记过的目录沿用上次用的那套。 */
    private void loadSortFor(File d) {
        android.content.SharedPreferences sp = prefs();
        String key = d == null ? null : PREF_SORT + d.getAbsolutePath();
        String v = key == null ? null : sp.getString(key, null);
        String src = "dir";
        if (v == null) {
            v = sp.getString(PREF_SORT_DEF, "0|1");
            src = "default";
        }
        String[] p = v.split("\\|");
        try {
            int m = Integer.parseInt(p[0]);
            sortMode = (m >= 0 && m <= 3) ? m : 0;
            asc = p.length < 2 || "1".equals(p[1]);
        } catch (Throwable e) {
            sortMode = 0;
            asc = true;
        }
        if (getIntent() != null && getIntent().getBooleanExtra("sortdbg", false)) {
            android.util.Log.i("SextantSort", "dir=" + (d == null ? "null" : d.getAbsolutePath())
                    + " mode=" + sortMode + " asc=" + asc + " src=" + src);
        }
    }

    /** 改了排序：这一条记到当前目录名下，同时记成「下次新目录用这套」。 */
    private void saveSort() {
        if (cur == null) return;
        String v = sortMode + "|" + (asc ? "1" : "0");
        android.content.SharedPreferences.Editor e = prefs().edit();
        e.putString(PREF_SORT + cur.getAbsolutePath(), v);
        e.putString(PREF_SORT_DEF, v);
        e.apply();
    }

    private void info(String page) {
        Intent i = new Intent(this, InfoActivity.class);
        i.putExtra(InfoActivity.PAGE, page);
        startActivity(i);
    }

    // ---------------------------------------------------------------- 自测

    /**
     * --ez ztest true 跑一遍新加的那几样：复制、移动、同名冲突、回收站收进与还原、
     * 压缩、批量改名的规则展开。结果只写 logcat，不碰界面。
     * 因为 MIUI 不给 adb 点屏，点了会抛 INJECT_EVENTS，只能让程序自己动。
     */
    private void selfTest() {
        new Thread(new Runnable() {
            public void run() {
                StringBuilder sb = new StringBuilder();
                int bad = 0;
                File base = new File(Environment.getExternalStorageDirectory(), "Download/_st");
                try {
                    FileOp.delete(base);
                    base.mkdirs();
                    File a = new File(base, "src");
                    File b = new File(base, "dst");
                    File c = new File(base, "dst2");
                    b.mkdirs();
                    c.mkdirs();
                    new File(a, "sub").mkdirs();
                    write(a, "one.txt", 1200);
                    write(a, "two.txt", 2400);
                    write(new File(a, "sub"), "three.txt", 3600);

                    // 1. 复制整个目录
                    ArrayList<File> srcs = new ArrayList<File>();
                    srcs.add(a);
                    int[] r = Ops.run(srcs, b, false, Ops.KEEP_BOTH, null);
                    int files = countFiles(b);
                    sb.append("copy ok=").append(r[0]).append(" fail=").append(r[2])
                      .append(" files=").append(files).append('\n');
                    if (r[0] != 1 || files != 3) bad++;

                    // 2. 同名冲突：再拷一次，KEEP_BOTH 应该多出一份 src (1)
                    r = Ops.run(srcs, b, false, Ops.KEEP_BOTH, null);
                    int dup = new File(b, "src (1)").exists() ? 1 : 0;
                    sb.append("conflict keepboth dup=").append(dup)
                      .append(" files=").append(countFiles(b)).append('\n');
                    if (dup != 1) bad++;

                    // 3. 移动单个文件
                    ArrayList<File> one = new ArrayList<File>();
                    one.add(new File(b, "src/two.txt"));
                    r = Ops.run(one, c, true, Ops.KEEP_BOTH, null);
                    boolean moved = new File(c, "two.txt").exists()
                            && !new File(b, "src/two.txt").exists();
                    sb.append("move ok=").append(r[0]).append(" moved=").append(moved).append('\n');
                    if (!moved) bad++;

                    // 4. 删除进回收站，再从回收站还原
                    ArrayList<String> del = new ArrayList<String>();
                    String victim = new File(c, "two.txt").getAbsolutePath();
                    del.add(victim);
                    int n = Trash.moveIn(del);
                    boolean gone = !new File(victim).exists();
                    sb.append("trash in=").append(n).append(" gone=").append(gone).append('\n');
                    if (n != 1 || !gone) bad++;
                    ArrayList<Trash.Item> back = new ArrayList<Trash.Item>();
                    for (Trash.Item it : Trash.list()) {
                        if (it.origin.equals(victim)) back.add(it);
                    }
                    int rn = Trash.restore(back);
                    boolean came = new File(victim).exists();
                    sb.append("trash restore=").append(rn).append(" back=").append(came).append('\n');
                    if (!came) bad++;

                    // 5. 压缩
                    File zip = new File(base, "pack.zip");
                    ArrayList<File> zs = new ArrayList<File>();
                    zs.add(b);
                    int zn = Ops.zip(zs, zip, null);
                    int entries = 0;
                    try {
                        java.util.zip.ZipFile zf = new java.util.zip.ZipFile(zip);
                        entries = zf.size();
                        zf.close();
                    } catch (Throwable t) {}
                    sb.append("zip entries=").append(zn).append('/').append(entries)
                      .append(" size=").append(zip.length()).append('\n');
                    if (zn < 1 || entries < 1) bad++;

                    // 6. 批量改名的规则展开
                    String nm = expand("旅行_{n}{ext}", "photo.jpg", 7);
                    sb.append("expand=").append(nm).append('\n');
                    if (!"旅行_7.jpg".equals(nm)) bad++;

                    // 7. 校验和：同样的字节算出来一样，多一个字节就不一样
                    File hx = new File(base, "h");
                    hx.mkdirs();
                    write(hx, "x1.txt", 20000);
                    write(hx, "x2.txt", 20000);
                    write(hx, "y.txt", 20001);
                    String s1 = Hash.sha256(new File(hx, "x1.txt"));
                    String s2 = Hash.sha256(new File(hx, "x2.txt"));
                    String s3 = Hash.sha256(new File(hx, "y.txt"));
                    sb.append("sha256 len=").append(s1.length())
                      .append(" same=").append(s1.equals(s2))
                      .append(" diff=").append(!s1.equals(s3)).append('\n');
                    if (s1.length() != 64 || !s1.equals(s2) || s1.equals(s3)) bad++;

                    // 8. 重复文件：两份一样、一份不同，只应报出一组两个
                    ArrayList<ArrayList<File>> dg = Scanner.dups(hx,
                            new java.util.concurrent.atomic.AtomicBoolean(false), null);
                    int dgN = dg.size();
                    int dgF = dgN > 0 ? dg.get(0).size() : 0;
                    sb.append("dups groups=").append(dgN).append(" files=").append(dgF).append('\n');
                    if (dgN != 1 || dgF != 2) bad++;

                    // 9. 存储分析：根下各子项加起来应该等于总量
                    Scanner.Report rep = Scanner.analyze(hx,
                            new java.util.concurrent.atomic.AtomicBoolean(false), null);
                    long sum = rep.rootFilesBytes;
                    for (Scanner.Row rr : rep.dirRows) sum += rr.size;
                    sb.append("analyze files=").append(rep.files)
                      .append(" bytes=").append(rep.bytes).append(" sum=").append(sum).append('\n');
                    if (rep.files != 3 || sum != rep.bytes) bad++;

                    // 10. 标签页：开两页、关掉左边那页，当前页应落到 /b
                    Tabs tb = new Tabs();
                    tb.add("/a");
                    tb.add("/b");
                    boolean okT = tb.size() == 2 && tb.index() == 1 && "/b".equals(tb.current());
                    tb.close(0, "/");
                    okT = okT && tb.size() == 1 && "/b".equals(tb.current());
                    sb.append("tabs ok=").append(okT).append('\n');
                    if (!okT) bad++;

                    // 11. 收藏：加两项、判重、移出一项，剩下的还在
                    Fav.remove(MainActivity.this, "/fav/one");
                    Fav.remove(MainActivity.this, "/fav/two");
                    Fav.add(MainActivity.this, "/fav/one");
                    Fav.add(MainActivity.this, "/fav/two");
                    Fav.add(MainActivity.this, "/fav/one");      // 重复加不应变两条
                    // 只数 /fav/ 开头的：设备上原本可能已经有别的收藏
                    int fvN = 0;
                    for (String p : Fav.load(MainActivity.this)) if (p.startsWith("/fav/")) fvN++;
                    boolean fv = Fav.has(MainActivity.this, "/fav/one")
                            && Fav.has(MainActivity.this, "/fav/two") && fvN == 2;
                    Fav.remove(MainActivity.this, "/fav/one");
                    fv = fv && !Fav.has(MainActivity.this, "/fav/one")
                            && Fav.has(MainActivity.this, "/fav/two");
                    Fav.remove(MainActivity.this, "/fav/two");
                    sb.append("fav add2 dup1 remove1 ok=").append(fv).append('\n');
                    if (!fv) bad++;

                    // 12. 到顶判定：内部存储与外部卡根算顶，它们的子目录不算
                    boolean top1 = isStorageTop(Environment.getExternalStorageDirectory());
                    boolean top2 = !isStorageTop(new File(base, "src"));
                    boolean top3 = !isStorageTop(new File("/storage/emulated/0/Download"));
                    sb.append("top root=").append(top1).append(" child=").append(top2)
                      .append(" deep=").append(top3).append('\n');
                    if (!top1 || !top2 || !top3) bad++;

                    // 13. 回收站清空
                    Trash.clear();
                    sb.append("trash cleared exists=").append(Trash.dir().exists()).append('\n');
                    if (Trash.dir().exists()) bad++;

                    // 14. 溢出菜单构建。菜单是"点开才建"，普通自测覆盖不到，
                    //     1.6.0 就是 order 传了 -1 让点三个点直接崩。这里 dry-run 建一遍。
                    final String[] ms = new String[1];
                    final java.util.concurrent.CountDownLatch ml =
                            new java.util.concurrent.CountDownLatch(1);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            boolean oldSel = selecting;
                            menuDryRun = true;
                            try {
                                View an = findViewById(android.R.id.content);
                                showMore(an);              // 浏览态
                                selecting = true;
                                showMore(an);              // 选中态
                                showSort(an);
                                buildCatMenu(an);          // 分类那层也要能建
                                ms[0] = "menu ok";
                            } catch (Throwable t) {
                                ms[0] = "menu FAIL " + t;
                            } finally {
                                selecting = oldSel;
                                menuDryRun = false;
                                ml.countDown();
                            }
                        }
                    });
                    ml.await(8, java.util.concurrent.TimeUnit.SECONDS);
                    sb.append(ms[0] == null ? "menu TIMEOUT" : ms[0]).append('\n');
                    if (ms[0] == null || !ms[0].equals("menu ok")) bad++;

                } catch (Throwable t) {
                    sb.append("EXCEPTION ").append(t).append('\n');
                    bad++;
                } finally {
                    FileOp.delete(base);
                }
                sb.append(bad == 0 ? "ALL PASS" : ("FAIL " + bad));
                android.util.Log.i("SextantSelfTest", sb.toString());
            }
        }).start();
    }

    private void write(File dir, String name, int bytes) {
        try {
            FileOutputStream o = new FileOutputStream(new File(dir, name));
            byte[] buf = new byte[bytes];
            for (int i = 0; i < bytes; i++) buf[i] = (byte) ('a' + i % 26);
            o.write(buf);
            o.close();
        } catch (Throwable t) { }
    }

    private int countFiles(File d) {
        File[] fs = d.listFiles();
        if (fs == null) return 0;
        int n = 0;
        for (File f : fs) n += f.isDirectory() ? countFiles(f) : 1;
        return n;
    }

    /** 打开「用浏览器看手机」：把当前所在的文件夹共享出去。 */
    private void doShareWeb() {
        File d = cur;
        Intent i = new Intent(this, ShareActivity.class);
        i.putExtra(ShareActivity.EXTRA_PATH,
                d == null ? Environment.getExternalStorageDirectory().getAbsolutePath()
                        : d.getAbsolutePath());
        startActivity(i);
    }

    private void doAnalyze() {
        Intent i = new Intent(this, AnalyzeActivity.class);
        i.putExtra(AnalyzeActivity.EXTRA_PATH, cur == null
                ? Environment.getExternalStorageDirectory().getAbsolutePath()
                : cur.getAbsolutePath());
        startActivity(i);
    }

    /**
     * 校验和。只读文件，不改任何东西 —— 用户拿它跟别处对一下「是不是同一份」。
     * 一次最多 8 项，多了那个对话框就没法看了。
     */
    private void doChecksum() {
        if (sel.isEmpty()) return;
        final ArrayList<String> paths = new ArrayList<String>(sel);
        if (paths.size() > 8) {
            toast(L.t("一次最多算 8 个", "Up to 8 files at a time"));
            return;
        }
        final String[] tag = {L.t("已算 ", "done ")};
        final AlertDialog wait = Ui.dlg(this)
                .setTitle(L.t("正在计算 SHA-256", "Computing SHA-256"))
                .setMessage("0 / " + paths.size())
                .setNegativeButton(L.t("取消", "Cancel"), null)
                .create();
        final boolean[] stop = new boolean[]{false};
        wait.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface x) { stop[0] = true; }
        });
        wait.show();

        new Thread(new Runnable() {
            public void run() {
                final StringBuilder sb = new StringBuilder();
                for (int i = 0; i < paths.size() && !stop[0]; i++) {
                    File f = new File(paths.get(i));
                    String h;
                    try {
                        h = Hash.sha256(f);
                    } catch (Throwable t) {
                        h = L.t("读不出来", "unreadable");
                    }
                    sb.append(f.getName()).append('\n').append(h).append('\n').append('\n');
                    final int n = i + 1;
                    ui.post(new Runnable() {
                        public void run() {
                            try { wait.setMessage(n + " / " + paths.size()); } catch (Throwable ignored) { }
                        }
                    });
                }
                if (stop[0]) return;
                final String body = sb.toString().trim();
                ui.post(new Runnable() {
                    public void run() {
                        try { wait.dismiss(); } catch (Throwable ignored) { }
                        showHashes(body);
                    }
                });
            }
        }).start();
    }

    private void showHashes(final String body) {
        android.widget.TextView tv = new android.widget.TextView(this);
        tv.setText(body);
        tv.setTextSize(12f);
        tv.setTextColor(Ui.INK);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextIsSelectable(true);
        int p = Ui.dp(this, 16);
        tv.setPadding(p, Ui.dp(this, 8), p, Ui.dp(this, 4));

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(tv);

        Ui.dlg(this)
                .setTitle(L.t("SHA-256", "SHA-256"))
                .setView(sv)
                .setPositiveButton(L.t("复制全部", "Copy all"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        android.content.ClipboardManager cm =
                                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("sha256", body));
                        toast(L.t("已复制", "Copied"));
                    }
                })
                .setNegativeButton(L.t("关闭", "Close"), null)
                .show();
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
        gd.setColor(Ui.FIELD);
        gd.setCornerRadius(Ui.dp(this, 9));
        et.setBackground(gd);
        int eh = Ui.dp(this, 11), ev = Ui.dp(this, 9);
        et.setPadding(eh, ev, eh, ev);

        LinearLayout box = new LinearLayout(this);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 6), p, 0);
        box.addView(et, new LinearLayout.LayoutParams(MP, WC));

        final AlertDialog dlg = Ui.dlg(this)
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
        if (catType >= 0) { exitCat(); return; }
        // 到卷根就退出应用；不再往 /storage、/ 这种系统目录上爬，那看着像卡在空目录里
        if (!atTop()) {
            File p = cur.getParentFile();
            if (p != null && p.canRead()) { open(p); return; }
        }
        finish();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != REQ_MEDIA) return;
        int t = pendingCat;
        boolean q = pendingCatQuiet;
        pendingCat = -1;
        if (t < 0) return;
        if (res != null && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
            loadCat(t, q);
        } else {
            toast(L.t("没给这一类的权限，列表会是空的。想看得去系统设置里允许一次。",
                    "Without that permission the list stays empty. Grant it in system settings to see it."));
        }
    }

    @Override
    public void onBackPressed() {
        onBack();
    }
}
