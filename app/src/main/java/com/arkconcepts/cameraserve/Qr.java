package com.arkconcepts.cameraserve;

import java.util.ArrayList;
import java.util.List;

/**
 * Small QR Code encoder: byte mode, error correction M, versions 1-10 (up to ~213 bytes).
 * Port of qr_matrix() in Scan &amp; Control's PC version (checked there with OpenCV).
 * No libraries, works on Android 2.3. Returns [y][x], true = dark.
 */
final class Qr {
    private Qr() {}

    private static final int[] ECC = {0, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26};
    private static final int[] BLK = {0, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5};

    private static int rawModules(int v) {
        int r = (16 * v + 128) * v + 64;
        if (v >= 2) {
            int n = v / 7 + 2;
            r -= (25 * n - 10) * n - 55;
            if (v >= 7) r -= 36;
        }
        return r;
    }

    private static int mul(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >> 7) * 0x11D);
            z ^= ((y >> i) & 1) * x;
        }
        return z;
    }

    private static boolean[][] M, F;

    private static void setf(int x, int y, boolean d) { M[y][x] = d; F[y][x] = true; }

    static synchronized boolean[][] encode(String text) {
        byte[] data;
        try { data = text.getBytes("UTF-8"); } catch (Exception e) { data = text.getBytes(); }
        int ver = 0, cap = 0, cc = 8;
        for (int v = 1; v <= 10; v++) {
            cap = rawModules(v) / 8 - ECC[v] * BLK[v];
            cc = v < 10 ? 8 : 16;
            if (4 + cc + 8 * data.length <= cap * 8) { ver = v; break; }
        }
        if (ver == 0) return null;

        List<Integer> bits = new ArrayList<Integer>();
        put(bits, 4, 4);
        put(bits, data.length, cc);
        for (byte b : data) put(bits, b & 0xFF, 8);
        int term = Math.min(4, cap * 8 - bits.size());
        for (int i = 0; i < term; i++) bits.add(0);
        while (bits.size() % 8 != 0) bits.add(0);
        List<Integer> cw = new ArrayList<Integer>();
        for (int i = 0; i < bits.size(); i += 8) {
            int b = 0;
            for (int j = 0; j < 8; j++) b = (b << 1) | bits.get(i + j);
            cw.add(b);
        }
        int pad = 0xEC;
        while (cw.size() < cap) { cw.add(pad); pad ^= 0xEC ^ 0x11; }

        final int deg = ECC[ver];
        final int[] div = new int[deg];
        div[deg - 1] = 1;
        int root = 1;
        for (int k = 0; k < deg; k++) {
            for (int j = 0; j < deg; j++) {
                div[j] = mul(div[j], root);
                if (j + 1 < deg) div[j] ^= div[j + 1];
            }
            root = mul(root, 2);
        }

        int nb = BLK[ver], raw = rawModules(ver) / 8, nshort = nb - raw % nb, slen = raw / nb;
        List<int[]> blocks = new ArrayList<int[]>();
        int k = 0;
        for (int i = 0; i < nb; i++) {
            int dl = slen - deg + (i < nshort ? 0 : 1);
            int[] dat = new int[dl];
            for (int j = 0; j < dl; j++) dat[j] = cw.get(k + j);
            k += dl;
            int[] r = new int[deg];
            for (int b : dat) {
                int f = b ^ r[0];
                System.arraycopy(r, 1, r, 0, deg - 1);
                r[deg - 1] = 0;
                for (int j = 0; j < deg; j++) r[j] ^= mul(div[j], f);
            }
            int[] blk = new int[slen + 1];
            System.arraycopy(dat, 0, blk, 0, dl);
            // a short block gets a placeholder 0 after its data (skipped when interleaving)
            System.arraycopy(r, 0, blk, i < nshort ? dl + 1 : dl, deg);
            blocks.add(blk);
        }
        List<Integer> fin = new ArrayList<Integer>();
        for (int i = 0; i < slen + 1; i++)
            for (int j = 0; j < nb; j++)
                if (i != slen - deg || j >= nshort) fin.add(blocks.get(j)[i]);

        int size = ver * 4 + 17;
        M = new boolean[size][size];
        F = new boolean[size][size];
        for (int i = 0; i < size; i++) { setf(6, i, i % 2 == 0); setf(i, 6, i % 2 == 0); }
        int[][] fp = {{3, 3}, {size - 4, 3}, {3, size - 4}};
        for (int[] c : fp)
            for (int dy = -4; dy <= 4; dy++)
                for (int dx = -4; dx <= 4; dx++) {
                    int x = c[0] + dx, y = c[1] + dy;
                    int d = Math.max(Math.abs(dx), Math.abs(dy));
                    if (x >= 0 && x < size && y >= 0 && y < size) setf(x, y, d != 2 && d != 4);
                }
        if (ver > 1) {
            int n = ver / 7 + 2;
            int step = (ver * 4 + n * 2 + 1) / (n * 2 - 2) * 2;
            List<Integer> pos = new ArrayList<Integer>();
            pos.add(6);
            int p = size - 7;
            for (int i = 0; i < n - 1; i++) { pos.add(1, p); p -= step; }
            int last = pos.get(pos.size() - 1);
            for (int i : pos)
                for (int j : pos) {
                    if ((i == 6 && j == 6) || (i == 6 && j == last) || (i == last && j == 6)) continue;
                    for (int dy = -2; dy <= 2; dy++)
                        for (int dx = -2; dx <= 2; dx++)
                            setf(i + dx, j + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
                }
        }
        fmt(size, 0);
        if (ver >= 7) {
            int r = ver;
            for (int i = 0; i < 12; i++) r = (r << 1) ^ ((r >> 11) * 0x1F25);
            int b = (ver << 12) | r;
            for (int i = 0; i < 18; i++) {
                boolean d = ((b >> i) & 1) == 1;
                int a = size - 11 + i % 3, c = i / 3;
                setf(a, c, d); setf(c, a, d);
            }
        }
        int i = 0, total = fin.size() * 8;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++)
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean up = ((right + 1) & 2) == 0;
                    int y = up ? size - 1 - vert : vert;
                    if (!F[y][x] && i < total) {
                        M[y][x] = ((fin.get(i >> 3) >> (7 - (i & 7))) & 1) == 1;
                        i++;
                    }
                }
        }
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++)
                if (!F[y][x] && (x + y) % 2 == 0) M[y][x] = !M[y][x];
        fmt(size, 0);
        boolean[][] out = M;
        M = F = null;
        return out;
    }

    private static void put(List<Integer> bits, int val, int n) {
        for (int i = n - 1; i >= 0; i--) bits.add((val >> i) & 1);
    }

    private static void fmt(int size, int mask) {
        int d = mask, r = d;          // error correction M = 0
        for (int i = 0; i < 10; i++) r = (r << 1) ^ ((r >> 9) * 0x537);
        int b = ((d << 10) | r) ^ 0x5412;
        for (int i = 0; i < 6; i++) setf(8, i, bit(b, i));
        setf(8, 7, bit(b, 6)); setf(8, 8, bit(b, 7)); setf(7, 8, bit(b, 8));
        for (int i = 9; i < 15; i++) setf(14 - i, 8, bit(b, i));
        for (int i = 0; i < 8; i++) setf(size - 1 - i, 8, bit(b, i));
        for (int i = 8; i < 15; i++) setf(8, size - 15 + i, bit(b, i));
        setf(8, size - 8, true);
    }

    private static boolean bit(int b, int i) { return ((b >> i) & 1) == 1; }
}
