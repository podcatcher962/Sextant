/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import java.util.zip.GZIPInputStream;

/**
 * tar 与 tar.gz 的读取与解包。自己解 512 字节头，不引 commons-compress
 * （光那个 jar 就 1MB，比整个 APK 还大）。
 *
 * 支持 ustar 的 prefix 字段、GNU 的 'L' 长文件名、pax 的 path=，
 * 这四种覆盖了实际遇到的绝大多数包。符号链接、硬链接、设备文件一律跳过——
 * 解包只需要普通文件和目录，跟进来反而不安全（能指到压缩包外面去）。
 *
 * 解出来的路径都要过一道 canonical 比对，`../` 和绝对路径都进不去。
 */
public final class Tar {

    private Tar() { }

    /** 包里的一个条目。 */
    public static final class Item {
        public String name;
        public boolean dir;
        public long size;
        public long mtime;
    }

    public static boolean isTar(String fileName) {
        String n = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        return n.endsWith(".tar") || n.endsWith(".tar.gz") || n.endsWith(".tgz");
    }

    private static boolean isGz(String fileName) {
        String n = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        return n.endsWith(".tar.gz") || n.endsWith(".tgz");
    }

    public static String label(String fileName) {
        return isGz(fileName) ? "TAR.GZ" : "TAR";
    }

    // ------------------------------------------------------------ 列表

    public static ArrayList<Item> list(File f) throws IOException {
        ArrayList<Item> out = new ArrayList<Item>();
        InputStream in = open(f);
        try {
            byte[] h = new byte[512];
            String longName = null;
            String paxPath = null;
            while (true) {
                int got = readFully(in, h, 512);
                if (got < 512) break;
                if (zero(h)) break;

                char type = (char) (h[156] & 0xFF);
                long size = octal(h, 124, 12);
                long padded = ((size + 511L) / 512L) * 512L;

                if (type == 'L') {                 // GNU：下一块的真正名字
                    longName = readLongText(in, size);
                    skip(in, padded - Math.min(size, 65536L));
                    continue;
                }
                if (type == 'x' || type == 'X') {  // pax 扩展头
                    String s = readLongText(in, size);
                    int at = s.indexOf("path=");
                    if (at >= 0) {
                        String v = s.substring(at + 5);
                        int nl = v.indexOf('\n');
                        if (nl >= 0) v = v.substring(0, nl);
                        paxPath = v;
                    }
                    skip(in, padded - Math.min(size, 65536L));
                    continue;
                }

                String name = decode(h, 0, 100);
                String prefix = decode(h, 345, 155);
                if (prefix.length() > 0) name = prefix + "/" + name;
                if (paxPath != null) { name = paxPath; paxPath = null; }
                else if (longName != null) { name = longName; longName = null; }

                name = clean(name);
                boolean dir = (type == '5') || (name != null && name.endsWith("/"));
                if (name != null && name.length() > 0) {
                    Item it = new Item();
                    it.name = name;
                    it.dir = dir;
                    it.size = dir ? -1 : size;
                    it.mtime = octal(h, 136, 12) * 1000L;
                    out.add(it);
                }
                skip(in, padded);
            }
        } finally {
            try { in.close(); } catch (IOException ig) { /* 忽略 */ }
        }
        return out;
    }

    // ------------------------------------------------------------ 解包

    /** 解到 dest，返回写出的文件数。已经存在的同名文件直接覆盖。 */
    public static int extract(File f, File dest) throws IOException {
        int n = 0;
        InputStream in = open(f);
        try {
            byte[] h = new byte[512];
            String longName = null;
            String paxPath = null;
            while (true) {
                int got = readFully(in, h, 512);
                if (got < 512) break;
                if (zero(h)) break;

                char type = (char) (h[156] & 0xFF);
                long size = octal(h, 124, 12);
                long padded = ((size + 511L) / 512L) * 512L;

                if (type == 'L') {
                    longName = readLongText(in, size);
                    skip(in, padded - Math.min(size, 65536L));
                    continue;
                }
                if (type == 'x' || type == 'X') {
                    String s = readLongText(in, size);
                    int at = s.indexOf("path=");
                    if (at >= 0) {
                        String v = s.substring(at + 5);
                        int nl = v.indexOf('\n');
                        if (nl >= 0) v = v.substring(0, nl);
                        paxPath = v;
                    }
                    skip(in, padded - Math.min(size, 65536L));
                    continue;
                }

                String name = decode(h, 0, 100);
                String prefix = decode(h, 345, 155);
                if (prefix.length() > 0) name = prefix + "/" + name;
                if (paxPath != null) { name = paxPath; paxPath = null; }
                else if (longName != null) { name = longName; longName = null; }

                name = clean(name);
                boolean dir = (type == '5');
                boolean file = (type == '0' || type == ' ' || type == 0);
                if (name == null || name.length() == 0 || (!dir && !file)) {
                    // 符号链接、设备文件之类：读走数据，但不落盘
                    skip(in, padded);
                    continue;
                }

                File out = target(dest, name);
                if (out == null) {
                    skip(in, padded);
                    continue;
                }
                if (dir) {
                    out.mkdirs();
                    skip(in, padded);
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                FileOutputStream fo = new FileOutputStream(out);
                try {
                    long left = size;
                    byte[] buf = new byte[32768];
                    while (left > 0) {
                        int k = in.read(buf, 0, (int) Math.min(buf.length, left));
                        if (k < 0) break;
                        fo.write(buf, 0, k);
                        left -= k;
                    }
                } finally {
                    try { fo.close(); } catch (IOException ig) { /* 忽略 */ }
                }
                n++;
                skip(in, padded - size);
            }
        } finally {
            try { in.close(); } catch (IOException ig) { /* 忽略 */ }
        }
        return n;
    }

    // ------------------------------------------------------------ 内部

    private static InputStream open(File f) throws IOException {
        InputStream raw = new FileInputStream(f);
        try {
            if (isGz(f.getName())) {
                return new GZIPInputStream(raw, 32768);
            }
            return new BufferedInputStream(raw, 32768);
        } catch (IOException e) {
            try { raw.close(); } catch (IOException ig) { /* 忽略 */ }
            throw e;
        }
    }

    private static int readFully(InputStream in, byte[] b, int len) throws IOException {
        int got = 0;
        while (got < len) {
            int n = in.read(b, got, len - got);
            if (n < 0) break;
            got += n;
        }
        return got;
    }

    private static String readLongText(InputStream in, long size) throws IOException {
        int take = (int) Math.min(size, 65536L);
        byte[] b = new byte[take];
        readFully(in, b, take);
        String s = new String(b, 0, take, StandardCharsets.UTF_8);
        int z = s.indexOf('\0');
        return z >= 0 ? s.substring(0, z) : s;
    }

    private static boolean zero(byte[] h) {
        for (int i = 0; i < h.length; i++) if (h[i] != 0) return false;
        return true;
    }

    private static long octal(byte[] b, int off, int len) {
        if ((b[off] & 0x80) != 0) {          // GNU base-256
            long v = b[off] & 0x3F;
            for (int i = off + 1; i < off + len; i++) v = (v << 8) | (b[i] & 0xFF);
            return v;
        }
        long v = 0;
        for (int i = off; i < off + len; i++) {
            int c = b[i] & 0xFF;
            if (c == 0 || c == ' ') continue;
            if (c < '0' || c > '7') break;
            v = v * 8 + (c - '0');
        }
        return v;
    }

    /** tar 里的名字没有统一编码，先按 UTF-8 解，出现乱码再按 GBK 试一次。 */
    private static String decode(byte[] b, int off, int len) {
        int end = off;
        while (end < off + len && b[end] != 0) end++;
        if (end == off) return "";
        String u = new String(b, off, end - off, StandardCharsets.UTF_8);
        if (u.indexOf('\uFFFD') >= 0) {
            try {
                return new String(b, off, end - off, "GBK");
            } catch (IOException e) {
                return u;
            }
        }
        return u;
    }

    private static void skip(InputStream in, long n) throws IOException {
        while (n > 0) {
            long s = in.skip(n);
            if (s <= 0) {
                if (in.read() < 0) return;
                s = 1;
            }
            n -= s;
        }
    }

    /** 去掉开头的 ./, /；含 .. 或者绝对路径的一律不收。 */
    private static String clean(String name) {
        if (name == null) return null;
        String s = name.replace('\\', '/');
        while (s.startsWith("./")) s = s.substring(2);
        if (s.startsWith("/")) return null;
        String[] seg = s.split("/");
        for (int i = 0; i < seg.length; i++) {
            if ("..".equals(seg[i])) return null;
        }
        return s;
    }

    /** 拼出来的路径必须还在 dest 里面，否则不给写。 */
    private static File target(File dest, String rel) {
        try {
            String base = dest.getCanonicalPath();
            File out = new File(dest, rel).getCanonicalFile();
            String p = out.getCanonicalPath();
            if (p.equals(base) || p.startsWith(base + File.separator)) return out;
        } catch (IOException e) {
            return null;
        }
        return null;
    }
}
