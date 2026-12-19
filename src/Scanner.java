/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 扫盘。存储分析和重复文件都用它。
 *
 * 走的是显式栈，不用递归 —— 存储里目录能套十几层，
 * 递归真能把这个线程的栈顶穿。符号链接按规范路径去重，免得绕回自己。
 */
public final class Scanner {

    /** 一行结果：目录或者文件。 */
    public static class Row {
        public final String path;
        public final String name;
        public final long size;
        public final boolean dir;

        Row(File f, long size) {
            this.path = f.getAbsolutePath();
            this.name = f.getName();
            this.size = size;
            this.dir = f.isDirectory();
        }
    }

    public static class Report {
        public String root = "";
        public long files, dirs, bytes;
        public long rootFilesBytes;          // 直接躺在根下的文件总共多大
        public final ArrayList<Row> dirRows = new ArrayList<Row>();   // 根下每个子项占了多大
        public final ArrayList<Row> topFiles = new ArrayList<Row>();  // 全树最大的那些文件
        public boolean canceled;
    }

    /** 扫描中的回调，用来刷「已扫 N 个文件」那行字。每 256 个文件叫一次。 */
    public interface Tick {
        void on(long files, long bytes);
    }

    private Scanner() {}

    private static final class Frame {
        File d;
        File[] kids;
        int idx;
        long sum;
    }

    public static Report analyze(File root, AtomicBoolean cancel, Tick tick) {
        Report r = new Report();
        r.root = root.getAbsolutePath();
        File[] kids = root.listFiles();
        if (kids == null) return r;

        ArrayList<Row> big = new ArrayList<Row>();
        HashSet<String> seen = new HashSet<String>();

        for (File c : kids) {
            if (cancel.get()) { r.canceled = true; break; }
            if (isTrash(c)) continue;
            if (c.isDirectory()) {
                long s = sumTree(c, r, cancel, tick, big, seen);
                r.dirRows.add(new Row(c, s));
            } else {
                long s = c.length();
                r.rootFilesBytes += s;
                r.bytes += s;
                r.files++;
                offer(big, new Row(c, s));
            }
        }
        r.dirs = r.dirRows.size();

        Collections.sort(r.dirRows, new Comparator<Row>() {
            public int compare(Row a, Row b) {
                return a.size < b.size ? 1 : (a.size > b.size ? -1 : 0);
            }
        });
        Collections.sort(big, new Comparator<Row>() {
            public int compare(Row a, Row b) {
                return a.size < b.size ? 1 : (a.size > b.size ? -1 : 0);
            }
        });
        for (int i = 0; i < big.size() && i < 20; i++) r.topFiles.add(big.get(i));
        r.canceled = cancel.get();
        return r;
    }

    private static long sumTree(File start, Report r, AtomicBoolean cancel, Tick tick,
                                ArrayList<Row> big, HashSet<String> seen) {
        ArrayDeque<Frame> st = new ArrayDeque<Frame>();
        Frame first = new Frame();
        first.d = start;
        st.push(first);

        while (!st.isEmpty()) {
            if (cancel.get()) return 0;
            Frame f = st.peek();
            if (f.kids == null) {
                if (!seen.add(canon(f.d))) { st.pop(); continue; }
                File[] k = f.d.listFiles();
                f.kids = k == null ? new File[0] : k;
            }
            if (f.idx < f.kids.length) {
                File c = f.kids[f.idx++];
                if (c.isDirectory()) {
                    if (isTrash(c)) continue;
                    Frame nf = new Frame();
                    nf.d = c;
                    st.push(nf);
                } else {
                    long s = c.length();
                    f.sum += s;
                    r.files++;
                    r.bytes += s;
                    if (s > 4096) offer(big, new Row(c, s));
                    if (tick != null && (r.files % 256) == 0) tick.on(r.files, r.bytes);
                }
            } else {
                st.pop();
                if (!st.isEmpty()) st.peek().sum += f.sum;
                else return f.sum;
            }
        }
        return 0;
    }

    /** 只留最大的几百个候选，扫一万个文件也不占内存。 */
    private static void offer(ArrayList<Row> big, Row row) {
        big.add(row);
        if (big.size() > 400) {
            Collections.sort(big, new Comparator<Row>() {
                public int compare(Row a, Row b) {
                    return a.size < b.size ? 1 : (a.size > b.size ? -1 : 0);
                }
            });
            while (big.size() > 200) big.remove(big.size() - 1);
        }
    }

    /** 回收站目录不算进存储分析、也不参与查重——它有单独的页面。 */
    private static boolean isTrash(File f) {
        return f != null && ".sextant_trash".equals(f.getName());
    }

    private static String canon(File f) {
        try { return f.getCanonicalPath(); } catch (Throwable t) { return f.getAbsolutePath(); }
    }

    // ------------------------------------------------------------ 重复文件

    /**
     * 找内容一模一样的文件。三道筛：大小 → 头 64 KB → 整份 SHA-256。
     * 只有三步全同才算重复，不会把同名不同内容的两份摆在一起让人误删。
     */
    public static ArrayList<ArrayList<File>> dups(File root, AtomicBoolean cancel, Tick tick) {
        ArrayList<File> all = new ArrayList<File>();
        collect(root, all, cancel, tick);

        HashMap<Long, ArrayList<File>> bySize = new HashMap<Long, ArrayList<File>>();
        for (File f : all) {
            long s = f.length();
            if (s < 8192) continue;            // 太小的多半是缩略图、空壳文件
            Long k = Long.valueOf(s);
            ArrayList<File> g = bySize.get(k);
            if (g == null) { g = new ArrayList<File>(); bySize.put(k, g); }
            g.add(f);
        }

        ArrayList<ArrayList<File>> out = new ArrayList<ArrayList<File>>();
        for (Map.Entry<Long, ArrayList<File>> e : bySize.entrySet()) {
            ArrayList<File> g = e.getValue();
            if (g.size() < 2) continue;
            if (cancel.get()) break;

            HashMap<String, ArrayList<File>> byHead = new HashMap<String, ArrayList<File>>();
            for (File f : g) {
                if (cancel.get()) break;
                String h = Hash.head(f, 65536);
                if (h == null) continue;
                ArrayList<File> s = byHead.get(h);
                if (s == null) { s = new ArrayList<File>(); byHead.put(h, s); }
                s.add(f);
            }
            for (ArrayList<File> s : byHead.values()) {
                if (s.size() < 2) continue;
                HashMap<String, ArrayList<File>> byFull = new HashMap<String, ArrayList<File>>();
                for (File f : s) {
                    if (cancel.get()) break;
                    String h;
                    try { h = Hash.sha256(f); } catch (Throwable t) { continue; }
                    ArrayList<File> q = byFull.get(h);
                    if (q == null) { q = new ArrayList<File>(); byFull.put(h, q); }
                    q.add(f);
                }
                for (ArrayList<File> q : byFull.values()) {
                    if (q.size() > 1) out.add(q);
                }
            }
        }

        Collections.sort(out, new Comparator<ArrayList<File>>() {
            public int compare(ArrayList<File> a, ArrayList<File> b) {
                long wa = wasted(a), wb = wasted(b);
                return wa < wb ? 1 : (wa > wb ? -1 : 0);
            }
        });
        return out;
    }

    /** 这一组重复文件白占了多少地方：总量减去留一份。 */
    public static long wasted(List<File> g) {
        if (g.isEmpty()) return 0;
        long s = g.get(0).length();
        return s * (g.size() - 1);
    }

    private static void collect(File root, ArrayList<File> out, AtomicBoolean cancel, Tick tick) {
        ArrayDeque<File> st = new ArrayDeque<File>();
        HashSet<String> seen = new HashSet<String>();
        st.push(root);
        while (!st.isEmpty()) {
            if (cancel.get()) return;
            File d = st.pop();
            if (!seen.add(canon(d))) continue;
            File[] kids = d.listFiles();
            if (kids == null) continue;
            for (File c : kids) {
                if (c.isDirectory()) {
                    if (!isTrash(c)) st.push(c);
                } else out.add(c);
            }
            if (tick != null && (out.size() % 256) == 0) tick.on(out.size(), 0);
        }
    }

    /** 排序小工具：给「按大小降序」那种地方用。 */
    public static void sortDesc(ArrayList<Row> a) {
        Collections.sort(a, new Comparator<Row>() {
            public int compare(Row x, Row y) {
                return x.size < y.size ? 1 : (x.size > y.size ? -1 : 0);
            }
        });
    }
}
