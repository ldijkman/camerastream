package com.arkconcepts.cameraserve;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/**
 * 2.32: the padlock in the middle of the camera screen (touch lock against accidental taps).
 * Open and faint = unlocked; closed = locked. A ring fills while a finger holds it; it blinks amber when a tap did nothing.
 * MainActivity decides what happens; this only draws.
 */
public class LockView extends View {
    static final int HOLD_MS = 1000;
    private static final int BLINK_MS = 900;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private boolean locked;
    private long holdAt, blinkAt;

    public LockView(Context c) { super(c); }
    public LockView(Context c, AttributeSet a) { super(c, a); }

    void setLocked(boolean on) { locked = on; holdAt = 0; blinkAt = 0; invalidate(); }
    void hold(boolean on) { holdAt = on ? SystemClock.uptimeMillis() : 0; invalidate(); }
    void blink() { blinkAt = SystemClock.uptimeMillis(); invalidate(); }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float n = Math.min(getWidth(), getHeight()), cx = getWidth() / 2f, cy = getHeight() / 2f;
        boolean blink = blinkAt > 0 && now - blinkAt < BLINK_MS, amber = blink && (now - blinkAt) / 150 % 2 == 0;
        int a = locked ? (blink || holdAt > 0 ? 255 : 170) : 90;
        int color = amber ? 0xf5a623 : 0xffffff;

        p.setStyle(Paint.Style.FILL);
        p.setColor(((locked ? 0x73 : 0x38) << 24));
        c.drawCircle(cx, cy, n * 0.46f, p);

        // body
        p.setColor(a << 24 | color);
        float bw = n * 0.34f, bh = n * 0.25f, top = cy - n * 0.03f;
        r.set(cx - bw / 2, top, cx + bw / 2, top + bh);
        c.drawRoundRect(r, n * 0.035f, n * 0.035f, p);

        // shackle (open: moved up, right leg free)
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(n * 0.05f);
        float sw = n * 0.20f, up = locked ? 0 : n * 0.06f, arcTop = top - n * 0.20f - up;
        r.set(cx - sw / 2, arcTop, cx + sw / 2, arcTop + sw);
        c.drawArc(r, 180, 180, false, p);
        c.drawLine(cx - sw / 2, arcTop + sw / 2, cx - sw / 2, top, p);
        c.drawLine(cx + sw / 2, arcTop + sw / 2, cx + sw / 2, locked ? top : arcTop + sw / 2 + n * 0.04f, p);

        // ring: how long it is held
        if (holdAt > 0) {
            float f = Math.min(1f, (now - holdAt) / (float) HOLD_MS);
            p.setColor(0xff3ddc84);
            p.setStrokeWidth(n * 0.06f);
            r.set(cx - n * 0.45f, cy - n * 0.45f, cx + n * 0.45f, cy + n * 0.45f);
            c.drawArc(r, -90, 360 * f, false, p);
        }
        if (holdAt > 0 || blink) postInvalidateDelayed(30);
    }
}
