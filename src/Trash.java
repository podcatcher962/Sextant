/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import android.os.Environment;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.ArrayList;

/**
 * 回收站。删东西不再直接抹掉，而是搬进 /sdcard/.sextant_trash/ 下的一个编号目录，
 * 原名和原路径记在 index.txt 里，恢复时原样搬回去。
 *
 * 用的还是同分区的 rename，所以搬进回收站是瞬间的，不占额外空间；
 * 只有跨分区删除时才会退化成「复制 + 删」。
 *
 * index.txt 一行一条：id \t 原路径 \t 删除时间 \t 是不是目录(1/0)
 * 路径里可能有制表符吗？理论上可以，实际上没有，真遇到了也只是这一条记不准，不会崩。
 */
public final class Trash {

    /** 超过这么多天就不留了。 */
    public static final long KEEP_DAYS = 7;

    private static final String NAME = ".sextant_trash";

    private Trash() {}

    public static File dir() {
        return new File(Environment.getExternalStorageDirectory(), NAME);
    }

    private static File index() {
        return new File(dir(), "index.txt");
    }

    /** 一条记录。id 就是它在回收站目录下的文件夹名。 */
    public static class Item {
        public String id;
        public String origin;   // 原来的绝对路径
        public long when;
        public boolean wasDir;

        public File file() { return new File(dir(), id); }

        public String name() {
            int i = origin.lastIndexOf('/');
            return i >= 0 && i < origin.length() - 1 ? origin.substring(i + 1) : origin;
        }

        public String parent() {
            int i = origin.lastIndexOf('/');
            return i > 0 ? origin.substring(0, i) : "/";
        }
    }

    // ---------------------------------------------------------------- 索引

    public static ArrayList<Item> list() {
        ArrayList<Item> out = new ArrayList<Item>();
        File f = index();
        if (!f.isFile()) return out;
        BufferedReader r = null;
        try {
            r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                String[] a = line.split("\t");
                if (a.length < 3) continue;
                Item it = new Item();
                it.id = a[0];
                it.origin = a[1];
                try { it.when = Long.parseLong(a[2]); } catch (Throwable t) { it.when = 0; }
                it.wasDir = a.length > 3 && "1".equals(a[3]);
                // 文件夹被用户手动删了，索引里就没必要留着
                if (it.file().exists()) out.add(it);
            }
        } catch (Throwable t) {
        } finally {
            try { if (r != null) r.close(); } catch (Throwable t) {}
        }
        // 新的在前
        java.util.Collections.sort(out, new java.util.Comparator<Item>() {
            public int compare(Item x, Item y) { return x.when < y.when ? 1 : (x.when > y.when ? -1 : 0); }
        });
        return out;
    }

    private static void write(List0 l) {
        File f = index();
        File p = f.getParentFile();
        if (p != null && !p.exists()) p.mkdirs();
        OutputStreamWriter w = null;
        try {
            w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8");
            for (Item it : l.items) {
                w.write(it.id);
                w.write('\t');
                w.write(it.origin);
                w.write('\t');
                w.write(String.valueOf(it.when));
                w.write('\t');
                w.write(it.wasDir ? "1" : "0");
                w.write('\n');
            }
        } catch (Throwable t) {
        } finally {
            try { if (w != null) w.close(); } catch (Throwable t) {}
        }
    }

    private static final class List0 {
        final ArrayList<Item> items = new ArrayList<Item>();
    }

    // ---------------------------------------------------------------- 操作

    /**
     * 把一批路径搬进回收站。返回真正搬进去的条数。
     * 搬不动的（没权限、跨设备且复制失败）直接跳过，不抛。
     */
    public static int moveIn(java.util.List<String> paths) {
        File d = dir();
        if (!d.exists() && !d.mkdirs()) return 0;
        List0 idx = new List0();
        idx.items.addAll(list());
        long now = System.currentTimeMillis();
        int n = 0;
        for (String p : paths) {
            File src = new File(p);
            if (!src.exists()) continue;
            String id = now + "_" + (n + 1) + "_" + Math.abs(p.hashCode() % 1000);
            File dest = new File(d, id);
            if (!FileOp.move(src, dest, null)) continue;
            Item it = new Item();
            it.id = id;
            it.origin = p;
            it.when = now;
            it.wasDir = dest.isDirectory();
            idx.items.add(0, it);
            n++;
        }
        write(idx);
        return n;
    }

    /** 搬回原处。原目录没了就重建；原位置已经有同名项就加 (1)。返回搬回了几条。 */
    public static int restore(java.util.List<Item> items) {
        List0 idx = new List0();
        idx.items.addAll(list());
        int n = 0;
        for (Item it : items) {
            File src = it.file();
            if (!src.exists()) continue;
            File orig = new File(it.origin);
            File parent = orig.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            File dest = orig.exists() ? FileOp.uniq(parent, orig.getName()) : orig;
            if (!FileOp.move(src, dest, null)) continue;
            idx.items.remove(it);
            n++;
        }
        write(idx);
        return n;
    }

    /** 从回收站彻底删掉。返回删了几条。 */
    public static int purge(java.util.List<Item> items) {
        List0 idx = new List0();
        idx.items.addAll(list());
        int n = 0;
        for (Item it : items) {
            FileOp.delete(it.file());
            idx.items.remove(it);
            n++;
        }
        write(idx);
        return n;
    }

    /** 清空回收站。 */
    public static int clear() {
        File d = dir();
        int n = d.exists() ? FileOp.delete(d) : 0;
        return n;
    }

    public static long size() {
        return FileOp.sizeOf(dir());
    }

    public static int count() {
        return list().size();
    }

    /** 打开界面时顺手清掉过期的，7 天前的东西留着只是占地方。 */
    public static int sweep() {
        long cut = System.currentTimeMillis() - KEEP_DAYS * 24L * 3600L * 1000L;
        List0 idx = new List0();
        idx.items.addAll(list());
        ArrayList<Item> dead = new ArrayList<Item>();
        for (Item it : idx.items) if (it.when > 0 && it.when < cut) dead.add(it);
        if (dead.isEmpty()) return 0;
        return purge(dead);
    }
}
