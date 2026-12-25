package com.arkconcepts.cameraserve;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

/**
 * 2.16: sound for a baby camera. While Sound is ON the microphone runs:
 * it keeps the loudness (0-100) for the phone screen, the page and /status,
 * and hands 20 ms pieces of plain 16-bit mono sound to everyone listening at /audio.wav.
 * Sound OFF = the microphone is closed. No libraries: AudioRecord works on Android 2.3 too.
 */
public class Mic implements Runnable {
    private static final int[] RATES = {16000, 8000, 11025, 22050, 44100};
    private static final double ABOVE = 4;   // + 6 dB: a guess, to be checked with real crying
    private static final int RING = 100;   // 100 pieces of 20 ms = 2 s

    private static volatile boolean on = false;
    private static volatile int rate = 0;
    private static volatile int level = -1;
    private static volatile int listeners = 0;
    private static volatile String error = null;
    private static volatile int gen = 0;   // a newer ON stops an older microphone thread
    /** 2.28: someone talks through the speaker (Speaker): send silence, so the talker does not hear himself back */
    static volatile boolean talking = false;
    /** 2.33: how loud each of the last seconds was (0-100, average energy), so Camera Watch misses nothing between two questions */
    private static final int[] secs = new int[10];
    private static int secN = 0;
    private static volatile long readAt = 0;   // last sound from the microphone (elapsedRealtime)
    private final int my;

    private Mic(int g) { my = g; }

    private static final byte[][] ring = new byte[RING][];
    private static long seq = 0;   // number of the newest piece
    private static final Object lock = new Object();

    public static boolean isOn() { return on; }
    public static int getRate() { return rate; }
    /** 0-100, or -1 when the microphone is off. */
    public static int getLevel() { return on ? level : -1; }
    public static int getListeners() { return listeners; }
    public static String getError() { return error; }
    /** On and really giving sound: a microphone that hangs must not look like a quiet room */
    static boolean alive() { return on && android.os.SystemClock.elapsedRealtime() - readAt < 5000; }
    /** "[12,11,64]": the last seconds, oldest first */
    static String recent() {
        StringBuilder b = new StringBuilder("[");
        if (on) synchronized (secs) {
            for (int i = Math.max(0, secN - secs.length); i < secN; i++) b.append(b.length() > 1 ? "," : "").append(secs[i % secs.length]);
        }
        return b.append(']').toString();
    }
    static int loudness(double rms) {   // -60 dB (quiet room) .. 0 dB (very loud) = 0..100
        double db = rms > 0 ? 20 * Math.log10(rms) : -90;
        return (int) Math.round(Math.max(0, Math.min(100, (db + 60) * 100 / 60)));
    }
    static synchronized void listenerIn() { listeners++; }
    static synchronized void listenerOut() { if (listeners > 0) listeners--; }

    public static synchronized void setOn(boolean want) {
        if (want == on) return;
        on = want;
        if (want) {
            error = null;
            synchronized (secs) { secN = 0; }
            readAt = android.os.SystemClock.elapsedRealtime();
            new Thread(new Mic(++gen), "mic").start();
        } else {
            level = -1;
            synchronized (lock) { lock.notifyAll(); }
        }
    }

    /** The newest piece number (start here to get only new sound). */
    public static long now() {
        synchronized (lock) { return seq; }
    }

    /** Waits for the piece after 'last'. Returns null when sound went off. Skips ahead when the visitor is too slow. */
    public static byte[] next(long[] last) {
        synchronized (lock) {
            while (on && seq <= last[0]) {
                try { lock.wait(1000); } catch (InterruptedException e) { return null; }
            }
            if (!on) return null;
            if (seq - last[0] > RING - 5) last[0] = seq - 5;   // fell behind: jump close to now
            last[0]++;
            return ring[(int) (last[0] % RING)];
        }
    }

    @Override
    public void run() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
        AudioRecord rec = null;
        try {
            int min = -1;
            for (int r : RATES) {
                min = AudioRecord.getMinBufferSize(r, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                if (min <= 0) continue;
                rec = new AudioRecord(MediaRecorder.AudioSource.MIC, r, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, Math.max(min, r / 4 * 2));   // half a second of room
                if (rec.getState() == AudioRecord.STATE_INITIALIZED) { rate = r; break; }
                rec.release();
                rec = null;
            }
            if (rec == null) { stop("No microphone found"); return; }
            rec.startRecording();
            int n = rate / 50;   // 20 ms
            short[] s = new short[n];
            double smooth = 0, energy = 0;
            MusicBox.Above above = new MusicBox.Above(rate);   // 2.34
            int heard = 0;
            while (on && my == gen) {
                int got = rec.read(s, 0, n);
                if (got <= 0) { Thread.sleep(20); continue; }
                byte[] b = new byte[got * 2];
                readAt = android.os.SystemClock.elapsedRealtime();
                heard += got;
                if (heard >= rate) {   // a second is full
                    synchronized (secs) { secs[secN++ % secs.length] = loudness(Math.sqrt(energy / heard) / 32768.0); }
                    energy = 0;
                    heard = 0;
                }
                if (talking) {   // 2.28: silence while the speaker plays a talker (loudness stays as it was)
                    synchronized (lock) { seq++; ring[(int) (seq % RING)] = b; lock.notifyAll(); }
                    continue;
                }
                double sum = 0;
                // 2.34: our own lullaby in the room: measure only the sound above it (a crying baby has that, the music box not),
                // so the music does not set off the cry alert. ABOVE makes up for the part that is left out.
                boolean music = Lullaby.inTheRoom();
                for (int i = 0; i < got; i++) {
                    short v = s[i];
                    b[2 * i] = (byte) v;              // little-endian, as WAV wants
                    b[2 * i + 1] = (byte) (v >> 8);
                    double h = above.next(v);   // always, so the filter is ready when the music starts
                    sum += music ? h * h * ABOVE : (double) v * v;
                }
                energy += sum;
                // loudness: -60 dB (quiet room) .. 0 dB (very loud) → 0..100, falls slowly so a short cry stays visible
                double rms = Math.sqrt(sum / (double) got) / 32768.0;
                double db = rms > 0 ? 20 * Math.log10(rms) : -90;
                double l = Math.max(0, Math.min(100, (db + 60) * 100 / 60));
                smooth = l > smooth ? l : smooth * 0.9 + l * 0.1;
                level = (int) Math.round(smooth);
                synchronized (lock) {
                    seq++;
                    ring[(int) (seq % RING)] = b;
                    lock.notifyAll();
                }
            }
        } catch (SecurityException e) {
            stop("Allow the microphone for Camera Stream");
        } catch (Exception e) {
            stop("Microphone error");
        } finally {
            if (rec != null) {
                try { rec.stop(); } catch (Exception e) { }
                rec.release();
            }
            if (my == gen) level = -1;
            synchronized (lock) { lock.notifyAll(); }
        }
    }

    private void stop(String why) {
        synchronized (Mic.class) {
            if (my != gen) return;
            error = why;
            on = false;
        }
    }

    /** WAV header for an endless stream (sizes set to the maximum). */
    static byte[] wavHeader(int rate) {
        byte[] h = new byte[44];
        put(h, 0, "RIFF");
        le32(h, 4, 0xFFFFFFFF);
        put(h, 8, "WAVEfmt ");
        le32(h, 16, 16);
        le16(h, 20, 1);            // PCM
        le16(h, 22, 1);            // mono
        le32(h, 24, rate);
        le32(h, 28, rate * 2);     // bytes per second
        le16(h, 32, 2);
        le16(h, 34, 16);
        put(h, 36, "data");
        le32(h, 40, 0xFFFFFFFF - 36);
        return h;
    }

    private static void put(byte[] b, int at, String s) {
        for (int i = 0; i < s.length(); i++) b[at + i] = (byte) s.charAt(i);
    }

    private static void le16(byte[] b, int at, int v) {
        b[at] = (byte) v;
        b[at + 1] = (byte) (v >> 8);
    }

    private static void le32(byte[] b, int at, int v) {
        le16(b, at, v);
        le16(b, at + 2, v >> 16);
    }
}
