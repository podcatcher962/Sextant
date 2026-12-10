/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/**
 * 「用浏览器看手机」的界面。
 *
 * 这个功能只解决一件事：电脑要拿手机里几个文件，又不想装任何东西。
 * 手机开一下，电脑浏览器打开地址就能看、就能下。用完自动关。
 *
 * 界面上要交代清楚三件事，免得用户心里没底：
 * 共享的是哪个文件夹、地址是什么（扫码就行）、什么时候会自己关。
 */
public class ShareActivity extends Activity {

    static final String EXTRA_PATH = "path";
    /** 自测入口：--ez on true 打开就直接开始共享 */
    static final String EXTRA_ON = "on";

    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;

    private final Handler ui = new Handler(Looper.getMainLooper());

    private File dir;
    private String problem;
    private QrView qr;
    private TextView tvUrl;
    private TextView tvState;
    private TextView btn;
    private LinearLayout card;

    private String shownUrl = "";
    private boolean askingPerm;

    private final Runnable tick = new Runnable() {
        public void run() {
            paintState();
            ui.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        L.load(this);
        Ui.applyTheme(this);
        Ui.init(this);
        if (Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(
                    Ui.dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        String p = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_PATH);
        dir = (p != null) ? new File(p) : null;
        if (dir == null) {
            dir = new File(android.os.Environment.getExternalStorageDirectory(), "Download");
        }
        problem = WebServer.rootProblem(dir);
        Ui.wakeForTest(this, getIntent());
        buildUi();
        // 自测入口：--ez on true 进来就开；--ez off true 进来就停（点不到按钮时用它验证）
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_ON, false)) {
            ui.postDelayed(new Runnable() {
                public void run() { start(); }
            }, 300);
        }
        if (getIntent() != null && getIntent().getBooleanExtra("off", false)) {
            ui.postDelayed(new Runnable() {
                public void run() { stop(); }
            }, 1200);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(tick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        askingPerm = false;
        // 通知被拒也不影响共享本身，只是没有那条常驻通知
        if (code == 9) start();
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
            public void onClick(View v) { finish(); }
        });
        bar.addView(back);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WC, 1f);
        clp.leftMargin = Ui.dp(this, 6);
        col.setLayoutParams(clp);

        TextView title = new TextView(this);
        title.setText(L.t("用浏览器看手机", "Phone in your browser"));
        title.setTextSize(17f);
        title.setTextColor(Ui.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        col.addView(title);

        TextView sub = new TextView(this);
        sub.setTextSize(11f);
        sub.setTextColor(Ui.DIM);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setText(dir == null ? "" : dir.getName());
        col.addView(sub);
        bar.addView(col);
        bar.addView(Ui.langPill(this));
        top.addView(bar);

        ScrollView sc = new ScrollView(this);
        sc.setLayoutParams(new LinearLayout.LayoutParams(MP, 0, 1f));
        sc.setFillViewport(true);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 20));
        sc.addView(body);

        // 一句话说明
        TextView lead = new TextView(this);
        lead.setText(L.t("手机连的 Wi-Fi 和电脑是同一个，电脑浏览器扫下面的码就能看这个文件夹。",
                "Join the same Wi-Fi on both. Scan the code below with your computer "
                        + "and this folder opens in the browser."));
        lead.setTextSize(13f);
        lead.setTextColor(Ui.SUB);
        lead.setLineSpacing(0, 1.35f);
        body.addView(lead, box(0, 0, 0, 12));

        // 二维码卡片
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(Ui.pill(Ui.BG2, 16));
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        body.addView(card, box(0, 0, 0, 12));

        int side = Math.min(Ui.dp(this, 264), getResources().getDisplayMetrics().widthPixels
                - Ui.dp(this, 16 * 2 + 14 * 2));
        qr = new QrView(this);
        qr.setLayoutParams(new LinearLayout.LayoutParams(side, side));
        card.addView(qr);

        tvUrl = new TextView(this);
        // 地址四十来个字符、又没有空格可以断行，固定字号必然在某些机器上被裁掉半截口令。
        // 交给系统按可用宽度自己缩（8~13sp），保证整条永远能放下。
        tvUrl.setTextColor(Ui.SUB);
        tvUrl.setTypeface(Typeface.MONOSPACE);
        if (Build.VERSION.SDK_INT >= 26) {
            tvUrl.setAutoSizeTextTypeUniformWithConfiguration(8, 13, 1,
                    android.util.TypedValue.COMPLEX_UNIT_SP);
        } else {
            tvUrl.setTextSize(10f);
        }
        tvUrl.setGravity(Gravity.CENTER);
        tvUrl.setTextIsSelectable(true);
        tvUrl.setPadding(0, Ui.dp(this, 10), 0, 0);
        tvUrl.setSingleLine(false);
        tvUrl.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { copyUrl(); }
        });
        card.addView(tvUrl, new LinearLayout.LayoutParams(MP, WC));

        // 状态与按钮
        tvState = new TextView(this);
        tvState.setTextSize(12f);
        tvState.setTextColor(Ui.DIM);
        tvState.setGravity(Gravity.CENTER);
        tvState.setLineSpacing(0, 1.3f);
        body.addView(tvState, box(0, 0, 0, 12));

        btn = new TextView(this);
        btn.setTextSize(15f);
        btn.setGravity(Gravity.CENTER);
        btn.setTextColor(0xFFFFFFFF);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btn.setPadding(0, Ui.dp(this, 13), 0, Ui.dp(this, 13));
        btn.setBackground(Ui.pill(Ui.ACCENT, 12));
        btn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (WebServer.isOn()) stop();
                else start();
            }
        });
        body.addView(btn, box(0, 0, 0, 14));

        // 规则说明
        TextView rules = new TextView(this);
        rules.setText(L.t(
                "・只读：对方只能看和下载，不能上传、改名、删除\n"
                        + "・只开这一个文件夹，Android 目录和存储根不能开\n"
                        + "・5 分钟没人访问、或开满 30 分钟，自动关\n"
                        + "・口令每次开启重新生成，关掉立即作废\n"
                        + "・不连互联网：只有这个 Wi-Fi 里的设备能打开",
                "· Read-only: view and download, nothing can be changed\n"
                        + "· Only this one folder; the storage root and Android/ are refused\n"
                        + "· Closes itself after 5 idle minutes, or 30 minutes at most\n"
                        + "· A fresh token every time, void the moment you stop\n"
                        + "· No internet: only devices on this Wi-Fi can open it"));
        rules.setTextSize(12f);
        rules.setTextColor(Ui.DIM);
        rules.setLineSpacing(0, 1.5f);
        body.addView(rules);

        top.addView(sc);
        setContentView(top);
        paintState();
    }

    /** 统一的间距盒子。 */
    private LinearLayout.LayoutParams box(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MP, WC);
        p.leftMargin = Ui.dp(this, l);
        p.topMargin = Ui.dp(this, t);
        p.rightMargin = Ui.dp(this, r);
        p.bottomMargin = Ui.dp(this, b);
        return p;
    }

    // ------------------------------------------------------------ 状态

    private void paintState() {
        WebServer w = WebServer.get();
        boolean on = w != null;

        if (on) {
            String url = w.url();
            if (!url.equals(shownUrl)) {
                shownUrl = url;
                try {
                    qr.setMatrix(Qr.encode(url));
                } catch (Throwable t) {
                    qr.setMatrix(null);
                }
                tvUrl.setText(url);
            }
            qr.setVisibility(View.VISIBLE);
            tvUrl.setVisibility(View.VISIBLE);

            int left = Math.min(w.idleLeft(), w.lifeLeft());
            String time = left / 60 + ":" + (left % 60 < 10 ? "0" : "") + (left % 60);
            String doing = w.doing();
            String line;
            if (doing != null && doing.length() > 0) {
                line = L.t("正在发送：" + doing, "Sending: " + doing);
            } else {
                line = L.t("已被访问 " + w.hits() + " 次 ・ " + time + " 后自动关",
                        w.hits() + " visits · closes in " + time);
            }
            tvState.setText(line + "\n" + L.t("点地址可以复制", "Tap the address to copy"));
            btn.setText(L.t("停止共享", "Stop sharing"));
            btn.setBackground(Ui.pill(Ui.DANGER, 12));
        } else {
            shownUrl = "";
            qr.setMatrix(null);
            qr.setVisibility(problem == null ? View.GONE : View.GONE);
            tvUrl.setVisibility(View.GONE);
            if (problem != null) {
                tvState.setText(problem);
                btn.setText(L.t("换个文件夹", "Pick another folder"));
                btn.setBackground(Ui.pill(Ui.DIM, 12));
            } else {
                tvState.setText(L.t("还没开。点下面的按钮，再把手机连到和电脑同一个 Wi-Fi。",
                        "Not started yet. Tap below, and make sure both are on the same Wi-Fi."));
                btn.setText(L.t("开始共享", "Start sharing"));
                btn.setBackground(Ui.pill(Ui.ACCENT, 12));
            }
        }
    }

    // ------------------------------------------------------------ 动作

    private void start() {
        if (problem != null) {
            Toast.makeText(this, problem, Toast.LENGTH_LONG).show();
            return;
        }
        if (WebServer.isOn()) {
            paintState();
            return;
        }
        if (!askingPerm && needNotifPerm()) {
            askingPerm = true;
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 9);
            return;
        }
        try {
            ShareService.start(this, dir);
        } catch (Throwable t) {
            String why = t.getMessage() == null ? t.toString() : t.getMessage();
            Toast.makeText(this, why, Toast.LENGTH_LONG).show();
            return;
        }
        ui.postDelayed(new Runnable() {
            public void run() { paintState(); }
        }, 500);
    }

    private void stop() {
        ShareService.stop(this);
        ui.postDelayed(new Runnable() {
            public void run() { paintState(); }
        }, 350);
    }

    private boolean needNotifPerm() {
        if (Build.VERSION.SDK_INT < 33) return false;
        return checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != PackageManager.PERMISSION_GRANTED;
    }

    private void copyUrl() {
        WebServer w = WebServer.get();
        if (w == null) return;
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("url", w.url()));
            Toast.makeText(this, L.t("地址已复制", "Address copied"), Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, L.t("复制失败", "Copy failed"), Toast.LENGTH_SHORT).show();
        }
    }
}
