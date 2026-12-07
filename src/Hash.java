/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.MessageDigest;

/**
 * 校验和。跟别人对一下「这份文件是不是同一份」用的，
 * 命令行那边是 sha256sum / certutil -hashfile。
 */
public final class Hash {

    private Hash() {}

    public static String of(File f, String algo) throws Exception {
        MessageDigest md = MessageDigest.getInstance(algo);
        InputStream in = new FileInputStream(f);
        try {
            byte[] buf = new byte[65536];
            int k;
            while ((k = in.read(buf)) > 0) md.update(buf, 0, k);
        } finally {
            try { in.close(); } catch (Exception ignored) { }
        }
        return hex(md.digest());
    }

    public static String sha256(File f) throws Exception {
        return of(f, "SHA-256");
    }

    public static String md5(File f) throws Exception {
        return of(f, "MD5");
    }

    public static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) {
            int v = x & 0xFF;
            if (v < 16) sb.append('0');
            sb.append(Integer.toHexString(v));
        }
        return sb.toString();
    }

    /** 只读一段，给「先按大小分组、再按头部筛」的重复文件查找用。 */
    public static String head(File f, int bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            InputStream in = new FileInputStream(f);
            try {
                byte[] buf = new byte[bytes];
                int got = 0;
                while (got < bytes) {
                    int k = in.read(buf, got, bytes - got);
                    if (k <= 0) break;
                    got += k;
                }
                md.update(buf, 0, got);
            } finally {
                try { in.close(); } catch (Exception ignored) { }
            }
            return hex(md.digest());
        } catch (Throwable t) {
            return null;
        }
    }
}
