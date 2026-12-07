/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.util.HashMap;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * 解带密码的 ZIP。
 *
 * java.util.zip 完全不认加密条目，Android 上也没有 zip4j，所以传统加密
 * （ZipCrypto）这块自己来：读中央目录拿到每个条目的标志位和偏移，
 * 按 PKWARE 那套 key 逐字节解出来，再交给 Inflater 解压。
 *
 * 只做「读」。自己压一个加密包再发出去的场景很少，为此多背一个库不划算。
 * WinZip AES（压缩方法 99）不做 —— 那是另一套算法，要带 AES 实现。
 */
public final class ZipCrypt {

    /** 中央目录里关于一个条目的那点信息。 */
    static final class Meta {
        String name;
        int flags;
        int method;
        long crc;
        long compSize;
        long size;
        long localOff;
        int dosTime;
        int dosDate;
    }

    /** 密码不对。 */
    static class BadPassword extends Exception {
        BadPassword() { super("bad password"); }
    }

    private static final int[] CRC_TABLE = new int[256];

    static {
        for (int i = 0; i < 256; i++) {
            int c = i;
            for (int k = 0; k < 8; k++) c = (c & 1) != 0 ? (0xEDB88320 ^ (c >>> 1)) : (c >>> 1);
            CRC_TABLE[i] = c;
        }
    }

    private ZipCrypt() {}

    /** 读中央目录。名字 → 条目信息；读不出来就给空表，调用方退回普通解压。 */
    static HashMap<String, Meta> read(File zip) {
        HashMap<String, Meta> map = new HashMap<String, Meta>();
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(zip, "r");
            long len = raf.length();
            int tail = (int) Math.min(len, 66000);
            byte[] buf = new byte[tail];
            raf.seek(len - tail);
            raf.readFully(buf);

            int eocd = -1;
            for (int i = tail - 22; i >= 0; i--) {
                if ((buf[i] & 0xFF) == 0x50 && (buf[i + 1] & 0xFF) == 0x4B
                        && (buf[i + 2] & 0xFF) == 0x05 && (buf[i + 3] & 0xFF) == 0x06) {
                    eocd = i;
                    break;
                }
            }
            if (eocd < 0) return map;

            long cdOff = u32(buf, eocd + 16);
            int count = u16(buf, eocd + 10);
            raf.seek(cdOff);
            byte[] h = new byte[46];
            for (int i = 0; i < count; i++) {
                raf.readFully(h);
                if (u32(h, 0) != 0x02014b50L) break;
                Meta m = new Meta();
                m.flags = u16(h, 8);
                m.method = u16(h, 10);
                m.dosTime = u16(h, 12);
                m.dosDate = u16(h, 14);
                m.crc = u32(h, 16);
                m.compSize = u32(h, 20);
                m.size = u32(h, 24);
                int nameLen = u16(h, 28);
                int extraLen = u16(h, 30);
                int commentLen = u16(h, 32);
                m.localOff = u32(h, 42);
                if (m.compSize == 0xFFFFFFFFL || m.size == 0xFFFFFFFFL
                        || m.localOff == 0xFFFFFFFFL) {
                    return new HashMap<String, Meta>();   // zip64 不自己解，交给上层
                }
                byte[] nb = new byte[nameLen];
                raf.readFully(nb);
                m.name = new String(nb, "UTF-8");
                if (extraLen > 0) raf.skipBytes(extraLen);
                if (commentLen > 0) raf.skipBytes(commentLen);
                map.put(m.name, m);
            }
        } catch (Throwable t) {
            return map;
        } finally {
            try { if (raf != null) raf.close(); } catch (Exception ignored) { }
        }
        return map;
    }

    static boolean encrypted(Meta m) {
        return m != null && (m.flags & 1) != 0;
    }

    /** 这个条目用的是什么压缩法，给提示文案用。 */
    static String methodName(Meta m) {
        if (m == null) return "";
        if (m.method == 99) return "AES";
        return m.method == 8 ? "deflate" : (m.method == 0 ? "stored" : "method " + m.method);
    }

    /**
     * 解出一个条目，写进 out。加密的要密码，没加密的 pass 传 null 即可。
     *
     * 为什么不干脆用 java.util.zip.ZipFile：Android 的 ZipFile 在构造时就把
     * 带加密标志的中央目录判成非法（invalid CEN header (encrypted entry)），
     * 整个包都打不开。所以这里连明文条目也自己读。
     */
    static void extractOne(File zip, Meta m, String pass, OutputStream out) throws Exception {
        if (m.method == 99) throw new IOException("AES");
        boolean enc = encrypted(m);
        if (enc && (pass == null || pass.length() == 0)) throw new BadPassword();
        long[] k = enc ? initKeys(pass) : null;

        RandomAccessFile raf = new RandomAccessFile(zip, "r");
        try {
            raf.seek(m.localOff);
            byte[] lh = new byte[30];
            raf.readFully(lh);
            if (u32(lh, 0) != 0x04034B50L) throw new IOException("bad header");
            int nameLen = u16(lh, 26);
            int extraLen = u16(lh, 28);
            long dataOff = m.localOff + 30L + nameLen + extraLen;
            raf.seek(dataOff);

            long remaining = m.compSize;
            if (enc) {
                byte[] head = new byte[12];
                raf.readFully(head);
                decrypt(head, head.length, k);
                remaining -= 12;
                boolean hasDescriptor = (m.flags & 8) != 0;
                if (!hasDescriptor && m.crc != 0) {
                    int want = (int) ((m.crc >>> 24) & 0xFF);
                    if ((head[11] & 0xFF) != want) throw new BadPassword();
                }
            }

            CRC32 crc = new CRC32();
            byte[] in = new byte[65536];
            byte[] ob = new byte[65536];

            if (m.method == 0) {
                while (remaining > 0) {
                    int n = (int) Math.min(in.length, remaining);
                    raf.readFully(in, 0, n);
                    remaining -= n;
                    if (enc) decrypt(in, n, k);
                    out.write(in, 0, n);
                    crc.update(in, 0, n);
                }
            } else if (m.method == 8) {
                Inflater inf = new Inflater(true);
                try {
                    while (remaining > 0) {
                        int n = (int) Math.min(in.length, remaining);
                        raf.readFully(in, 0, n);
                        remaining -= n;
                        if (enc) decrypt(in, n, k);
                        inf.setInput(in, 0, n);
                        while (true) {
                            int got;
                            try {
                                got = inf.inflate(ob);
                            } catch (DataFormatException e) {
                                throw enc ? new BadPassword() : new IOException("deflate");
                            }
                            if (got <= 0) break;
                            out.write(ob, 0, got);
                            crc.update(ob, 0, got);
                            if (inf.finished()) break;
                        }
                    }
                } finally {
                    inf.end();
                }
            } else {
                throw new IOException("method " + m.method);
            }

            if (m.crc != 0 && crc.getValue() != m.crc) {
                throw enc ? new BadPassword() : new IOException("crc");
            }
        } finally {
            try { raf.close(); } catch (Exception ignored) { }
        }
    }

    /** DOS 的日期时间转成毫秒，列表里显示用。 */
    static long mtime(int date, int time) {
        try {
            int y = ((date >> 9) & 0x7F) + 1980;
            int mo = ((date >> 5) & 0x0F);
            int d = date & 0x1F;
            int h = (time >> 11) & 0x1F;
            int mi = (time >> 5) & 0x3F;
            int sec = (time & 0x1F) * 2;
            if (mo < 1 || mo > 12 || d < 1 || d > 31) return 0;
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.set(y, mo - 1, d, h, mi, sec);
            c.set(java.util.Calendar.MILLISECOND, 0);
            return c.getTimeInMillis();
        } catch (Throwable t) {
            return 0;
        }
    }

    // ---- PKWARE 传统加密

    private static long[] initKeys(String pass) {
        long[] k = new long[]{0x12345678L, 0x23456789L, 0x34567890L};
        byte[] pb;
        try {
            pb = pass.getBytes("UTF-8");
        } catch (Exception e) {
            pb = pass.getBytes();
        }
        for (byte b : pb) update(k, b & 0xFF);
        return k;
    }

    private static void update(long[] k, int c) {
        k[0] = (k[0] >>> 8) ^ (CRC_TABLE[(int) ((k[0] ^ c) & 0xFF)] & 0xFFFFFFFFL);
        k[1] = ((k[1] + (k[0] & 0xFF)) * 134775813L + 1) & 0xFFFFFFFFL;
        k[2] = (k[2] >>> 8) ^ (CRC_TABLE[(int) ((k[2] ^ (k[1] >>> 24)) & 0xFF)] & 0xFFFFFFFFL);
    }

    private static int streamByte(long[] k) {
        long t = (k[2] | 2) & 0xFFFF;
        return (int) (((t * (t ^ 1)) >>> 8) & 0xFF);
    }

    private static void decrypt(byte[] b, int len, long[] k) {
        for (int i = 0; i < len; i++) {
            int c = (b[i] & 0xFF) ^ streamByte(k);
            update(k, c);
            b[i] = (byte) c;
        }
    }

    private static int u16(byte[] b, int i) {
        return (b[i] & 0xFF) | ((b[i + 1] & 0xFF) << 8);
    }

    private static long u32(byte[] b, int i) {
        return (b[i] & 0xFFL) | ((b[i + 1] & 0xFFL) << 8)
                | ((b[i + 2] & 0xFFL) << 16) | ((b[i + 3] & 0xFFL) << 24);
    }
}
