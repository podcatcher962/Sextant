/* Sextant - (c) 2026 Lanlan Eternal - MIT License, see LICENSE */
package cn.lanlan.sextant;

/**
 * 二维码（QR Code）编码器，只为「把地址显示到屏幕让电脑扫」这一件事。
 *
 * 不引第三方库：整个 APK 不能因为一个二维码多出几百 KB，也不能因为
 * 某个依赖突然不再维护就编不过。这里只实现实际需要的那一小块：
 * 字节模式、纠错等级 M、版本 1~10，够放一条 http://192.168.x.x:8080/t/xxx 的地址。
 *
 * 实现按 ISO/IEC 18004 的标准步骤：数据编码 → 分块加 RS 纠错 → 交织 →
 * 排进矩阵 → 八种掩码里挑罚分最低的那个 → 写格式信息。
 * 随便挑一个掩码也能扫出来，但会出现大片同色块、假定位图案，老手机识别慢。
 */
public final class Qr {

    private Qr() { }

    /** 纠错等级 M（约 15% 可恢复）。等级越高越好扫，但容量越小。 */
    private static final int ECL_M = 0;

    /** 每个版本的字节模式容量（纠错 M）与分块方案。 */
    private static final int[] CAPACITY = {-1, 14, 26, 42, 62, 84, 106, 122, 152, 180, 213};
    /** 每个版本的纠错块数。 */
    private static final int[] BLOCKS = {-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5};
    /** 每个版本每块的纠错码字数。 */
    private static final int[] ECC_PER_BLOCK = {-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26};
    /** 每个版本每块的数据码字数。 */
    private static final int[] DATA_PER_BLOCK = {-1, 16, 28, 44, 32, 43, 27, 31, 38, 36, 43};

    /** 对齐图案的中心坐标（每个版本一行）。 */
    private static final int[][] ALIGN = {
            {},
            {},
            {6, 18},
            {6, 22},
            {6, 26},
            {6, 30},
            {6, 34},
            {6, 22, 38},
            {6, 24, 42},
            {6, 26, 46},
            {6, 28, 50},
    };

    // ------------------------------------------------------------ GF(256)

    private static final int[] EXP = new int[512];
    private static final int[] LOG = new int[256];

    static {
        int x = 1;
        for (int i = 0; i < 255; i++) {
            EXP[i] = x;
            LOG[x] = i;
            x <<= 1;
            if (x >= 256) x ^= 0x11D;      // x^8 + x^4 + x^3 + x^2 + 1
        }
        for (int i = 255; i < 512; i++) EXP[i] = EXP[i - 255];
    }

    private static int mul(int a, int b) {
        if (a == 0 || b == 0) return 0;
        return EXP[LOG[a] + LOG[b]];
    }

    /** (x - a^0)(x - a^1)…(x - a^(n-1)) 展开后的系数，最高次项为 1。 */
    private static int[] genPoly(int n) {
        int[] p = {1};
        for (int i = 0; i < n; i++) {
            int[] q = new int[p.length + 1];
            for (int j = 0; j < p.length; j++) {
                q[j] ^= p[j];
                q[j + 1] ^= mul(p[j], EXP[i]);
            }
            p = q;
        }
        return p;
    }

    private static int[] remainder(int[] data, int[] gen) {
        int[] res = new int[gen.length - 1];
        for (int b : data) {
            int factor = (b ^ res[0]) & 0xFF;
            System.arraycopy(res, 1, res, 0, res.length - 1);
            res[res.length - 1] = 0;
            if (factor != 0) {
                for (int i = 0; i < res.length; i++) res[i] ^= mul(gen[i + 1], factor);
            }
        }
        return res;
    }

    // ------------------------------------------------------------ 对外

    /**
     * 把一段文字编成二维码矩阵。
     *
     * @return {@code out[y][x]}，true 表示深色。边长 = 17 + 4×版本。
     * @throws IllegalArgumentException 文字太长（超过版本 10 的容量）
     */
    public static boolean[][] encode(String text) {
        byte[] bytes = text.getBytes(java.nio.charset.Charset.forName("UTF-8"));
        int ver = 0;
        for (int v = 1; v <= 10; v++) {
            if (bytes.length <= CAPACITY[v]) { ver = v; break; }
        }
        if (ver == 0) {
            throw new IllegalArgumentException("内容太长，放不进二维码：" + bytes.length + " 字节");
        }
        int size = 17 + 4 * ver;

        byte[] data = buildCodewords(bytes, ver);
        boolean[][] fn = new boolean[size][size];          // 功能模块标记
        boolean[][] base = new boolean[size][size];
        drawFunction(base, fn, ver);

        boolean[][] best = null;
        int bestScore = Integer.MAX_VALUE;
        int bestMask = 0;
        for (int mask = 0; mask < 8; mask++) {
            boolean[][] m = copy(base);
            placeData(m, fn, data, mask);
            drawFormat(m, ver, ECL_M, mask);
            int s = penalty(m);
            if (s < bestScore) {
                bestScore = s;
                bestMask = mask;
                best = m;
            }
        }
        return best;
    }

    // ------------------------------------------------------------ 数据编码

    private static byte[] buildCodewords(byte[] bytes, int ver) {
        java.io.ByteArrayOutputStream bb = new java.io.ByteArrayOutputStream();
        int totalData = BLOCKS[ver] * DATA_PER_BLOCK[ver];
        int totalBits = totalData * 8;

        int acc = 0;          // 还没写出去的比特，低位对齐
        int accBits = 0;      // acc 里有几位有效

        // 模式指示符 0100 与字符计数（版本 1~9 是 8 位，10 起 16 位）
        // 这两段加起来是 12 位或 20 位，不是整字节 —— 必须和后面的数据拼成一条流，
        // 不能「写一字节、把余下的几位扔掉」。
        int countBits = ver <= 9 ? 8 : 16;
        acc = (acc << 4) | 0x4;
        accBits += 4;
        acc = (acc << countBits) | bytes.length;
        accBits += countBits;
        while (accBits >= 8) {
            accBits -= 8;
            bb.write((acc >> accBits) & 0xFF);
        }
        acc &= (1 << accBits) - 1;

        for (byte b : bytes) {
            acc = (acc << 8) | (b & 0xFF);
            accBits += 8;
            while (accBits >= 8) {
                accBits -= 8;
                bb.write((acc >> accBits) & 0xFF);
            }
            acc &= (1 << accBits) - 1;
        }

        // 终止符：最多补 4 个 0
        int used = bb.size() * 8 + accBits;
        int rem = totalBits - used;
        if (rem > 0) {
            int t = Math.min(4, rem);
            acc <<= t;
            accBits += t;
            while (accBits >= 8) {
                accBits -= 8;
                bb.write((acc >> accBits) & 0xFF);
            }
            acc &= (1 << accBits) - 1;
        }
        // 补齐到整字节
        if (accBits > 0) bb.write((acc << (8 - accBits)) & 0xFF);

        // 不够就用 0xEC / 0x11 交替填满
        while (bb.size() < totalData) {
            bb.write(0xEC);
            if (bb.size() < totalData) bb.write(0x11);
        }

        byte[] raw = bb.toByteArray();
        int nb = BLOCKS[ver];
        int dpb = DATA_PER_BLOCK[ver];
        int epb = ECC_PER_BLOCK[ver];

        // 分块求纠错
        int[][] ec = new int[nb][];
        int[] gen = genPoly(epb);
        for (int b = 0; b < nb; b++) {
            int[] d = new int[dpb];
            for (int i = 0; i < dpb; i++) d[i] = raw[b * dpb + i] & 0xFF;
            ec[b] = remainder(d, gen);
        }

        // 交织：数据逐列取，再逐列取纠错
        byte[] out = new byte[nb * dpb + nb * epb];
        int k = 0;
        for (int i = 0; i < dpb; i++) {
            for (int b = 0; b < nb; b++) out[k++] = raw[b * dpb + i];
        }
        for (int i = 0; i < epb; i++) {
            for (int b = 0; b < nb; b++) out[k++] = (byte) ec[b][i];
        }
        return out;
    }

    // ------------------------------------------------------------ 功能图案

    private static void drawFunction(boolean[][] m, boolean[][] fn, int ver) {
        int size = m.length;
        // 三个定位图案 + 一圈分隔带
        for (int[] c : new int[][]{{0, 0}, {size - 7, 0}, {0, size - 7}}) {
            for (int dy = -1; dy <= 7; dy++) {
                for (int dx = -1; dx <= 7; dx++) {
                    int x = c[0] + dx;
                    int y = c[1] + dy;
                    if (x < 0 || x >= size || y < 0 || y >= size) continue;
                    boolean dark = (dx >= 0 && dx <= 6 && dy >= 0 && dy <= 6)
                            && (dx == 0 || dx == 6 || dy == 0 || dy == 6
                            || (dx >= 2 && dx <= 4 && dy >= 2 && dy <= 4));
                    set(m, fn, x, y, dark);
                }
            }
        }
        // 时序图案
        for (int i = 8; i < size - 8; i++) {
            set(m, fn, i, 6, i % 2 == 0);
            set(m, fn, 6, i, i % 2 == 0);
        }
        // 对齐图案
        int[] al = ALIGN[ver];
        for (int a : al) {
            for (int b : al) {
                // 与三个定位图案重叠的位置不画
                if ((a == 6 && b == 6) || (a == 6 && b == size - 7) || (a == size - 7 && b == 6)) continue;
                for (int dy = -2; dy <= 2; dy++) {
                    for (int dx = -2; dx <= 2; dx++) {
                        boolean dark = Math.max(Math.abs(dx), Math.abs(dy)) != 1;
                        set(m, fn, a + dx, b + dy, dark);
                    }
                }
            }
        }
        // 固定深色模块
        set(m, fn, 8, size - 8, true);
        // 预留格式信息区域（先占位，稍后统一写）
        for (int i = 0; i <= 8; i++) {
            if (i != 6) {
                set(m, fn, i, 8, false);
                set(m, fn, 8, i, false);
            }
        }
        for (int i = 0; i < 8; i++) {
            set(m, fn, size - 1 - i, 8, false);
        }
        for (int i = 0; i < 7; i++) {
            set(m, fn, 8, size - 1 - i, false);
        }
        set(m, fn, 6, 8, false);
        set(m, fn, 8, 6, false);
    }

    private static void set(boolean[][] m, boolean[][] fn, int x, int y, boolean dark) {
        m[y][x] = dark;
        fn[y][x] = true;
    }

    // ------------------------------------------------------------ 填数据

    private static void placeData(boolean[][] m, boolean[][] fn, byte[] data, int mask) {
        int size = m.length;
        int i = 0;
        int total = data.length * 8;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;                 // 跳过竖向时序列
            for (int vert = 0; vert < size; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean upward = ((right + 1) & 2) == 0;
                    int y = upward ? size - 1 - vert : vert;
                    if (fn[y][x]) continue;
                    boolean dark = false;
                    if (i < total) {
                        dark = ((data[i >>> 3] >> (7 - (i & 7))) & 1) != 0;
                        i++;
                    }
                    if (maskBit(mask, x, y)) dark = !dark;
                    m[y][x] = dark;
                }
            }
        }
    }

    private static boolean maskBit(int mask, int x, int y) {
        switch (mask) {
            case 0: return (x + y) % 2 == 0;
            case 1: return y % 2 == 0;
            case 2: return x % 3 == 0;
            case 3: return (x + y) % 3 == 0;
            case 4: return (x / 3 + y / 2) % 2 == 0;
            case 5: return (x * y) % 2 + (x * y) % 3 == 0;
            case 6: return ((x * y) % 2 + (x * y) % 3) % 2 == 0;
            case 7: return ((x + y) % 2 + (x * y) % 3) % 2 == 0;
            default: return false;
        }
    }

    // ------------------------------------------------------------ 格式信息

    private static void drawFormat(boolean[][] m, int ver, int ecl, int mask) {
        int size = m.length;
        int data = (ecl << 3) | mask;
        int bits = data << 10;
        // BCH(15,5)，生成多项式 0x537
        for (int i = 4; i >= 0; i--) {
            if (((bits >> (10 + i)) & 1) != 0) bits ^= 0x537 << i;
        }
        int fmt = ((data << 10) | bits) ^ 0x5412;

        // 左上这一份
        for (int i = 0; i <= 5; i++) m[i][8] = bit(fmt, i);
        m[7][8] = bit(fmt, 6);
        m[8][8] = bit(fmt, 7);
        m[8][7] = bit(fmt, 8);
        for (int i = 9; i < 15; i++) m[8][14 - i] = bit(fmt, i);

        // 右上 / 左下这一份
        for (int i = 0; i < 8; i++) m[8][size - 1 - i] = bit(fmt, i);
        for (int i = 8; i < 15; i++) m[size - 15 + i][8] = bit(fmt, i);
        m[size - 8][8] = true;
    }

    private static boolean bit(int v, int i) {
        return ((v >> i) & 1) != 0;
    }

    // ------------------------------------------------------------ 罚分

    private static int penalty(boolean[][] m) {
        int size = m.length;
        int score = 0;

        // 规则 1：同色连续 5 个起，每多一个加 1（基础 3）
        for (int y = 0; y < size; y++) {
            int run = 1;
            for (int x = 1; x < size; x++) {
                if (m[y][x] == m[y][x - 1]) {
                    run++;
                } else {
                    if (run >= 5) score += 3 + (run - 5);
                    run = 1;
                }
            }
            if (run >= 5) score += 3 + (run - 5);
        }
        for (int x = 0; x < size; x++) {
            int run = 1;
            for (int y = 1; y < size; y++) {
                if (m[y][x] == m[y - 1][x]) {
                    run++;
                } else {
                    if (run >= 5) score += 3 + (run - 5);
                    run = 1;
                }
            }
            if (run >= 5) score += 3 + (run - 5);
        }

        // 规则 2：2×2 同色块，每块 3 分
        for (int y = 0; y < size - 1; y++) {
            for (int x = 0; x < size - 1; x++) {
                boolean c = m[y][x];
                if (c == m[y][x + 1] && c == m[y + 1][x] && c == m[y + 1][x + 1]) score += 3;
            }
        }

        // 规则 3：形似定位图案的 1:1:3:1:1，每处 40 分
        int[] pat = {1, 0, 1, 1, 1, 0, 1};
        for (int y = 0; y < size; y++) {
            for (int x = 0; x + 6 < size; x++) {
                if (matchRow(m, x, y, pat, true) || matchRow(m, x, y, pat, false)) score += 40;
            }
        }
        for (int x = 0; x < size; x++) {
            for (int y = 0; y + 6 < size; y++) {
                if (matchCol(m, x, y, pat, true) || matchCol(m, x, y, pat, false)) score += 40;
            }
        }

        // 规则 4：深色占比每偏离 50% 五个百分点，加 10 分
        int dark = 0;
        for (boolean[] row : m) {
            for (boolean b : row) if (b) dark++;
        }
        int total = size * size;
        int pct = dark * 100 / total;
        score += Math.abs(pct - 50) / 5 * 10;
        return score;
    }

    private static boolean matchRow(boolean[][] m, int x, int y, int[] pat, boolean before) {
        int size = m.length;
        for (int i = 0; i < 7; i++) {
            boolean want = pat[i] != 0;
            if (m[y][x + i] != want) return false;
        }
        // 前面（或后面）要接四个浅色
        int start = before ? x - 4 : x + 7;
        for (int i = 0; i < 4; i++) {
            int xx = start + i;
            if (xx < 0 || xx >= size) continue;      // 出界按浅色算
            if (m[y][xx]) return false;
        }
        return true;
    }

    private static boolean matchCol(boolean[][] m, int x, int y, int[] pat, boolean before) {
        int size = m.length;
        for (int i = 0; i < 7; i++) {
            boolean want = pat[i] != 0;
            if (m[y + i][x] != want) return false;
        }
        int start = before ? y - 4 : y + 7;
        for (int i = 0; i < 4; i++) {
            int yy = start + i;
            if (yy < 0 || yy >= size) continue;
            if (m[yy][x]) return false;
        }
        return true;
    }

    private static boolean[][] copy(boolean[][] src) {
        boolean[][] d = new boolean[src.length][];
        for (int i = 0; i < src.length; i++) d[i] = src[i].clone();
        return d;
    }
}
