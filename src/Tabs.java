/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;

/**
 * 标签页。每个页只记一条路径，切页就是换目录再重新读一次 —— 不做每页各自的
 * 前进后退栈，那会让「返回键该回哪」变得没人猜得出来。
 *
 * 记在本地：下次打开还是这几页，关机重启不丢。
 */
public final class Tabs {

    private static final String PREF = "sextant";
    private static final String KEY = "tabs_v1";

    private final ArrayList<String> paths = new ArrayList<String>();
    private int cur;

    public static Tabs load(Context c, String fallback) {
        Tabs t = new Tabs();
        String raw = sp(c).getString(KEY, "");
        int sep = raw.indexOf('\n');
        String list = sep >= 0 ? raw.substring(sep + 1) : raw;
        try {
            t.cur = sep >= 0 ? Integer.parseInt(raw.substring(0, sep)) : 0;
        } catch (Throwable e) {
            t.cur = 0;
        }
        if (list.length() > 0) {
            for (String s : list.split("\u0001")) {
                if (s.length() > 0) t.paths.add(s);
            }
        }
        if (t.paths.isEmpty()) t.paths.add(fallback);
        if (t.cur < 0 || t.cur >= t.paths.size()) t.cur = 0;
        return t;
    }

    public void save(Context c) {
        StringBuilder sb = new StringBuilder();
        sb.append(cur).append('\n');
        for (int i = 0; i < paths.size(); i++) {
            if (i > 0) sb.append('\u0001');
            sb.append(paths.get(i));
        }
        sp(c).edit().putString(KEY, sb.toString()).apply();
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, 0);
    }

    public int size() { return paths.size(); }
    public int index() { return cur; }
    public String at(int i) { return paths.get(i); }
    public String current() { return paths.get(cur); }
    public ArrayList<String> all() { return new ArrayList<String>(paths); }

    /** 当前页换了目录。 */
    public void setCurrent(String path) {
        if (path == null) return;
        paths.set(cur, path);
    }

    /** 只留这一页，用在从别处（压缩包、网络盘、收藏夹）跳进来的时候。 */
    public void reset(String path) {
        paths.clear();
        paths.add(path);
        cur = 0;
    }

    /** 开一页新的并切过去，返回新的下标。 */
    public int add(String path) {
        paths.add(path);
        cur = paths.size() - 1;
        return cur;
    }

    /** 关掉某一页；关的是当前页就落到左边那页。至少留一页。 */
    public void close(int i, String fallback) {
        if (i < 0 || i >= paths.size()) return;
        if (paths.size() == 1) {
            paths.set(0, fallback);
            cur = 0;
            return;
        }
        paths.remove(i);
        if (cur > i) cur--;
        if (cur >= paths.size()) cur = paths.size() - 1;
    }

    /** 一次设好几页，用在「从别处带一组目录进来」。 */
    public void setAll(java.util.List<String> list, int idx) {
        if (list == null || list.isEmpty()) return;
        paths.clear();
        paths.addAll(list);
        cur = (idx >= 0 && idx < paths.size()) ? idx : 0;
    }

    public void setIndex(int i) {
        if (i >= 0 && i < paths.size()) cur = i;
    }

    /** 关掉除这一页以外的。 */
    public void closeOthers(int i) {
        if (i < 0 || i >= paths.size()) return;
        String keep = paths.get(i);
        paths.clear();
        paths.add(keep);
        cur = 0;
    }
}
