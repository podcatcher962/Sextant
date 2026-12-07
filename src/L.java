/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * 界面语言。只有两种：中文、English。
 *
 * 做法是每个界面文字写成 L.t("中文", "English")，切换后重建 Activity。
 * 没用 Android 的 res/values-en 那套，因为界面全在代码里拼，没有 XML 布局，
 * 用资源反而要多一层 indirection，还容易漏。
 *
 * 首次启动跟系统语言走：中文系统给中文，其它给英文。之后记住用户的选择。
 */
public final class L {

    /** true = English。全局唯一开关，切了之后所有界面读到的都是新值。 */
    public static boolean en;

    private static final String PREF = "sextant";
    private static final String KEY = "lang";
    private static SharedPreferences sp;

    private L() {}

    public static void load(Context c) {
        if (sp == null) sp = c.getApplicationContext().getSharedPreferences(PREF, 0);
        String v = sp.getString(KEY, "");
        if (v.length() == 0) {
            // 没选过：系统是中文就给中文，其它一律英文
            en = !Locale.getDefault().getLanguage().startsWith("zh");
        } else {
            en = "en".equals(v);
        }
    }

    public static void save(Context c, boolean english) {
        en = english;
        if (sp == null) sp = c.getApplicationContext().getSharedPreferences(PREF, 0);
        sp.edit().putString(KEY, english ? "en" : "zh").apply();
    }

    /** 取当前语言的文案。 */
    public static String t(String zh, String en) {
        return L.en ? en : zh;
    }

    /** 切换按钮上显示的字：现在是中文就提示「EN」，现在是英文就提示「中」。 */
    public static String toggleLabel() {
        return en ? "中" : "EN";
    }

    /**
     * 从别的页面切语言：记住选择，清栈回到主界面。
     * 各页重建各自的界面成本高、还容易漏，统一回首页最稳。
     */
    public static void switchToMain(android.app.Activity a, boolean english) {
        save(a, english);
        android.content.Intent i =
                new android.content.Intent(a, MainActivity.class);
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                | android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION);
        a.startActivity(i);
        a.finish();
        a.overridePendingTransition(0, 0);
    }
}
