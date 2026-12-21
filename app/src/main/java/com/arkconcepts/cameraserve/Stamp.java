package com.arkconcepts.cameraserve;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Date/time stamp and camera name in the video picture (stream + snapshots).
 * 2.10: first version (4 styles). 2.11: time and name each get their own place, one of 6:
 * tl tc tr (top left/middle/right) or bl bc br (bottom), or off; same place = one line "name  time".
 * 2.22: a third label, the viewers ("2 watching, 1 listening"), in its own place (cPos) or off.
 * Look: outline (white with a black edge) or box (white on a black box).
 * The text is drawn once per second on small bitmaps; each frame only blends those small
 * areas into the NV21 picture, so old phones stay fast.
 */
final class Stamp {
    static final String[] POS = {"tl", "tc", "tr", "bl", "bc", "br"};

    private String tPos = "bl", nPos = "off", cPos = "off", name = "";
    private boolean box = false;
    private long shown = -1;
    private int fw, fh;
    private final List<Label> labels = new ArrayList<Label>();
    private SimpleDateFormat fmt = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US);   // 2.12: dd/mm/yyyy (default) or mm/dd/yyyy

    private static final class Label {
        int mx, my, mw, mh;
        byte[] lum, alpha;
    }

    static String pattern(String dateFmt) {
        return "mdy".equals(dateFmt) ? "MM/dd/yyyy HH:mm:ss" : "dd/MM/yyyy HH:mm:ss";
    }

    synchronized void setDate(String dateFmt) {
        fmt = new SimpleDateFormat(pattern(dateFmt), Locale.US);
        shown = -1;
    }

    synchronized void set(String timePos, String namePos, String camName, boolean useBox) {
        tPos = timePos == null ? "bl" : timePos;
        nPos = namePos == null ? "off" : namePos;
        name = camName == null ? "" : camName.trim();
        box = useBox;
        shown = -1;   // draw again
    }

    synchronized void setCount(String countPos) {
        cPos = countPos == null ? "off" : countPos;
        shown = -1;
    }

    /** 2.22: who is there right now, e.g. "2 watching, 1 listening" (listening only while Sound is on). */
    static String viewers() {
        int n = MjpegServer.getClients(), m = Mic.getListeners();
        String s = n == 0 ? "nobody watching" : n == 1 ? "1 watching" : n + " watching";
        if (Mic.isOn()) s += m == 0 ? ", nobody listening" : m == 1 ? ", 1 listening" : ", " + m + " listening";
        return s;
    }

    synchronized boolean boxLook() { return box; }

    /** The texts per place right now, e.g. {"bl": "21/12/2026 17:09:05"}; also used for the phone screen. */
    synchronized Map<String, String> texts(long now) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        String t = fmt.format(new Date(now));
        String n = name.length() > 0 ? name : android.os.Build.MODEL;
        add(m, nPos, n);                                   // same place = one line "name  time  viewers"
        add(m, tPos, t);
        if (!"off".equals(cPos)) add(m, cPos, viewers());
        return m;
    }

    private static void add(Map<String, String> m, String pos, String text) {
        if (pos == null || "off".equals(pos)) return;
        String old = m.get(pos);
        m.put(pos, old == null ? text : old + "  " + text);
    }

    /** Draws the stamp into an NV21 picture of w x h (in place). */
    synchronized void apply(byte[] nv21, int w, int h) {
        if (("off".equals(tPos) && "off".equals(nPos) && "off".equals(cPos)) || nv21 == null || nv21.length < w * h * 3 / 2) return;
        long now = System.currentTimeMillis();
        if (now / 1000 != shown || w != fw || h != fh) build(w, h, now);
        int uv0 = w * h;
        for (Label L : labels) {
            for (int y = 0; y < L.mh; y++) {
                int row = (L.my + y) * w + L.mx, uvRow = uv0 + ((L.my + y) >> 1) * w + L.mx;
                for (int x = 0; x < L.mw; x++) {
                    int i = y * L.mw + x, a = L.alpha[i] & 0xff;
                    if (a == 0) continue;
                    int p = row + x, Y = nv21[p] & 0xff;
                    nv21[p] = (byte) ((Y * (255 - a) + (L.lum[i] & 0xff) * a) / 255);
                    if (((y | x) & 1) == 0) {   // one V,U pair per 2x2 pixels: grey under the text/box
                        int q = uvRow + x;
                        nv21[q] = (byte) (((nv21[q] & 0xff) * (255 - a) + 128 * a) / 255);
                        nv21[q + 1] = (byte) (((nv21[q + 1] & 0xff) * (255 - a) + 128 * a) / 255);
                    }
                }
            }
        }
    }

    private void build(int w, int h, long now) {
        fw = w; fh = h; shown = now / 1000;
        labels.clear();
        for (Map.Entry<String, String> e : texts(now).entrySet()) {
            Label L = make(e.getValue(), e.getKey(), w, h);
            if (L != null) labels.add(L);
        }
    }

    private Label make(String text, String pos, int w, int h) {
        float size = Math.max(10, h / 24f);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        fill.setTextSize(size);
        fill.setColor(Color.WHITE);
        Paint.FontMetrics fm = fill.getFontMetrics();
        int pad = Math.round(size / 4), asc = (int) Math.ceil(-fm.ascent), th = asc + (int) Math.ceil(fm.descent);
        while (text.length() > 1 && fill.measureText(text) + 2 * pad > w) text = text.substring(0, text.length() - 1);
        int tw = (int) Math.ceil(fill.measureText(text));
        Label L = new Label();
        L.mw = Math.min((tw + 2 * pad + 1) & ~1, w & ~1);
        L.mh = Math.min((th + 2 * pad + 1) & ~1, h & ~1);
        int margin = box ? 0 : (Math.round(size / 3) & ~1);
        char v = pos.charAt(0), hz = pos.charAt(1);
        L.mx = hz == 'l' ? margin : hz == 'c' ? ((w - L.mw) / 2) & ~1 : (w - L.mw - margin) & ~1;
        L.my = v == 't' ? margin : (h - L.mh - margin) & ~1;
        if (L.mx < 0 || L.my < 0 || L.mw <= 0 || L.mh <= 0) return null;

        Bitmap bmp = Bitmap.createBitmap(L.mw, L.mh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        if (box) c.drawColor(0xa6000000);
        float base = pad + asc;
        if (!box) {   // outline: a black edge so it reads on light and dark
            Paint out = new Paint(fill);
            out.setStyle(Paint.Style.STROKE);
            out.setStrokeWidth(Math.max(2, size / 6));
            out.setColor(Color.BLACK);
            c.drawText(text, pad, base, out);
        }
        c.drawText(text, pad, base, fill);
        int[] px = new int[L.mw * L.mh];
        bmp.getPixels(px, 0, L.mw, 0, 0, L.mw, L.mh);
        bmp.recycle();
        L.lum = new byte[px.length];
        L.alpha = new byte[px.length];
        for (int i = 0; i < px.length; i++) {
            int p = px[i], r = (p >> 16) & 0xff, g = (p >> 8) & 0xff, b = p & 0xff;
            L.alpha[i] = (byte) (p >>> 24);
            L.lum[i] = (byte) ((r * 77 + g * 150 + b * 29) >> 8);
        }
        return L;
    }
}
