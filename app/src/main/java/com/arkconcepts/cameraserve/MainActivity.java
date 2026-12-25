package com.arkconcepts.cameraserve;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.YuvImage;
import android.hardware.Camera;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.preference.PreferenceManager;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.format.Formatter;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Display;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class MainActivity extends Activity implements SurfaceHolder.Callback, Camera.PreviewCallback, Cam2.Frames {

    private static final int REQ_CAMERA = 1;
    private static final int REQ_MIC = 2;
    private static final int REQ_LOC = 3;   // 2.25: location, only so Android tells the Wi-Fi name

    private SurfaceHolder holder;
    private Camera camera;
    private boolean previewRunning = false;
    private boolean started = false;
    private int camId = 0;
    private final ByteArrayOutputStream previewStream = new ByteArrayOutputStream();
    private volatile int rotationSteps = 0;
    private volatile int jpegQuality = 60;
    // 2.30: bigger pictures with Android's newer camera system (only for sizes the old one doesn't have)
    private Cam2 cam2;
    private boolean cam2On = false;            // this size needs cam2
    private volatile boolean cam2Bad = false;  // it does not work on this phone: small picture until the next start
    private int cam2Fails = 0;
    private long cam2FailAt = 0;
    private volatile int fpsMax = 0;           // pictures per second: 0 = automatic, 99 = as fast as possible
    private volatile long nextPic = 0;
    private volatile int picCount = 0;
    private int picSeen = 0;
    private long picSeenAt = 0;
    private String picLine = null;
    private int dimAfterSec = 30;
    private boolean aboveLockScreen = true;
    // "Harder to exit" settings
    private boolean backTwice = true, hideBars = true, comeBack = true, pinScreen = false;
    private long lastBack = 0;
    private boolean toSettings = false, pinAsked = false;
    // cached once per preview start (getParameters() on every frame is slow on old phones)
    private volatile int previewWidth, previewHeight, previewFormat;
    private final Stamp stamp = new Stamp();   // 2.10: date + time in the picture
    private final TextView[] scr = new TextView[6];   // 2.11: the same labels on the phone screen (Stamp.POS order)
    private final Runnable stampTick = new Runnable() {
        @Override
        public void run() {
            showScreenStamp();
            handler.postDelayed(this, 1000 - System.currentTimeMillis() % 1000 + 20);
        }
    };

    private TextView info;
    // 2.8: QR code of the stream address (small in the corner, tap = big)
    private ImageView qrSmall, qrAway, qrStream;
    private View qrHomeBox, qrAwayBox, qrStreamBox;
    private boolean wifiHidden;   // 2.25
    private TextView tsBtn, mbSound, mbQr, mbWifi;   // 2.26: mbWifi
    private int wifiBars = -2;   // 2.26: which icon is drawn now   // 2.16: menu bar items
    private View menuBar;
    private boolean soundPref = false, micAsked = false, camAsked = false, permBusy = false;
    /** 2.31: when the last picture came from the camera (also when nobody watches): /status "live" */
    private static volatile long lastSeen = -100000;
    private boolean qrShow = true;   // 2.17: the QR button in the bar shows / hides the small QR codes
    private String awayUrl;
    private Bitmap awayBmp;
    private boolean bigAway = false, bigStream = false, tsInst = false;
    private boolean bigApp = false;   // 2.35: the big QR is the one to install this app on another phone
    private Bitmap appBmp = null;
    private static final String APP_URL = "https://github.com/ldijkman/camerastream/releases/latest/download/CameraStream.apk";
    private String streamUrl;   // 2.19: third QR (live picture) while Sound is ON
    private Bitmap streamBmp;
    private View qrBox;
    private String qrUrl = null;
    private Bitmap qrBmp = null;
    private final Handler handler = new Handler();
    private boolean dimmed = false;
    // 2.32: touch lock
    private static final int LOCK_AFTER_MS = 30000;
    private LockView lock;
    private TextView lockHint;
    private boolean lockPref = true, locked = false, fingerDown = false, swallow = false, holding = false;
    private long lastTouch = System.currentTimeMillis();

    private static final SsdpAdvertiser ssdpAdvertiser = new SsdpAdvertiser();
    private static final Thread ssdpThread = new Thread(ssdpAdvertiser);
    private static final MjpegServer mjpegServer = new MjpegServer();
    private static final Thread serverThread = new Thread(mjpegServer);
    private static final HashMap<Integer, List<Camera.Size>> cameraSizes = new HashMap<Integer, List<Camera.Size>>();
    private static final ReentrantReadWriteLock frameLock = new ReentrantReadWriteLock();
    private static final Object frameSignal = new Object();
    private static byte[] jpegFrame;
    private static volatile long frameTime = 0;
    // a snapshot request asks for fresh frames for a few seconds, even with nobody watching the stream
    private static volatile long wantFramesUntil = 0;

    public static byte[] getJpegFrame() {
        try {
            frameLock.readLock().lock();
            return jpegFrame;
        } finally {
            frameLock.readLock().unlock();
        }
    }

    /** The camera screen is open and the camera gives pictures. */
    private static volatile boolean open = false;   // 2.34: the camera screen is on: only then a lullaby may start
    static boolean isOpen() { return open; }
    static boolean isLive() { return android.os.SystemClock.elapsedRealtime() - lastSeen < 6000; }

    public static long getFrameTime() {
        return frameTime;
    }

    /** Waits (max ms) for a frame newer than 'after'. Returns the newest frame, or null. */
    public static byte[] waitForFrame(long after, long maxMs) {
        wantFramesUntil = System.currentTimeMillis() + 3000;
        long end = System.currentTimeMillis() + maxMs;
        synchronized (frameSignal) {
            while (frameTime <= after) {
                long left = end - System.currentTimeMillis();
                if (left <= 0) break;
                try {
                    frameSignal.wait(left);
                } catch (InterruptedException e) {
                    return getJpegFrame();
                }
            }
        }
        return getJpegFrame();
    }

    public static HashMap<Integer, List<Camera.Size>> getCameraSizes() {
        return cameraSizes;
    }

    private static void setJpegFrame(ByteArrayOutputStream stream) {
        try {
            frameLock.writeLock().lock();
            jpegFrame = stream.toByteArray();
        } finally {
            frameLock.writeLock().unlock();
        }
        synchronized (frameSignal) {
            frameTime = System.currentTimeMillis();
            frameSignal.notifyAll();
        }
    }

    private void cacheResolutions() {
        int cams = Camera.getNumberOfCameras();
        for (int i = 0; i < cams; i++) {
            try {
                Camera cam = Camera.open(i);
                Camera.Parameters params = cam.getParameters();
                cameraSizes.put(i, params.getSupportedPreviewSizes());
                cam.release();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    // 2.25: Android 8.1+ only tells the Wi-Fi name to apps with location permission (and Location switched on)
    static boolean needsLocForWifi() {
        return Build.VERSION.SDK_INT >= 27;
    }

    private boolean hasLocation() {
        if (Build.VERSION.SDK_INT < 23) return true;
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean locationOn() {
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                android.location.LocationManager lm = (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
                return lm == null || lm.isLocationEnabled();
            }
            return android.provider.Settings.Secure.getInt(getContentResolver(), android.provider.Settings.Secure.LOCATION_MODE) != 0;
        } catch (Exception e) {
            return true;
        }
    }

    /** Ask once at start; tap = ask again (or open the app's Android settings when Android won't ask any more). */
    private void askLocation(boolean tap) {
        if (!needsLocForWifi() || hasLocation()) {
            if (tap && !locationOn()) {
                try { startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)); } catch (Exception e) { }
            }
            return;
        }
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(this);
        boolean asked = sp.getBoolean("loc_asked", false);
        if (asked && !tap) return;
        if (tap && asked && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getPackageName())));
                Toast.makeText(this, "Permissions › Location › Allow, to show the Wi-Fi name", Toast.LENGTH_LONG).show();
            } catch (Exception e) { }
            return;
        }
        sp.edit().putBoolean("loc_asked", true).commit();
        permBusy = true;
        requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC);
    }

    private boolean hasCameraPermission() {
        if (Build.VERSION.SDK_INT < 23) return true;   // older Android: granted at install
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (elsewhere()) return;   // 2.31: first question, or a phone that only watches
        setContentView(R.layout.activity_main);

        info = (TextView) findViewById(R.id.info);
        info.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, android.view.MotionEvent e) { infoY = (int) e.getY(); return false; }
        });
        info.setOnClickListener(new View.OnClickListener() {   // 2.36: tap = one line, tap again = everything (2.25: a tap on the Wi-Fi line asks for its name)
            @Override
            public void onClick(View view) {
                if (!infoSmall && wifiHidden && onWifiLine()) { askLocation(true); return; }
                if (qrUrl == null) return;   // no address yet (no Wi-Fi): nothing to fold
                infoSmall = !infoSmall;
                PreferenceManager.getDefaultSharedPreferences(MainActivity.this).edit().putBoolean("info_small", infoSmall).commit();
                updateInfo();
            }
        });
        int[] ids = {R.id.scr_tl, R.id.scr_tc, R.id.scr_tr, R.id.scr_bl, R.id.scr_bc, R.id.scr_br};
        for (int i = 0; i < ids.length; i++) scr[i] = (TextView) findViewById(ids[i]);
        qrSmall = (ImageView) findViewById(R.id.qrSmall);
        qrBox = findViewById(R.id.qrBox);
        qrSmall.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) { bigApp = false; bigAway = false; bigStream = false; showQrBig(true); }
        });
        qrAway = (ImageView) findViewById(R.id.qrAway);
        qrHomeBox = findViewById(R.id.qrHomeBox);
        qrAwayBox = findViewById(R.id.qrAwayBox);
        qrAway.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) { bigApp = false; bigAway = true; bigStream = false; showQrBig(true); }
        });
        qrStream = (ImageView) findViewById(R.id.qrStream);
        qrStreamBox = findViewById(R.id.qrStreamBox);
        qrStream.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) { bigApp = false; bigAway = false; bigStream = true; showQrBig(true); }
        });
        tsBtn = (TextView) findViewById(R.id.tsBtn);
        tsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                lastTouch = System.currentTimeMillis();
                boolean on = Ts.ip() != null;
                Ts.send(MainActivity.this, !on);
                tsBtn.setText(on ? "Tailscale: switching off…" : "Tailscale: switching on…");
                tsBtn.setTextColor(0xffffffff);
                Toast.makeText(MainActivity.this, on ? "Asking Tailscale to disconnect" : "Asking Tailscale to connect (the first time, open the Tailscale app once)", Toast.LENGTH_LONG).show();
            }
        });
        qrBox.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) { showQrBig(false); }
        });

        lock = (LockView) findViewById(R.id.lock);   // 2.32
        lockHint = (TextView) findViewById(R.id.lockHint);
        lock.setOnClickListener(new View.OnClickListener() {   // a finger only gets here while unlocked; a screen reader always
            @Override
            public void onClick(View view) { setLocked(!locked); }
        });

        // 2.16: menu bar
        menuBar = findViewById(R.id.menuBar);
        mbSound = (TextView) findViewById(R.id.mbSound);
        mbQr = (TextView) findViewById(R.id.mbQr);
        barIcon(mbSound, getResources().getDrawable(android.R.drawable.ic_btn_speak_now));
        barIcon(tsBtn, getResources().getDrawable(android.R.drawable.ic_menu_mapmode));
        barIcon(mbQr, getResources().getDrawable(android.R.drawable.ic_menu_view));
        barIcon((TextView) findViewById(R.id.flipButton), getResources().getDrawable(android.R.drawable.ic_menu_rotate));
        barIcon((TextView) findViewById(R.id.settingsButton), getResources().getDrawable(android.R.drawable.ic_menu_preferences));
        mbSound.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                boolean want = !soundPref;
                PreferenceManager.getDefaultSharedPreferences(MainActivity.this).edit().putBoolean("sound", want).commit();
                soundPref = want;
                if (want && !hasMicPermission()) {
                    micAsked = false;
                    askNext();
                    return;
                }
                applySound();
                Toast.makeText(MainActivity.this, want ? "Sound ON: listen at /audio.wav (or the page /)" : "Sound OFF: the microphone is closed", Toast.LENGTH_SHORT).show();
            }
        });
        // 2.26: Wi-Fi in the menu bar: tap = Android's Wi-Fi switcher (pop-up on Android 10+, else Wi-Fi settings)
        mbWifi = (TextView) findViewById(R.id.mbWifi);
        mbWifi.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                try {
                    if (Build.VERSION.SDK_INT >= 29) startActivity(new Intent(android.provider.Settings.Panel.ACTION_WIFI));
                    else {
                        toSettings = true;   // no come-back timer while choosing a network
                        startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS));
                    }
                } catch (Exception e) {
                    try { toSettings = true; startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)); } catch (Exception e2) { }
                }
            }
        });
        setWifiItem(Wifi.now());
        mbQr.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                qrShow = !qrShow;
                PreferenceManager.getDefaultSharedPreferences(MainActivity.this).edit().putBoolean("qr_show", qrShow).commit();
                showQrRow();   // 2.25: no pop-up, the label already says QR / QR hidden
            }
        });

        findViewById(R.id.flipButton).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (!started) return;
                int cams = Camera.getNumberOfCameras();
                camId++;
                if (camId > cams - 1) camId = 0;
                if (previewRunning) stopPreview();
                if (camera != null) camera.release();
                camera = null;
                if (cam2 != null) cam2.close();

                SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(MainActivity.this);
                preferences.edit().putString("cam", String.valueOf(camId)).apply();

                openCamAndPreview();

                Toast.makeText(MainActivity.this, "Cam " + (camId + 1), Toast.LENGTH_SHORT).show();
            }
        });

        // 2.29: Watch in the menu bar = Camera Watch (the parent's phone), one tap
        // 2.35: "Share app": the QR code of the newest APK on GitHub, tap = big. Its small picture is green, the address QR next to it is black.
        appBmp = qrBitmap(APP_URL);
        if (appBmp != null) {
            int aw = appBmp.getWidth(), ah = appBmp.getHeight();
            int[] ac = new int[aw * ah];
            appBmp.getPixels(ac, 0, aw, 0, 0, aw, ah);
            for (int i = 0; i < ac.length; i++) if ((ac[i] & 0xff) < 128) ac[i] = 0xff00863d;
            barIcon((TextView) findViewById(R.id.mbShare), new BitmapDrawable(getResources(), Bitmap.createBitmap(ac, aw, ah, Bitmap.Config.RGB_565)));
        }
        findViewById(R.id.mbShare).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) { bigApp = true; bigAway = false; bigStream = false; showQrBig(true); }
        });
        barIcon((TextView) findViewById(R.id.mbWatch), getResources().getDrawable(android.R.drawable.ic_menu_camera));
        findViewById(R.id.mbWatch).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                toSettings = true;   // not "left the app": no come-back timer
                startActivity(new Intent(MainActivity.this, WatchActivity.class));
            }
        });

        findViewById(R.id.settingsButton).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                toSettings = true;   // not "left the app": no come-back timer
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });

        SurfaceView cameraView = (SurfaceView) findViewById(R.id.surfaceView);
        holder = cameraView.getHolder();
        holder.addCallback(this);
        holder.setType(SurfaceHolder.SURFACE_TYPE_PUSH_BUFFERS);

        if (hasCameraPermission()) {
            cacheResolutions();
            started = true;
        }   // else: askNext() in onResume
    }

    /** 2.31: a new phone: "What is this phone?"; a parent's phone: straight to Camera Watch. */
    private boolean elsewhere() {
        Class<?> to = StartActivity.mustAsk(this) ? StartActivity.class : StartActivity.isWatch(this) ? WatchActivity.class : null;
        if (to == null) return false;
        toSettings = true;
        startActivity(new Intent(this, to));
        finish();
        return true;
    }

    @Override
    protected void onNewIntent(Intent i) {   // 2.31: from "What is this phone?" in Settings
        super.onNewIntent(i);
        micAsked = false;
        elsewhere();
    }

    /** 2.31: one Android question at a time (a second one while the first is open is refused at once): camera, microphone, Wi-Fi name. */
    private void askNext() {
        if (Build.VERSION.SDK_INT < 23 || permBusy || isFinishing()) return;
        if (!hasCameraPermission()) {
            if (camAsked) return;
            camAsked = permBusy = true;
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
        } else if (soundPref && !hasMicPermission() && !micAsked) {
            micAsked = permBusy = true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
        } else askLocation(false);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        permBusy = false;
        if (requestCode == REQ_MIC && grantResults.length > 0) {
            boolean ok = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (!ok) {
                soundPref = false;
                PreferenceManager.getDefaultSharedPreferences(this).edit().putBoolean("sound", false).commit();
                Toast.makeText(this, "Sound needs the microphone. It stays off.", Toast.LENGTH_LONG).show();
            }
            applySound();
        }
        if (requestCode == REQ_LOC) updateInfo();
        if (requestCode != REQ_CAMERA) {
            askNext();
            return;
        }
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            cacheResolutions();
            started = true;
            openCamAndPreview();
            askNext();
        } else {
            Toast.makeText(this, "Camera Stream needs the camera to work.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        tsInst = Ts.installed(this);   // 2.15: show the Tailscale button only when the app is there

        loadPreferences();

        if (started) openCamAndPreview();
        askNext();

        if (!ssdpThread.isAlive()) ssdpThread.start();
        if (!serverThread.isAlive()) serverThread.start();

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        if (aboveLockScreen)
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        else
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);

        lastTouch = System.currentTimeMillis();
        setDimmed(false);
        handler.removeCallbacks(tick);
        handler.post(tick);
        handler.removeCallbacks(stampTick);
        handler.post(stampTick);

        applyBars();
        applyPin();
        handler.removeCallbacks(soundTick);
        handler.post(soundTick);
    }

    @Override
    protected void onStart() {
        super.onStart();
        open = true;
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);   // 2.34: the volume buttons = talk + lullaby, also when it is quiet
        handler.removeCallbacks(comeBackRun);
        toSettings = false;
    }

    @Override
    protected void onStop() {
        super.onStop();
        open = false;
        Lullaby.stop();   // 2.34
        Mic.setOn(false);   // 2.16: never listen while the camera screen is not open (onResume switches it on again)
        // left with Home or Recents: come back by itself after a minute (Android 9 and older allow this)
        if (comeBack && !toSettings && !isFinishing()) {
            handler.removeCallbacks(comeBackRun);
            handler.postDelayed(comeBackRun, 60000);
        }
    }

    private final Runnable comeBackRun = new Runnable() {
        @Override
        public void run() {
            try {
                startActivity(new Intent(getApplicationContext(), MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            } catch (Exception e) {
                // newer Android blocks it: nothing to do
            }
        }
    };

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyBars();
    }

    // Hide the status bar and the 3 buttons at the bottom (Android 4.4+): a swipe from the edge shows them for a moment
    private void applyBars() {
        if (permBusy || !hasCameraPermission()) return;   // 2.31: Android's "Viewing full screen" hint would cover its own questions
        View d = getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= 19 && hideBars) {
            d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        } else if (Build.VERSION.SDK_INT >= 14) {
            d.setSystemUiVisibility(hideBars ? View.SYSTEM_UI_FLAG_LOW_PROFILE : 0);
        }
    }

    // App pinning (Android 5+): the phone asks once; to leave, hold Back + Recents together
    private boolean pinned() {
        if (Build.VERSION.SDK_INT < 21) return false;
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (Build.VERSION.SDK_INT >= 23) return am.getLockTaskModeState() != ActivityManager.LOCK_TASK_MODE_NONE;
            return am.isInLockTaskMode();
        } catch (Exception e) {
            return false;
        }
    }

    private void applyPin() {
        if (Build.VERSION.SDK_INT < 21) return;
        try {
            if (pinScreen && !pinAsked && !pinned()) {
                pinAsked = true;   // once per start, so leaving the pin is not undone straight away
                startLockTask();
            } else if (!pinScreen && pinned()) {
                stopLockTask();
            }
        } catch (Exception e) {
            // not allowed on this phone
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
        handler.removeCallbacks(stampTick);
        handler.removeCallbacks(soundTick);
        if (holding) stopHold();   // 2.32
        fingerDown = false;
    }

    // Every 2 s: the address on screen, and dim the screen when nobody touched it for a while
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            measure();
            if (cam2On && !cam2Bad && (cam2 == null || !cam2.isOpen())) openCamAndPreview();   // 2.30: lost the camera: try again
            updateInfo();
            if (dimAfterSec > 0 && !dimmed && System.currentTimeMillis() - lastTouch > dimAfterSec * 1000L)
                setDimmed(true);
            if (lockPref && !locked && !fingerDown && qrBox.getVisibility() != View.VISIBLE
                    && System.currentTimeMillis() - lastTouch > LOCK_AFTER_MS) setLocked(true);   // 2.32
            handler.postDelayed(this, 2000);
        }
    };

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        lastTouch = System.currentTimeMillis();
        int act = ev.getAction() & MotionEvent.ACTION_MASK;
        if (act == MotionEvent.ACTION_DOWN) { fingerDown = true; swallow = false; }
        if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) fingerDown = false;
        if (dimmed) {
            setDimmed(false);
            if (locked) { lockSays(); swallow = true; }
            return true;   // the first tap only wakes the screen
        }
        if (swallow) return true;   // the rest of a touch that woke or unlocked the screen
        if (locked) {
            lockTouch(ev, act);
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    // ---- 2.32: touch lock: while locked no tap reaches the buttons; holding the padlock for a second unlocks ----

    private final Runnable unlockRun = new Runnable() {
        @Override
        public void run() {
            holding = false;
            swallow = true;
            lock.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            setLocked(false);
        }
    };
    private final Runnable hideHint = new Runnable() {
        @Override
        public void run() { lockHint.setVisibility(View.GONE); }
    };

    private void lockTouch(MotionEvent ev, int act) {
        int[] at = new int[2];
        lock.getLocationInWindow(at);
        float slop = lock.getWidth() / 4f, x = ev.getX(), y = ev.getY();
        boolean on = x >= at[0] - slop && x <= at[0] + lock.getWidth() + slop && y >= at[1] - slop && y <= at[1] + lock.getHeight() + slop;
        if (act == MotionEvent.ACTION_DOWN) {
            if (on) {
                holding = true;
                lock.hold(true);
                handler.postDelayed(unlockRun, LockView.HOLD_MS);
            } else lockSays();
        } else if (holding && (!on || act != MotionEvent.ACTION_MOVE)) {   // let go too early, moved away, or a second finger
            stopHold();
            lockSays();
        }
    }

    private void stopHold() {
        holding = false;
        handler.removeCallbacks(unlockRun);
        lock.hold(false);
    }

    /** A tap did nothing: show why */
    private void lockSays() {
        lock.blink();
        hint(3000);
    }

    private void hint(int ms) {
        lockHint.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideHint);
        handler.postDelayed(hideHint, ms);
    }

    private void setLocked(boolean on) {
        on = on && lockPref;
        locked = on;
        stopHold();
        lock.setLocked(on);
        lock.setContentDescription(on ? "Unlock the screen" : "Lock the screen");
        if (Build.VERSION.SDK_INT >= 11) menuBar.setAlpha(on ? 0.35f : 1f);
        if (on && !dimmed) hint(3000);
        else { handler.removeCallbacks(hideHint); lockHint.setVisibility(View.GONE); }
        showLock();
    }

    private void showLock() {
        lock.setVisibility(lockPref && !dimmed ? View.VISIBLE : View.GONE);
        if (dimmed) lockHint.setVisibility(View.GONE);
    }

    private void setDimmed(boolean dim) {
        dimmed = dim;
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = dim ? 0.01f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
        int vis = dim ? View.INVISIBLE : View.VISIBLE;
        info.setVisibility(vis);
        showScreenStamp();
        if (dim) showQrBig(false);
        if (qrUrl != null) qrHomeBox.setVisibility(vis);
        if (awayUrl != null) qrAwayBox.setVisibility(vis);
        if (streamUrl != null) qrStreamBox.setVisibility(vis);
        menuBar.setVisibility(vis);
        showLock();
    }

    // 2.26: the Wi-Fi item: network name (or Wi-Fi / No Wi-Fi), and a drawn Wi-Fi icon with the signal in it
    private void setWifiItem(Wifi w) {
        if (mbWifi == null) return;
        boolean on = w.signal.length() > 0;
        mbWifi.setText(!on ? "No Wi-Fi" : w.name != null ? w.name : "Wi-Fi");
        mbWifi.setTextColor(on ? 0xffffffff : 0xffff6b6b);
        int bars = !on ? 0 : "good".equals(w.signal) ? 3 : "ok".equals(w.signal) ? 2 : 1;
        if (bars == wifiBars) return;
        wifiBars = bars;
        barIcon(mbWifi, new BitmapDrawable(getResources(), wifiIcon(bars)));
    }

    // Three arcs and a dot; the arcs that the signal reaches are white, the rest grey (red dot = no Wi-Fi)
    private Bitmap wifiIcon(int bars) {
        int n = (int) (26 * getResources().getDisplayMetrics().density);
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setStyle(android.graphics.Paint.Style.STROKE);
        p.setStrokeWidth(n * 0.10f);
        p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        float cx = n / 2f, cy = n * 0.80f;
        for (int i = 1; i <= 3; i++) {
            float r = n * (0.08f + 0.18f * i);
            p.setColor(i <= bars ? 0xffffffff : 0x66ffffff);
            c.drawArc(new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r), 225, 90, false, p);
        }
        p.setStyle(android.graphics.Paint.Style.FILL);
        p.setColor(bars == 0 ? 0xffff6b6b : 0xffffffff);
        c.drawCircle(cx, cy, n * 0.08f, p);
        return b;
    }

    // 2.16: Android's own icon above the text, 26dp
    private void barIcon(TextView t, Drawable d) {
        int px = (int) (26 * getResources().getDisplayMetrics().density);
        d.setBounds(0, 0, px, px);
        t.setCompoundDrawables(null, d, null, null);
    }

    // 2.17: small QR codes on or off; the bar item says which
    private void showQrRow() {
        findViewById(R.id.qrRow).setVisibility(qrShow ? View.VISIBLE : View.GONE);
        if (!qrShow) showQrBig(false);
        mbQr.setText(qrShow ? "QR" : "QR hidden");
        mbQr.setTextColor(qrShow ? 0xffffffff : 0xffaaaaaa);
    }

    private boolean hasMicPermission() {
        if (Build.VERSION.SDK_INT < 23) return true;
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void applySound() {
        Mic.setOn(soundPref && hasMicPermission());
        showSound();
        updateInfo();   // 2.18: Baby line + QR change at once
    }

    private static String meter(int level) {
        int n = Math.round(Math.max(0, level) / 20f);   // 0..5 blocks
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 5; i++) b.append(i < n ? '\u25A0' : '\u25A1');
        return b.toString();
    }

    // the Sound item: OFF grey, ON with a loudness meter (green, orange when some sound, red when loud)
    private void showSound() {
        if (mbSound == null) return;
        if (Mic.isOn()) {
            int l = Mic.getLevel();
            mbSound.setText("Sound " + meter(l));
            mbSound.setTextColor(l > 70 ? 0xffff6b6b : l > 40 ? 0xfff5a623 : 0xff3ddc84);
        } else if (soundPref && Mic.getError() != null) {
            mbSound.setText("Sound: no mic");
            mbSound.setTextColor(0xffff6b6b);
        } else {
            mbSound.setText("Sound OFF");
            mbSound.setTextColor(0xffaaaaaa);
        }
    }

    private final Runnable soundTick = new Runnable() {
        @Override
        public void run() {
            if (!dimmed) showSound();
            handler.postDelayed(this, 250);
        }
    };

    private boolean infoSmall = false;   // 2.36: the address box as one line
    private int infoY = 0, wifiFrom = 0, wifiTo = 0;   // the last touch on the box; the Wi-Fi line in its text

    private boolean onWifiLine() {
        android.text.Layout l = info.getLayout();
        if (l == null) return false;
        int at = l.getLineStart(l.getLineForVertical(infoY - info.getPaddingTop()));
        return at >= wifiFrom && at < wifiTo;
    }

    private void updateInfo() {
        setWifiItem(Wifi.now());   // 2.26: also "No Wi-Fi" when there is no address
        String ip = getIp();
        int port = MjpegServer.getPort();
        String ts = Ts.ip();   // 2.14: the Tailscale address too, while Tailscale is on
        SpannableStringBuilder sb = new SpannableStringBuilder();
        boolean baby = Mic.isOn();   // 2.18: Sound ON = baby camera: show the page with picture + sound first
        if (!started) {
            sb.append("Allow the camera to start.");
        } else if (ip == null) {
            sb.append("No Wi-Fi. Connect to your home Wi-Fi.");
        } else if (infoSmall) {   // 2.36: only the main address, who is there, and what needs attention
            sb.append("http://").append(ip).append(":").append(String.valueOf(port)).append(baby ? "/" : "/stream");
            if (baby) {
                sb.setSpan(new ForegroundColorSpan(0xfff5a623), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new StyleSpan(Typeface.BOLD), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (MjpegServer.getClients() > 0) sb.append(" \u00B7 ").append(String.valueOf(MjpegServer.getClients())).append(" watching");
            sb.append("  \u25BC");
            if (MjpegServer.getError() != null) sb.append("\n").append(MjpegServer.getError());
        } else {
            String base = "http://" + ip + ":" + port;
            if (baby) {
                int a = sb.length();
                sb.append("Baby:     ").append(base).append("/  picture + sound\n");
                sb.setSpan(new ForegroundColorSpan(0xfff5a623), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new StyleSpan(Typeface.BOLD), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            sb.append("Live:     ").append(base).append("/stream\n");
            sb.append("Picture:  ").append(base).append("/snapshot.jpg\n");
            if (ts != null) sb.append("Away:     http://").append(ts).append(":").append(String.valueOf(port)).append(baby ? "/\n" : "/stream\n");
            if (picLine != null) sb.append("Size:     ").append(picLine).append("\n");   // 2.30
            Wifi w = Wifi.now();   // 2.24: which Wi-Fi + signal, so you can pick a good spot
            String wl = w.line();
            if (wl != null) {
                int a = sb.length();
                sb.append("Wi-Fi:    ").append(wl);
                wifiHidden = w.name == null && needsLocForWifi();
                if (wifiHidden) sb.append(!hasLocation() ? "  (tap: show name)" : !locationOn() ? "  (tap: Location on for the name)" : "");
                sb.append("\n");
                wifiFrom = a;
                wifiTo = sb.length();
                if ("weak".equals(w.signal)) sb.setSpan(new ForegroundColorSpan(0xffff6b6b), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            int n = MjpegServer.getClients(), m = Mic.getListeners();
            sb.append(n == 0 ? "Nobody watching" : n == 1 ? "1 watching" : n + " watching");
            if (Mic.isOn()) sb.append(m == 0 ? ", nobody listening" : m == 1 ? ", 1 listening" : ", " + m + " listening");
            if (Lullaby.isOn()) {   // 2.34
                int a = sb.length();
                sb.append("\nLullaby:  ").append(Lullaby.song()).append(" \u00B7 ").append(String.valueOf(Lullaby.left())).append(" min");
                sb.setSpan(new ForegroundColorSpan(0xfff5a623), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (MjpegServer.getError() != null) sb.append("\n").append(MjpegServer.getError());
        }
        boolean small = infoSmall && started && ip != null;
        if (!small) sb.append("\nCamera Stream ").append(Updater.myName(this)).append(started && ip != null ? "  \u25B2 smaller" : "");
        info.setText(sb);
        // 2.18: while Sound is ON the QR codes open the baby page (picture + Listen button) instead of the bare stream
        String end = baby ? "/" : "/stream";
        setQr(started && ip != null ? "http://" + ip + ":" + port + end : null);
        setAway(started && ts != null ? "http://" + ts + ":" + port + end : null);
        setStream(started && ip != null && baby ? "http://" + ip + ":" + port + "/stream" : null);
        ((TextView) findViewById(R.id.qrHomeLbl)).setText(baby ? "Baby" : "Home");
        ((TextView) findViewById(R.id.qrHomeLbl)).setTextColor(baby ? 0xfff5a623 : 0xffffffff);
        ((TextView) findViewById(R.id.qrAwayLbl)).setText(baby ? "Baby away" : "Away");   // 2.20
        ((TextView) findViewById(R.id.qrAwayLbl)).setTextColor(0xff3ddc84);   // 2.21: green, also as Baby away
        // 2.15: the Tailscale button (2.16: in the menu bar)
        if (tsInst) {
            tsBtn.setText(ts != null ? "Tailscale ON" : "Tailscale OFF");
            tsBtn.setTextColor(ts != null ? 0xff3ddc84 : 0xffff6b6b);
            tsBtn.setVisibility(View.VISIBLE);
        } else tsBtn.setVisibility(View.GONE);
    }

    // 2.8: draw the QR code only when the address changes (new Wi-Fi, other port)
    private void setQr(String url) {
        if (url == null ? qrUrl == null : url.equals(qrUrl)) return;
        qrUrl = url;
        qrBmp = url == null ? null : qrBitmap(url);
        qrSmall.setImageBitmap(qrBmp);
        barIcon(mbQr, qrBmp != null ? new BitmapDrawable(getResources(), qrBmp)
                : getResources().getDrawable(android.R.drawable.ic_menu_view));   // 2.16: the bar shows the real QR
        qrHomeBox.setVisibility(qrBmp != null && !dimmed ? View.VISIBLE : View.GONE);
        if (qrBmp == null && !bigAway && !bigStream && !bigApp) showQrBig(false);
        else if (qrBox.getVisibility() == View.VISIBLE && !bigAway && !bigStream && !bigApp) showQrBig(true);
    }

    // 2.15: the second QR code, for the Tailscale (Away) address
    private void setAway(String url) {
        if (url == null ? awayUrl == null : url.equals(awayUrl)) return;
        awayUrl = url;
        awayBmp = url == null ? null : qrBitmap(url);
        qrAway.setImageBitmap(awayBmp);
        qrAwayBox.setVisibility(awayBmp != null && !dimmed ? View.VISIBLE : View.GONE);
        if (bigAway && qrBox.getVisibility() == View.VISIBLE) showQrBig(awayBmp != null);
    }

    // 2.19: the third QR code, the bare live picture, in the middle while Sound is ON
    private void setStream(String url) {
        if (url == null ? streamUrl == null : url.equals(streamUrl)) return;
        streamUrl = url;
        streamBmp = url == null ? null : qrBitmap(url);
        qrStream.setImageBitmap(streamBmp);
        qrStreamBox.setVisibility(streamBmp != null && !dimmed ? View.VISIBLE : View.GONE);
        if (bigStream && qrBox.getVisibility() == View.VISIBLE) showQrBig(streamBmp != null);
    }

    private static Bitmap qrBitmap(String url) {
        boolean[][] m = Qr.encode(url);
        if (m == null) return null;
        int n = m.length, q = 2, px = 10, side = (n + 2 * q) * px;   // 2 modules white edge, 10 px per module
        int[] c = new int[side * side];
        for (int y = 0; y < side; y++)
            for (int x = 0; x < side; x++) {
                int mx = x / px - q, my = y / px - q;
                boolean dark = mx >= 0 && my >= 0 && mx < n && my < n && m[my][mx];
                c[y * side + x] = dark ? 0xff000000 : 0xffffffff;
            }
        return Bitmap.createBitmap(c, side, side, Bitmap.Config.RGB_565);
    }

    private void showQrBig(boolean show) {
        Bitmap bmp = bigApp ? appBmp : bigStream ? streamBmp : bigAway ? awayBmp : qrBmp;
        String url = bigApp ? APP_URL : bigStream ? streamUrl : bigAway ? awayUrl : qrUrl;
        if (!show || bmp == null) { qrBox.setVisibility(View.GONE); return; }
        ImageView big = (ImageView) findViewById(R.id.qrBig);
        int w = getResources().getDisplayMetrics().widthPixels, h = getResources().getDisplayMetrics().heightPixels;
        int side = Math.min(Math.min(w, h) * 3 / 4, h - (int) (200 * getResources().getDisplayMetrics().density));   // 2.35: leaves room for the 5 lines of text under it
        big.setImageBitmap(Bitmap.createScaledBitmap(bmp, side, side, false));   // false = sharp edges
        if (bigApp) {
            ((TextView) findViewById(R.id.qrText)).setText("Install Camera Stream on another phone\nor type: ldijkman.github.io/camerastream");
            ((TextView) findViewById(R.id.qrHint)).setText("Scan it with the camera of the other phone: it downloads the newest version.\nOpen the file there and allow \"install unknown apps\".\nTap anywhere to close.");
            qrBox.setVisibility(View.VISIBLE);
            return;
        }
        boolean baby = url != null && url.endsWith("/");
        ((TextView) findViewById(R.id.qrText)).setText((bigStream ? "Stream: live picture, no sound" : bigAway ? (url != null && url.endsWith("/") ? "Baby away (Tailscale)" : "Away (Tailscale)") : "Home Wi-Fi") + (baby ? ": picture + sound\n" : "\n") + url);
        ((TextView) findViewById(R.id.qrHint)).setText(baby
                ? "Scan it with the camera of the other phone.\nThe page shows the picture: tap Listen for the sound.\nTap anywhere to close."
                : "Scan it with the camera of the other phone.\nIn Scan & Control: Cameras \u203A Add, paste the address.\nTap anywhere to close.");
        qrBox.setVisibility(View.VISIBLE);
    }

    private String getIp() {
        try {
            WifiManager wifiMgr = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            int a = wifiMgr.getConnectionInfo().getIpAddress();
            if (a == 0) return null;
            return Formatter.formatIpAddress(a);
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public void onBackPressed() {
        if (locked) {   // 2.32: Back is locked too
            lastTouch = System.currentTimeMillis();
            if (dimmed) setDimmed(false);
            lockSays();
            return;
        }
        if (qrBox.getVisibility() == View.VISIBLE) { showQrBig(false); return; }   // Back closes the big QR first
        long now = System.currentTimeMillis();
        if (backTwice && now - lastBack > 3000) {
            lastBack = now;
            Toast.makeText(this, "Press Back again to stop the camera", Toast.LENGTH_SHORT).show();
            return;
        }
        handler.removeCallbacks(comeBackRun);
        super.onBackPressed();

        this.finish();
        System.exit(0);
    }

    private void openCamAndPreview() {
        if (!started) return;
        int[] size = pickSize();
        cam2On = Build.VERSION.SDK_INT >= 21 && !cam2Bad && !hasSize(cam1Sizes(camId), size) && hasSize(Cam2.sizes(this, camId), size);
        if (cam2On) {
            openCam2(size[0], size[1]);
            return;
        }
        closeCam2();
        try {
            if (camera == null) camera = Camera.open(camId);
            startPreview(size);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // ---- 2.30: picture size ----

    static List<int[]> cam1Sizes(int cam) {
        List<int[]> out = new java.util.ArrayList<int[]>();
        List<Camera.Size> l = cameraSizes.get(cam);
        if (l != null) for (Camera.Size s : l) out.add(new int[]{s.width, s.height});
        return out;
    }

    static boolean hasSize(List<int[]> l, int[] s) {
        for (int[] x : l) if (x[0] == s[0] && x[1] == s[1]) return true;
        return false;
    }

    /** The chosen size, or the biggest one below it when this camera (e.g. the front one) does not have it. */
    private int[] pickSize() {
        int[] want = {640, 480};
        try {
            String[] p = PreferenceManager.getDefaultSharedPreferences(this).getString("resolution", "640x480").split("x");
            want = new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1])};
        } catch (Exception e) {
            e.printStackTrace();
        }
        List<int[]> all = cam1Sizes(camId);
        if (all.isEmpty()) return want;
        if (Build.VERSION.SDK_INT >= 21 && !cam2Bad) all.addAll(Cam2.sizes(this, camId));
        if (hasSize(all, want)) return want;
        int[] best = null;
        for (int[] s : all)
            if (s[0] * s[1] <= want[0] * want[1] && (best == null || s[0] * s[1] > best[0] * best[1])) best = s;
        return best == null ? want : best;
    }

    private void openCam2(int w, int h) {
        stopPreview();
        if (camera != null) camera.release();
        camera = null;
        if (cam2 == null) cam2 = new Cam2(this);
        if (cam2.isOpen(camId, w, h)) return;
        cam2.close();
        holder.addCallback(this);   // stopPreview() takes it away
        holder.setFixedSize(w, h);   // the screen picture must have a camera size too
        Surface s = holder.getSurface();
        if (s == null || !s.isValid()) return;   // surfaceCreated comes back here
        Rect f = holder.getSurfaceFrame();
        if (f.width() != w || f.height() != h) return;   // surfaceChanged comes back here
        previewWidth = w;
        previewHeight = h;
        cam2.open(this, camId, w, h, s);
    }

    private void closeCam2() {
        if (cam2 == null) return;
        cam2.close();
        cam2 = null;
        holder.setSizeFromLayout();
    }

    @Override
    public void stopped(final boolean lost, final String why) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (lost || isFinishing()) return;   // another app has the camera: the 2 s tick tries again
                long now = android.os.SystemClock.elapsedRealtime();
                if (now - cam2FailAt > 60000) cam2Fails = 0;
                cam2FailAt = now;
                if (++cam2Fails < 3) return;
                cam2Bad = true;
                Toast.makeText(MainActivity.this, "This picture size does not work on this phone (" + why + "). Back to a smaller one.", Toast.LENGTH_LONG).show();
                openCamAndPreview();
            }
        });
    }

    /** Somebody is watching or just asked for a picture, and it is time for the next one (Settings: Pictures per second). */
    @Override
    public boolean wanted() {
        lastSeen = android.os.SystemClock.elapsedRealtime();
        // Only make JPEGs when somebody watches or just asked for a picture: saves a lot of CPU on old phones
        if (MjpegServer.getClients() == 0 && System.currentTimeMillis() > wantFramesUntil) return false;
        int px = previewWidth * previewHeight, fps = fpsMax;
        if (fps == 0) fps = px > 1500000 ? 10 : px > 500000 ? 15 : 99;   // automatic: what normal Wi-Fi carries easily
        if (fps >= 99) return true;
        long now = android.os.SystemClock.elapsedRealtime(), gap = 1000 / fps;
        if (now + 8 < nextPic && nextPic - now <= 2 * gap) return false;
        nextPic = Math.abs(now - nextPic) < gap ? nextPic + gap : now + gap;   // keeps the average right
        return true;
    }

    // every 2 s: the real size and speed, for the info box
    private void measure() {
        long now = android.os.SystemClock.elapsedRealtime();
        int n = picCount - picSeen;
        long ms = now - picSeenAt;
        boolean turned = rotationSteps == 1 || rotationSteps == 3;
        picLine = previewWidth == 0 ? null : (turned ? previewHeight + " x " + previewWidth : previewWidth + " x " + previewHeight)
                + (n > 1 && ms > 500 && ms < 10000 ? " · " + Math.max(1, Math.round(n * 1000f / ms)) + " per second" : "");
        picSeen = picCount;
        picSeenAt = now;
    }

    private static boolean tsAsked = false;

    private void loadPreferences() {
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(this);
        camId = parse(preferences.getString("cam", "0"), 0);
        if (camId >= Camera.getNumberOfCameras()) camId = 0;
        rotationSteps = parse(preferences.getString("rotation", "0"), 0) / 90;
        jpegQuality = parse(preferences.getString("quality", "60"), 60);
        fpsMax = parse(preferences.getString("fps", "0"), 0);   // 2.30
        dimAfterSec = parse(preferences.getString("dim", "30"), 30);
        // 2.14: Tailscale on at start (once per app start, so switching it off later is respected)
        if (!tsAsked && preferences.getBoolean("ts_start", false)) {
            tsAsked = true;
            if (Ts.installed(this) && Ts.ip() == null) Ts.send(this, true);
        }
        MjpegServer.setPort(parse(preferences.getString("port", "8080"), 8080));
        aboveLockScreen = preferences.getBoolean("above_lock_screen", aboveLockScreen);
        MjpegServer.setAllIpsAllowed(preferences.getBoolean("allow_all_ips", false));
        backTwice = preferences.getBoolean("back_twice", true);
        hideBars = preferences.getBoolean("hide_bars", true);
        comeBack = preferences.getBoolean("come_back", true);
        pinScreen = preferences.getBoolean("pin_screen", false);
        // 2.32: touch lock (not on a device without a touch screen: nobody could unlock it)
        lockPref = preferences.getBoolean("touch_lock", true)
                && getResources().getConfiguration().touchscreen != android.content.res.Configuration.TOUCHSCREEN_NOTOUCH;
        setLocked(locked);
        // 2.16: sound (off by default); ask for the microphone once per start if it was switched on in Settings
        soundPref = preferences.getBoolean("sound", false);
        qrShow = preferences.getBoolean("qr_show", true);
        infoSmall = preferences.getBoolean("info_small", false);
        showQrRow();
        applySound();   // (askNext in onResume asks for the microphone)
        // 2.11: places per label; settings of 2.10 (one "stamp" style) are carried over once
        if (!preferences.contains("stamp_pos") && preferences.contains("stamp")) {
            String s = preferences.getString("stamp", "a"), tp = "bl", np = "off", lk = "outline";
            if ("off".equals(s)) tp = "off";
            else if ("b".equals(s)) { tp = "tl"; lk = "box"; }
            else if ("c".equals(s)) { tp = "br"; lk = "box"; }
            else if ("d".equals(s)) { tp = "tr"; np = "tl"; lk = "box"; }
            preferences.edit().putString("stamp_pos", tp).putString("name_pos", np).putString("stamp_look", lk).commit();
        }
        boolean box = "box".equals(preferences.getString("stamp_look", "outline"));
        stamp.setDate(preferences.getString("date_fmt", "dmy"));
        stamp.set(preferences.getString("stamp_pos", "bl"), preferences.getString("name_pos", "off"),
                preferences.getString("cam_name", ""), box);
        stamp.setCount(preferences.getString("count_pos", "off"));   // 2.22: viewers in the picture
        for (TextView t : scr) {
            if (t == null) continue;
            if (box) { t.setBackgroundColor(0xa6000000); t.setShadowLayer(0, 0, 0, 0); }
            else { t.setBackgroundColor(0); t.setShadowLayer(4, 0, 0, 0xff000000); }
        }
        showScreenStamp();
    }

    // 2.11: time and camera name on the phone screen, in the same places as in the picture
    private void showScreenStamp() {
        java.util.Map<String, String> m = stamp.texts(System.currentTimeMillis());
        for (int i = 0; i < scr.length; i++) {
            if (scr[i] == null) continue;
            String t = m.get(Stamp.POS[i]);
            if (t == null) { scr[i].setVisibility(View.GONE); continue; }
            scr[i].setText(t);
            scr[i].setVisibility(dimmed ? View.INVISIBLE : View.VISIBLE);
        }
    }

    private static int parse(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return def;
        }
    }

    private void startPreview(int[] size) {
        if (previewRunning) stopPreview();

        Display display = ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay();

        if (display.getRotation() == Surface.ROTATION_0) {
            camera.setDisplayOrientation(90);
        } else if (display.getRotation() == Surface.ROTATION_270) {
            camera.setDisplayOrientation(180);
        } else {
            camera.setDisplayOrientation(0);
        }

        Camera.Parameters p = camera.getParameters();
        try {
            p.setPreviewSize(size[0], size[1]);
            camera.setParameters(p);
        } catch (Exception e) {
            e.printStackTrace();   // size not supported: keep the camera's own
        }
        p = camera.getParameters();
        previewWidth = p.getPreviewSize().width;
        previewHeight = p.getPreviewSize().height;
        previewFormat = p.getPreviewFormat();

        try {
            camera.setPreviewDisplay(holder);
            camera.setPreviewCallback(this);
        } catch (IOException e) {
            e.printStackTrace();
        }

        camera.startPreview();

        holder.addCallback(this);

        previewRunning = true;
    }

    private void stopPreview() {
        if (!previewRunning) return;

        holder.removeCallback(this);
        camera.stopPreview();
        camera.setPreviewCallback(null);

        previewRunning = false;
    }

    @Override
    public void surfaceCreated(SurfaceHolder surfaceHolder) {
        stopPreview();
        if (camera != null) camera.release();
        camera = null;

        openCamAndPreview();
    }

    @Override
    public void surfaceChanged(SurfaceHolder surfaceHolder, int format, int width, int height) {
        openCamAndPreview();
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder surfaceHolder) {
        stopPreview();
        if (camera != null) camera.release();
        camera = null;
        if (cam2 != null) cam2.close();
    }

    @Override
    public void onPreviewFrame(byte[] bytes, Camera camera) {
        if (wanted()) picture(bytes, previewFormat, previewWidth, previewHeight);
    }

    @Override
    public void frame(byte[] nv21, int w, int h) {   // 2.30: from cam2, on the camera thread
        picture(nv21, android.graphics.ImageFormat.NV21, w, h);
    }

    private synchronized void picture(byte[] bytes, int previewFormat, int w, int h) {
        previewStream.reset();

        switch (rotationSteps) {
            case 1:
                bytes = Rotator.rotateYUV420Degree90(bytes, w, h);
                break;
            case 2:
                bytes = Rotator.rotateYUV420Degree180(bytes, w, h);
                break;
            case 3:
                bytes = Rotator.rotateYUV420Degree270(bytes, w, h);
                break;
        }

        if (rotationSteps == 1 || rotationSteps == 3) {
            int tmp = h;
            h = w;
            w = tmp;
        }

        if (previewFormat == android.graphics.ImageFormat.NV21) stamp.apply(bytes, w, h);

        new YuvImage(bytes, previewFormat, w, h, null)
                .compressToJpeg(new Rect(0, 0, w, h), jpegQuality, previewStream);

        setJpegFrame(previewStream);
        picCount++;
    }
}
