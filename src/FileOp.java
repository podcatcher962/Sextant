/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** 文件操作。都是同步的，调用方自己放后台线程。 */
public final class FileOp {

    private FileOp() {}

    public interface Progress {
        /** 每处理完一项调一次；返回 false 表示中止。 */
        boolean tick(String path, int done, int total);
    }

    public static long sizeOf(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long n = 0;
        File[] fs = f.listFiles();
        if (fs == null) return 0;
        for (File c : fs) n += sizeOf(c);
        return n;
    }

    public static int countOf(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return 1;
        File[] fs = f.listFiles();
        if (fs == null) return 1;
        int n = 0;
        for (File c : fs) n += countOf(c);
        return n;
    }

    /** 一趟走完，同时数条目和字节。属性页要看文件夹多大，两趟太慢。 */
    public static long[] measure(File f) {
        long[] r = new long[2];
        measure(f, r, 0);
        return r;
    }

    private static void measure(File f, long[] r, int depth) {
        if (f == null || depth > 24) return;
        if (f.isFile()) {
            r[0]++;
            r[1] += f.length();
            return;
        }
        File[] fs;
        try {
            fs = f.listFiles();
        } catch (Throwable t) {
            return;
        }
        if (fs == null) {
            r[0]++;
            return;
        }
        for (File c : fs) measure(c, r, depth + 1);
    }

    /** 递归删除，返回真正删掉的条目数。 */
    public static int delete(File f) {
        if (f == null || !f.exists()) return 0;
        int n = 0;
        if (f.isDirectory()) {
            File[] fs = f.listFiles();
            if (fs != null) {
                for (File c : fs) n += delete(c);
            }
        }
        if (f.delete()) n++;
        return n;
    }

    public static boolean rename(File f, String newName) {
        if (f == null || newName == null) return false;
        newName = newName.trim();
        if (newName.length() == 0 || newName.contains("/") || newName.contains("\\")) return false;
        File dst = new File(f.getParentFile(), newName);
        if (dst.exists() && !dst.getAbsolutePath().equals(f.getAbsolutePath())) return false;
        return f.renameTo(dst);
    }

    /** 目标目录下找一个不冲突的名字：a.txt -> a (1).txt */
    public static File uniq(File dir, String name) {
        File t = new File(dir, name);
        if (!t.exists()) return t;
        String base = name, ext = "";
        int i = name.lastIndexOf('.');
        if (i > 0) {
            base = name.substring(0, i);
            ext = name.substring(i);
        }
        for (int k = 1; k < 9999; k++) {
            t = new File(dir, base + " (" + k + ")" + ext);
            if (!t.exists()) return t;
        }
        return new File(dir, base + "_" + System.currentTimeMillis() + ext);
    }

    /** 复制文件或整个目录。dst 是目标「路径」，不是目标目录。 */
    public static boolean copy(File src, File dst, Progress pg) {
        try {
            if (src.isDirectory()) {
                if (!dst.exists() && !dst.mkdirs()) return false;
                File[] fs = src.listFiles();
                if (fs != null) {
                    for (File c : fs) {
                        if (pg != null && !pg.tick(c.getAbsolutePath(), 0, 0)) return false;
                        if (!copy(c, new File(dst, c.getName()), pg)) return false;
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
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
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

    /** 移动：同一分区 rename，跨分区退回复制+删除。 */
    public static boolean move(File src, File dst, Progress pg) {
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        if (src.renameTo(dst)) return true;
        if (!copy(src, dst, pg)) return false;
        delete(src);
        return true;
    }

    public static String mime(String ext) {
        if (ext == null) return "application/octet-stream";
        if ("txt".equals(ext) || "log".equals(ext) || "md".equals(ext)) return "text/plain";
        if ("json".equals(ext)) return "application/json";
        if ("xml".equals(ext)) return "text/xml";
        if ("html".equals(ext) || "htm".equals(ext)) return "text/html";
        if ("pdf".equals(ext)) return "application/pdf";
        if ("epub".equals(ext)) return "application/epub+zip";
        if ("jpg".equals(ext) || "jpeg".equals(ext)) return "image/jpeg";
        if ("png".equals(ext)) return "image/png";
        if ("gif".equals(ext)) return "image/gif";
        if ("webp".equals(ext)) return "image/webp";
        if ("mp3".equals(ext)) return "audio/mpeg";
        if ("m4a".equals(ext)) return "audio/mp4";
        if ("flac".equals(ext)) return "audio/flac";
        if ("wav".equals(ext)) return "audio/wav";
        if ("ogg".equals(ext) || "opus".equals(ext)) return "audio/ogg";
        if ("mp4".equals(ext)) return "video/mp4";
        if ("mkv".equals(ext)) return "video/x-matroska";
        if ("zip".equals(ext)) return "application/zip";
        if ("apk".equals(ext)) return "application/vnd.android.package-archive";
        return "application/octet-stream";
    }
}
