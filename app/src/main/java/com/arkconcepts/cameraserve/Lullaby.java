package com.arkconcepts.cameraserve;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.SystemClock;

/**
 * 2.34: plays the music box (MusicBox) on the camera phone's speaker, started from Camera Watch (POST /lullaby).
 * One song or all of them, again and again until the time is over; then it fades out in 20 seconds.
 * Silent while a parent talks (Speaker). Stops when the camera screen closes, like the sound and the picture.
 */
final class Lullaby implements Runnable {
    static final int[] MINUTES = {15, 30, 60};
    /** 2.37: loudness is a slider, 1-100 (times the phone's own media volume); before: 0 soft, 1 normal, 2 loud */
    static final int[] OLD = {35, 59, 100};
    static final int SOFT = 35;

    private static volatile int gen = 0;
    private static volatile boolean on = false;
    private static volatile int now = 0, want = -1, loud = SOFT, sound = MusicBox.ORGAN;   // song playing, song asked for (-1 = all), loudness 1-100, sound style (MusicBox.STYLES)
    private static volatile long until = 0, heardAt = -100000;
    private final int my;

    private Lullaby(int g) { my = g; }

    /** The clock counts too: a phone whose sound system hangs must not say for ever that it plays */
    static boolean isOn() { return on && SystemClock.elapsedRealtime() < until + 1000; }
    /** Is there music in the room (or was there a moment ago)? Then Mic listens above it. */
    static boolean inTheRoom() { return isOn() || SystemClock.elapsedRealtime() - heardAt < 1500; }
    static String song() { return MusicBox.name(now); }
    /** Minutes to go, rounded up */
    static int left() { return isOn() ? (int) Math.max(1, (until - SystemClock.elapsedRealtime() + 59999) / 60000) : 0; }

    /** The same song again = only the time and the loudness change, the music plays on */
    static synchronized void play(int song, int minutes, int volume, int snd) {
        if (song < -1 || song >= MusicBox.count()) song = -1;
        setLoud(volume);
        boolean same = isOn() && song == want && snd == sound;
        until = SystemClock.elapsedRealtime() + Math.max(1, Math.min(120, minutes)) * 60000L;
        if (same) return;
        want = song;
        sound = snd >= 0 && snd < MusicBox.styles() ? snd : MusicBox.ORGAN;
        now = Math.max(0, song);
        on = true;
        new Thread(new Lullaby(++gen), "lullaby").start();
    }

    /** The slider: works at once, also while the music plays */
    static void setLoud(int v) { loud = Math.max(1, Math.min(100, v)); }
    static int old(int v) { return v < 47 ? 0 : v < 80 ? 1 : 2; }

    static synchronized void stop() {
        on = false;
        gen++;
    }

    static String json() {
        boolean mute = false;
        try {
            AudioManager am = (AudioManager) AndroidApplication.getInstance().getApplicationContext().getSystemService(android.content.Context.AUDIO_SERVICE);
            mute = am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0;
        } catch (Exception e) { }
        return "{\"on\":" + isOn() + ",\"song\":" + Wifi.json(isOn() ? song() : "") + ",\"want\":" + want + ",\"left\":" + left() + ",\"vol\":" + old(loud) + ",\"loud\":" + loud + ",\"sound\":" + sound + ",\"mute\":" + mute + "}";
    }

    @Override
    public void run() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
        AudioTrack t = null;
        try {
            int min = AudioTrack.getMinBufferSize(MusicBox.RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            t = new AudioTrack(AudioManager.STREAM_MUSIC, MusicBox.RATE, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, MusicBox.RATE), AudioTrack.MODE_STREAM);
            if (t.getState() != AudioTrack.STATE_INITIALIZED) return;
            t.play();
            int n = MusicBox.RATE / 25;   // 40 ms
            float[] f = new float[n];
            short[] s = new short[n];
            MusicBox box = new MusicBox(now, sound);
            float g = 0;
            int bye = -1;   // stopped by hand: a short fade, not a click
            while (true) {
                if (my != gen && bye < 0) { if (on) break; bye = 25; }   // another song: straight away; stop: 1 second
                if (bye == 0) break;
                if (bye > 0) bye--;
                long left = until - SystemClock.elapsedRealtime();
                if (bye < 0 && left <= 0) break;
                if (!box.fill(f, n)) {
                    synchronized (Lullaby.class) {
                        if (my == gen) { if (want < 0) now = (now + 1) % MusicBox.count(); box = new MusicBox(now, sound); }
                    }
                }
                float to = Speaker.talker() != null || bye >= 0 ? 0 : loud / 100f * (loud / 100f) * Math.min(1, Math.max(0, left) / 20000f);
                float d = (to - g) / (n * 6);   // glides to the new loudness
                for (int i = 0; i < n; i++) {
                    g += d;
                    s[i] = (short) Math.max(-32767, Math.min(32767, f[i] * g * 32767));
                }
                if (t.write(s, 0, n) < 0) break;
                heardAt = SystemClock.elapsedRealtime();
            }
        } catch (Exception e) {
            android.util.Log.w("CameraStream", "lullaby", e);
        } finally {
            if (t != null) {
                try { t.stop(); } catch (Exception e) { }
                t.release();
            }
            synchronized (Lullaby.class) { if (my == gen) on = false; }
        }
    }
}
