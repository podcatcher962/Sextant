/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 自家那几个 App 的名单：谁在这台机器上、能吃哪种文件、怎么把文件递进去。
 *
 * 为什么要这张表：文件管理器是个中转站，真正要用这些文件的往往是别的程序。
 * 长按一个 mp3，能直接送进夜车厢接着听，比先找「打开方式」再在一堆系统应用里
 * 挑一次要省事得多；选中一批文件直接发到电脑，比先连数据线、再找网盘要省事得多。
 *
 * 三条原则：
 * 1. **只列真能用的**。对方没声明能处理这种文件、或者版本还没到认这个参数的，
 *    一律不显示 —— 点了没反应比没有这个入口更糟。
 * 2. **递 content:// URI，不递绝对路径**。对方（夜车厢、墨吟、LanSplice）走的是
 *    SAF / ContentResolver，没有整盘读取权限，给路径它 open 不了；URI 带一次性
 *    读授权才拿得到。
 * 3. **一次能接多个的，才在文件多于一个时出现**（{@link #MODE_SEND}）。
 *    其余程序只认单个文件，多选时不列出来，免得点下去只发走一个。
 */
final class LanlanApps {

    /** 自定义 extra，值是这个文件的 content:// 字符串。 */
    static final int MODE_PATH = 0;
    /** 标准 ACTION_VIEW，data 是 content:// URI。 */
    static final int MODE_VIEW = 1;
    /** 标准 ACTION_SEND / ACTION_SEND_MULTIPLE，EXTRA_STREAM 是 URI。 */
    static final int MODE_SEND = 2;

    /** 一个能接文件的自家程序。 */
    static final class App {
        final String pkg;
        final String cn;
        final String en;
        /** 低于这个 versionCode 的版本还不认 extra，别显示入口。0 = 一直认。 */
        final int minVc;
        /** 递路径用的 extra 名；null 表示走标准 ACTION。 */
        final String extra;
        /** 能吃的后缀；null 表示什么文件都吃。 */
        final String[] exts;
        final int mode;

        App(String pkg, String cn, String en, int minVc, String extra, String[] exts) {
            this(pkg, cn, en, minVc, extra, exts, extra == null ? MODE_VIEW : MODE_PATH);
        }

        App(String pkg, String cn, String en, int minVc, String extra, String[] exts, int mode) {
            this.pkg = pkg;
            this.cn = cn;
            this.en = en;
            this.minVc = minVc;
            this.extra = extra;
            this.exts = exts;
            this.mode = mode;
        }

        String label() { return L.en ? en : cn; }

        /** 菜单里那一行。直传是「发送到电脑」，其余是「用某某打开」。 */
        String action() {
            if (mode == MODE_SEND) return L.t("发送到电脑", "Send to PC");
            return L.t("用" + cn + "打开", "Open in " + en);
        }

        /** 这一项能不能吃这个后缀。exts 为 null 表示通吃。 */
        boolean fits(String fileName) {
            if (exts == null) return true;
            String e = Ui.extOf(fileName).toLowerCase(Locale.US);
            if (e.length() == 0) return false;
            for (String x : exts) if (x.equals(e)) return true;
            return false;
        }

        /** 一次能不能接多个。只有直传这种"拿去批量发"的才有意义。 */
        boolean takesMany() { return mode == MODE_SEND; }
    }

    /** 音频后缀，夜车厢和言札都用这一串。 */
    private static final String[] AUDIO = {"mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "amr"};

    /**
     * LanSplice 直传：手机→电脑。它从 1.9.1 起就声明了标准的分享入口
     * （SEND / SEND_MULTIPLE），所以什么文件都能递、也不挑版本。
     * 之所以排在第一位：这是"把文件送出去"这一档里最常用的一条。
     */
    static final App LANSPLICE = new App("com.lanlan.lansplice", "LanSplice 直传", "LanSplice",
            0, null, null, MODE_SEND);

    /**
     * 夜车厢：长录音播放器。1.10.1 起认 {@code playfile}（content:// 字符串）。
     * 老版本没有这个参数，所以入口要等它升级到 1.10.1 才会出现。
     */
    static final App YECHE = new App("cn.lanlan.yeche", "夜车厢", "Night Carriage",
            20001, "playfile", AUDIO);

    /**
     * 言札：转写工具，一直有标准的 VIEW 声明，直接 ACTION_VIEW 就能递进去，
     * 所以 minVc 是 0 —— 装在机器上就能用。
     */
    static final App YANZHA = new App("com.lanlan.yanzha", "言札", "YanZha",
            0, null, AUDIO);

    /**
     * 墨吟：阅读器。它的 APK 是 WebView 外壳，接文件要改它自己的取书参数，
     * 还没做，所以先不放进菜单（放进来点了打不开书，就是假的）。
     * 等它加了接收参数，把 minVc 填上、extra 填 "book"，入口自动出现。
     */
    static final App MOYIN = new App("com.lanlan.moyinreader", "墨吟", "MoYin",
            999999, "book", new String[]{"txt", "epub", "md"});

    /** 关于页要列的全部自家软件（不含 Sextant 自己），菜单也按这个顺序排。 */
    static final App[] ALL = {LANSPLICE, YECHE, MOYIN, YANZHA};

    private LanlanApps() {}

    static PackageInfo info(Context c, String pkg) {
        try {
            return c.getPackageManager().getPackageInfo(pkg, 0);
        } catch (Throwable e) {
            return null;
        }
    }

    static boolean installed(Context c, App a) {
        return info(c, a.pkg) != null;
    }

    static int versionCode(Context c, App a) {
        PackageInfo p = info(c, a.pkg);
        if (p == null) return -1;
        return (int) (p.versionCode & 0x7fffffff);
    }

    /** 装了、且版本够新、而且这个文件它吃得下 —— 三条都满足才列出来。 */
    static boolean usable(Context c, App a, String fileName) {
        if (!a.fits(fileName)) return false;
        int vc = versionCode(c, a);
        return vc >= 0 && vc >= a.minVc;
    }

    /** 一批文件同时递：要整批都吃得下，而且对方愿意一次接多个。 */
    static boolean usableAll(Context c, App a, List<File> files) {
        if (files.isEmpty()) return false;
        if (files.size() > 1 && !a.takesMany()) return false;
        for (File f : files) if (!a.fits(f.getName())) return false;
        int vc = versionCode(c, a);
        return vc >= 0 && vc >= a.minVc;
    }

    /** 这个文件能送给谁，按表里的顺序。 */
    static List<App> fitsFor(Context c, String fileName) {
        ArrayList<App> out = new ArrayList<App>();
        for (App a : ALL) if (usable(c, a, fileName)) out.add(a);
        return out;
    }

    static boolean send(Activity act, App a, File f) {
        return send(act, a, Collections.singletonList(f));
    }

    /**
     * 把文件递过去。
     *
     * 显式点名字启动（setClassName），不走隐式匹配：夜车厢根本没有 VIEW 声明，
     * 隐式匹配永远找不到它。带 CLEAR_TOP 是为了它已经在后台时复用原来那个实例，
     * 不要在 Sextant 上面再叠一个新的。
     */
    static boolean send(Activity act, App a, List<File> files) {
        if (files == null || files.isEmpty()) return false;
        /* 显式授权，不指望系统从 Intent 里推。
           FLAG_GRANT_READ_URI_PERMISSION 是「请系统顺手授权」，要靠启动链路
           完整传递；国产 ROM 的启动拦截、singleTask 复用、转发 Intent 都会把
           这个 flag 吃掉，而吃掉了没有任何提示 —— 对方打开时只会 SecurityException，
           界面上看就是「点了发送、电脑一个文件也没收到」。这里直接点名把读权限
           记到目标包头上（provider 已声明 grantUriPermissions="true"），
           flag 和 ClipData 三个一起上，任一没被吃掉都能成。 */
        for (File f : files) {
            try {
                act.grantUriPermission(a.pkg, FileBridge.uriFor(f),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable t) {
                // 不刷屏：成功是常态，只有失败才值得记一笔
                android.util.Log.w("Sextant", "grantUriPermission 失败：" + t, t);
            }
        }
        Intent i;
        if (a.mode == MODE_SEND) {
            /* 标准分享：单个用 SEND，多个用 SEND_MULTIPLE。
               LanSplice 收到后会自己判断「配过对就直接发」，不需要用户再点。 */
            if (files.size() == 1) {
                File f = files.get(0);
                i = new Intent(Intent.ACTION_SEND);
                i.setType(FileOp.mime(Ui.extOf(f.getName())));
                i.putExtra(Intent.EXTRA_STREAM, FileBridge.uriFor(f));
            } else {
                i = new Intent(Intent.ACTION_SEND_MULTIPLE);
                i.setType("*/*");
                ArrayList<Uri> uris = new ArrayList<Uri>();
                for (File f : files) uris.add(FileBridge.uriFor(f));
                i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            }
            /* 关键一步：EXTRA_STREAM 里的 URI 系统**不会**自动授权。
               以前只靠 FLAG_GRANT_READ_URI_PERMISSION，对方 ContentResolver
               打开时一律 SecurityException（「Permission Denial ... requires
               the provider be exported, or grantUriPermission()」），界面上
               表现就是「点了发送、电脑一个文件也没收到」。系统只给 data 和
               ClipData 里的 URI 授权，所以这里必须再塞一份进 ClipData。
               两个都放：ClipData 负责授权，EXTRA_STREAM 负责让接收方找得到。 */
            ClipData cd = null;
            for (File f : files) {
                Uri u = FileBridge.uriFor(f);
                if (cd == null) cd = ClipData.newRawUri(f.getName(), u);
                else cd.addItem(new ClipData.Item(u));
            }
            i.setClipData(cd);
        } else if (a.mode == MODE_VIEW) {
            File f = files.get(0);
            i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(FileBridge.uriFor(f), FileOp.mime(Ui.extOf(f.getName())));
        } else {
            File f = files.get(0);
            i = new Intent();
            i.setData(FileBridge.uriFor(f));
            i.putExtra(a.extra, FileBridge.uriFor(f).toString());
        }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClassName(a.pkg, a.pkg + ".MainActivity");
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        // 从 Sextant 递过去的文件，让 LanSplice 知道来源，方便它把「发完」的提示
        // 说清楚是谁给的；别的程序忽略这个 extra 不影响。
        i.putExtra("lanlan.from", "sextant");
        try {
            act.startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
