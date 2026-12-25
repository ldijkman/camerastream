package com.arkconcepts.cameraserve;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

import java.io.InputStream;

/**
 * 2.28: talk back. A Watch screen (on another phone) sends its microphone here with POST /talk:
 * plain 16-bit mono sound, the rate in the header X-Rate. This phone plays it on its speaker.
 * One talker at a time. While someone talks, Mic sends silence to the listeners (no echo back).
 */
final class Speaker {
    private static volatile String talker = null;

    static String talker() { return talker; }

    /** Plays the sound until the talker lets go (the connection closes). false = someone else is talking. */
    static boolean play(InputStream in, int rate, String who) throws Exception {
        synchronized (Speaker.class) {
            if (talker != null) return false;
            talker = who;
        }
        if (rate != 8000 && rate != 11025 && rate != 16000 && rate != 22050 && rate != 44100) rate = 16000;
        AudioTrack t = null;
        Mic.talking = true;
        try {
            int min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            t = new AudioTrack(AudioManager.STREAM_MUSIC, rate, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, rate / 4 * 2), AudioTrack.MODE_STREAM);
            t.play();
            byte[] b = new byte[rate / 25 * 2];   // 40 ms
            int keep = -1;   // an odd byte left from the last read
            byte[] out = new byte[b.length + 1];
            int n;
            while ((n = in.read(b)) > 0) {
                int o = 0;
                if (keep >= 0) { out[o++] = (byte) keep; keep = -1; }
                System.arraycopy(b, 0, out, o, n);
                o += n;
                if ((o & 1) == 1) { keep = out[o - 1] & 0xff; o--; }
                if (o > 0) t.write(out, 0, o);
            }
        } finally {
            if (t != null) {
                try { t.stop(); } catch (Exception e) { }
                t.release();
            }
            // a short pause before the microphone listens again: the speaker may still ring
            new Thread(new Runnable() {
                @Override public void run() {
                    try { Thread.sleep(400); } catch (InterruptedException e) { }
                    if (talker == null) Mic.talking = false;
                }
            }).start();
            talker = null;
        }
        return true;
    }
}
