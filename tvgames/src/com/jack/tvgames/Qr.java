package com.jack.tvgames;

/**
 * 最小二维码生成器（只有 L 纠错级别、字节模式、版本 1~6，够放一个局域网网址）。
 * 用法：boolean[][] m = Qr.encode("http://192.168.1.5:8765")，m[行][列] 为 true 是黑块；放不下返回 null。
 * 由 common/Qr.java.tmpl 生成，别手改。
 */
final class Qr {
    private static final int[] TOTAL = {0, 26, 44, 70, 100, 134, 172};   // 每个版本的总码字数
    private static final int[] ECC = {0, 7, 10, 15, 20, 26, 18};         // L 级每块纠错码字数
    private static final int[] BLOCKS = {0, 1, 1, 1, 1, 1, 2};           // L 级块数

    private Qr() { }

    static boolean[][] encode(String text) {
        byte[] data;
        try { data = text.getBytes("UTF-8"); } catch (Exception e) { return null; }
        int ver = 0;
        for (int v = 1; v <= 6; v++) {
            if (data.length <= TOTAL[v] - BLOCKS[v] * ECC[v] - 2) { ver = v; break; }
        }
        if (ver == 0) return null;
        int size = 17 + 4 * ver;
        int dataCw = TOTAL[ver] - BLOCKS[ver] * ECC[ver];

        // 数据位：模式 0100 + 8 位长度 + 数据 + 结束符 + 补齐
        int[] bits = new int[dataCw * 8 + 16];
        int n = 0;
        n = put(bits, n, 4, 4);
        n = put(bits, n, data.length, 8);
        for (byte b : data) n = put(bits, n, b & 0xFF, 8);
        n = put(bits, n, 0, Math.min(4, dataCw * 8 - n));
        while (n % 8 != 0) bits[n++] = 0;
        byte[] cw = new byte[dataCw];
        for (int i = 0; i < n / 8; i++) {
            int v = 0;
            for (int j = 0; j < 8; j++) v = (v << 1) | bits[i * 8 + j];
            cw[i] = (byte) v;
        }
        for (int i = n / 8, pad = 0; i < dataCw; i++, pad++) cw[i] = (byte) (pad % 2 == 0 ? 0xEC : 0x11);

        // 分块 + 里德-所罗门纠错 + 交错
        int nb = BLOCKS[ver], ecc = ECC[ver];
        int shortLen = TOTAL[ver] / nb - ecc, numShort = nb - TOTAL[ver] % nb;
        byte[][] dBlocks = new byte[nb][], eBlocks = new byte[nb][];
        int[] gen = generator(ecc);
        for (int i = 0, k = 0; i < nb; i++) {
            int len = shortLen + (i < numShort ? 0 : 1);
            dBlocks[i] = new byte[len];
            System.arraycopy(cw, k, dBlocks[i], 0, len);
            k += len;
            eBlocks[i] = remainder(dBlocks[i], gen);
        }
        byte[] all = new byte[TOTAL[ver]];
        int p = 0;
        for (int i = 0; i <= shortLen; i++)
            for (int b = 0; b < nb; b++)
                if (i < dBlocks[b].length) all[p++] = dBlocks[b][i];
        for (int i = 0; i < ecc; i++)
            for (int b = 0; b < nb; b++) all[p++] = eBlocks[b][i];

        // 画图：功能图形 → 数据 → 选最好的掩码
        boolean[][] fn = new boolean[size][size];
        boolean[][] base = new boolean[size][size];
        drawFunction(base, fn, size, ver);
        placeData(base, fn, size, all);
        int bestMask = 0, bestPenalty = Integer.MAX_VALUE;
        for (int m = 0; m < 8; m++) {
            boolean[][] t = copy(base);
            applyMask(t, fn, size, m);
            drawFormat(t, size, m);
            int pen = penalty(t, size);
            if (pen < bestPenalty) { bestPenalty = pen; bestMask = m; }
        }
        boolean[][] out = copy(base);
        applyMask(out, fn, size, bestMask);
        drawFormat(out, size, bestMask);
        return out;
    }

    private static int put(int[] bits, int n, int val, int len) {
        for (int i = len - 1; i >= 0; i--) bits[n++] = (val >>> i) & 1;
        return n;
    }

    private static int mul(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }

    private static int[] generator(int degree) {
        int[] r = new int[degree];
        r[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < degree; j++) {
                r[j] = mul(r[j], root);
                if (j + 1 < degree) r[j] ^= r[j + 1];
            }
            root = mul(root, 2);
        }
        return r;
    }

    private static byte[] remainder(byte[] data, int[] gen) {
        int[] r = new int[gen.length];
        for (byte b : data) {
            int f = (b & 0xFF) ^ r[0];
            System.arraycopy(r, 1, r, 0, r.length - 1);
            r[r.length - 1] = 0;
            for (int i = 0; i < r.length; i++) r[i] ^= mul(gen[i], f);
        }
        byte[] o = new byte[r.length];
        for (int i = 0; i < r.length; i++) o[i] = (byte) r[i];
        return o;
    }

    private static void set(boolean[][] m, boolean[][] fn, int size, int x, int y, boolean dark) {
        if (x < 0 || y < 0 || x >= size || y >= size) return;
        m[y][x] = dark;
        fn[y][x] = true;
    }

    private static void drawFunction(boolean[][] m, boolean[][] fn, int size, int ver) {
        for (int i = 0; i < size; i++) {
            set(m, fn, size, 6, i, i % 2 == 0);
            set(m, fn, size, i, 6, i % 2 == 0);
        }
        int[][] finders = {{3, 3}, {size - 4, 3}, {3, size - 4}};
        for (int[] f : finders)
            for (int dy = -4; dy <= 4; dy++)
                for (int dx = -4; dx <= 4; dx++) {
                    int d = Math.max(Math.abs(dx), Math.abs(dy));
                    set(m, fn, size, f[0] + dx, f[1] + dy, d != 2 && d != 4);
                }
        if (ver >= 2) {
            int c = size - 7;
            for (int dy = -2; dy <= 2; dy++)
                for (int dx = -2; dx <= 2; dx++)
                    set(m, fn, size, c + dx, c + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
        }
        drawFormat(m, size, 0);          // 先占位，后面按掩码重写
        for (int i = 0; i < 15; i++) { }
        // 格式区域标成功能模块
        for (int i = 0; i <= 8; i++) { fn[8][i] = true; fn[i][8] = true; }
        for (int i = 0; i < 8; i++) { fn[8][size - 1 - i] = true; fn[size - 1 - i][8] = true; }
        fn[size - 8][8] = true;
    }

    private static void drawFormat(boolean[][] m, int size, int mask) {
        int data = (1 << 3) | mask;       // L 级的格式位是 01
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        int bits = ((data << 10) | rem) ^ 0x5412;
        for (int i = 0; i <= 5; i++) m[i][8] = bit(bits, i);
        m[7][8] = bit(bits, 6);
        m[8][8] = bit(bits, 7);
        m[8][7] = bit(bits, 8);
        for (int i = 9; i < 15; i++) m[8][14 - i] = bit(bits, i);
        for (int i = 0; i < 8; i++) m[8][size - 1 - i] = bit(bits, i);
        for (int i = 8; i < 15; i++) m[size - 15 + i][8] = bit(bits, i);
        m[size - 8][8] = true;
    }

    private static boolean bit(int v, int i) { return ((v >>> i) & 1) != 0; }

    private static void placeData(boolean[][] m, boolean[][] fn, int size, byte[] all) {
        int i = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean up = ((right + 1) & 2) == 0;
                    int y = up ? size - 1 - vert : vert;
                    if (!fn[y][x] && i < all.length * 8) {
                        m[y][x] = ((all[i >>> 3] >>> (7 - (i & 7))) & 1) != 0;
                        i++;
                    }
                }
            }
        }
    }

    private static void applyMask(boolean[][] m, boolean[][] fn, int size, int mask) {
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                if (fn[y][x]) continue;
                boolean inv;
                switch (mask) {
                    case 0: inv = (x + y) % 2 == 0; break;
                    case 1: inv = y % 2 == 0; break;
                    case 2: inv = x % 3 == 0; break;
                    case 3: inv = (x + y) % 3 == 0; break;
                    case 4: inv = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: inv = x * y % 2 + x * y % 3 == 0; break;
                    case 6: inv = (x * y % 2 + x * y % 3) % 2 == 0; break;
                    default: inv = ((x + y) % 2 + x * y % 3) % 2 == 0; break;
                }
                if (inv) m[y][x] = !m[y][x];
            }
    }

    private static int penalty(boolean[][] m, int size) {
        int p = 0, dark = 0;
        for (int y = 0; y < size; y++) {
            int runX = 1, runY = 1;
            for (int x = 0; x < size; x++) {
                if (m[y][x]) dark++;
                if (x > 0) {
                    if (m[y][x] == m[y][x - 1]) { runX++; if (runX == 5) p += 3; else if (runX > 5) p++; } else runX = 1;
                    if (m[x][y] == m[x - 1][y]) { runY++; if (runY == 5) p += 3; else if (runY > 5) p++; } else runY = 1;
                }
                if (x > 0 && y > 0) {
                    boolean c = m[y][x];
                    if (c == m[y][x - 1] && c == m[y - 1][x] && c == m[y - 1][x - 1]) p += 3;
                }
            }
        }
        int total = size * size;
        int k = Math.abs(dark * 20 - total * 10) / total / 2;   // 离 50% 每差 5% 扣 10 分
        return p + k * 10;
    }

    private static boolean[][] copy(boolean[][] a) {
        boolean[][] b = new boolean[a.length][];
        for (int i = 0; i < a.length; i++) b[i] = a[i].clone();
        return b;
    }
}
