package com.arkconcepts.cameraserve;

import android.annotation.TargetApi;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.Vibrator;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 2.31: the alarm of Camera Watch. Silence must never look like a sleeping baby.
 * A foreground service, so it goes on with the screen off or another app open: every 2 s it asks the camera's /status.
 * LIMIT without a good answer = this phone beeps and vibrates until the camera is back or the user stops it.
 * Good = it answers, its camera screen is open ("live") and, while Listen is on, its microphone is on.
 * It only arms after the first good answer, so a wrong address does not ring.
 * 2.33: cry alert: rings (another tune) when it stays loud at the camera: LOUD_S of the last WINDOW_S seconds.
 * One bang does not ring; crying with breaths in between does. It is loudness only: a dog or a TV counts too.
 */
public class Guard extends Service {
    static final long LIMIT = 15000;
    private static final String STOP = "stop", MUTE = "mute", CRY_MUTE = "crymute";
    private static final int N_ON = 1, N_ALARM = 2, N_CRY = 3;

    static volatile boolean running = false, armed = false, ringing = false;
    /** Listen is on: the camera's sound has to be there too */
    static volatile boolean wantSound = false;
    /** not null = something is wrong now */
    static volatile String why = null;
    static volatile long lostAt = 0;
    /** "02:12 to 02:14": the last time it was away, until the user has seen it */
    static volatile String lastLoss = null;
    static volatile String base = null;

    /** 2.33 cry alert: 0 = off, else the loudness (0-100, the meter) from where it counts */
    static final int SOFT = 40, NORMAL = 55, LOUD = 70, WINDOW_S = 8, LOUD_S = 4;
    static final long QUIET = 15000, PAUSE = 5 * 60000;
    static volatile int cryAt = 0;
    static volatile boolean cry = false, cryRing = false;
    static volatile long crySince = 0, cryPause = 0;   // cryPause: no ringing until then (elapsedRealtime)
    /** "02:12:03 to 02:13:10": the last noise, until the user has seen it */
    static volatile String lastCry = null;

    private volatile int gen = 0;
    private volatile String name = "camera";
    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifi;

    static void start(Context c, String url) throws Exception {
        // always from the open Watch screen, so a plain start is allowed (startForegroundService crashes when stopped at once)
        c.startService(new Intent(c, Guard.class).putExtra("base", url));
    }

    /** Stop the noise; it goes on watching, and rings again after the next good contact is lost. */
    static void mute(Context c) {
        ringing = false;
        try { ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).cancel(N_ALARM); } catch (Exception e) { }
    }

    /** Stop for the cry alert: five minutes of rest to go to the baby. Still loud after that = it rings again. */
    static void muteCry(Context c) {
        cryPause = SystemClock.elapsedRealtime() + PAUSE;
        cryRing = false;
        try { ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).cancel(N_CRY); } catch (Exception e) { }
    }

    static int pauseMin() {   // minutes of rest left, rounded up
        long ms = cryPause - SystemClock.elapsedRealtime();
        return ms <= 0 ? 0 : (int) ((ms + 59999) / 60000);
    }

    /** Loud long enough? s = loudness per second, oldest first */
    static boolean loud(int[] s, int from) {
        int n = 0;
        for (int i = Math.max(0, s.length - WINDOW_S); i < s.length; i++) if (s[i] >= from) n++;
        return from > 0 && n >= LOUD_S;
    }

    static void stop(Context c) {
        ringing = false;
        cryRing = false;
        c.stopService(new Intent(c, Guard.class));
    }

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        String a = i == null ? null : i.getAction();
        if (MUTE.equals(a)) { ringing = false; note(N_ALARM, null); return START_NOT_STICKY; }
        if (CRY_MUTE.equals(a)) { muteCry(this); return START_NOT_STICKY; }
        String u = i == null ? null : i.getStringExtra("base");
        if (STOP.equals(a) || u == null) {
            WatchActivity.guardStopped();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (running && u.equals(base)) { front(); return START_NOT_STICKY; }
        base = u;
        running = true;
        armed = false;
        ringing = false;
        why = null;
        lastLoss = null;
        cry = false;
        cryRing = false;
        cryPause = 0;
        lastCry = null;
        name = u.substring(u.indexOf("//") + 2);
        front();
        hold();
        final int g = ++gen;
        new Thread(new Runnable() { @Override public void run() { watch(g); } }, "guard").start();
        return START_NOT_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent i) {   // swiped away on purpose
        stopSelf();
    }

    @Override
    public void onDestroy() {
        gen++;
        running = false;
        armed = false;
        ringing = false;
        why = null;
        base = null;
        cry = false;
        cryRing = false;
        note(N_ALARM, null);
        note(N_CRY, null);
        try { if (wake != null && wake.isHeld()) wake.release(); } catch (Exception e) { }
        try { if (wifi != null && wifi.isHeld()) wifi.release(); } catch (Exception e) { }
        super.onDestroy();
    }

    private void hold() {
        try {
            if (wake == null) {
                wake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "camerastream:watch");
                wake.setReferenceCounted(false);
                wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(Build.VERSION.SDK_INT >= 12 ? 3 : 1, "camerastream:watch");   // 3 = full high perf
                wifi.setReferenceCounted(false);
            }
            wake.acquire();
            wifi.acquire();
        } catch (Exception e) { }
    }

    // ---------- the watching ----------
    private void watch(int g) {
        long okAt = SystemClock.elapsedRealtime();
        long loudAt = 0;
        int[] old = new int[0];   // a camera before 2.33 sends no list: ask every second and keep our own
        String u = base;
        while (g == gen) {
            String bad;
            boolean fast = false;
            try {
                JSONObject j = new JSONObject(WatchActivity.get(u + "/status", 4000));
                String n = j.optString("camera", "");
                if (n.length() > 0 && !n.equals(name)) { name = n; if (g == gen) front(); }
                bad = !j.optBoolean("live", true) ? "The camera has stopped: Camera Stream is not open on that phone"
                        : wantSound && !j.optBoolean("sound", false) ? "The sound is off on the camera phone" : null;
                JSONArray r = j.optJSONArray("recent");
                int[] s;
                if (r != null) {
                    s = new int[r.length()];
                    for (int i = 0; i < s.length; i++) s[i] = r.optInt(i);
                } else {
                    fast = cryAt > 0;
                    int k = Math.min(old.length, WINDOW_S - 1);
                    s = new int[k + 1];
                    System.arraycopy(old, old.length - k, s, 0, k);
                    s[k] = j.optBoolean("talking", false) ? 0 : j.optInt("level", 0);
                    old = s;
                }
                if (g == gen && j.optBoolean("sound", false) && loud(s, cryAt)) loudAt = SystemClock.elapsedRealtime();
            } catch (Exception e) {
                bad = "No connection to the camera: Wi-Fi, power or the app";
            }
            if (g != gen) return;
            long now = SystemClock.elapsedRealtime();
            crying(loudAt, now);
            if (bad == null) {
                okAt = now;
                armed = true;
                if (why != null) {   // back again
                    lastLoss = time(lostAt) + " to " + time(System.currentTimeMillis());
                    why = null;
                    ringing = false;
                    note(N_ALARM, null);
                }
            } else if (armed && now - okAt > LIMIT) {
                if (why == null) {
                    lostAt = System.currentTimeMillis() - (now - okAt);
                    why = bad;
                    ringing = true;
                    ring();
                    note(N_ALARM, alarmNote());
                }
                why = bad;
            }
            try { Thread.sleep(fast ? 1000 : 2000); } catch (InterruptedException e) { return; }
        }
    }

    private void crying(long loudAt, long now) {
        boolean is = cryAt > 0 && loudAt > 0 && now - loudAt < QUIET;
        if (is) {
            if (!cry) { crySince = System.currentTimeMillis() - LOUD_S * 1000; cry = true; }
            if (!cryRing && now >= cryPause && now - loudAt < 3000) {
                cryRing = true;
                ring();
                note(N_CRY, cryNote());
            }
        } else if (cry) {   // quiet again: the noise stops by itself, the times stay on the screen
            cry = false;
            cryRing = false;
            if (loudAt > 0) lastCry = time(crySince) + " to " + time(System.currentTimeMillis() - (now - loudAt));
            note(N_CRY, null);
            front();
        }
    }

    static String time(long t) { return new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(t)); }

    // ---------- the noise ----------
    private Thread noise = null;

    private synchronized void ring() {   // one thread for both alarms; no connection goes first
        if (noise != null) return;
        noise = new Thread(new Runnable() {
            @Override public void run() {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                int was = -1, set = -1;
                try {   // an alarm volume of almost nothing would be a silent alarm: at least 70 %, put back afterwards
                    int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM), now = am.getStreamVolume(AudioManager.STREAM_ALARM);
                    set = Math.round(max * .7f);
                    if (now < set) { am.setStreamVolume(AudioManager.STREAM_ALARM, set, 0); was = now; }
                } catch (Exception e) { }
                int kind = -1;
                while (true) {
                    synchronized (Guard.this) { if (!ringing && !cryRing) { noise = null; break; } }
                    boolean c = !ringing;
                    if (kind != (c ? 1 : 0)) {
                        kind = c ? 1 : 0;
                        try { if (v != null) v.vibrate(c ? new long[]{0, 250, 150, 250, 150, 250, 900} : new long[]{0, 500, 300, 500, 900}, 0); } catch (Exception e) { }
                    }
                    if (!beep(c)) try { Thread.sleep(1000); } catch (InterruptedException e) { }
                }
                try { if (v != null) v.cancel(); } catch (Exception e) { }
                try { if (was >= 0 && am.getStreamVolume(AudioManager.STREAM_ALARM) == set) am.setStreamVolume(AudioManager.STREAM_ALARM, was, 0); } catch (Exception e) { }
            }
        }, "alarm");
        noise.start();
    }

    /** One round (1.5 s): two tones, twice, then a pause; the cry alert = three tones going up. Our own sound: some old phones have no alarm sound. */
    static boolean beep(boolean cryTune) {
        final int rate = 22050;
        AudioTrack t = null;
        try {
            int min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            t = new AudioTrack(AudioManager.STREAM_ALARM, rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, rate / 5), AudioTrack.MODE_STREAM);
            t.play();
            short[] s = tones(rate, cryTune);
            int part = rate / 10;
            for (int i = 0; i < s.length; i += part)
                if (t.write(s, i, Math.min(part, s.length - i)) < 0) return false;
            Thread.sleep(150);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (t != null) { try { t.stop(); } catch (Exception e) { } t.release(); }
        }
    }

    static short[] tones(int rate, boolean cryTune) {
        short[] s = new short[rate * 3 / 2];
        int len = rate / 5, fade = rate / 200;   // 200 ms per tone
        for (int k = 0; k < (cryTune ? 3 : 4); k++) {
            int at = k * rate / 4;
            double f = cryTune ? new double[]{784, 988, 1175}[k] : k % 2 == 0 ? 880 : 1319;
            for (int i = 0; i < len; i++) {
                double w = 2 * Math.PI * f * i / rate, env = Math.min(1, Math.min(i, len - 1 - i) / (double) fade);
                s[at + i] = (short) (env * 24000 * (.75 * Math.sin(w) + .25 * Math.sin(3 * w)));
            }
        }
        return s;
    }

    // ---------- notifications ----------
    private void front() {
        try {
            if (Build.VERSION.SDK_INT >= 11) startForeground(N_ON, N.make(this, false, "Watching " + name, (lastCry != null ? "Last noise " + lastCry + ". " : "") + "Rings when the connection drops" + (cryAt > 0 ? " or it stays loud there." : ". Tap to open."), STOP, "Stop watching"));
        } catch (Exception e) { }
    }

    private Notification alarmNote() {
        try {
            return Build.VERSION.SDK_INT < 11 ? null : N.make(this, true, "ALARM: " + name, why + " (since " + time(lostAt) + ")", MUTE, "Stop the alarm");
        } catch (Exception e) {
            return null;
        }
    }

    private Notification cryNote() {
        try {
            return Build.VERSION.SDK_INT < 11 ? null : N.make(this, true, name + ": loud sound", "Crying? Since " + time(crySince) + ". Tap to look.", CRY_MUTE, "Stop for 5 minutes");
        } catch (Exception e) {
            return null;
        }
    }

    private void note(int id, Notification n) {
        try {
            NotificationManager m = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (n == null) m.cancel(id);
            else m.notify(id, n);
        } catch (Exception e) { }
    }

    /** Apart, so Android 2.3 (no Notification.Builder) never loads it */
    @TargetApi(26)
    private static class N {
        static Notification make(Context c, boolean alarm, String title, String text, String action, String label) {
            String ch = alarm ? "alarm" : "watch";
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel nc = new NotificationChannel(ch, alarm ? "Camera Watch alarm" : "Camera Watch is watching",
                        alarm ? NotificationManager.IMPORTANCE_HIGH : NotificationManager.IMPORTANCE_LOW);
                nc.setSound(null, null);   // Guard makes the sound itself
                if (alarm) nc.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(nc);
                b = new Notification.Builder(c, ch);
            } else {
                b = new Notification.Builder(c);
                if (Build.VERSION.SDK_INT >= 16 && alarm) b.setPriority(Notification.PRIORITY_MAX);
            }
            int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            Intent open = new Intent(c, WatchActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(title).setContentText(text).setOngoing(true)
                    .setContentIntent(PendingIntent.getActivity(c, 0, open, fl));
            if (Build.VERSION.SDK_INT >= 21) { b.setColor(alarm ? 0xffd32f2f : 0xff3ddc84); if (alarm) b.setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC); }
            if (Build.VERSION.SDK_INT >= 16)
                b.addAction(android.R.drawable.ic_menu_close_clear_cancel, label, PendingIntent.getService(c, !alarm ? 1 : CRY_MUTE.equals(action) ? 3 : 2, new Intent(c, Guard.class).setAction(action), fl));
            return b.getNotification();
        }
    }
}
