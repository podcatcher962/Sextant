/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;

/**
 * 批量复制 / 移动。跟 FileOp 的分工是：FileOp 管单个文件的搬运，
 * 这里管「一批东西搬到一个目录」这件事 —— 算总字节、报进度、处理同名。
 *
 * 进度按字节报，不按文件数：拷一个 2 GB 的视频时按文件数报会一直停在 0%。
 */
public final class Ops {

    public static final int KEEP_BOTH = 0;   // 都留，自动改名 a (1).txt
    public static final int OVERWRITE = 1;   // 覆盖目标
    public static final int SKIP      = 2;   // 跳过同名的

    /** 进度回调。都在后台线程调，调用方自己 post 回主线程。 */
    public interface Cb {
        /** @return false 表示用户中止 */
        boolean tick(String name, long done, long total);
    }

    private Ops() {}

    /** 这一批里，哪些在目标目录下已经有同名的。 */
    public static ArrayList<File> conflicts(ArrayList<File> srcs, File destDir) {
        ArrayList<File> out = new ArrayList<File>();
        for (File f : srcs) {
            if (new File(destDir, f.getName()).exists()) out.add(f);
        }
        return out;
    }

    /** 目标目录是不是就在这些源里面（不能把文件夹拷进它自己）。 */
    public static boolean destInsideSources(ArrayList<File> srcs, File destDir) {
        String d = destDir.getAbsolutePath();
        for (File f : srcs) {
            if (!f.isDirectory()) continue;
            String s = f.getAbsolutePath();
            if (d.equals(s) || d.startsWith(s + "/")) return true;
        }
        return false;
    }

    /**
     * 干活。同步执行，调用方放后台线程。
     *
     * @param mode KEEP_BOTH / OVERWRITE / SKIP
     * @return int[3]：成功、跳过、失败
     */
    public static int[] run(ArrayList<File> srcs, File destDir, boolean move, int mode, Cb cb) {
        int[] r = new int[3];
        if (destDir == null) {
            r[2] = srcs.size();
            return r;
        }
        // 目标目录可能被外部删掉了，补建一个，不然整批都会失败
        if (!destDir.isDirectory() && !destDir.mkdirs()) {
            r[2] = srcs.size();
            return r;
        }
        long total = 0;
        for (File f : srcs) total += FileOp.sizeOf(f);
        if (total <= 0) total = 1;
        Count c = new Count(total);
        for (File f : srcs) {
            if (c.cancelled) break;
            File target = new File(destDir, f.getName());
            boolean same = target.getAbsolutePath().equals(f.getAbsolutePath());
            if (same) {                       // 自己往自己身上拷，跳过
                r[1]++;
                continue;
            }
            if (target.exists()) {
                if (mode == SKIP) { r[1]++; continue; }
                if (mode == OVERWRITE) FileOp.delete(target);
                else target = FileOp.uniq(destDir, f.getName());
            }
            boolean ok;
            if (move && f.renameTo(target)) {
                // 同一个分区，rename 就完事了
                c.done += FileOp.sizeOf(target);
                ok = true;
                if (cb != null && !cb.tick(f.getName(), c.done, total)) { c.cancelled = true; }
            } else {
                ok = copyTree(f, target, c, cb);
                if (ok && move) FileOp.delete(f);
            }
            if (c.cancelled) {
                // 中止时把这条算作失败，别再往下走
                r[2]++;
                break;
            }
            if (ok) r[0]++; else r[2]++;
        }
        return r;
    }

    private static final class Count {
        long done;
        final long total;
        boolean cancelled;
        long lastPost;
        Count(long t) { total = t; }
    }

    /** 递归拷贝，边拷边报进度。 */
    private static boolean copyTree(File src, File dst, Count c, Cb cb) {
        if (c.cancelled) return false;
        try {
            if (src.isDirectory()) {
                if (!dst.exists() && !dst.mkdirs()) return false;
                File[] fs = src.listFiles();
                if (fs != null) {
                    for (File ch : fs) {
                        if (c.cancelled) return false;
                        if (!copyTree(ch, new File(dst, ch.getName()), c, cb)) return false;
                    }
                }
                return true;
            }
            File parent = dst.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) return false;
            InputStream in = new FileInputStream(src);
            try {
                OutputStream out = new FileOutputStream(dst);
                try {
                    byte[] buf = new byte[128 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        c.done += n;
                        if (cb != null) {
                            long now = System.currentTimeMillis();
                            // 每 120 ms 报一次就够，报太密反而卡界面
                            if (now - c.lastPost > 120) {
                                c.lastPost = now;
                                if (!cb.tick(src.getName(), c.done, c.total)) {
                                    c.cancelled = true;
                                    return false;
                                }
                            }
                        }
                    }
                    out.flush();
                } finally {
                    try { out.close(); } catch (Throwable t) {}
                }
            } finally {
                try { in.close(); } catch (Throwable t) {}
            }
            dst.setLastModified(src.lastModified());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    // ---------------------------------------------------------------- 压缩

    /** 把一批文件/文件夹打成一个 zip。返回写进了多少条。 */
    public static int zip(ArrayList<File> srcs, File zipFile, Cb cb) {
        java.util.zip.ZipOutputStream z = null;
        int n = 0;
        long total = 0;
        for (File f : srcs) total += FileOp.sizeOf(f);
        if (total <= 0) total = 1;
        Count c = new Count(total);
        try {
            z = new java.util.zip.ZipOutputStream(new java.io.BufferedOutputStream(
                    new FileOutputStream(zipFile), 128 * 1024));
            byte[] buf = new byte[128 * 1024];
            for (File f : srcs) {
                if (c.cancelled) break;
                n += addToZip(f, f.getName(), z, buf, c, cb);
            }
        } catch (Throwable t) {
            return -1;
        } finally {
            try { if (z != null) z.close(); } catch (Throwable t) {}
        }
        return c.cancelled ? -1 : n;
    }

    private static int addToZip(File f, String entry, java.util.zip.ZipOutputStream z,
                                byte[] buf, Count c, Cb cb) throws Exception {
        if (c.cancelled) return 0;
        if (f.isDirectory()) {
            File[] fs = f.listFiles();
            int n = 0;
            if (fs != null && fs.length > 0) {
                for (File ch : fs) {
                    n += addToZip(ch, entry + "/" + ch.getName(), z, buf, c, cb);
                }
                return n;
            }
            z.putNextEntry(new java.util.zip.ZipEntry(entry + "/"));
            z.closeEntry();
            return 1;
        }
        z.putNextEntry(new java.util.zip.ZipEntry(entry));
        InputStream in = new FileInputStream(f);
        try {
            int k;
            while ((k = in.read(buf)) > 0) {
                z.write(buf, 0, k);
                c.done += k;
                if (cb != null) {
                    long now = System.currentTimeMillis();
                    if (now - c.lastPost > 120) {
                        c.lastPost = now;
                        if (!cb.tick(f.getName(), c.done, c.total)) {
                            c.cancelled = true;
                            return 0;
                        }
                    }
                }
            }
        } finally {
            try { in.close(); } catch (Throwable t) {}
        }
        z.closeEntry();
        return 1;
    }
}
