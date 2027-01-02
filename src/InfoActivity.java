/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 关于 / 使用说明 / 免责与许可。三页共用一套排版，用 intent 的 page 参数切换。
 *
 * 关于页守几条硬规矩：
 *  - GitHub 仓库必须是真按钮，地址写死在这里并过白名单，不接受外部传参
 *  - 检查更新只在按下时发一次 GET，8 秒超时，带 User-Agent
 *  - 版本判断只说两句话：不一样就让人去官方页面拿，一样就说已是最新
 *  - 联网口径必须跟实际行为一致，不能功能加了文案不改
 */
public class InfoActivity extends Activity {

    public static final String PAGE = "page";
    public static final String ABOUT = "about";
    public static final String HELP = "help";
    public static final String LEGAL = "legal";

    /** 官方仓库。白名单只放行这两个前缀，改仓库只改这三行。 */
    private static final String REPO = "podcatcher962/Sextant";
    private static final String REPO_URL = "https://github.com/podcatcher962/Sextant";
    /** 作者写的全部小工具。和仓库地址一样写死在这里，open() 里还要再过一道白名单 */
    private static final String SITE_URL = "https://podcatcher962.github.io/";
    /**
     * 这个软件在软件集里的页面：有说明和「下载 APK」按钮，下载走站点的加速入口，
     * 国内一般打得开。检查更新发现新版先来这里，GitHub 发布页只作备选。
     */
    private static final String SITE_APP_URL = SITE_URL + "sextant/";
    private static final String API_URL = "https://api.github.com/repos/" + REPO + "/releases/latest";

    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    private boolean busy;
    private Button updBtn;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        L.load(this);
        Ui.applyTheme(this);   // 颜色要在建界面之前定下
        Ui.init(this);
        // 深色下状态栏要白字，浅色才要深字
        if (Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(
                    Ui.dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        String page = getIntent() == null ? ABOUT : getIntent().getStringExtra(PAGE);
        if (HELP.equals(page)) {
            setContentView(scaffold(L.t("使用说明", "Help"), helpBody()));
        } else if (LEGAL.equals(page)) {
            setContentView(scaffold(L.t("免责与许可", "Terms & license"), legalBody()));
        } else {
            setContentView(scaffold(L.t("关于", "About"), aboutBody()));
            // 自测入口：--ez check true 进页面就自动点一次检查更新，省得手指点
            if (getIntent() != null && getIntent().getBooleanExtra("check", false)) {
                updBtn.postDelayed(new Runnable() {
                    public void run() { checkUpdate(updBtn); }
                }, 600);
            }
        }
    }

    // ---------------------------------------------------------------- 外壳

    private View scaffold(String title, View body) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.BG2);
        bar.setPadding(dp(4), dp(6), dp(12), dp(6));
        bar.setLayoutParams(new LinearLayout.LayoutParams(MP, WC));

        ImageView back = new ImageView(this);
        back.setImageBitmap(Ui.glyph(this, "back", Ui.INK));
        back.setPadding(dp(10), dp(10), dp(10), dp(10));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        bar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(16f);
        t.setTextColor(Ui.INK);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, WC, 1f);
        tp.leftMargin = dp(4);
        bar.addView(t, tp);
        bar.addView(Ui.langPill(this));
        root.addView(bar);

        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        root.addView(line, new LinearLayout.LayoutParams(MP, Math.max(1, dp(0.7f))));

        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);
        sc.setVerticalScrollBarEnabled(false);
        sc.setLayoutParams(new LinearLayout.LayoutParams(MP, 0, 1f));
        sc.addView(body);
        root.addView(sc);
        // 截图用：MIUI 封了 input 注入，滑不动，只能让页面自己滚到底（--ez atend true）
        if (getIntent() != null && getIntent().getBooleanExtra("atend", false)) {
            final ScrollView fs = sc;
            sc.postDelayed(new Runnable() {
                public void run() { fs.fullScroll(View.FOCUS_DOWN); }
            }, 700);
        }
        return root;
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(20), dp(6), dp(20), dp(36));
        c.setLayoutParams(new ScrollView.LayoutParams(MP, WC));
        return c;
    }

    // ---------------------------------------------------------------- 关于

    /** 关于页里的「我的其他软件」一行：装了右边给「打开」，没装给「获取」。
     *
     * 「获取」只打开软件集首页，不链具体安装包：安装包名带版本号，改一次就 404；
     * 而且直接把人丢到一个 APK 文件上，比先看到说明页容易误装。地址写死在 SITE_URL，
     * 过 {@link #open(String)} 的白名单，不接受外部传参。
     */
    private void addOwnApp(LinearLayout c, LanlanApps.App a, String what) {
        boolean on = installedIn(a);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(MP, WC);
        rp.topMargin = dp(6);
        c.addView(row, rp);

        TextView t = new TextView(this);
        t.setText(a.label() + "　" + what);
        t.setTextSize(14f);
        // 有无都正常色：右侧按钮已经说明了状态，把名字压暗反而像这行不能用
        t.setTextColor(Ui.INK);
        row.addView(t, new LinearLayout.LayoutParams(0, WC, 1f));

        if (on) {
            TextView go = new TextView(this);
            go.setText(L.t("打开", "Open"));
            go.setTextSize(13f);
            go.setTextColor(Ui.ACCENT);
            go.setPadding(dp(16), dp(10), dp(2), dp(10));
            go.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openOwn(a); }
            });
            row.addView(go);
        } else {
            TextView get = new TextView(this);
            get.setText(L.t("获取", "Get"));
            get.setTextSize(13f);
            get.setTextColor(Ui.ACCENT);
            get.setPadding(dp(16), dp(10), dp(2), dp(10));
            get.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { open(SITE_URL); }
            });
            row.addView(get);
        }
    }

    /**
     * 这台手机上有没有这个程序。
     *
     * 只为验证空态留了一个 adb 开关：{@code --ez missing true} 一律当作没装，
     * 用来在四件都装齐的机器上看「获取」那一列长什么样。界面正常打开时不传这个参数。
     */
    private boolean installedIn(LanlanApps.App a) {
        if (getIntent() != null && getIntent().getBooleanExtra("missing", false)) return false;
        return LanlanApps.installed(this, a);
    }

    /** 从关于页跳进另一个自家程序。显式包名，不靠隐式匹配。 */
    private void openOwn(LanlanApps.App a) {
        Intent i = new Intent();
        i.setClassName(a.pkg, a.pkg + ".MainActivity");
        try {
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, L.t("没能打开" + a.cn, "Couldn't open " + a.en),
                    Toast.LENGTH_SHORT).show();
        }
    }

    private View aboutBody() {
        LinearLayout c = column();

        ImageView mark = new ImageView(this);
        mark.setImageBitmap(Ui.appMark(this, dp(66)));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(dp(66), dp(66));
        mp.gravity = Gravity.CENTER_HORIZONTAL;
        mp.topMargin = dp(26);
        c.addView(mark, mp);

        TextView name = new TextView(this);
        name.setText("Sextant");
        name.setTextSize(21f);
        name.setTextColor(Ui.INK);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(MP, WC);
        np.topMargin = dp(12);
        c.addView(name, np);

        TextView ver = new TextView(this);
        ver.setText(L.t("版本 " + verName(), "Version " + verName()));
        ver.setTextSize(13f);
        ver.setTextColor(Ui.DIM);
        ver.setGravity(Gravity.CENTER);
        c.addView(ver, new LinearLayout.LayoutParams(MP, WC));

        TextView blurb = new TextView(this);
        blurb.setText(L.t("本地文件管理 · 不上传、不收集、无广告", "Local file management · no uploads, no tracking, no ads"));
        blurb.setTextSize(13.5f);
        blurb.setTextColor(Ui.SUB);
        blurb.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(MP, WC);
        bp.topMargin = dp(10);
        c.addView(blurb, bp);

        final Button repo = button(L.t("打开 GitHub 仓库", "Open GitHub repository"), true);
        repo.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { open(REPO_URL); }
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(MP, dp(48));
        rp.topMargin = dp(24);
        c.addView(repo, rp);

        final Button site = button(L.t("兰兰软件集 · 看更多小工具", "More apps by Lanlan"), false);
        site.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { open(SITE_URL); }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(MP, dp(46));
        sp.topMargin = dp(10);
        c.addView(site, sp);

        final Button upd = button(L.t("检查更新", "Check for updates"), false);
        updBtn = upd;
        upd.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { checkUpdate(upd); }
        });
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(MP, dp(46));
        up.topMargin = dp(10);
        c.addView(upd, up);

        c.addView(hair());

        // 写软件的人不止写了这一个。装了直接开，没装给「获取」引到软件集首页——
        // 界面上仍然不印任何安装包地址（地址会过期，也不该在别人的界面里拉客）。
        c.addView(head(L.t("我的其他软件", "My other apps")));
        addOwnApp(c, LanlanApps.LANSPLICE, L.t("手机与电脑直传", "Phone → PC transfer"));
        addOwnApp(c, LanlanApps.YECHE, L.t("长录音播放器", "Long-recording player"));
        addOwnApp(c, LanlanApps.MOYIN, L.t("电子书阅读器", "E-book reader"));
        addOwnApp(c, LanlanApps.YANZHA, L.t("录音转文字", "Speech to text"));
        TextView ownNote = body(L.t("都是一个人写的，各管一件事。装了的右边可以直接打开；"
                + "没装的点「获取」，会用浏览器打开我的小工具页面，在那里下载。",
                "All written by the same person, each doing one thing. Installed ones open from the "
                + "right; the rest show a Get button that opens my tools page in your browser."));
        ownNote.setTextColor(Ui.DIM);
        ownNote.setTextSize(12.5f);
        LinearLayout.LayoutParams onp = new LinearLayout.LayoutParams(MP, WC);
        onp.topMargin = dp(12);
        c.addView(ownNote, onp);

        TextView riskNote = body(L.t("从浏览器装包时，系统会提示一次「来源未知」，这是所有非商店安装都有的提示，不是这个包有问题。",
                "Android warns once that the source is unknown when you install from a browser. "
                + "That warning appears for every app installed outside a store."));
        riskNote.setTextColor(Ui.DIM);
        riskNote.setTextSize(12.5f);
        LinearLayout.LayoutParams rnp = new LinearLayout.LayoutParams(MP, WC);
        rnp.topMargin = dp(4);
        c.addView(riskNote, rnp);

        c.addView(hair());

        c.addView(head(L.t("仓库", "Repository")));
        TextView addr = mono(REPO_URL.replace("https://", ""));
        addr.setTextIsSelectable(true);
        c.addView(addr);

        TextView addr2 = mono(SITE_URL.replace("https://", ""));
        addr2.setTextIsSelectable(true);
        c.addView(addr2);
        TextView siteNote = body(L.t("上面第二个是作者的全部免费小工具，不止这一个。",
                "The second address lists every free tool the same author has written."));
        siteNote.setTextColor(Ui.DIM);
        siteNote.setTextSize(12.5f);
        c.addView(siteNote);

        c.addView(head(L.t("联网", "Network")));
        c.addView(body(L.t("不联网也能用：浏览、搜索、复制移动、回收站、改名、压缩包、缩略图全部离线。", "Works fully offline: browsing, search, copy and move, the recycle bin, rename, archives and thumbnails. ")
                + L.t("会发请求的只有两处——你自己添加并点进去的网络存储，以及你按「检查更新」时", "Only two things ever go out — network storage you added and opened yourself, and ")
                + L.t("向 GitHub 读一次公开版本号（8 秒超时，不带设备标识）。", "one public version check on GitHub when you tap Update (8s timeout, no device ID). ")
                + L.t("除此之外不上传、不收集、无广告。", "Nothing else is uploaded, collected or advertised.")));

        c.addView(head(L.t("许可", "License")));
        // 署名中英并列：中文名要能读到，英文名给外面的人看。英文名单独一行，免得被折在括号中间
        TextView lic = body("MIT License\nCopyright (c) 2026 永远的兰兰\n(Lanlan Eternal)");
        lic.setTextColor(Ui.INK);
        c.addView(lic);

        c.addView(body(L.t("本软件以 MIT 许可发布。欢迎任何人 fork、修改、再分发——包括做成你自己的版本，", "Released under the MIT License. Forking, modifying and redistributing are all welcome — ")
                + L.t("都不用事先告知作者。官方构建只在本仓库的 Releases 发布；其它账号下的同名项目", "including shipping your own edition — with no need to ask first. Official builds are published ")
                + L.t("由各自的作者维护，版本号与构建也由他们决定。", "only in this repository’s Releases; same-named projects under other accounts are maintained by their own authors, with their own version numbers and builds.")));

        // 许可第三段：MIT 真正要求的就两样——版权署名 + 许可全文。不写禁令、不给例句，
        // 照以前软件那样一句话说完
        c.addView(body(L.t("许可要求就两条，两样都在这份包里：上面那段版权署名，和 MIT 许可全文",
                "Two things the licence asks you to keep, both shipped with this build: ")
                + L.t("（LICENSE 文件，安装包内也带了一份）。", "the copyright line above, and the full MIT licence text ")
                + L.t("", "(LICENSE, also bundled inside the APK).")));

        // 许可节四段：MIT 版权行 → 欢迎 fork → 保留署名 → 落款。
        // 英文原文不再单独排一遍——上面那些在英文界面里本来就是英文。

        Button more = button(L.t("完整许可与免责", "Full license & disclaimer"), false);
        more.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { go(LEGAL); }
        });
        LinearLayout.LayoutParams mop = new LinearLayout.LayoutParams(MP, dp(44));
        mop.topMargin = dp(16);
        c.addView(more, mop);

        TextView cr = new TextView(this);
        cr.setText("© 永远的兰兰 · Lanlan Eternal");
        cr.setTextSize(12.5f);
        // 落款要看得清：深色下 DIM 太暗，署名不该像藏在角落
        cr.setTextColor(Ui.SUB);
        cr.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(MP, WC);
        cp.topMargin = dp(26);
        c.addView(cr, cp);
        return c;
    }

    // ---------------------------------------------------------------- 使用说明

    private View helpBody() {
        LinearLayout c = column();

        c.addView(head(L.t("浏览", "Browsing")));
        c.addView(body(L.t("点文件夹进入下一层，点左上箭头回上一级。标题下面那行是路径，", "Tap a folder to go in; tap the arrow at the top left to go back up. The line under the title is the path — ")
                + L.t("每一节都能点，点哪一节就直接跳到哪一层，不用一级级退。", "every segment is tappable, so you can jump straight to any level instead of stepping back one by one.")));
        c.addView(body(L.t("从子目录退回来会停在你刚才离开的那一项附近，不会跳回列表开头；", "Backing out of a subfolder lands you near the item you just left, not at the top of the list. ")
                + L.t("切标签页、搜完退出来也一样。", "Switching tabs or leaving search does the same.")));
        c.addView(body(L.t("排序是按文件夹各记各的：在某个文件夹里改成「按时间、倒序」，只影响这一个，",
                "Sorting is remembered per folder: switching one folder to by date, newest first ")
                + L.t("别的文件夹沿用你上次用的那套；退出应用、重开手机也还在。",
                      "affects only that folder — the rest keep whatever you used last, and it survives "
                      + "restarting the app or the phone.")));

        c.addView(body(L.t("打开过的文件夹会记在「历史记录」里（右上角 ⋮ 菜单），最近的在最前，",
                "Folders you open are collected under History in the ⋮ menu, most recent first, ")
                + L.t("点一条就跳回去；不想要了，弹窗右下角「清除历史」一次清空。",
                      "one tap jumps back. Do not want it? Clear history in the same dialog wipes the list.")));

        c.addView(body(L.t("已经在最外层（内部存储根、SD 卡根）时，左上不再显示箭头——", "At the outermost level (internal storage root, SD card root) the arrow disappears — ")
                + L.t("退出应用请用手机自己的返回键，免得误触。", "use the phone's back key to leave, so a stray tap cannot close the app.")));

        c.addView(body(L.t("插了存储卡（SD 卡）时，内部存储根最上面会多出一行「SD 卡」，点进去就是卡里的文件；",
                "With an SD card inserted, an 'SD card' row sits at the top of internal storage — tap it to browse the card; ")
                + L.t("在 SD 卡根上，同一行换成「内部存储」，点一下就切回来。",
                      "at the card's root the same row turns into 'Internal storage' to take you back.")));

        c.addView(head(L.t("分类浏览", "Browse by type")));
        c.addView(body(L.t("不记得文件放在哪个文件夹时，走「⋮」→ 分类浏览：图片、视频、音频、",
                "When you cannot recall which folder something was in, use ⋮ → Browse by type: images, videos, audio, ")
                + L.t("文档、下载五类，一次列出全机这类东西，新的在前。",
                      "documents and downloads — every such file on the phone in one list, newest first.")));
        c.addView(body(L.t("它不是遍历目录，而是直接问系统的媒体库，所以几万张照片也是秒出。",
                "It does not walk the file tree; it asks the system media database, so tens of thousands of photos come back instantly. ")
                + L.t("列出来的仍是真实文件，点开、长按多选、删除压缩跟平常一模一样；按左上箭头或返回键回到原目录。",
                      "The entries are real files, so opening, long-press selecting, deleting and compressing work exactly as usual. "
                      + "The arrow or the back key returns you to the folder you were in.")));

        c.addView(head(L.t("搜索", "Search")));
        c.addView(body(L.t("顶栏放大镜 → 输入关键词。会在当前文件夹里连子文件夹一起找，", "Magnifier in the top bar → type a keyword. It searches the current folder and every subfolder, ")
                + L.t("边打边出结果。搜的是文件名，不读文件内容。", "showing results as you type. It matches file names only, never file contents. ")
                + L.t("结果第二行写着它藏在哪个子目录里。", "The second line of each result shows which subfolder it sits in.")));

        c.addView(head(L.t("打开文件", "Opening files")));
        c.addView(body(L.t("点文件交给系统默认应用打开，图片、音频、视频、文档都走系统那一套，", "Tap a file and the system default app opens it. Images, audio, video and documents all go through ")
                + L.t("不额外装解码器。", "the system stack — no bundled decoders.")));
        c.addView(body(L.t("图片和纯文本会用自带的查看器打开，不用跳出应用。文本可以直接改：", "Images and plain text open in a built-in viewer instead of leaving the app. Text is editable right there — ")
                + L.t("底部「编辑」→ 改完「保存」。保存时按读进来时的编码原样写回",
                      "tap Edit at the bottom, change what you need, then Save. It writes back in the encoding it read, ")
                + L.t("（UTF-8 还是 GBK、有没有 BOM 都记着），中文不会变成乱码；文件改名由系统接手。",
                      "so a GBK file stays GBK and a BOM stays a BOM — Chinese never turns into garbage. ")
                + L.t("超过 2 MB 的文本只给看，不给改——手机上改那么大的东西容易出事。",
                      "Text over 2 MB is read-only; editing something that large on a phone invites trouble.")));

        c.addView(head(L.t("多选", "Multi-select")));
        c.addView(body(L.t("长按任意一项进入选择模式，之后点按可以增减。底栏是复制、移动、", "Long-press any item to start selecting; tap more items to add or remove. The bottom bar gives you copy, move, ")
                + L.t("重命名、分享、删除，装了不下的收进「更多」：属性、批量改名、", "rename, share and delete; the rest live under More — info, batch rename, ")
                + L.t("压缩成 ZIP、用其他应用打开。重命名只对单个文件可用。", "compress to ZIP and open with. Rename only applies to a single item.")));

        c.addView(head(L.t("复制与移动", "Copy and move")));
        c.addView(body(L.t("选中若干项 → 底栏「复制」或「移动」，屏幕底下会浮出一条提示，", "Select some items → Copy or Move in the bottom bar. A bar slides up from the bottom saying ")
                + L.t("写着「已复制 3 项」。然后进到目标文件夹，点那条上的「粘贴到此处」。", "Copied 3 items. Walk into the destination folder and tap Paste here on that bar.")
                + L.t("不想粘了就点右边的「×」。", "Tap × to drop it.")));
        c.addView(body(L.t("目标文件夹里已经有同名的，会先问一句：两份都留（新的自动改名）、", "If the destination already has the same names it asks first: keep both (the new ones get a suffix), ")
                + L.t("覆盖原来的、或者跳过。整批可以随时取消。", "replace the existing ones, or skip them. You can cancel mid-way at any time.")));
        c.addView(body(L.t("同一块存储上是直接挪位置，不产生第二份文件，再大也是瞬间的；", "Within the same storage it just moves the entry — no second copy, instant even for huge files. ")
                + L.t("跨存储（比如 SD 卡到内部存储）才会真的拷一遍，那时会显示进度。", "Only across storages (SD card to internal, say) does it copy, and then you see progress.")));

        c.addView(head(L.t("回收站", "Recycle bin")));
        c.addView(body(L.t("删除不再直接抹掉，而是先搬进回收站，在「⋮」→ 回收站里能看到。", "Delete no longer wipes files. They move to the recycle bin, reachable from ⋮ → Recycle bin. ")
                + L.t("点一项可以还原到原来的位置，也可以彻底删掉。", "Tap an item to restore it to where it came from, or to delete it for good.")));
        c.addView(body(L.t("回收站里的东西留 " + Trash.KEEP_DAYS + " 天，过期自动清掉，也可以手动「清空」。", "Items stay for " + Trash.KEEP_DAYS + " days, then go automatically. You can also Empty it yourself.")
                + L.t("真想直接删干净，删除时选「彻底删除」那一项，不经过回收站。", "To skip the bin entirely, pick Delete forever in the confirmation.")));
        c.addView(body(L.t("回收站放在内部存储的 .sextant_trash 里，占的是同一块空间，", "The bin lives in .sextant_trash on internal storage, so it uses the same space — ")
                + L.t("不会凭空多出一份。", "nothing gets duplicated.")));

        c.addView(head(L.t("收藏夹", "Favorites")));
        c.addView(body(L.t("长按任意一项进入多选，右上「⋮」里选「收藏到收藏夹」——", "Long-press any item to select it, then ⋮ → Add to favorites — ")
                + L.t("文件夹和文件都能收。已经收过的，列表第二行开头会有一颗星。", "folders and files alike. Anything already saved gets a star at the start of its second line.")));
        c.addView(body(L.t("要看的时候「⋮」→ 收藏夹，点一条就直接过去：文件夹进去，文件照常打开。", "To get back there, ⋮ → Favorites and tap an entry: folders open, files open as usual. ")
                + L.t("同一批已经全收过，菜单会变成「从收藏夹移出」，一次就能撤掉。", "If everything selected is already saved, the menu turns into Remove from favorites.")));
        c.addView(body(L.t("收藏的是路径，不是副本——文件本身没被搬动，也没占额外空间；", "What gets saved is the path, not a copy — nothing is moved and no extra space is used. ")
                + L.t("原来的文件被删或改名了，点开时它会提示并把这一条自动清掉。", "If the file was deleted or renamed, tapping it says so and drops the entry.")));

        c.addView(head(L.t("批量改名", "Batch rename")));
        c.addView(body(L.t("多选之后「更多」→ 批量改名。规则里三个占位符：{name} 原名、", "After selecting, More → Batch rename. Three placeholders in the rule: {name} the original ")
                + L.t("{n} 序号、{ext} 扩展名，比如「旅行_{n}{ext}」会变成旅行_1.jpg、旅行_2.jpg。", "name, {n} the number, {ext} the extension. So Trip_{n}{ext} gives Trip_1.jpg, Trip_2.jpg.")
                + L.t("输入框下面会实时预览前三个结果，确认没写错再按。", "The first three results preview live as you type — check them before you apply.")));

        c.addView(head(L.t("属性", "File info")));
        c.addView(body(L.t("选中一项 → 「更多」→ 属性。看名称、类型、位置、大小、修改时间和读写权限。", "Select one item → More → Info. Shows name, type, location, size, modified time and read/write permission.")
                + L.t("文件夹的大小要递归算，会先显示「正在统计」，一两秒后填上。", "Folder size is computed recursively: it says calculating first, then fills in a second or two later.")));

        c.addView(head(L.t("新建文件夹", "New folder")));
        c.addView(body(L.t("右上「⋮」→ 新建文件夹。名字全选预填，直接打字就替换掉。", "⋮ at the top right → New folder. The name comes pre-selected, so typing replaces it.")));

        c.addView(head(L.t("改名", "Rename")));
        c.addView(body(L.t("长按进入多选 → 底栏「改名」。默认只选中主文件名，扩展名不会跟着被改掉，", "Long-press to select → Rename in the bottom bar. Only the base name is selected by default, so the extension ")
                + L.t("点「确定」生效。", "stays intact. Tap OK to apply.")));

        c.addView(head(L.t("排序", "Sorting")));
        c.addView(body(L.t("右上排序按钮：按名称 / 大小 / 时间 / 类型。再点一次同一项切换正序倒序。", "Sort button at the top right: name / size / date / type. Tapping the same option again flips the order. ")
                + L.t("搜索结果的顺序也跟着这个走。", "Search results follow the same order.")));

        c.addView(head(L.t("隐藏文件", "Hidden files")));
        c.addView(body(L.t("「⋮」→ 显示隐藏文件。以「.」开头的文件和目录会显示出来，再点一次收起。", "⋮ → Show hidden files. Files and folders starting with a dot appear; tap again to hide them.")));

        c.addView(head(L.t("网络存储", "Network storage")));
        c.addView(body(L.t("右上「⋮」→ 网络存储 → 右上「+」新增一条。选协议，填地址、端口、路径、", "⋮ at the top right → Network storage → + to add one. Pick a protocol, fill in address, port, path, ")
                + L.t("账号密码，保存后点进去就能浏览。SMB / WebDAV / FTP / SFTP 四种都支持。", "username and password, save, then tap it to browse. SMB, WebDAV, FTP and SFTP are all supported.")));
        c.addView(body(L.t("路径要填对：SMB 得带共享名，比如「/共享/子目录」；WebDAV 填到目录为止，", "Get the path right: SMB needs the share name, e.g. /share/subfolder; WebDAV points at a directory, ")
                + L.t("比如「/dav」；FTP 和 SFTP 填起始目录，留空就是根目录。", "e.g. /dav; FTP and SFTP take a starting directory, blank means the root.")));
        c.addView(body(L.t("连上之后和本地一样：下载、上传、新建文件夹、改名、删除都在。", "Once connected it behaves like local storage: download, upload, new folder, rename and delete are all there.")
                + L.t("账号密码只存在这台手机上，不上传、不同步。", "Credentials stay on this phone only — never uploaded, never synced.")));
        c.addView(body(L.t("网络存储里能看到什么，取决于那个账号自己的权限，跟本机的", "What you can see on network storage depends on that account’s own permissions, not on this phone’s ")
                + L.t("「所有文件访问」无关。", "‘All files access’.")));

        c.addView(head(L.t("用浏览器看手机", "Phone in your browser")));
        c.addView(body(L.t("右上「⋮」→ 用浏览器看手机。手机和电脑连到同一个 Wi-Fi，电脑浏览器扫一下屏幕上那个码，就能看当前这个文件夹、点开文件、下载。",
                "⋮ at the top right → Phone in your browser. Put the phone and the PC on the same Wi-Fi, scan the code on screen with the PC browser, and the current folder opens there — browse, open files, download. ")
                + L.t("扫不出来就把地址照着手敲，地址点一下可以复制。", "If the code won't take, type the address shown; tap it to copy.")));
        c.addView(body(L.t("只读：对方只能看和下载，不能上传、改名、删除。", "Read-only: the other side can look and download — never upload, rename or delete. ")
                + L.t("只开当前这一个文件夹，存储根目录和 Android 目录不给开；以点开头的文件与隐藏目录既不列也不给访问。",
                      "Only this one folder — the storage root and Android/ are refused; dot-files and hidden folders are neither listed nor served.")));
        c.addView(body(L.t("会自己关：5 分钟没人访问就关，一次最长 30 分钟；", "It closes itself: after 5 idle minutes, and 30 minutes at the outside. ")
                + L.t("换到别的 Wi-Fi、口令被连错 8 次，也会立刻停。地址里带一次性口令，每次开启重新生成，关掉立即作废。",
                      "Switching Wi-Fi, or eight wrong tokens, stops it at once. The address carries a one-time token — fresh every time, void the moment you stop.")));
        c.addView(body(L.t("手机上切到别的应用也照常能访问：共享期间有一条常驻通知，点通知回到这里，通知上的「停止」随时可关。",
                "Switching to another app on the phone doesn't break it: a persistent notification stays up — tap it to come back, or hit Stop right there.")));

        c.addView(head(L.t("压缩包", "Archives")));
        c.addView(body(L.t("点 .zip、.rar、.tar、.tar.gz（或 .tgz）不用先解压，直接列出里面有什么，带目录结构、",
                "Tap a .zip, .rar, .tar or .tar.gz (also .tgz) and the contents are listed straight away — folder structure, ")
                + L.t("大小和时间。", "sizes and timestamps included — without extracting first.")));
        c.addView(body(L.t("tar 与 tar.gz 是软件自己解的，没为它多装一个库；GNU 长文件名和 pax 扩展名都认，",
                "tar and tar.gz are unpacked by the app itself, with no extra library shipped for them; GNU long names and pax extensions are both handled, ")
                + L.t("所以中文名、深层目录不会变成乱码或截断。7z 暂时不认，遇到了会提示用别的应用。",
                      "so Chinese names and deep paths stay intact. 7z is not supported — the app tells you to use something else.")));
        c.addView(body(L.t("底部「解压到旁边」解到同名的文件夹里；已经有同名文件夹会先问一句。", "Extract here at the bottom unpacks into a folder of the same name; if that folder already exists it asks first.")
                + L.t("解压不改动原压缩包，只是往外写文件。", "Extracting never touches the original archive; it only writes new files.")));
        c.addView(body(L.t("压缩包里指向上级目录的条目（形如 ../）会被丢掉，解出来的东西不会跑到", "Entries that point at a parent directory (../) are dropped, so extracted files can never land ")
                + L.t("目标文件夹外面。", "outside the target folder.")));

        c.addView(head(L.t("压缩成 ZIP", "Compressing")));
        c.addView(body(L.t("多选要打包的东西 → 「更多」→ 压缩成 ZIP。默认名字取自第一个文件或者", "Select what to pack → More → Compress to ZIP. The default name comes from the first item or ")
                + L.t("当前文件夹名，可以改。压好的包放在当前目录，就能当普通文件分享出去。", "the current folder; you can change it. The archive lands in the current folder, ready to share.")));

        c.addView(head(L.t("用其他应用打开", "Open with")));
        c.addView(body(L.t("选中一个文件 → 「更多」→ 用其他应用打开，会列出手机上所有能处理这种文件的", "Select one file → More → Open with lists every app on the phone that can handle that kind of ")
                + L.t("应用，带图标。自己写的程序里，声明过能接这类文件的（比如言札）会带一个小点、排在前面。", "file, icons included. My own apps that declared they handle the type — YanZha, for one — are marked with a dot and come first.")));

        c.addView(head(L.t("送给自家程序", "One-tap to my own apps")));
        c.addView(body(L.t("有些文件真正的去处就是自己写的另一个程序。选中之后，「⋮」菜单最上面会直接", "Some files belong in another app I wrote. Once selected, the ⋮ menu offers the matching ")
                + L.t("给出对应的一条：LanSplice 直传（发到同一路由器下的电脑）、夜车厢（音频，直接起播，不写进曲库）、言札（音频，送去转写）。", "one right at the top: LanSplice (straight to a PC on the same router), Night Carriage (audio — plays at once, not added to its library), YanZha (audio, sent to be transcribed).")));
        c.addView(body(L.t("直传可以一次选多个文件，条目后面会带「（3 个）」这样的数量；其余几个一次只送一个。", "LanSplice takes a whole batch — the entry shows a count such as (3 items). The others take one file at a time. ")
                + L.t("这些入口只在对方装在这台手机上时才出现；夜车厢要 1.10.1 或更新的版本，", "Those entries only show up when the other app is installed here; Night Carriage needs 1.10.1 or newer. ")
                + L.t("老版本没有接收入口，硬塞过去只会打开一个空界面。", "Older builds have no way in, and forcing it would just open an empty screen.")));
        c.addView(body(L.t("第一次从 Sextant 拉起另一个程序时，小米这类系统会问一句「是否允许」，", "The first time Sextant launches another app, MIUI-style systems ask for permission once — ")
                + L.t("选「始终允许」，以后就不再问了。", "choose Always allow and it will not ask again.")));

        c.addView(head(L.t("还没装的", "Not installed yet")));
        c.addView(body(L.t("「关于」里这些名字后面会有「获取」，点一下用浏览器打开我的小工具页面，", "In About, names you don't have carry a Get button that opens my tools page in the browser, ")
                + L.t("在那里下载。Sextant 自己不下载、不装包，装不装、装哪个版本都由你决定。", "where you download from. Sextant never fetches or installs anything itself.")));
        c.addView(body(L.t("「发送到电脑」是 LanSplice 干的活：手机上的 LanSplice 和电脑上的 LanSplice 都要在，", "Send to PC is LanSplice's job: it needs LanSplice on the phone and on the PC, ")
                + L.t("两边连过同一个路由器、配对过一次，才送得过去。不想装它也可以——电脑开一个共享文件夹，", "paired once on the same router. You can skip it: share a folder on the PC, ")
                + L.t("在「网络存储」里添一个 SMB 地址，直接把文件传上去，这条是 Sextant 自己做的。", "add it as SMB under Network storage, and upload straight from here — that part is built in.")));

        c.addView(head(L.t("外观", "Appearance")));
        c.addView(body(L.t("「⋮」→ 外观，三档：跟随系统、浅色、深色。选了就记住，下次打开还是那个样子。", "⋮ → Theme gives three choices: follow system, light, dark. The pick is remembered across launches.")
                + L.t("深色不是把白色反过来，是另配的一套色，图标和分类色块都跟着换。", "Dark is a hand-picked palette rather than an inversion — icons and category colours switch too.")));

        c.addView(head(L.t("权限", "Permissions")));
        c.addView(body(L.t("首次启动会跳到系统设置要求「所有文件访问权限」。不给的话只能看到空目录；", "On first launch it jumps to system settings for ‘All files access’. Without it you only see empty folders; ")
                + L.t("给了之后才能读写整个存储。系统设置里随时可以收回。", "with it you can read and write the whole storage. You can revoke it in system settings at any time.")));

        c.addView(head(L.t("读不到的地方", "What can’t be read")));
        c.addView(body(L.t("Android/data 和 Android/obb 从 Android 11 起被系统锁住，任何没有 root 的", "Android/data and Android/obb have been locked by the system since Android 11. No app without root ")
                + L.t("应用都读不到，Sextant 也一样。这不是权限没给，是系统不让。", "can read them, Sextant included. It is not a missing permission — the system forbids it.")));

        c.addView(head(L.t("联网这件事", "Network access")));
        c.addView(body(L.t("不联网也能用：浏览、搜索、复制移动、回收站、改名、压缩包、", "Works fully offline: browsing, search, copy and move, the recycle bin, rename, archives and ")
                + L.t("图片缩略图全部离线。", "image thumbnails never touch the network. ")
                + L.t("会发网络请求的只有两处——你自己添加并点进去的网络存储，", "Only two things ever make network requests: network storage you added and opened yourself, ")
                + L.t("以及你按「检查更新」时向 GitHub 读一次版本号（不带设备标识）。", "and one version read from GitHub when you tap Update (no device ID). ")
                + L.t("「用浏览器看手机」不在此列：它只在局域网里开一个小地址，不连互联网，关掉即消失。",
                      "Phone in your browser is not one of them — it only opens a small local address on your Wi-Fi, never the internet, and it vanishes when you stop.")
                + L.t("除此之外不上传、不收集、无广告。", "Nothing else is uploaded, collected or advertised.")));

        c.addView(hair());
        c.addView(body(L.t("遇到打不开、删不掉、列表不对，先看是不是权限被系统收回了；", "If something won’t open, won’t delete or lists wrongly, first check whether the system revoked the permission. ")
                + L.t("还不行就到仓库的 Issues 里说一声。", "If that doesn’t help, open an issue in the repository.")));
        return c;
    }

    // ---------------------------------------------------------------- 免责 + MIT

    private View legalBody() {
        LinearLayout c = column();

        c.addView(head(L.t("免责声明", "Disclaimer")));
        c.addView(body(L.t("1. 本软件按「现状」提供，不附带任何明示或暗示的担保，包括但不限于", "1. This software is provided as is, with no warranty of any kind, express or implied, including but not ")
                + L.t("适销性与特定用途适用性。", "limited to merchantability and fitness for a particular purpose.")));
        c.addView(body(L.t("2. 复制、移动、改名、删除都会直接改动你存储上的文件。删除会先进回收站，", "2. Copy, move, rename and delete all change files on your storage directly. Deletes go to the recycle ")
                + L.t("但「彻底删除」、清空回收站以及过期自动清理都不可恢复。重要数据建议先备份。", "bin first, but Delete forever, emptying the bin and automatic expiry are not recoverable. Back up important data.")));
        c.addView(body(L.t("3. 因误操作、存储介质故障、系统限制或第三方应用导致的数据丢失，", "3. The author is not liable for data loss caused by mistakes, failing media, system limits ")
                + L.t("作者不承担责任。", "or third-party apps.")));
        c.addView(body(L.t("4. 本软件不收集、不上传你的文件内容与个人信息。", "4. This software does not collect or upload your file contents or personal information.")));
        c.addView(body(L.t("5. 使用本软件即表示你已阅读并同意以上内容。", "5. Using this software means you have read and agree to the above.")));

        c.addView(head(L.t("MIT 许可全文", "MIT License (full text)")));
        // 不按 78 列硬断行：手机上等宽字一行装不下，会二次折行，看着像乱码。
        // 交给 TextView 自己折，只保留原文的空行分段。
        TextView mit = mono("MIT License\n\n"
                + "Copyright (c) 2026 Lanlan Eternal\n\n"
                + "Permission is hereby granted, free of charge, to any person obtaining a copy "
                + "of this software and associated documentation files (the \"Software\"), to deal "
                + "in the Software without restriction, including without limitation the rights "
                + "to use, copy, modify, merge, publish, distribute, sublicense, and/or sell "
                + "copies of the Software, and to permit persons to whom the Software is "
                + "furnished to do so, subject to the following conditions:\n\n"
                + "The above copyright notice and this permission notice shall be included in all "
                + "copies or substantial portions of the Software.\n\n"
                + "THE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR "
                + "IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, "
                + "FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE "
                + "AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER "
                + "LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, "
                + "OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE "
                + "SOFTWARE.");
        mit.setTextSize(11.5f);
        mit.setTextColor(Ui.SUB);
        mit.setTextIsSelectable(true);
        c.addView(mit);

        c.addView(head(L.t("第三方组件", "Third-party components")));
        c.addView(body(L.t("界面部分没有：全部自绘，不用 AndroidX，不用图片资源。网络存储用了四个开源库"
                + "（jcifs-ng、jsch、junrar、slf4j），许可原文见 THIRD-PARTY-NOTICES.md。", "None for the interface: every screen is drawn in code, with no AndroidX and no image assets. Network storage uses four small open-source libraries (jcifs-ng, jsch, junrar, slf4j) — see THIRD-PARTY-NOTICES.md.")));
        return c;
    }

    // ---------------------------------------------------------------- 检查更新

    private void checkUpdate(final Button btn) {
        if (busy) return;
        busy = true;
        btn.setEnabled(false);
        btn.setText(L.t("正在检查…", "Checking…"));
        final String cur = verName();
        new Thread(new Runnable() {
            public void run() {
                String tag = null;
                String err = null;
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(API_URL).openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);
                    conn.setRequestProperty("User-Agent", "Sextant/" + cur);
                    conn.setRequestProperty("Accept", "application/vnd.github+json");
                    int code = conn.getResponseCode();
                    if (code == 404) {
                        err = "none";
                    } else if (code != 200) {
                        err = "fail";
                    } else {
                        StringBuilder sb = new StringBuilder();
                        BufferedReader br = new BufferedReader(
                                new InputStreamReader(conn.getInputStream(), "UTF-8"));
                        String ln;
                        int n = 0;
                        while ((ln = br.readLine()) != null && n++ < 500) sb.append(ln);
                        br.close();
                        tag = tagOf(sb.toString());
                        if (tag == null) err = "fail";
                    }
                } catch (Throwable t) {
                    err = "fail";
                } finally {
                    if (conn != null) conn.disconnect();
                }
                final String ft = tag, fe = err;
                runOnUiThread(new Runnable() {
                    public void run() {
                        busy = false;
                        btn.setEnabled(true);
                        btn.setText(L.t("检查更新", "Check for updates"));
                        report(cur, ft, fe);
                    }
                });
            }
        }).start();
    }

    /** 从 releases/latest 的 JSON 里抠 tag_name，不引 JSON 库。 */
    private static String tagOf(String s) {
        int i = s.indexOf("\"tag_name\"");
        if (i < 0) return null;
        int a = s.indexOf('"', s.indexOf(':', i));
        if (a < 0) return null;
        int b = s.indexOf('"', a + 1);
        if (b < 0) return null;
        String t = s.substring(a + 1, b).trim();
        return t.length() == 0 ? null : t;
    }

    private static String bare(String v) {
        if (v == null) return "";
        v = v.trim();
        if (v.startsWith("v") || v.startsWith("V")) v = v.substring(1);
        return v;
    }

    private void report(String cur, String tag, String err) {
        if ("none".equals(err)) {
            Ui.dlg(this)
                    .setTitle(L.t("官方页面还没有发布版本", "No release published yet"))
                    .setMessage(L.t("这个仓库还没有发过正式版。发布之后这里就能查到最新版本。", "This repository has no official release yet. Once one is published, the latest version shows up here."))
                    .setPositiveButton(L.t("打开仓库", "Open repository"), new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { open(REPO_URL); }
                    })
                    .setNegativeButton(L.t("好", "OK"), null)
                    .show();
            return;
        }
        if (err != null || tag == null) {
            Toast.makeText(this, L.t("暂时无法检查，请稍后再试", "Can’t check right now, please try again later"), Toast.LENGTH_SHORT).show();
            return;
        }
        if (bare(tag).equals(bare(cur))) {
            Ui.dlg(this)
                    .setTitle(L.t("已是最新版本", "You are up to date"))
                    .setMessage(L.t("当前 " + cur + " 就是官方最新版。",
                            "You are on " + cur + ", the latest official build."))
                    .setPositiveButton(L.t("好", "OK"), null)
                    .show();
            return;
        }
        Ui.dlg(this)
                .setTitle(L.t("发现新版本 " + tag, "Version " + tag + " is out"))
                .setMessage(L.t("建议走「快速下载」：打开软件集里这一页，点上面的下载按钮（走加速入口，国内一般打得开）。\nGitHub 官方发布页作备选，打不开或太慢时再换它。",
                        "Use “Quick download” first: it opens this app’s page on the site, where the download button goes through an accelerated mirror and usually works from mainland China.\nThe GitHub release page is the fallback if the site is slow or unreachable."))
                .setPositiveButton(L.t("快速下载", "Quick download"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { open(SITE_APP_URL); }
                })
                .setNeutralButton(L.t("GitHub 官方页", "GitHub page"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { open(REPO_URL + "/releases/latest"); }
                })
                .setNegativeButton(L.t("稍后", "Later"), null)
                .show();
    }

    // ---------------------------------------------------------------- 杂项

    private String verName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "1.0.0";
        }
    }

    /** 只放行官方仓库与官方 Pages，不接受任何外部传入的地址。 */
    private static boolean safe(String url) {
        return url != null && (url.startsWith("https://github.com/podcatcher962/")
                || url.startsWith("https://podcatcher962.github.io/"));
    }

    private void open(String url) {
        if (!safe(url)) {
            Toast.makeText(this, L.t("这个地址不在白名单里", "That address is not on the allowlist"), Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable t) {
            Toast.makeText(this, L.t("没有可用的浏览器", "No browser available"), Toast.LENGTH_SHORT).show();
        }
    }

    private void go(String page) {
        Intent i = new Intent(this, InfoActivity.class);
        i.putExtra(PAGE, page);
        startActivity(i);
    }

    private Button button(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(15f);
        b.setMinHeight(0);
        b.setMinWidth(0);
        b.setPadding(dp(16), 0, dp(16), 0);
        b.setStateListAnimator(null);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(10));
        if (primary) {
            g.setColor(Ui.ACCENT);
            b.setTextColor(0xFFFFFFFF);
            b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        } else {
            // 空心按钮：底跟页面同色，只描一圈蓝边。深色下白底会晃眼
            g.setColor(Ui.BG);
            g.setStroke(Math.max(1, dp(1)), Ui.ACCENT);
            b.setTextColor(Ui.ACCENT);
        }
        b.setBackgroundDrawable(g);
        return b;
    }

    private TextView head(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(12f);
        v.setTextColor(Ui.DIM);
        v.setPadding(0, dp(22), 0, dp(6));
        return v;
    }

    private TextView body(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(14.5f);
        v.setTextColor(Ui.SUB);
        v.setLineSpacing(dp(7), 1f);
        v.setPadding(0, dp(2), 0, dp(2));
        return v;
    }

    private TextView mono(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(12.5f);
        v.setTypeface(Typeface.MONOSPACE);
        v.setTextColor(Ui.INK);
        v.setLineSpacing(dp(5), 1f);
        return v;
    }

    private View hair() {
        View v = new View(this);
        v.setBackgroundColor(Ui.LINE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MP, Math.max(1, dp(0.7f)));
        p.topMargin = dp(26);
        v.setLayoutParams(p);
        return v;
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
