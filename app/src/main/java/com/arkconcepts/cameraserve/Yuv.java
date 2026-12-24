package com.arkconcepts.cameraserve;

import java.nio.ByteBuffer;

/** 2.30: a picture of the newer camera system (three planes, any layout) as NV21, like the old one gives. */
final class Yuv {
    static void toNv21(ByteBuffer y, int yRow, ByteBuffer u, ByteBuffer v, int cRow, int cStep, int w, int h, byte[] out) {
        y = y.duplicate();
        u = u.duplicate();
        v = v.duplicate();
        if (yRow == w) {
            y.position(0);
            y.get(out, 0, w * h);
        } else for (int r = 0; r < h; r++) {
            y.position(r * yRow);
            y.get(out, r * w, w);
        }
        int cw = w / 2, len = (cw - 1) * cStep + 1, p = w * h;   // the last row often stops right after its last value
        byte[] ur = new byte[len], vr = new byte[len];
        for (int r = 0; r < h / 2; r++) {
            u.position(r * cRow);
            u.get(ur, 0, len);
            v.position(r * cRow);
            v.get(vr, 0, len);
            for (int x = 0, i = 0; x < cw; x++, i += cStep) {
                out[p++] = vr[i];
                out[p++] = ur[i];
            }
        }
    }
}
