/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

/**
 * 配色、尺寸、图标。全部自绘，不依赖任何图片资源 —— APK 里没有一张图，
 * 图标按扩展名现画并缓存，几十种类型只占几十个 bitmap。
 *
 * 配色是可变的：建界面之前先 applyTheme()，之后所有 Ui.XXX 读到的都是那套值。
 * 切主题靠重建 Activity，不去逐个 View 刷色。
 */
public final class Ui {

    // ---- 浅色（默认值，写在这里是为了没调 applyTheme 时也不至于全黑）
    public static int BG        = 0xFFFFFFFF;
    public static int BG2       = 0xFFF7F8FA;
    public static int INK       = 0xFF1B1D21;
    public static int SUB       = 0xFF6E7580;
    public static int DIM       = 0xFF9AA1AC;
    public static int LINE      = 0xFFE8EAEE;
    public static int ACCENT    = 0xFF2F6FEB;
    public static int ACCENT_BG = 0xFFEAF1FE;
    public static int FIELD     = 0xFFF4F5F7;   // 输入框底
    public static int WARN_BG   = 0xFFFFF7E6;   // 权限横幅
    public static int WARN_INK  = 0xFF8A6D3B;
    public static int DANGER    = 0xFFD9534F;   // 删除、清空
    public static int RING      = 0xFFCBD1DA;   // 未勾选的圈
    public static int TRASH_TINT= 0xFFB0B6C0;

    // 文件夹图标三色：背签 / 正面 / 描边
    public static int FOLD_BACK = 0xFFC9DCFA;
    public static int FOLD_FACE = 0xFFE3EDFD;
    public static int FOLD_EDGE = 0xFFB9D0F2;

    // ---- 主题
    public static final int THEME_AUTO = 0, THEME_LIGHT = 1, THEME_DARK = 2;
    /** 用户选的模式：0 跟系统 / 1 浅色 / 2 深色 */
    public static int themeMode = THEME_AUTO;
    /** 当前实际是不是深色 */
    public static boolean dark;

    private static final String PREF = "sextant";
    private static final String KEY_THEME = "theme";
    private static SharedPreferences sp;

    private static float density = 0f;

    private Ui() {}

    public static void init(Context c) {
        if (density == 0f) {
            density = c.getResources().getDisplayMetrics().density;
        }
    }

    private static SharedPreferences sp(Context c) {
        if (sp == null) sp = c.getApplicationContext().getSharedPreferences(PREF, 0);
        return sp;
    }

    /** 读偏好 + 系统深色开关，把配色字段刷成当前该用的那套。建界面之前调一次。 */
    public static void applyTheme(Context c) {
        themeMode = sp(c).getInt(KEY_THEME, THEME_AUTO);
        boolean sysDark = (c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        dark = themeMode == THEME_DARK || (themeMode == THEME_AUTO && sysDark);
        if (dark) {
            BG         = 0xFF121418;
            BG2        = 0xFF1B1E24;
            INK        = 0xFFE6E9EE;
            SUB        = 0xFFA0A7B2;
            DIM        = 0xFF6E7580;
            LINE       = 0xFF2B2F37;
            ACCENT     = 0xFF6D9BF5;
            ACCENT_BG  = 0xFF1D2A44;
            FIELD      = 0xFF23272F;
            WARN_BG    = 0xFF3A2F1C;
            WARN_INK   = 0xFFE0C48A;
            DANGER     = 0xFFE4695F;
            RING       = 0xFF454B55;
            TRASH_TINT = 0xFF7A828E;
            FOLD_BACK  = 0xFF33456A;
            FOLD_FACE  = 0xFF25324A;
            FOLD_EDGE  = 0xFF41567E;
        } else {
            BG         = 0xFFFFFFFF;
            BG2        = 0xFFF7F8FA;
            INK        = 0xFF1B1D21;
            SUB        = 0xFF6E7580;
            DIM        = 0xFF9AA1AC;
            LINE       = 0xFFE8EAEE;
            ACCENT     = 0xFF2F6FEB;
            ACCENT_BG  = 0xFFEAF1FE;
            FIELD      = 0xFFF4F5F7;
            WARN_BG    = 0xFFFFF7E6;
            WARN_INK   = 0xFF8A6D3B;
            DANGER     = 0xFFD9534F;
            RING       = 0xFFCBD1DA;
            TRASH_TINT = 0xFFB0B6C0;
            FOLD_BACK  = 0xFFC9DCFA;
            FOLD_FACE  = 0xFFE3EDFD;
            FOLD_EDGE  = 0xFFB9D0F2;
        }
    }

    public static void setThemeMode(Context c, int mode) {
        themeMode = mode;
        sp(c).edit().putInt(KEY_THEME, mode).apply();
        applyTheme(c);
    }

    /** 主题菜单上那个勾，用文字比用图标省事。 */
    public static String themeName(int mode) {
        if (mode == THEME_LIGHT) return L.t("浅色", "Light");
        if (mode == THEME_DARK) return L.t("深色", "Dark");
        return L.t("跟随系统", "Follow system");
    }

    /**
     * 弹窗工厂。系统对话框只有浅、深两套，按当前实际深浅挑一个套上。
     * 不套的话，界面是深色、弹窗却是白的，或者反过来 —— 白底黑字变白底浅灰字。
     */
    public static android.app.AlertDialog.Builder dlg(android.content.Context c) {
        android.content.Context ctx = new android.view.ContextThemeWrapper(c,
                dark ? android.R.style.Theme_Material_Dialog_Alert
                     : android.R.style.Theme_Material_Light_Dialog_Alert);
        return new android.app.AlertDialog.Builder(ctx);
    }

    /**
     * 调试用：带 --ez wake true 启动时点亮屏幕并越过锁屏。
     * MIUI 不给 adb 注入按键（INJECT_EVENTS），屏幕熄了就没法截图；
     * 平时不带这个参数，什么都不做。
     */
    public static void wakeForTest(android.app.Activity a, android.content.Intent i) {
        if (i == null || !i.getBooleanExtra("wake", false)) return;
        a.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    public static int dp(Context c, float v) {
        init(c);
        return (int) (v * density + 0.5f);
    }

    public static float sp(Context c, float v) {
        return v * c.getResources().getDisplayMetrics().scaledDensity;
    }

    /** 类型配色：底色 + 字色。 */
    private static final String[] DOC_EXT  = {"pdf", "doc", "docx", "xls", "xlsx",
                                              "ppt", "pptx", "epub", "mobi", "azw3"};
    private static final String[] IMG_EXT  = {"jpg", "jpeg", "png", "gif", "webp",
                                              "bmp", "heic", "svg"};
    private static final String[] AUD_EXT  = {"mp3", "m4a", "aac", "flac", "wav",
                                              "ogg", "opus", "wma", "amr"};
    private static final String[] VID_EXT  = {"mp4", "mkv", "avi", "mov", "webm",
                                              "ts", "flv", "3gp"};
    private static final String[] ZIP_EXT  = {"zip", "rar", "7z", "tar", "gz", "bz2", "xz"};

    private static int[] colorsFor(String ext) {
        int[] c = colorsForLight(ext);
        if (!dark) return c;
        // 深色下把浅底换成半透明同色系，字换成亮一档，不然一排格子全是白块
        return new int[]{0xFF000000 | (c[0] & 0x00FFFFFF) | 0x33000000, brighten(c[1])};
    }

    private static int[] colorsForLight(String ext) {
        if (ext == null || ext.length() == 0) return new int[]{0xFFF1F3F5, 0xFF7B838F};
        if (in(ext, DOC_EXT)) return new int[]{0xFFFDECEC, 0xFFD9534F};
        if (in(ext, IMG_EXT)) return new int[]{0xFFE9F7EF, 0xFF2E9E62};
        if (in(ext, AUD_EXT)) return new int[]{0xFFFDF3E3, 0xFFD98324};
        if (in(ext, VID_EXT)) return new int[]{0xFFF0EBFB, 0xFF7B5BD6};
        if (in(ext, ZIP_EXT)) return new int[]{0xFFF5EFE3, 0xFF9A7B3F};
        if ("txt".equals(ext) || "md".equals(ext) || "log".equals(ext)
                || "json".equals(ext) || "xml".equals(ext) || "csv".equals(ext)) {
            return new int[]{0xFFEEF2F8, 0xFF5B7C99};
        }
        if ("apk".equals(ext)) return new int[]{0xFFE9F7EF, 0xFF3A9E62};
        return new int[]{0xFFF1F3F5, 0xFF7B838F};
    }

    /** 把颜色往白里提，深色底上用。 */
    private static int brighten(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        r = Math.min(255, (int) (r + (255 - r) * 0.42f));
        g = Math.min(255, (int) (g + (255 - g) * 0.42f));
        b = Math.min(255, (int) (b + (255 - b) * 0.42f));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static boolean in(String s, String[] arr) {
        for (String a : arr) if (a.equals(s)) return true;
        return false;
    }

    public static String extOf(String name) {
        int i = name.lastIndexOf('.');
        if (i <= 0 || i == name.length() - 1) return "";
        return name.substring(i + 1).toLowerCase();
    }

    public static boolean isImage(String name) {
        return in(extOf(name), IMG_EXT);
    }

    public static boolean isVideo(String name) {
        return in(extOf(name), VID_EXT);
    }

    /** 画一个 40dp 的图标：文件夹是夹子，文件是圆角方块 + 扩展名。 */
    public static Bitmap icon(Context c, String name, boolean dir) {
        return icon(c, name, dir, dp(c, 40));
    }

    public static Bitmap icon(Context c, String name, boolean dir, int px) {
        int s = px;
        Bitmap bm = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float r = dp(c, 7);
        float k = s / (float) dp(c, 40);   // 尺寸不是 40dp 时按比例缩

        if (dir) {
            p.setColor(FOLD_BACK);
            p.setStyle(Paint.Style.FILL);
            cv.drawRoundRect(new RectF(dp(c, 2) * k, dp(c, 4) * k,
                            s * 0.48f, dp(c, 15) * k), dp(c, 4), dp(c, 4), p);
            p.setColor(FOLD_FACE);
            cv.drawRoundRect(new RectF(dp(c, 2) * k, dp(c, 11) * k,
                    s - dp(c, 2) * k, s - dp(c, 4) * k), r, r, p);
            p.setColor(FOLD_EDGE);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(c, 1.2f));
            cv.drawRoundRect(new RectF(dp(c, 2) * k, dp(c, 11) * k,
                    s - dp(c, 2) * k, s - dp(c, 4) * k), r, r, p);
            return bm;
        }

        String ext = extOf(name);
        int[] cw = colorsFor(ext);
        p.setColor(cw[0]);
        p.setStyle(Paint.Style.FILL);
        cv.drawRoundRect(new RectF(dp(c, 3) * k, dp(c, 3) * k,
                s - dp(c, 3) * k, s - dp(c, 3) * k), r, r, p);

        String tag = ext.length() == 0 ? "·" : ext.toUpperCase();
        if (tag.length() > 4) tag = tag.substring(0, 4);
        p.setColor(cw[1]);
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        float size = dp(c, tag.length() >= 4 ? 10.5f : 12.5f) * k;
        p.setTextSize(size);
        p.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = p.getFontMetrics();
        float baseY = s / 2f - (fm.ascent + fm.descent) / 2f;
        cv.drawText(tag, s / 2f, baseY, p);
        return bm;
    }

    /** 勾选圈：选择模式下画在行尾。 */
    public static Bitmap check(Context c, boolean on) {
        int s = dp(c, 22);
        Bitmap bm = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float pad = dp(c, 1.5f);
        if (on) {
            p.setColor(ACCENT);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(s / 2f, s / 2f, s / 2f - pad, p);
            p.setColor(dark ? 0xFF12161C : 0xFFFFFFFF);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(c, 2.2f));
            p.setStrokeCap(Paint.Cap.ROUND);
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(s * 0.29f, s * 0.52f);
            path.lineTo(s * 0.44f, s * 0.67f);
            path.lineTo(s * 0.72f, s * 0.35f);
            cv.drawPath(path, p);
        } else {
            p.setColor(RING);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(c, 1.6f));
            cv.drawCircle(s / 2f, s / 2f, s / 2f - pad - dp(c, 0.8f), p);
        }
        return bm;
    }

    /** 顶部工具按钮的图标（返回 / 更多 / 排序 / 收藏 / 回收站），纯线条。 */
    public static Bitmap glyph(Context c, String kind, int color) {
        int s = dp(c, 24);
        Bitmap bm = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(c, 2f));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        android.graphics.Path path = new android.graphics.Path();

        if ("back".equals(kind)) {
            path.moveTo(s * 0.60f, s * 0.24f);
            path.lineTo(s * 0.34f, s * 0.50f);
            path.lineTo(s * 0.60f, s * 0.76f);
            cv.drawPath(path, p);
        } else if ("more".equals(kind)) {
            p.setStyle(Paint.Style.FILL);
            float rr = dp(c, 1.7f);
            cv.drawCircle(s / 2f, s * 0.24f, rr, p);
            cv.drawCircle(s / 2f, s * 0.50f, rr, p);
            cv.drawCircle(s / 2f, s * 0.76f, rr, p);
        } else if ("sort".equals(kind)) {
            path.moveTo(s * 0.22f, s * 0.32f);
            path.lineTo(s * 0.78f, s * 0.32f);
            path.moveTo(s * 0.30f, s * 0.50f);
            path.lineTo(s * 0.70f, s * 0.50f);
            path.moveTo(s * 0.40f, s * 0.68f);
            path.lineTo(s * 0.60f, s * 0.68f);
            cv.drawPath(path, p);
        } else if ("plus".equals(kind)) {
            path.moveTo(s * 0.50f, s * 0.26f);
            path.lineTo(s * 0.50f, s * 0.74f);
            path.moveTo(s * 0.26f, s * 0.50f);
            path.lineTo(s * 0.74f, s * 0.50f);
            cv.drawPath(path, p);
        } else if ("search".equals(kind)) {
            cv.drawCircle(s * 0.44f, s * 0.43f, s * 0.21f, p);
            path.moveTo(s * 0.59f, s * 0.58f);
            path.lineTo(s * 0.78f, s * 0.77f);
            cv.drawPath(path, p);
        } else if ("close".equals(kind)) {
            path.moveTo(s * 0.30f, s * 0.30f);
            path.lineTo(s * 0.70f, s * 0.70f);
            path.moveTo(s * 0.70f, s * 0.30f);
            path.lineTo(s * 0.30f, s * 0.70f);
            cv.drawPath(path, p);
        } else if ("net".equals(kind)) {
            cv.drawRoundRect(new RectF(s * 0.20f, s * 0.20f, s * 0.80f, s * 0.46f),
                    s * 0.06f, s * 0.06f, p);
            cv.drawRoundRect(new RectF(s * 0.20f, s * 0.54f, s * 0.80f, s * 0.80f),
                    s * 0.06f, s * 0.06f, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(s * 0.68f, s * 0.33f, s * 0.038f, p);
            cv.drawCircle(s * 0.68f, s * 0.67f, s * 0.038f, p);
        } else if ("archive".equals(kind)) {
            cv.drawRoundRect(new RectF(s * 0.18f, s * 0.34f, s * 0.82f, s * 0.82f),
                    s * 0.05f, s * 0.05f, p);
            path.moveTo(s * 0.28f, s * 0.34f);
            path.lineTo(s * 0.72f, s * 0.34f);
            path.moveTo(s * 0.42f, s * 0.56f);
            path.lineTo(s * 0.58f, s * 0.56f);
            cv.drawPath(path, p);
        } else if ("star".equals(kind)) {
            // 五角星，收藏用
            double cx = s / 2.0, cy = s * 0.53, R = s * 0.34, r2 = s * 0.145;
            for (int i = 0; i < 10; i++) {
                double ang = -Math.PI / 2 + i * Math.PI / 5;
                double rr = (i % 2 == 0) ? R : r2;
                float x = (float) (cx + rr * Math.cos(ang));
                float y = (float) (cy + rr * Math.sin(ang));
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            cv.drawPath(path, p);
        } else if ("trash".equals(kind)) {
            // 垃圾桶：盖 + 桶身 + 两道竖线
            path.moveTo(s * 0.20f, s * 0.30f);
            path.lineTo(s * 0.80f, s * 0.30f);
            path.moveTo(s * 0.40f, s * 0.30f);
            path.lineTo(s * 0.42f, s * 0.20f);
            path.lineTo(s * 0.58f, s * 0.20f);
            path.lineTo(s * 0.60f, s * 0.30f);
            cv.drawPath(path, p);
            cv.drawRoundRect(new RectF(s * 0.26f, s * 0.32f, s * 0.74f, s * 0.82f),
                    s * 0.05f, s * 0.05f, p);
            path.reset();
            path.moveTo(s * 0.42f, s * 0.44f);
            path.lineTo(s * 0.42f, s * 0.70f);
            path.moveTo(s * 0.58f, s * 0.44f);
            path.lineTo(s * 0.58f, s * 0.70f);
            cv.drawPath(path, p);
        } else if ("paste".equals(kind)) {
            // 剪贴板：外框 + 上方夹子
            cv.drawRoundRect(new RectF(s * 0.22f, s * 0.24f, s * 0.78f, s * 0.84f),
                    s * 0.07f, s * 0.07f, p);
            cv.drawRoundRect(new RectF(s * 0.38f, s * 0.16f, s * 0.62f, s * 0.32f),
                    s * 0.05f, s * 0.05f, p);
        }
        return bm;
    }

    /**
     * 语言胶囊：给各页顶栏最右用。点了切语言并回主界面。
     * 浅蓝底 + 蓝字，比图标显眼，一眼知道能点。
     */
    public static android.widget.TextView langPill(final android.app.Activity a) {
        android.widget.TextView tv = new android.widget.TextView(a);
        tv.setText(L.toggleLabel());
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextColor(ACCENT);
        tv.setGravity(android.view.Gravity.CENTER);
        android.graphics.drawable.GradientDrawable g =
                new android.graphics.drawable.GradientDrawable();
        g.setColor(ACCENT_BG);
        g.setCornerRadius(dp(a, 11));
        tv.setBackground(g);
        tv.setPadding(dp(a, 10), dp(a, 5), dp(a, 10), dp(a, 5));
        android.widget.LinearLayout.LayoutParams lp =
                new android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(a, 2);
        lp.rightMargin = dp(a, 3);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(new android.view.View.OnClickListener() {
            public void onClick(android.view.View v) {
                L.switchToMain(a, !L.en);
            }
        });
        return tv;
    }

    /** 抽屉式弹窗的圆角底色，深色下不至于是一块白。 */
    public static android.graphics.drawable.GradientDrawable pill(int color, float radius) {
        android.graphics.drawable.GradientDrawable g =
                new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    /** 应用标记：跟启动图标同款，深墨蓝圆角 + 白指北针。关于页顶上用。 */
    public static Bitmap appMark(Context c, int size) {
        Bitmap bm = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float r = size * 0.22f;
        p.setColor(0xFF1B2A4A);
        p.setStyle(Paint.Style.FILL);
        cv.drawRoundRect(new RectF(0, 0, size, size), r, r, p);

        float cx = size / 2f, cy = size * 0.40f;
        float half = size * 0.088f, ru = size * 0.25f, rd = size * 0.205f;
        android.graphics.Path path = new android.graphics.Path();
        p.setColor(0xFFF8FBFF);
        path.moveTo(cx, cy - ru);
        path.lineTo(cx - half, cy);
        path.lineTo(cx + half, cy);
        path.close();
        cv.drawPath(path, p);

        p.setColor(0xFF8AA8D6);
        path.reset();
        path.moveTo(cx - half, cy);
        path.lineTo(cx + half, cy);
        path.lineTo(cx, cy + rd);
        path.close();
        cv.drawPath(path, p);
        return bm;
    }

    public static String size(long b) {
        if (b < 0) return "";
        if (b < 1024L) return b + " B";
        double k = b / 1024.0;
        if (k < 1024) return trim(k) + " KB";
        double m = k / 1024.0;
        if (m < 1024) return trim(m) + " MB";
        return trim(m / 1024.0) + " GB";
    }

    private static String trim(double v) {
        if (v >= 100) return String.valueOf(Math.round(v));
        if (v >= 10) return String.format(java.util.Locale.US, "%.1f", v);
        return String.format(java.util.Locale.US, "%.2f", v);
    }

    public static String when(long ms) {
        if (ms <= 0) return "";
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(ms);
        java.util.Calendar now = java.util.Calendar.getInstance();
        boolean sameYear = c.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR);
        if (L.en) {
            // 英文用 Dec 6 / Dec 6, 2025，比 12月6日 好读
            String md = new java.text.SimpleDateFormat("MMM d", java.util.Locale.US)
                    .format(c.getTime());
            return sameYear ? md : md + ", " + c.get(java.util.Calendar.YEAR);
        }
        String md = String.format(java.util.Locale.US, "%d月%d日",
                c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH));
        if (!sameYear) return c.get(java.util.Calendar.YEAR) + "年" + md;
        return md;
    }

    /** 属性页要的完整时间：2026-12-06 21:30 */
    public static String stamp(long ms) {
        if (ms <= 0) return "—";
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(ms);
        return String.format(java.util.Locale.US, "%d-%02d-%02d %02d:%02d",
                c.get(java.util.Calendar.YEAR),
                c.get(java.util.Calendar.MONTH) + 1,
                c.get(java.util.Calendar.DAY_OF_MONTH),
                c.get(java.util.Calendar.HOUR_OF_DAY),
                c.get(java.util.Calendar.MINUTE));
    }

    /** 类型的中文说法，属性页用。 */
    public static String typeName(String ext, boolean dir) {
        if (dir) return L.t("文件夹", "Folder");
        if (ext == null || ext.length() == 0) return L.t("文件", "File");
        if (in(ext, DOC_EXT)) return L.t("文档 · ", "Document · ") + ext.toUpperCase();
        if (in(ext, IMG_EXT)) return L.t("图片 · ", "Image · ") + ext.toUpperCase();
        if (in(ext, AUD_EXT)) return L.t("音频 · ", "Audio · ") + ext.toUpperCase();
        if (in(ext, VID_EXT)) return L.t("视频 · ", "Video · ") + ext.toUpperCase();
        if (in(ext, ZIP_EXT)) return L.t("压缩包 · ", "Archive · ") + ext.toUpperCase();
        if ("apk".equals(ext)) return L.t("安装包 · APK", "Package · APK");
        if ("txt".equals(ext) || "md".equals(ext) || "log".equals(ext)
                || "json".equals(ext) || "xml".equals(ext) || "csv".equals(ext)) {
            return L.t("文本 · ", "Text · ") + ext.toUpperCase();
        }
        return L.t("文件 · ", "File · ") + ext.toUpperCase();
    }
}
