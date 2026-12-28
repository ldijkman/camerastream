package com.arkconcepts.cameraserve;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.preference.PreferenceManager;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.Socket;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 2.28: Watch mode = the parent's phone. Shows another Camera Stream phone (live picture),
 * plays its sound (Listen) and sends this phone's microphone to it while you talk (POST /talk).
 * 2.29: a menu bar like the camera screen (Listen with a sound meter, Talk = tap to start / tap to stop or hold,
 * Cameras, Close); opens the last camera straight away and remembers Listen.
 * 2.31: Alarm (Guard): beeps when the connection drops, also with the screen off. On together with Listen, or with its own button.
 * 2.33: the Alarm button opens a small window: camera gone, and the cry alert (rings when it stays loud at the camera).
 * 2.34: Lullaby: the camera phone plays old lullabies on its speaker (POST /lullaby).
 * A real app may use the microphone without https; a web page on http:// may not.
 * No libraries: works on Android 2.3 too.
 */
public class WatchActivity extends Activity {
    private static final int REQ_MIC = 7, REQ_NOTE = 8;
    private static final String ST = "urn:arkconcepts-com:service:camera-mjpeg:1";

    private final Handler ui = new Handler();
    private SharedPreferences prefs;
    private ImageView pic;
    private TextView state, title;
    private EditText addr;
    private LinearLayout pick, found, bar;
    private TextView listenBtn, talkBtn, alarmBtn, lullBtn, alarmText;
    private LinearLayout alarmBox;
    private Button alarmStop;
    private boolean noteAsked = false;
    private boolean alarmOff = false;   // switched off by hand: only until a camera is opened again (never silently off the next night)
    private static WatchActivity me = null;   // for Stop watching in the notification

    private volatile String base = null;   // http://host:port
    private volatile int videoGen = 0, listenGen = 0, statGen = 0, talkGen = 0;
    private volatile boolean camSound = true, camTalk = true, camOld = false, camBusy = false;
    private volatile JSONObject camLull = null;   // 2.34: the lullaby part of /status; null = a camera before 2.34
    private volatile int camLevel = 0, camMiss = 0;   // camMiss: /status did not answer so many times
    private volatile boolean listening = false, talking = false;
    private volatile AudioTrack listenTrack = null;
    private Thread talkThread = null;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        me = this;
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        build();
        String last = prefs.getString("watch_url", "");
        addr.setText(last.length() > 0 ? last : "http://");
        if (last.length() > 0) go(last);   // 2.29: the last camera straight away (Cameras in the bar = pick another)
        else { showPick(); find(); }
    }

    // ---------- screen (built in code: one small file, no layouts) ----------
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private Button btn(String text, int bg, int fg) {
        Button x = new Button(this);
        x.setText(text);
        x.setTextColor(fg);
        x.setTextSize(17);
        if (Build.VERSION.SDK_INT >= 14) x.setAllCaps(false);
        GradientDrawable d = new GradientDrawable();
        d.setColor(bg);
        d.setCornerRadius(dp(24));
        x.setBackgroundDrawable(d);
        x.setPadding(dp(18), dp(10), dp(18), dp(10));
        return x;
    }

    /** 2.29: a menu bar item like the camera screen's: icon above a short label */
    private TextView item(String label, int icon) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(12);
        t.setGravity(Gravity.CENTER);
        t.setMinLines(2);
        t.setPadding(0, dp(6), 0, dp(6));
        t.setBackgroundResource(android.R.drawable.list_selector_background);
        t.setClickable(true);
        android.graphics.drawable.Drawable d = icon == 0 ? note() : getResources().getDrawable(icon);
        d.setBounds(0, 0, dp(28), dp(28));
        t.setCompoundDrawables(null, d, null, null);
        t.setCompoundDrawablePadding(dp(2));
        return t;
    }

    /** 2.34: two notes, drawn (Android has no such icon on every version) */
    private android.graphics.drawable.Drawable note() {
        int z = dp(28);
        Bitmap b = Bitmap.createBitmap(z, z, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        c.scale(z / 28f, z / 28f);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        c.drawOval(new android.graphics.RectF(3, 18.5f, 11, 25), p);
        c.drawOval(new android.graphics.RectF(16, 15.5f, 24, 22), p);
        c.drawRect(9, 6, 11, 22, p);
        c.drawRect(22, 3, 24, 19, p);
        android.graphics.Path q = new android.graphics.Path();
        q.moveTo(9, 6); q.lineTo(24, 2.5f); q.lineTo(24, 7.5f); q.lineTo(9, 11); q.close();
        c.drawPath(q, p);
        return new android.graphics.drawable.BitmapDrawable(getResources(), b);
    }

    private static String meter(int level) {   // same 5 blocks as the camera screen
        int n = Math.round(Math.max(0, level) / 20f);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 5; i++) b.append(i < n ? '\u25A0' : '\u25A1');
        return b.toString();
    }

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xff0b1220);

        pic = new ImageView(this);
        pic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pic.setBackgroundColor(Color.BLACK);
        pic.setOnClickListener(new View.OnClickListener() {   // tap the picture: hide / show the buttons
            @Override public void onClick(View v) { if (base != null) bar.setVisibility(bar.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE); }
        });
        root.addView(pic, new FrameLayout.LayoutParams(-1, -1));

        title = new TextView(this);
        title.setTextColor(0xff3ddc84);
        title.setTextSize(16);
        title.setShadowLayer(4, 0, 0, Color.BLACK);
        title.setPadding(dp(12), dp(8), dp(12), dp(8));
        root.addView(title, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT));

        // choose a camera
        ScrollView sv = new ScrollView(this);
        pick = new LinearLayout(this);
        pick.setOrientation(LinearLayout.VERTICAL);
        pick.setPadding(dp(18), dp(18), dp(18), dp(18));
        sv.addView(pick);
        TextView h = new TextView(this);
        h.setText("\uD83D\uDC40 Watch a camera");
        h.setTextColor(0xff3ddc84);
        h.setTextSize(24);
        pick.addView(h);
        TextView sub = new TextView(this);
        sub.setText("Another phone with Camera Stream, on the same Wi-Fi (or via Tailscale). You can watch, listen and talk. Next time this camera opens straight away.");
        sub.setTextColor(0xffcccccc);
        sub.setTextSize(15);
        sub.setPadding(0, dp(6), 0, dp(14));
        pick.addView(sub);
        found = new LinearLayout(this);
        found.setOrientation(LinearLayout.VERTICAL);
        pick.addView(found);
        Button again = btn("\uD83D\uDD0E Search again", 0xff2a3448, Color.WHITE);
        again.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { find(); } });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(8);
        pick.addView(again, lp);
        TextView or = new TextView(this);
        or.setText("Or type the address the camera phone shows (Home or Away):");
        or.setTextColor(0xffcccccc);
        or.setTextSize(15);
        or.setPadding(0, dp(18), 0, dp(6));
        pick.addView(or);
        addr = new EditText(this);
        addr.setSingleLine(true);
        addr.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addr.setImeOptions(EditorInfo.IME_ACTION_GO);
        addr.setTextColor(Color.WHITE);
        addr.setHint("http://10.10.100.118:8080");
        addr.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int a, android.view.KeyEvent e) { go(addr.getText().toString()); return true; }
        });
        pick.addView(addr, new LinearLayout.LayoutParams(-1, -2));
        Button gob = btn("Watch", 0xff3ddc84, 0xff062b14);
        gob.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { go(addr.getText().toString()); } });
        lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(8);
        pick.addView(gob, lp);
        Button cam = btn("\uD83D\uDCF7 Use this phone as the camera", 0xff2a3448, Color.WHITE);
        cam.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            prefs.edit().putString("role", "cam").commit();   // 2.31: this phone is a camera from now on
            startActivity(new android.content.Intent(WatchActivity.this, MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP));
            finish(); } });
        lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(26);
        pick.addView(cam, lp);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));

        // 2.29: while watching, a menu bar like the camera screen: Listen (+ sound meter), Talk, Cameras, Close
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(0xb3000000);
        bar.setPadding(dp(16), 0, dp(16), dp(4));
        listenBtn = item("Listen\n" + meter(0), android.R.drawable.ic_lock_silent_mode_off);
        listenBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            if (!camSound && !listening) { Toast.makeText(WatchActivity.this, "Sound is off on the camera phone: tap Sound in its bar at the bottom", Toast.LENGTH_LONG).show(); return; }
            setListen(!listening, true); } });
        talkBtn = item("Talk\ntap or hold", android.R.drawable.ic_btn_speak_now);
        talkBtn.setOnTouchListener(new View.OnTouchListener() {   // tap = start, tap again = stop; or hold while you talk (walkie-talkie)
            long down = 0;
            boolean mine = false;
            @Override public boolean onTouch(View v, MotionEvent e) {
                int a = e.getAction();
                if (a == MotionEvent.ACTION_DOWN) {
                    v.setPressed(true);
                    if (talking) { stopTalk(); mine = false; }
                    else { down = System.currentTimeMillis(); mine = startTalk(); }
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    v.setPressed(false);
                    if (mine && talking && System.currentTimeMillis() - down > 700) stopTalk();   // was held: let go = stop
                    mine = false;
                }
                return true;
            }
        });
        alarmBtn = item("Alarm\noff", android.R.drawable.ic_lock_idle_alarm);
        alarmBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            alarmWindow(); } });
        lullBtn = item("Lullaby\n", 0);
        lullBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { lullabyWindow(); } });
        TextView cams = item("Cameras\n", android.R.drawable.ic_menu_camera);
        cams.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showPick(); find(); } });
        TextView close = item("Close\n", android.R.drawable.ic_menu_close_clear_cancel);
        close.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { finish(); } });
        boolean small = getResources().getDisplayMetrics().widthPixels < dp(420);   // 6 items on a phone held upright
        if (small) bar.setPadding(dp(3), 0, dp(3), dp(4));
        for (TextView t : new TextView[]{listenBtn, talkBtn, lullBtn, alarmBtn, cams, close}) {
            if (small) t.setTextSize(11);
            bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        state = new TextView(this);
        state.setTextColor(Color.WHITE);
        state.setTextSize(14);
        state.setShadowLayer(4, 0, 0, Color.BLACK);
        state.setPadding(dp(12), dp(4), dp(12), dp(4));
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        sp.bottomMargin = dp(84);
        root.addView(state, sp);

        // 2.31: the alarm box, over the picture: red while the connection is gone, orange afterwards (from .. to ..)
        alarmBox = new LinearLayout(this);
        alarmBox.setOrientation(LinearLayout.VERTICAL);
        alarmBox.setGravity(Gravity.CENTER_HORIZONTAL);
        alarmBox.setPadding(dp(18), dp(14), dp(18), dp(14));
        alarmBox.setVisibility(View.GONE);
        alarmText = new TextView(this);
        alarmText.setTextColor(Color.WHITE);
        alarmText.setTextSize(19);
        alarmText.setGravity(Gravity.CENTER);
        alarmBox.addView(alarmText, new LinearLayout.LayoutParams(-2, -2));
        alarmStop = btn("Stop the alarm", Color.WHITE, 0xffb71c1c);
        alarmStop.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            if (Guard.why != null) Guard.mute(WatchActivity.this);
            else if (Guard.cryRing) { Guard.muteCry(WatchActivity.this); Toast.makeText(WatchActivity.this, "Quiet for 5 minutes. Still loud after that? Then it rings again.", Toast.LENGTH_LONG).show(); }
            else if (Guard.lastLoss != null) Guard.lastLoss = null;
            else Guard.lastCry = null;
            showAlarm(); } });
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2);
        ap.topMargin = dp(10);
        alarmBox.addView(alarmStop, ap);
        root.addView(alarmBox, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));

        setContentView(root);
    }

    private void showPick() {
        base = null;
        stopAll();
        syncGuard();
        showAlarm();
        pic.setImageBitmap(null);
        title.setText("");
        state.setText("");
        bar.setVisibility(View.GONE);
        ((View) pick.getParent()).setVisibility(View.VISIBLE);
    }

    // ---------- find cameras: SSDP like our Scan & Control app (Camera Stream answers with X-Stream-Location) ----------
    private int findGen = 0;

    private void find() {
        final int g = ++findGen;
        found.removeAllViews();
        final TextView t = new TextView(this);
        t.setText("Searching for cameras on this Wi-Fi\u2026");
        t.setTextColor(0xffaaaaaa);
        found.addView(t);
        new Thread(new Runnable() {
            @Override public void run() {
                final Map<String, String> got = new LinkedHashMap<>();   // base → name
                WifiManager.MulticastLock lock = null;
                MulticastSocket s = null;
                try {
                    WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                    lock = wm.createMulticastLock("watch");
                    lock.acquire();
                    s = new MulticastSocket(0);
                    s.setSoTimeout(500);
                    byte[] q = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: " + ST + "\r\n\r\n").getBytes();
                    DatagramPacket p = new DatagramPacket(new byte[2048], 2048);
                    long end = System.currentTimeMillis() + 3000;
                    int sent = 0;
                    while (System.currentTimeMillis() < end) {
                        if (sent < 3) { s.send(new DatagramPacket(q, q.length, new InetSocketAddress("239.255.255.250", 1900))); sent++; }
                        try { s.receive(p); } catch (Exception e) { continue; }
                        Matcher m = Pattern.compile("(?i)X-Stream-Location:\\s*(http://[^\\s/]+)").matcher(new String(p.getData(), 0, p.getLength()));
                        if (m.find() && !got.containsKey(m.group(1))) got.put(m.group(1), "");
                    }
                } catch (Exception e) { }
                finally {
                    if (s != null) s.close();
                    if (lock != null && lock.isHeld()) lock.release();
                }
                for (java.util.Iterator<String> it = got.keySet().iterator(); it.hasNext(); )   // 2.31: not this phone itself
                    if (isMe(it.next())) it.remove();
                for (String k : got.keySet()) {   // the camera's own name
                    try { got.put(k, new JSONObject(get(k + "/status", 3000)).optString("camera", "")); } catch (Exception e) { }
                }
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (g != findGen) return;
                        found.removeAllViews();
                        if (got.isEmpty()) {
                            t.setText("No camera found. Is Camera Stream open on the other phone, with Settings \u203A Advanced \u203A Discoverable on? You can also type its address below.");
                            found.addView(t);
                            return;
                        }
                        for (final Map.Entry<String, String> e : got.entrySet()) {
                            String n = e.getValue().length() > 0 ? e.getValue() : "Camera";
                            Button x = btn("\uD83D\uDCF7 " + n + "\n" + e.getKey().substring(7), 0xff2a3448, Color.WHITE);
                            x.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
                            x.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { go(e.getKey()); } });
                            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                            lp.bottomMargin = dp(8);
                            found.addView(x, lp);
                        }
                    }
                });
            }
        }).start();
    }

    private static boolean isMe(String url) {
        if (url.contains("//0.0.0.0")) return true;
        try { return java.net.NetworkInterface.getByInetAddress(java.net.InetAddress.getByName(new URL(url).getHost())) != null; } catch (Exception e) { return false; }
    }

    /** Small GET over a plain socket: Android 9+ refuses http:// in HttpURLConnection (until 2.30 the meter and the name stayed empty there). */
    static String get(String url, int ms) throws Exception { return ask("GET", url, ms); }

    /** 2.34: GET or POST (without a body); another answer than 200 = an Exception with the camera's own words */
    private static String ask(String method, String url, int ms) throws Exception {
        URL u = new URL(url);
        Socket s = new Socket();
        try {
            long end = android.os.SystemClock.elapsedRealtime() + ms * 2L;
            s.connect(new InetSocketAddress(u.getHost(), u.getPort() < 0 ? 80 : u.getPort()), ms);
            s.setSoTimeout(ms);
            OutputStream o = s.getOutputStream();
            o.write((method + " " + u.getFile() + " HTTP/1.0\r\nHost: " + u.getHost() + "\r\n\r\n").getBytes());
            o.flush();
            InputStream in = new BufferedInputStream(s.getInputStream(), 2048);
            String first = line(in);
            if (first == null) throw new Exception("no answer");
            String h;
            while ((h = line(in)) != null && h.length() > 0) { }
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int n;
            while ((n = in.read(buf)) > 0 && b.size() < 65536 && android.os.SystemClock.elapsedRealtime() < end) b.write(buf, 0, n);
            String r = b.toString("UTF-8");
            if (!first.contains(" 200")) throw new Exception(first.contains(" 409") && r.length() > 0 ? r : first);
            return r;
        } finally {
            try { s.close(); } catch (Exception e) { }
        }
    }

    // ---------- watch ----------
    /** Accepts http://host:port, host:port, host, or a full /stream or / address from the QR code. */
    private void go(String a) {
        a = a.trim();
        if (a.startsWith("http://")) a = a.substring(7);
        if (a.startsWith("https://")) { Toast.makeText(this, "Use the http:// address the camera phone shows", Toast.LENGTH_LONG).show(); return; }
        int sl = a.indexOf('/');
        if (sl >= 0) a = a.substring(0, sl);
        if (a.length() == 0) { Toast.makeText(this, "Type the camera's address", Toast.LENGTH_SHORT).show(); return; }
        if (a.indexOf(':') < 0) a += ":8080";
        base = "http://" + a;
        try {   // 2.31: the keyboard stayed open over the picture
            ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(addr.getWindowToken(), 0);
        } catch (Exception e) { }
        alarmOff = false;
        prefs.edit().putString("watch_url", base).commit();
        ((View) pick.getParent()).setVisibility(View.GONE);
        bar.setVisibility(View.VISIBLE);
        title.setText(a);
        state.setText("Connecting\u2026");
        startVideo();
        startStatus();
        if (prefs.getBoolean("watch_listen", false)) setListen(true, false);   // 2.29: Listen stays on for next time
        else syncGuard();
    }

    /** 2.29: every second the camera's /status: name, sound meter, sound / talk back on, someone else talking */
    private void startStatus() {
        final int g = ++statGen;
        final String b = base;
        if (b == null) return;
        new Thread(new Runnable() {
            @Override public void run() {
                boolean named = false;
                while (g == statGen && b.equals(base)) {
                    try {
                        final JSONObject j = new JSONObject(get(b + "/status", 3000));
                        camMiss = 0;
                        camSound = j.optBoolean("sound", false);
                        camLevel = j.optInt("level", 0);
                        camOld = !j.has("talk");
                        camTalk = j.optBoolean("talk", true);
                        camBusy = j.optBoolean("talking", false);
                        camLull = j.optJSONObject("lullaby");
                        final String n = named ? null : j.optString("camera", "");
                        named = true;
                        ui.post(new Runnable() { @Override public void run() {
                            if (g != statGen) return;
                            if (n != null && n.length() > 0 && base != null) title.setText(n + " \u00B7 " + base.substring(7));
                            showItems();
                        } });
                    } catch (Exception e) {
                        if (++camMiss >= 3) ui.post(new Runnable() { @Override public void run() { if (g == statGen) showItems(); } });
                    }
                    try { Thread.sleep(1000); } catch (InterruptedException ie) { return; }
                }
            }
        }).start();
    }

    /** Listen and Talk labels from the camera's state */
    private void showItems() {
        if (camMiss >= 3) { listenBtn.setText((listening ? "Listening" : "Listen") + "\nno camera"); listenBtn.setTextColor(0xffff6b6b); }   // never an old green meter
        else if (!camSound) { listenBtn.setText("Sound off\non camera"); listenBtn.setTextColor(listening ? 0xffff6b6b : 0xffaaaaaa); }
        else {
            listenBtn.setText((listening ? "Listening" : "Listen") + "\n" + meter(camLevel));
            listenBtn.setTextColor(camLevel >= 70 ? 0xffff6b6b : camLevel >= 40 ? 0xfff5a623 : listening ? 0xff3ddc84 : Color.WHITE);
        }
        JSONObject lu = camLull;   // 2.34
        boolean plays = lu != null && lu.optBoolean("on");
        lullBtn.setText("Lullaby\n" + (camMiss >= 3 ? "no camera" : lu == null ? "" : !plays ? "off" : lu.optBoolean("mute") ? "volume 0!" : lu.optInt("left") + " min"));
        lullBtn.setTextColor(camMiss >= 3 || lu == null ? 0xffaaaaaa : !plays ? Color.WHITE : lu.optBoolean("mute") ? 0xffff6b6b : 0xff3ddc84);
        if (talking) return;
        talkBtn.setBackgroundResource(android.R.drawable.list_selector_background);
        if (camOld) { talkBtn.setText("Talk\nupdate camera"); talkBtn.setTextColor(0xffaaaaaa); }
        else if (!camTalk) { talkBtn.setText("Talk\noff on camera"); talkBtn.setTextColor(0xffaaaaaa); }
        else if (camBusy) { talkBtn.setText("Talk\nsomeone talks"); talkBtn.setTextColor(0xffaaaaaa); }
        else { talkBtn.setText("Talk\ntap or hold"); talkBtn.setTextColor(Color.WHITE); }
    }

    private void startVideo() {
        final int g = ++videoGen;
        final String b = base;
        new Thread(new Runnable() {
            @Override public void run() {
                while (g == videoGen) {
                    Socket s = null;
                    try {
                        URL u = new URL(b + "/stream");
                        s = new Socket();
                        s.connect(new InetSocketAddress(u.getHost(), u.getPort() < 0 ? 80 : u.getPort()), 5000);
                        s.setSoTimeout(8000);
                        OutputStream o = s.getOutputStream();
                        o.write(("GET /stream HTTP/1.0\r\nHost: " + u.getHost() + "\r\n\r\n").getBytes());
                        o.flush();
                        InputStream in = new BufferedInputStream(s.getInputStream(), 16384);
                        String first = line(in);
                        if (first == null || !first.contains(" 200")) throw new Exception(first == null ? "no answer" : first);
                        while (line(in).length() > 0) { }   // HTTP headers
                        say(g, "");
                        BitmapFactory.Options op = new BitmapFactory.Options();
                        op.inPreferredConfig = Bitmap.Config.RGB_565;   // half the memory: old phones
                        while (g == videoGen) {
                            int len = -1;
                            String h;
                            while ((h = line(in)) != null) {   // part headers, then a blank line
                                if (h.length() == 0) { if (len >= 0) break; else continue; }
                                if (h.toLowerCase().startsWith("content-length:")) len = Integer.parseInt(h.substring(15).trim());
                            }
                            if (h == null || len <= 0 || len > 4000000) throw new Exception("stream ended");
                            byte[] jpg = new byte[len];
                            int got = 0;
                            while (got < len) { int n = in.read(jpg, got, len - got); if (n < 0) throw new Exception("stream ended"); got += n; }
                            final Bitmap bm = BitmapFactory.decodeByteArray(jpg, 0, len, op);
                            if (bm != null && g == videoGen) ui.post(new Runnable() {
                                @Override public void run() { if (g == videoGen) pic.setImageBitmap(bm); }
                            });
                        }
                    } catch (Exception e) {
                        say(g, "No picture: " + (e.getMessage() == null ? e.toString() : e.getMessage()) + ". Trying again\u2026 (Cameras: pick another)");
                        try { Thread.sleep(2000); } catch (InterruptedException ie) { return; }
                    } finally {
                        if (s != null) try { s.close(); } catch (Exception e) { }
                    }
                }
            }
        }).start();
    }

    private void say(final int g, final String t) {
        ui.post(new Runnable() { @Override public void run() { if (g == videoGen && base != null) state.setText(t); } });
    }

    private static String line(InputStream in) throws Exception {
        StringBuilder b = new StringBuilder();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.append((char) c);
            if (b.length() > 4000) break;
        }
        return c < 0 && b.length() == 0 ? null : b.toString();
    }

    // ---------- listen (the camera's /audio.wav) ----------
    private void setListen(boolean on, boolean save) {
        listening = on;
        if (save) prefs.edit().putBoolean("watch_listen", on).commit();
        syncGuard();
        showItems();
        final int g = ++listenGen;
        if (!on) { AudioTrack t = listenTrack; if (t != null) try { t.pause(); t.flush(); } catch (Exception e) { } return; }
        final String b = base;
        new Thread(new Runnable() {
            @Override public void run() {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
                boolean heard = false;
                while (g == listenGen && b != null && b.equals(base)) {
                    Socket s = null;
                    AudioTrack t = null;
                    try {
                        URL u = new URL(b);
                        s = new Socket();
                        s.connect(new InetSocketAddress(u.getHost(), u.getPort() < 0 ? 80 : u.getPort()), 5000);
                        s.setSoTimeout(8000);
                        OutputStream o = s.getOutputStream();
                        o.write(("GET /audio.wav HTTP/1.0\r\nHost: " + u.getHost() + "\r\n\r\n").getBytes());
                        o.flush();
                        InputStream in = new BufferedInputStream(s.getInputStream(), 8192);
                        String first = line(in);
                        if (first == null || !first.contains(" 200")) {
                            if (heard) throw new Exception("sound is off for now");   // 2.31: it was on: keep trying, so it comes back by itself
                            ui.post(new Runnable() { @Override public void run() {
                                Toast.makeText(WatchActivity.this, "Sound is off on the camera phone (Sound in its bar at the bottom)", Toast.LENGTH_LONG).show();
                                if (g == listenGen) setListen(false, false); } });
                            return;
                        }
                        while (line(in).length() > 0) { }
                        byte[] hd = new byte[44];
                        int got = 0;
                        while (got < 44) { int n = in.read(hd, got, 44 - got); if (n < 0) throw new Exception("end"); got += n; }
                        int rate = (hd[24] & 0xff) | (hd[25] & 0xff) << 8 | (hd[26] & 0xff) << 16 | (hd[27] & 0xff) << 24;
                        if (rate < 4000 || rate > 48000) rate = 16000;
                        int min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                        t = new AudioTrack(AudioManager.STREAM_MUSIC, rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                                Math.max(min, rate / 4 * 2), AudioTrack.MODE_STREAM);
                        listenTrack = t;
                        heard = true;
                        t.play();
                        byte[] buf = new byte[rate / 25 * 2];
                        int keep = -1;
                        byte[] out = new byte[buf.length + 1];
                        int n;
                        while (g == listenGen && (n = in.read(buf)) > 0) {
                            if (talking) continue;   // your own voice would come back: skip it while you talk
                            int k = 0;
                            if (keep >= 0) { out[k++] = (byte) keep; keep = -1; }
                            System.arraycopy(buf, 0, out, k, n);
                            k += n;
                            if ((k & 1) == 1) { keep = out[k - 1] & 0xff; k--; }
                            if (t.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) t.play();
                            t.write(out, 0, k);
                        }
                    } catch (Exception e) {
                        try { Thread.sleep(1500); } catch (InterruptedException ie) { return; }
                    } finally {
                        if (t != null) { try { t.stop(); } catch (Exception e) { } t.release(); if (listenTrack == t) listenTrack = null; }
                        if (s != null) try { s.close(); } catch (Exception e) { }
                    }
                }
            }
        }).start();
    }

    // ---------- 2.31: alarm ----------
    /** Together with Listen (the baby camera), or switched on by hand for a camera without sound. */
    private boolean alarmWanted() { return !alarmOff && (listening || cryAt() > 0 || prefs.getBoolean("watch_alarm", false)); }

    /** 2.33: cry alert, 0 = off, else from how loud */
    private int cryAt() { return alarmOff ? 0 : prefs.getInt("watch_cry", 0); }

    private void syncGuard() {
        String b = base;
        Guard.cryAt = cryAt();
        Guard.wantSound = listening || cryAt() > 0;   // no sound = no cry alert: that has to ring too
        if (b == null || !alarmWanted()) { if (Guard.running) Guard.stop(this); }
        else if (!Guard.running || !b.equals(Guard.base)) {
            try { Guard.start(this, b); } catch (Exception e) { }   // alarmTick tries again; until then the bar says "not ready"
            if (Build.VERSION.SDK_INT >= 33 && !noteAsked && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                noteAsked = true;   // the alarm rings without it too; with it there is a Stop button in the notification
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTE);
            }
        }
        showAlarm();
    }

    /** Stop watching in the notification: also the sound */
    static void guardStopped() {
        final WatchActivity a = me;
        if (a != null) a.ui.post(new Runnable() { @Override public void run() {
            if (a.listening) a.setListen(false, false);
            a.alarmOff = true;
            a.showAlarm(); } });
    }

    private void showAlarm() {
        if (alarmBtn == null) return;
        boolean want = base != null && alarmWanted();
        String why = Guard.why, loss = Guard.lastLoss;
        alarmBtn.setText("Alarm\n" + (!want ? "off" : why != null ? "no camera" : !Guard.armed ? "not ready" : cryAt() == 0 ? "on" : Guard.pauseMin() > 0 ? "rest " + Guard.pauseMin() + " min" : Guard.cry ? "loud!" : "on + cry"));
        alarmBtn.setTextColor(!want ? 0xffaaaaaa : why != null ? 0xffff6b6b : !Guard.armed || cryAt() > 0 && (Guard.cry || Guard.pauseMin() > 0) ? 0xfff5a623 : 0xff3ddc84);
        if (want && why != null) {
            alarmText.setText(why + "\nsince " + Guard.time(Guard.lostAt));
            alarmBox.setBackgroundColor(0xe6b71c1c);
            alarmStop.setText("Stop the alarm");
            alarmStop.setVisibility(Guard.ringing ? View.VISIBLE : View.GONE);
            alarmBox.setVisibility(View.VISIBLE);
        } else if (want && Guard.cryRing) {
            alarmText.setText("Loud sound at the camera. Crying?\nsince " + Guard.time(Guard.crySince));
            alarmBox.setBackgroundColor(0xe6b71c1c);
            alarmStop.setText("Stop for 5 minutes");
            alarmStop.setVisibility(View.VISIBLE);
            alarmBox.setVisibility(View.VISIBLE);
        } else if (want && loss != null) {
            alarmText.setText("Connected again.\nThe camera was gone from " + loss);
            alarmBox.setBackgroundColor(0xe68a5a00);
            alarmStop.setText("OK");
            alarmStop.setVisibility(View.VISIBLE);
            alarmBox.setVisibility(View.VISIBLE);
        } else if (want && Guard.lastCry != null) {
            alarmText.setText("Quiet again.\nIt was loud from " + Guard.lastCry);
            alarmBox.setBackgroundColor(0xe6245080);
            alarmStop.setText("OK");
            alarmStop.setVisibility(View.VISIBLE);
            alarmBox.setVisibility(View.VISIBLE);
        } else alarmBox.setVisibility(View.GONE);
    }

    /** 2.33: camera gone + cry alert, with the loudness of now to choose from, and both tunes to try */
    private void alarmWindow() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(18), dp(10), dp(18), dp(6));
        final CheckBox gone = new CheckBox(this);
        gone.setText("Camera gone: rings after 15 seconds without the camera");
        gone.setTextSize(16);
        gone.setChecked(alarmWanted());
        l.addView(gone);
        TextView h = new TextView(this);
        h.setText("Cry alert: rings when it stays loud there for a few seconds");
        h.setTextSize(16);
        h.setTextColor(0xff3ddc84);
        h.setPadding(0, dp(12), 0, 0);
        l.addView(h);
        final TextView now = new TextView(this);
        now.setTextSize(15);
        now.setPadding(0, dp(4), 0, dp(4));
        l.addView(now);
        final RadioGroup rg = new RadioGroup(this);
        final int[] at = {0, Guard.SOFT, Guard.NORMAL, Guard.LOUD};
        String[] txt = {"Off", "Soft sounds too (from " + Guard.SOFT + ")", "Normal (from " + Guard.NORMAL + ")", "Only loud crying (from " + Guard.LOUD + ")"};
        for (int i = 0; i < at.length; i++) {
            RadioButton r = new RadioButton(this);
            r.setText(txt[i]);
            r.setTextSize(16);
            r.setId(100 + i);
            rg.addView(r);
        }
        final Runnable tie = new Runnable() { @Override public void run() {   // the cry alert without the other one would be silent when the camera is gone
            boolean c = rg.getCheckedRadioButtonId() > 100;
            if (c) gone.setChecked(true);
            gone.setEnabled(!c);
        } };
        rg.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() { @Override public void onCheckedChanged(RadioGroup g, int id) { tie.run(); } });
        for (int i = 0; i < at.length; i++) if (at[i] == cryAt()) rg.check(100 + i);
        l.addView(rg);
        TextView sm = new TextView(this);
        sm.setText("It hears loudness only: a dog or a TV rings too. An extra help, not a medical baby monitor. Works with the screen off.");
        sm.setTextSize(13);
        sm.setPadding(0, dp(6), 0, dp(8));
        l.addView(sm);
        LinearLayout row = new LinearLayout(this);
        for (int k = 0; k < 2; k++) {
            final boolean c = k == 1;
            Button t = btn(c ? "Hear: cry" : "Hear: gone", 0xff2a3448, Color.WHITE);
            t.setTextSize(14);
            t.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
                new Thread(new Runnable() { @Override public void run() { Guard.beep(c); } }).start(); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (c) lp.leftMargin = dp(8);
            row.addView(t, lp);
        }
        l.addView(row);
        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("Alarm on this phone").setView(sv).setNegativeButton("Cancel", null)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) {
                    int c = at[Math.max(0, rg.getCheckedRadioButtonId() - 100)];
                    boolean on = gone.isChecked();
                    alarmOff = !on;
                    prefs.edit().putBoolean("watch_alarm", on).putInt("watch_cry", c).commit();
                    Guard.cryPause = 0;
                    syncGuard();
                    if (Guard.running && base != null) try { Guard.start(WatchActivity.this, base); } catch (Exception e) { }   // new text in the notification
                    Toast.makeText(WatchActivity.this, !on ? "Alarm OFF: this phone stays silent, also when the camera is gone"
                            : c > 0 && !camSound ? "Cry alert is on, but Sound is off on the camera phone: tap Sound there"
                            : c > 0 ? "Alarm ON, with the cry alert" : "Alarm ON", Toast.LENGTH_LONG).show();
                } }).show();
        final Runnable tick = new Runnable() { @Override public void run() {
            if (!d.isShowing()) return;
            String t = camMiss >= 3 ? "Now: no camera" : !camSound ? "Now: Sound is off on the camera phone" : "Now: " + meter(camLevel) + "  " + camLevel;
            if (!t.contentEquals(now.getText())) now.setText(t);
            ui.postDelayed(this, 500);
        } };
        tick.run();
    }

    // ---------- 2.34: lullaby on the camera phone ----------
    private void lullabyWindow() {
        final String b = base;
        if (b == null) return;
        final JSONObject lu = camLull;
        if (lu == null) { Toast.makeText(this, camMiss > 0 ? "No connection with the camera" : "Update Camera Stream on the camera phone to play a lullaby", Toast.LENGTH_LONG).show(); return; }
        boolean plays = lu.optBoolean("on");
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(18), dp(6), dp(18), dp(6));
        final TextView now = new TextView(this);
        now.setTextSize(16);
        now.setTextColor(0xff3ddc84);
        now.setPadding(0, dp(4), 0, dp(4));
        l.addView(now);
        final boolean old = !lu.has("loud");   // a camera before 2.37: soft / normal / loud, music box, 9 songs
        final int was = Math.max(1, Math.min(100, plays && !old ? lu.optInt("loud", Lullaby.SOFT) : prefs.getInt("lull_loud", Lullaby.SOFT)));
        final TextView lt = new TextView(this);
        lt.setText("How loud: " + was + " %");
        lt.setTextSize(15);
        lt.setPadding(0, dp(8), 0, 0);
        l.addView(lt);
        final SeekBar loud = new SeekBar(this);
        loud.setMax(99);
        loud.setProgress(was - 1);
        loud.setPadding(dp(16), dp(10), dp(16), dp(10));
        loud.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar x, int v, boolean user) {
                lt.setText("How loud: " + (v + 1) + " %");
                if (user && !old) sendLoud(b, v + 1);
            }
            @Override public void onStartTrackingTouch(SeekBar x) { }
            @Override public void onStopTrackingTouch(SeekBar x) {
                final int v = x.getProgress() + 1;
                prefs.edit().putInt("lull_loud", v).commit();
                if (!old) ui.postDelayed(new Runnable() { @Override public void run() { sendLoud(b, v); } }, 400);   // the last place always arrives
            }
        });
        l.addView(loud, new LinearLayout.LayoutParams(-1, -2));
        String[] stl = new String[MusicBox.styles()];
        for (int i = 0; i < stl.length; i++) stl[i] = MusicBox.styleName(i);
        final RadioButton[] snd = old ? null : choice2(l, "Sound", stl, plays ? lu.optInt("sound") : prefs.getInt("lull_sound", 0));
        String[] mins = new String[Lullaby.MINUTES.length];
        for (int i = 0; i < mins.length; i++) mins[i] = Lullaby.MINUTES[i] + " min";
        final RadioGroup time = choice(l, "How long (then it fades out)", mins, prefs.getInt("lull_time", 1), true);
        String[] songs = new String[old ? 10 : MusicBox.count() + 1];
        songs[0] = "All songs, one after another";
        for (int i = 1; i < songs.length; i++) songs[i] = MusicBox.name(i - 1);
        final RadioGroup song = choice(l, "Which song", songs, plays ? lu.optInt("want", -1) + 1 : prefs.getInt("lull_song", 0), false);
        TextView sm = new TextView(this);
        sm.setText((old ? "Update Camera Stream on the camera phone for the soft organ sound and all songs.\n" : "") + "Plays on the camera phone. Start soft, and keep that phone 2 meters or more from the baby. Its volume buttons work too.");
        sm.setTextSize(13);
        sm.setPadding(0, dp(8), 0, dp(4));
        l.addView(sm);
        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        AlertDialog.Builder a = new AlertDialog.Builder(this).setTitle("Lullaby at the camera").setView(sv).setNegativeButton("Close", null)
                .setPositiveButton("Play", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) {
                    int s = song.getCheckedRadioButtonId() - 200, t = time.getCheckedRadioButtonId() - 200, v = loud.getProgress() + 1, o = snd == null ? 0 : picked(snd);
                    prefs.edit().putInt("lull_song", s).putInt("lull_time", t).putInt("lull_loud", v).putInt("lull_sound", o).commit();
                    lullaby(b, "song=" + (s - 1) + "&min=" + Lullaby.MINUTES[t] + "&vol=" + Lullaby.old(v) + "&loud=" + v + "&sound=" + o);
                } });
        if (plays) a.setNeutralButton("Stop", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { lullaby(b, "stop"); } });
        final AlertDialog d = a.show();
        final Runnable tick = new Runnable() { @Override public void run() {
            if (!d.isShowing()) return;
            JSONObject j = camLull;
            String t = camMiss >= 3 || j == null ? "No camera" : !j.optBoolean("on") ? "Now: quiet" : "Now: " + j.optString("song") + ", " + j.optInt("left") + " min to go";
            if (j != null && j.optBoolean("mute")) t += "\nThe volume of the camera phone is 0: turn it up there";
            if (!t.contentEquals(now.getText())) now.setText(t);
            ui.postDelayed(this, 500);
        } };
        tick.run();
    }

    /** A line of text with radio buttons under it (ids 200, 201, ..) */
    private RadioGroup choice(LinearLayout l, String text, String[] items, int sel, boolean row) {
        TextView h = new TextView(this);
        h.setText(text);
        h.setTextSize(15);
        h.setPadding(0, dp(8), 0, 0);
        l.addView(h);
        RadioGroup g = new RadioGroup(this);
        if (row) g.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < items.length; i++) {
            RadioButton r = new RadioButton(this);
            r.setText(items[i]);
            r.setTextSize(16);
            r.setId(200 + i);
            g.addView(r, row ? new RadioGroup.LayoutParams(0, -2, 1) : new RadioGroup.LayoutParams(-1, -2));
        }
        g.check(200 + Math.max(0, Math.min(items.length - 1, sel)));
        l.addView(g, new LinearLayout.LayoutParams(-1, -2));
        return g;
    }

    /** 2.38: a choice in two columns (the sound styles). The buttons work as one group; picked() gives the one ticked. */
    private RadioButton[] choice2(LinearLayout l, String text, String[] items, int sel) {
        TextView h = new TextView(this);
        h.setText(text);
        h.setTextSize(15);
        h.setPadding(0, dp(8), 0, 0);
        l.addView(h);
        final RadioButton[] all = new RadioButton[items.length];
        for (int i = 0; i < items.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            for (int j = i; j < i + 2; j++) {
                if (j >= items.length) { row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1)); continue; }
                final RadioButton r = new RadioButton(this);
                r.setText(items[j]);
                r.setTextSize(16);
                all[j] = r;
                r.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { for (RadioButton x : all) x.setChecked(x == r); } });
                row.addView(r, new LinearLayout.LayoutParams(0, -2, 1));
            }
            l.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        all[Math.max(0, Math.min(items.length - 1, sel))].setChecked(true);
        return all;
    }

    private static int picked(RadioButton[] all) {
        for (int i = 0; i < all.length; i++) if (all[i].isChecked()) return i;
        return 0;
    }

    /** 2.37: the slider. One question at a time, always the newest place */
    private volatile int loudWant = 0;
    private volatile boolean loudBusy = false;
    private void sendLoud(final String b, int v) {
        JSONObject j = camLull;
        if (j == null || !j.optBoolean("on")) return;   // quiet: Play sends it
        loudWant = v;
        if (loudBusy) return;
        loudBusy = true;
        new Thread(new Runnable() { @Override public void run() {
            int sent = 0;
            try {
                while (sent != loudWant) {
                    sent = loudWant;
                    ask("POST", b + "/lullaby?loud=" + sent, 3000);
                    Thread.sleep(120);
                }
            } catch (Exception e) { }
            loudBusy = false;
        } }).start();
    }

    private void lullaby(final String b, final String what) {
        new Thread(new Runnable() { @Override public void run() {
            String m;
            JSONObject j = null;
            try {
                j = new JSONObject(ask("POST", b + "/lullaby?" + what, 4000));
                m = !j.optBoolean("on") ? "Lullaby stopped" : j.optBoolean("mute") ? "It plays, but the volume of the camera phone is 0: turn it up there" : "Lullaby plays on the camera phone, " + j.optInt("left") + " min";
            } catch (Exception e) {
                m = "Lullaby: " + (e.getMessage() == null ? e.toString() : e.getMessage());
            }
            final String t = m;
            final JSONObject got = j;
            ui.post(new Runnable() { @Override public void run() {
                if (got != null && b.equals(base)) { camLull = got; showItems(); }
                Toast.makeText(WatchActivity.this, t, Toast.LENGTH_LONG).show(); } });
        } }).start();
    }

    private final Runnable alarmTick = new Runnable() {
        @Override public void run() {
            if (base != null && alarmWanted() && !Guard.running) syncGuard();
            showAlarm();
            ui.postDelayed(this, 1000);
        }
    };

    // ---------- talk (hold the button): this phone's microphone → POST /talk on the camera ----------
    private boolean micOk() {
        if (Build.VERSION.SDK_INT < 23) return true;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) return true;
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
        return false;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (code == REQ_NOTE) return;
        if (code == REQ_MIC && (r.length == 0 || r[0] != PackageManager.PERMISSION_GRANTED))
            Toast.makeText(this, "Talking needs the microphone", Toast.LENGTH_LONG).show();
        else if (code == REQ_MIC) Toast.makeText(this, "OK: now tap Talk (or hold it) to talk", Toast.LENGTH_LONG).show();
    }

    private boolean startTalk() {
        if (base == null || talking) return false;
        if (camOld || !camTalk) { Toast.makeText(this, camOld ? "Update Camera Stream on the camera phone to talk" : "Talk back is off on the camera phone (its Settings)", Toast.LENGTH_LONG).show(); return false; }   // someone else talking: the camera answers that itself
        if (!micOk()) return false;
        if (Guard.cryRing) Guard.muteCry(this);   // you are awake, and the baby should not hear the alarm
        talking = true;
        talkBtn.setText("Talking\u2026\ntap to stop");
        talkBtn.setTextColor(Color.WHITE);
        talkBtn.setBackgroundColor(0xffd32f2f);
        final int tg = ++talkGen;
        ui.postDelayed(new Runnable() { @Override public void run() {   // never leave the microphone open by accident
            if (talking && tg == talkGen) { stopTalk(); Toast.makeText(WatchActivity.this, "Talk stopped after 1 minute", Toast.LENGTH_SHORT).show(); } } }, 60000);
        AudioTrack lt = listenTrack;
        if (lt != null) try { lt.pause(); lt.flush(); } catch (Exception e) { }
        final String b = base;
        talkThread = new Thread(new Runnable() {
            @Override public void run() {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
                AudioRecord rec = null;
                Socket s = null;
                String err = null;
                try {
                    int rate = 0;
                    for (int r : new int[]{16000, 8000, 11025, 22050, 44100}) {
                        int min = AudioRecord.getMinBufferSize(r, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                        if (min <= 0) continue;
                        rec = new AudioRecord(MediaRecorder.AudioSource.MIC, r, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, r / 4));
                        if (rec.getState() == AudioRecord.STATE_INITIALIZED) { rate = r; break; }
                        rec.release();
                        rec = null;
                    }
                    if (rec == null) throw new Exception("no microphone");
                    URL u = new URL(b);
                    s = new Socket();
                    s.connect(new InetSocketAddress(u.getHost(), u.getPort() < 0 ? 80 : u.getPort()), 4000);
                    s.setTcpNoDelay(true);
                    OutputStream o = s.getOutputStream();
                    o.write(("POST /talk HTTP/1.0\r\nHost: " + u.getHost() + "\r\nContent-Type: audio/L16\r\nX-Rate: " + rate + "\r\n\r\n").getBytes());
                    rec.startRecording();
                    short[] sh = new short[rate / 50];   // 20 ms
                    byte[] by = new byte[sh.length * 2];
                    while (talking) {
                        int n = rec.read(sh, 0, sh.length);
                        if (n <= 0) continue;
                        for (int i = 0; i < n; i++) { by[2 * i] = (byte) sh[i]; by[2 * i + 1] = (byte) (sh[i] >> 8); }
                        o.write(by, 0, n * 2);
                        o.flush();
                    }
                    s.shutdownOutput();   // done talking: the camera answers 200 or 409 (someone else / talk back off)
                    s.setSoTimeout(3000);
                    InputStream in = s.getInputStream();
                    String first = line(in);
                    if (first != null && !first.contains(" 200")) {
                        while (line(in).length() > 0) { }
                        ByteArrayOutputStream m = new ByteArrayOutputStream();
                        byte[] buf = new byte[512];
                        int k;
                        while ((k = in.read(buf)) > 0 && m.size() < 2000) m.write(buf, 0, k);
                        err = m.toString("UTF-8");
                        if (err.length() == 0) err = first;
                    }
                } catch (Exception e) {
                    err = "Could not talk: " + (e.getMessage() == null ? e.toString() : e.getMessage());
                } finally {
                    if (rec != null) { try { rec.stop(); } catch (Exception e) { } rec.release(); }
                    if (s != null) try { s.close(); } catch (Exception e) { }
                }
                final String m = err;
                if (m != null) ui.post(new Runnable() { @Override public void run() { Toast.makeText(WatchActivity.this, m, Toast.LENGTH_LONG).show(); } });
            }
        });
        talkThread.start();
        return true;
    }

    private void stopTalk() {
        if (!talking) return;
        talking = false;
        talkGen++;
        showItems();
        ui.postDelayed(new Runnable() {   // the camera's microphone was silent while you talked: listen again
            @Override public void run() { AudioTrack t = listenTrack; if (listening && !talking && t != null) try { t.play(); } catch (Exception e) { } }
        }, 500);
    }

    private void stopAll() {
        videoGen++;
        statGen++;
        stopTalk();
        if (listening) setListen(false, false);
        listenGen++;
        camSound = true; camTalk = true; camOld = false; camBusy = false; camLevel = 0; camMiss = 0; camLull = null;
        showItems();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (base != null) { startVideo(); startStatus(); }
        ui.removeCallbacks(alarmTick);
        ui.post(alarmTick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        videoGen++;          // no picture in the background (battery); sound keeps playing if Listen is on
        statGen++;
        stopTalk();
        ui.removeCallbacks(alarmTick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (me == this) me = null;
        ui.removeCallbacks(alarmTick);
        if (isFinishing()) { base = null; stopAll(); Guard.stop(this); }   // closed by the user
        else { videoGen++; statGen++; listenGen++; stopTalk(); }           // Android cleaned up the screen: the alarm goes on
    }

    @Override
    public void onBackPressed() {
        if (base != null) { showPick(); find(); }
        else super.onBackPressed();
    }
}
