/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.io.File;

/**
 * 让「用浏览器看手机」在切到别的应用之后还活着。
 *
 * 为什么非要一个前台服务：用户开了共享，把 Sextant 收到后台，去电脑上打开
 * 浏览器 —— 这个过程里 Android 随时会把普通进程回收，页面就 404 了。
 * 前台服务带一条通知，系统不会轻易杀，用户也随时看得见「现在正开着」。
 *
 * 这里不自己实现任何网络逻辑，只做三件事：起停 WebServer、把状态写进通知、
 * 服务被系统叫停时把 WebServer 一起关掉。
 */
public class ShareService extends Service {

    public static final String ACTION_START = "cn.lanlan.sextant.SHARE_START";
    public static final String ACTION_STOP = "cn.lanlan.sextant.SHARE_STOP";
    public static final String EXTRA_DIR = "dir";

    private static final String CH = "share";
    private static final int NID = 0x5EA1;
    private static final long TICK_MS = 8000;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private String dirPath = "";
    private String lastText = "";

    private final Runnable tick = new Runnable() {
        public void run() {
            refresh();
            ui.postDelayed(this, TICK_MS);
        }
    };

    /** 服务是不是已经在跑（界面用它决定要不要发停止指令）。 */
    public static boolean running() {
        return WebServer.isOn();
    }

    /** 从任何地方开共享。 */
    public static void start(Context c, File dir) {
        Intent i = new Intent(c, ShareService.class);
        i.setAction(ACTION_START);
        i.putExtra(EXTRA_DIR, dir.getAbsolutePath());
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    public static void stop(Context c) {
        Intent i = new Intent(c, ShareService.class);
        i.setAction(ACTION_STOP);
        try {
            c.startService(i);
        } catch (Throwable t) {
            WebServer.stop(L.t("已停止共享。", "Sharing stopped."));
        }
    }

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        channel();
    }

    @Override
    public int onStartCommand(Intent it, int flags, int startId) {
        String action = it == null ? "" : String.valueOf(it.getAction());

        if (ACTION_STOP.equals(action)) {
            WebServer.stop(L.t("已停止共享。", "Sharing stopped."));
            stopSelf();
            return START_NOT_STICKY;
        }

        String p = it == null ? null : it.getStringExtra(EXTRA_DIR);
        if (p != null && p.length() > 0) dirPath = p;

        // 服务被系统重启时 it 是 null，用 WebServer 现有的根目录撑着；
        // 两者都没有就只能停。
        File dir = null;
        if (WebServer.isOn()) {
            dir = null;                       // 已经在跑，什么都不做
        } else if (dirPath.length() > 0) {
            dir = new File(dirPath);
        }
        if (!WebServer.isOn() && dir == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!WebServer.isOn() && dir != null) {
            try {
                WebServer.start(dir);
            } catch (Throwable t) {
                String why = t.getMessage() == null ? t.toString() : t.getMessage();
                WebServer.stop(why);
                notifyFatal(why);
                stopSelf();
                return START_NOT_STICKY;
            }
        }

        WebServer.setOnChange(new Runnable() {
            public void run() { ui.post(new Runnable() { public void run() { refresh(); } }); }
        });

        startForegroundSafely();
        ui.removeCallbacks(tick);
        ui.post(tick);
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        WebServer.setOnChange(null);
        WebServer.stop(L.t("共享已结束。", "Sharing ended."));
        super.onDestroy();
    }

    // ------------------------------------------------------------ 通知

    private void channel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel c = new NotificationChannel(CH,
                L.t("局域网共享", "Sharing over Wi-Fi"), NotificationManager.IMPORTANCE_LOW);
        c.setShowBadge(false);
        c.enableVibration(false);
        c.setSound(null, null);
        nm.createNotificationChannel(c);
    }

    private void startForegroundSafely() {
        try {
            startForeground(NID, build());
        } catch (Throwable t) {
            // 少数机型在电量极低或后台限制很严时会拒绝，此时服务照跑但没通知，
            // 不要因为一条通知把功能整个掐掉。
            android.util.Log.w("SextantShare", "startForeground 失败：" + t);
        }
    }

    private void refresh() {
        if (!WebServer.isOn()) {
            // 自己关掉了（超时、换网、口令被猜），跟着收摊
            stopSelf();
            return;
        }
        WebServer w = WebServer.get();
        String text = w == null ? "" : detail(w);
        if (!text.equals(lastText)) {
            lastText = text;
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                try { nm.notify(NID, build()); } catch (Throwable t) { android.util.Log.w("SextantShare", "刷新通知失败：" + t); }
            }
        }
    }

    private String detail(WebServer w) {
        int idle = w.idleLeft();
        int life = w.lifeLeft();
        int sec = Math.min(idle, life);
        int min = Math.max(0, (sec + 59) / 60);
        return L.t("还剩 " + min + " 分钟 ・ 已被访问 " + w.hits() + " 次",
                min + " min left · " + w.hits() + " visits");
    }

    private Notification build() {
        WebServer w = WebServer.get();
        String name = w == null ? (dirPath.length() > 0 ? new File(dirPath).getName() : "")
                : w.rootName();
        String title = L.t("正在共享 " + name, "Sharing " + name);
        String text = w == null ? L.t("准备中…", "Starting…") : detail(w);

        Intent open = new Intent(this, ShareActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23
                        ? PendingIntent.FLAG_IMMUTABLE : 0));

        Intent stop = new Intent(this, ShareService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent ps = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23
                        ? PendingIntent.FLAG_IMMUTABLE : 0));

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_menu_share)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setContentIntent(pi)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        L.t("停止", "Stop"), ps).build());
        if (Build.VERSION.SDK_INT >= 21) b.setCategory(Notification.CATEGORY_SERVICE);
        return b.build();
    }

    /** 开服务失败时留一条通知，免得用户只看到界面没反应。 */
    private void notifyFatal(String why) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, CH) : new Notification.Builder(this);
            b.setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle(L.t("没能开启共享", "Could not start sharing"))
                    .setContentText(why)
                    .setAutoCancel(true);
            nm.notify(NID + 1, b.build());
        } catch (Throwable t) {
            android.util.Log.w("SextantShare", "notifyFatal 失败：" + t);
        }
    }
}
