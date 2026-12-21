package com.arkconcepts.cameraserve;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 2.10: date and time stamp in the video picture (stream + snapshots).
 * The text is drawn once per second (minute for "c") on a small bitmap; each frame only
 * blends that small area into the NV21 picture, so old phones stay fast.
 * Styles (Settings › Time stamp): off, a = bottom left white with outline, b = top left in a
 * black box, c = bottom right small (minutes), d = top bar with the camera name.
 */
final class Stamp {
    private String style = "a", name = "";
    private long shown = -1;
    private int fw, fh, mx, my, mw, mh;
    private byte[] lum, alpha;
    private Bitmap bmp;
    private final SimpleDateFormat secFmt = new SimpleDateFormat("d/M/yyyy HH:mm:ss", Locale.US);
    private final SimpleDateFormat minFmt = new SimpleDateFormat("d/M/yyyy HH:mm", Locale.US);

    synchronized void set(String style, String name) {
        this.style = style == null ? "a" : style;
        this.name = name == null ? "" : name.trim();
        shown = -1;   // draw again
    }

    /** Draws the stamp into an NV21 picture of w x h (in place). */
    synchronized void apply(byte[] nv21, int w, int h) {
        if ("off".equals(style) || nv21 == null || nv21.length < w * h * 3 / 2) return;
        long now = System.currentTimeMillis();
        long key = "c".equals(style) ? now / 60000 : now / 1000;
        if (key != shown || w != fw || h != fh) build(w, h, now);
        if (lum == null) return;
        int uv0 = w * h;
        for (int y = 0; y < mh; y++) {
            int row = (my + y) * w + mx, uvRow = uv0 + ((my + y) >> 1) * w + (mx & ~1);
            for (int x = 0; x < mw; x++) {
                int i = y * mw + x, a = alpha[i] & 0xff;
                if (a == 0) continue;
                int p = row + x, Y = nv21[p] & 0xff;
                nv21[p] = (byte) ((Y * (255 - a) + (lum[i] & 0xff) * a) / 255);
                if (((y | x) & 1) == 0) {   // one V,U pair per 2x2 pixels: make it grey under the text/box
                    int q = uvRow + x;
                    nv21[q] = (byte) (((nv21[q] & 0xff) * (255 - a) + 128 * a) / 255);
                    nv21[q + 1] = (byte) (((nv21[q + 1] & 0xff) * (255 - a) + 128 * a) / 255);
                }
            }
        }
    }

    private void build(int w, int h, long now) {
        fw = w; fh = h; shown = "c".equals(style) ? now / 60000 : now / 1000;
        boolean small = "c".equals(style), bar = "d".equals(style), box = !"a".equals(style);
        String t = (small ? minFmt : secFmt).format(new Date(now));
        float size = Math.max(10, h / (small ? 30f : 24f));
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        fill.setTextSize(size);
        fill.setColor(Color.WHITE);
        Paint.FontMetrics fm = fill.getFontMetrics();
        int pad = Math.round(size / 4), asc = (int) Math.ceil(-fm.ascent), th = asc + (int) Math.ceil(fm.descent);
        int tw = (int) Math.ceil(fill.measureText(t));
        String nm = bar ? (name.length() > 0 ? name : android.os.Build.MODEL) : "";
        mw = bar ? w : tw + 2 * pad;
        mh = th + 2 * pad;
        mw = Math.min(mw & ~1, w & ~1);
        mh = Math.min((mh + 1) & ~1, h & ~1);
        int margin = "a".equals(style) ? (Math.round(size / 3) & ~1) : 0;
        if ("a".equals(style)) { mx = margin; my = (h - mh - margin) & ~1; }
        else if (small) { mx = (w - mw) & ~1; my = (h - mh) & ~1; }
        else { mx = 0; my = 0; }
        if (mx < 0 || my < 0 || mw <= 0 || mh <= 0) { lum = null; return; }

        if (bmp == null || bmp.getWidth() != mw || bmp.getHeight() != mh) {
            bmp = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888);
        }
        bmp.eraseColor(Color.TRANSPARENT);
        Canvas c = new Canvas(bmp);
        if (box) c.drawColor(small ? 0x80000000 : 0xa6000000);
        float base = pad + asc;
        if (bar) {
            float nx = pad, dx = mw - pad - tw;
            String n = nm;
            while (n.length() > 1 && nx + fill.measureText(n) > dx - pad * 2) n = n.substring(0, n.length() - 1);
            c.drawText(n, nx, base, fill);
            c.drawText(t, dx, base, fill);
        } else {
            if (!box) {   // style a: black outline so it reads on light and dark
                Paint out = new Paint(fill);
                out.setStyle(Paint.Style.STROKE);
                out.setStrokeWidth(Math.max(2, size / 6));
                out.setColor(Color.BLACK);
                c.drawText(t, pad, base, out);
            }
            c.drawText(t, pad, base, fill);
        }
        int[] px = new int[mw * mh];
        bmp.getPixels(px, 0, mw, 0, 0, mw, mh);
        lum = new byte[px.length];
        alpha = new byte[px.length];
        for (int i = 0; i < px.length; i++) {
            int p = px[i], r = (p >> 16) & 0xff, g = (p >> 8) & 0xff, b = p & 0xff;
            alpha[i] = (byte) (p >>> 24);
            lum[i] = (byte) ((r * 77 + g * 150 + b * 29) >> 8);
        }
    }
}
