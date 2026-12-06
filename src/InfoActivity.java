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
    private static final String API_URL = "https://api.github.com/repos/" + REPO + "/releases/latest";

    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    private boolean busy;
    private Button updBtn;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        if (Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        String page = getIntent() == null ? ABOUT : getIntent().getStringExtra(PAGE);
        if (HELP.equals(page)) {
            setContentView(scaffold("使用说明", helpBody()));
        } else if (LEGAL.equals(page)) {
            setContentView(scaffold("免责与许可", legalBody()));
        } else {
            setContentView(scaffold("关于", aboutBody()));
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
        ver.setText("版本 " + verName());
        ver.setTextSize(13f);
        ver.setTextColor(Ui.DIM);
        ver.setGravity(Gravity.CENTER);
        c.addView(ver, new LinearLayout.LayoutParams(MP, WC));

        TextView blurb = new TextView(this);
        blurb.setText("本地文件管理 · 不上传、不收集、无广告");
        blurb.setTextSize(13.5f);
        blurb.setTextColor(Ui.SUB);
        blurb.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(MP, WC);
        bp.topMargin = dp(10);
        c.addView(blurb, bp);

        final Button repo = button("打开 GitHub 仓库", true);
        repo.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { open(REPO_URL); }
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(MP, dp(48));
        rp.topMargin = dp(24);
        c.addView(repo, rp);

        final Button upd = button("检查更新", false);
        updBtn = upd;
        upd.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { checkUpdate(upd); }
        });
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(MP, dp(46));
        up.topMargin = dp(10);
        c.addView(upd, up);

        c.addView(hair());

        c.addView(head("仓库"));
        TextView addr = mono(REPO_URL.replace("https://", ""));
        addr.setTextIsSelectable(true);
        c.addView(addr);

        c.addView(head("联网"));
        c.addView(body("不联网也能用：本地浏览、搜索、改名、压缩包全部离线。"
                + "会发请求的只有两处——你自己添加并点进去的网络存储，以及你按「检查更新」时"
                + "向 GitHub 读一次公开版本号（8 秒超时，不带设备标识）。"
                + "除此之外不上传、不收集、无广告。"));

        c.addView(head("许可"));
        TextView lic = body("MIT License\nCopyright (c) 2026 Lanlan Eternal");
        lic.setTextColor(Ui.INK);
        c.addView(lic);

        c.addView(body("本软件以 MIT 许可发布。欢迎任何人 fork、修改、再分发——包括做成你自己的版本，"
                + "都不用事先告知作者。官方构建只在本仓库的 Releases 发布；其它账号下的同名项目"
                + "由各自的作者维护，版本号与构建也由他们决定。"));

        TextView en = body("Released under the MIT License. Forking, modifying and redistributing "
                + "are all welcome — including shipping your own edition — with no need to ask "
                + "first. Official builds are published only in this repository's Releases; "
                + "same-named projects under other accounts are maintained by their own authors, "
                + "with their own version numbers and builds.");
        en.setTextSize(12.5f);
        en.setTextColor(Ui.DIM);
        en.setPadding(0, dp(10), 0, 0);
        c.addView(en);

        Button more = button("完整许可与免责", false);
        more.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { go(LEGAL); }
        });
        LinearLayout.LayoutParams mop = new LinearLayout.LayoutParams(MP, dp(44));
        mop.topMargin = dp(16);
        c.addView(more, mop);

        TextView cr = new TextView(this);
        cr.setText("© 永远的兰兰");
        cr.setTextSize(12f);
        cr.setTextColor(Ui.DIM);
        cr.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(MP, WC);
        cp.topMargin = dp(26);
        c.addView(cr, cp);
        return c;
    }

    // ---------------------------------------------------------------- 使用说明

    private View helpBody() {
        LinearLayout c = column();

        c.addView(head("浏览"));
        c.addView(body("点文件夹进入下一层，点左上箭头回上一级。标题下面那行是路径，"
                + "每一节都能点，点哪一节就直接跳到哪一层，不用一级级退。"));

        c.addView(head("搜索"));
        c.addView(body("顶栏放大镜 → 输入关键词。会在当前文件夹里连子文件夹一起找，"
                + "边打边出结果。搜的是文件名，不读文件内容。"
                + "结果第二行写着它藏在哪个子目录里。"));

        c.addView(head("打开文件"));
        c.addView(body("点文件交给系统默认应用打开，图片、音频、视频、文档都走系统那一套，"
                + "不额外装解码器。"));

        c.addView(head("多选"));
        c.addView(body("长按任意一项进入选择模式，之后点按可以增减。底栏会出现改名、属性、"
                + "分享、删除；选中一项时改名和属性可用，选多项时这两个会变灰。"));

        c.addView(head("属性"));
        c.addView(body("长按选中一项 → 底栏「属性」。看名称、类型、位置、大小、修改时间和读写权限。"
                + "文件夹的大小要递归算，会先显示「正在统计」，一两秒后填上。"));

        c.addView(head("新建文件夹"));
        c.addView(body("右上「⋮」→ 新建文件夹。名字全选预填，直接打字就替换掉。"));

        c.addView(head("改名"));
        c.addView(body("长按进入多选 → 底栏「改名」。默认只选中主文件名，扩展名不会跟着被改掉，"
                + "点「确定」生效。"));

        c.addView(head("排序"));
        c.addView(body("右上排序按钮：按名称 / 大小 / 时间 / 类型。再点一次同一项切换正序倒序。"
                + "搜索结果的顺序也跟着这个走。"));

        c.addView(head("隐藏文件"));
        c.addView(body("「⋮」→ 显示隐藏文件。以「.」开头的文件和目录会显示出来，再点一次收起。"));

        c.addView(head("网络存储"));
        c.addView(body("右上「⋮」→ 网络存储 → 右上「+」新增一条。选协议，填地址、端口、路径、"
                + "账号密码，保存后点进去就能浏览。SMB / WebDAV / FTP / SFTP 四种都支持。"));
        c.addView(body("路径要填对：SMB 得带共享名，比如「/共享/子目录」；WebDAV 填到目录为止，"
                + "比如「/dav」；FTP 和 SFTP 填起始目录，留空就是根目录。"));
        c.addView(body("连上之后和本地一样：下载、上传、新建文件夹、改名、删除都在。"
                + "账号密码只存在这台手机上，不上传、不同步。"));
        c.addView(body("网络存储里能看到什么，取决于那个账号自己的权限，跟本机的"
                + "「所有文件访问」无关。"));

        c.addView(head("压缩包"));
        c.addView(body("点 .zip 或 .rar 不用先解压，直接列出里面有什么，带目录结构、"
                + "大小和时间。"));
        c.addView(body("底部「解压到旁边」解到同名的文件夹里；已经有同名文件夹会先问一句。"
                + "解压不改动原压缩包，只是往外写文件。"));
        c.addView(body("压缩包里指向上级目录的条目（形如 ../）会被丢掉，解出来的东西不会跑到"
                + "目标文件夹外面。"));

        c.addView(head("权限"));
        c.addView(body("首次启动会跳到系统设置要求「所有文件访问权限」。不给的话只能看到空目录；"
                + "给了之后才能读写整个存储。系统设置里随时可以收回。"));

        c.addView(head("读不到的地方"));
        c.addView(body("Android/data 和 Android/obb 从 Android 11 起被系统锁住，任何没有 root 的"
                + "应用都读不到，Sextant 也一样。这不是权限没给，是系统不让。"));

        c.addView(head("联网这件事"));
        c.addView(body("不联网也能用：本地浏览、搜索、改名、压缩包全部离线。"
                + "会发网络请求的只有两处——你自己添加并点进去的网络存储，"
                + "以及你按「检查更新」时向 GitHub 读一次版本号（不带设备标识）。"
                + "除此之外不上传、不收集、无广告。"));

        c.addView(hair());
        c.addView(body("遇到打不开、删不掉、列表不对，先看是不是权限被系统收回了；"
                + "还不行就到仓库的 Issues 里说一声。"));
        return c;
    }

    // ---------------------------------------------------------------- 免责 + MIT

    private View legalBody() {
        LinearLayout c = column();

        c.addView(head("免责声明"));
        c.addView(body("1. 本软件按「现状」提供，不附带任何明示或暗示的担保，包括但不限于"
                + "适销性与特定用途适用性。"));
        c.addView(body("2. 删除、移动、重命名会直接改动你存储上的文件，操作前请自行确认。"
                + "重要数据建议先备份。"));
        c.addView(body("3. 因误操作、存储介质故障、系统限制或第三方应用导致的数据丢失，"
                + "作者不承担责任。"));
        c.addView(body("4. 本软件不收集、不上传你的文件内容与个人信息。"));
        c.addView(body("5. 使用本软件即表示你已阅读并同意以上内容。"));

        c.addView(head("MIT 许可全文"));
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

        c.addView(head("第三方组件"));
        c.addView(body("没有。全部界面自绘，不用 AndroidX，不用图片资源，不引入任何第三方库。"));
        return c;
    }

    // ---------------------------------------------------------------- 检查更新

    private void checkUpdate(final Button btn) {
        if (busy) return;
        busy = true;
        btn.setEnabled(false);
        btn.setText("正在检查…");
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
                        btn.setText("检查更新");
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
            new AlertDialog.Builder(this)
                    .setTitle("官方页面还没有发布版本")
                    .setMessage("这个仓库还没有发过正式版。发布之后这里就能查到最新版本。")
                    .setPositiveButton("打开仓库", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { open(REPO_URL); }
                    })
                    .setNegativeButton("好", null)
                    .show();
            return;
        }
        if (err != null || tag == null) {
            Toast.makeText(this, "暂时无法检查，请稍后再试", Toast.LENGTH_SHORT).show();
            return;
        }
        if (bare(tag).equals(bare(cur))) {
            new AlertDialog.Builder(this)
                    .setTitle("已是最新版本")
                    .setMessage("当前 " + cur + " 就是官方最新版。")
                    .setPositiveButton("好", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("发现新版本 " + tag)
                .setMessage("请到官方页面下载安装包。")
                .setPositiveButton("去下载", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { open(REPO_URL + "/releases/latest"); }
                })
                .setNegativeButton("稍后", null)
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
            Toast.makeText(this, "这个地址不在白名单里", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable t) {
            Toast.makeText(this, "没有可用的浏览器", Toast.LENGTH_SHORT).show();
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
            g.setColor(0xFFFFFFFF);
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
