/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;

/**
 * 收藏夹。存成一条多行字符串，一行一个绝对路径，顺序就是用户加的顺序。
 * 用 SharedPreferences 而不是文件：条目本来就少，不值得为它开一个目录。
 */
public final class Fav {

    private static final String PREF = "sextant";
    private static final String KEY = "favs";

    private Fav() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, 0);
    }

    public static ArrayList<String> load(Context c) {
        ArrayList<String> out = new ArrayList<String>();
        String all = sp(c).getString(KEY, "");
        for (String line : all.split("\n")) {
            String p = line.trim();
            if (p.length() > 0 && !out.contains(p)) out.add(p);
        }
        return out;
    }

    private static void store(Context c, ArrayList<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String p : list) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(p);
        }
        sp(c).edit().putString(KEY, sb.toString()).apply();
    }

    public static boolean has(Context c, String path) {
        return path != null && load(c).contains(path);
    }

    /** 有就删，没有就加到末尾。返回加完之后是不是收藏状态。 */
    public static boolean toggle(Context c, String path) {
        ArrayList<String> list = load(c);
        if (list.contains(path)) list.remove(path);
        else list.add(path);
        store(c, list);
        return list.contains(path);
    }

    public static void remove(Context c, String path) {
        ArrayList<String> list = load(c);
        list.remove(path);
        store(c, list);
    }

    /** 加一项。已经有了就不重复加，顺序按用户加的先后。 */
    public static void add(Context c, String path) {
        if (path == null || path.length() == 0) return;
        ArrayList<String> list = load(c);
        if (!list.contains(path)) {
            list.add(path);
            store(c, list);
        }
    }
}
