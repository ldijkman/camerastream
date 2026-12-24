package com.arkconcepts.cameraserve;

import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.hardware.Camera;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.preference.CheckBoxPreference;
import android.preference.EditTextPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceManager;
import android.preference.PreferenceScreen;
import android.app.AlertDialog;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.format.Formatter;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class SettingsActivity extends PreferenceActivity implements SharedPreferences.OnSharedPreferenceChangeListener {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.preferences);
        // 2.12: keep the checkboxes away from the right edge, where the 3 Android buttons sit in landscape
        pad(getListView());
        PreferenceManager.getDefaultSharedPreferences(this).registerOnSharedPreferenceChangeListener(this);

        populateCameras();

        populateDiscoverableId();

        enableIpWarning();

        updateSummaries();

        Preference.OnPreferenceClickListener close = new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                finish();   // back to the camera screen
                return true;
            }
        };
        for (String k : new String[]{"close_top", "close_bottom"}) {
            Preference c = findPreference(k);
            if (c != null) c.setOnPreferenceClickListener(close);
        }

        // 2.28: Watch mode (the parent's phone)
        Preference w = findPreference("watch");
        if (w != null) w.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                startActivity(new android.content.Intent(SettingsActivity.this, WatchActivity.class));
                return true;
            }
        });

        // 2.12: the coffee item in coffee-with-milk colour
        Preference cof = findPreference("coffee");
        if (cof != null) {
            SpannableString ct = new SpannableString("Like this app? I like coffee");
            ct.setSpan(new ForegroundColorSpan(0xffc8a27a), 0, ct.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ct.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), 0, ct.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            cof.setTitle(ct);
        }

        // 2.14: Tailscale on / off (asks the Tailscale app), its own app, and "on at start"
        Preference tsT = findPreference("ts_toggle");
        if (tsT != null) tsT.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                if (!Ts.installed(SettingsActivity.this)) { Ts.open(SettingsActivity.this); return true; }
                boolean on = Ts.ip() != null;
                Ts.send(SettingsActivity.this, !on);
                preference.setSummary(on ? "Switching off…" : "Switching on… (the first time, Tailscale may ask to allow a VPN: open the Tailscale app below)");
                for (int i = 1; i <= 5; i++) tsH.postDelayed(tsRefresh, i * 1500L);
                return true;
            }
        });
        Preference tsO = findPreference("ts_open");
        if (tsO != null) tsO.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) { Ts.open(SettingsActivity.this); return true; }
        });
        tsSummary();

        Preference up = findPreference("check_update");
        if (up != null) {
            // 2.9: green and bold, so it stands out from the other settings
            SpannableString t = new SpannableString("Check for updates");
            t.setSpan(new ForegroundColorSpan(0xff3ddc84), 0, t.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            t.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), 0, t.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            up.setTitle(t);
            up.setSummary("You have version " + Updater.myName(this) + ". Downloads the newest APK from GitHub; your settings stay.");
            up.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
                @Override
                public boolean onPreferenceClick(Preference preference) {
                    Updater.check(SettingsActivity.this);
                    return true;
                }
            });
        }
    }

    private void pad(android.widget.ListView lv) {
        if (lv == null) return;
        float dp = getResources().getDisplayMetrics().density;
        lv.setPadding((int) (12 * dp), lv.getPaddingTop(), (int) (88 * dp), lv.getPaddingBottom());
        lv.setClipToPadding(false);
        lv.setScrollBarStyle(android.view.View.SCROLLBARS_OUTSIDE_OVERLAY);
    }

    // 2.31: Settings in pages. A page is a window of its own: same padding, and "Back to Settings" closes it
    @Override
    public boolean onPreferenceTreeClick(PreferenceScreen screen, Preference p) {
        String k = p == null ? null : p.getKey();
        if (p instanceof PreferenceScreen && ((PreferenceScreen) p).getDialog() != null) {
            pad((android.widget.ListView) ((PreferenceScreen) p).getDialog().findViewById(android.R.id.list));
        } else if (k != null && k.startsWith("back_")) {
            android.app.Dialog d = ((PreferenceScreen) findPreference("pg_" + k.substring(5))).getDialog();
            if (d != null) d.dismiss();
            return true;
        } else if ("role_pick".equals(k)) {
            startActivity(new android.content.Intent(this, StartActivity.class));
            return true;
        }
        return super.onPreferenceTreeClick(screen, p);
    }

    private final android.os.Handler tsH = new android.os.Handler();
    private final Runnable tsRefresh = new Runnable() { @Override public void run() { tsSummary(); } };

    @Override
    protected void onResume() {
        super.onResume();
        tsSummary();
    }

    @Override
    protected void onDestroy() {
        tsH.removeCallbacks(tsRefresh);
        super.onDestroy();
    }

    private void tsSummary() {
        Preference t = findPreference("ts_toggle"), o = findPreference("ts_open");
        if (t == null) return;
        boolean inst = Ts.installed(this);
        String ip = inst ? Ts.ip() : null;
        if (!inst) {
            t.setTitle("Tailscale: not installed");
            t.setSummary("Watch this camera from anywhere, safely, without opening your router. Tap to get the free Tailscale app (Android 8 and newer).");
        } else {
            SpannableString s = new SpannableString(ip != null ? "Tailscale: ON" : "Tailscale: OFF");
            s.setSpan(new ForegroundColorSpan(ip != null ? 0xff3ddc84 : 0xffff6b6b), 11, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            t.setTitle(s);
            t.setSummary(ip != null ? "Away: http://" + ip + ":" + MjpegServer.getPort() + "/stream\nTap to switch off." : "Tap to switch on. Then watch from away with the 100.x address.");
        }
        sum("pg_away", !inst ? "Tailscale is not installed" : ip != null ? "Tailscale is ON" : "Tailscale is OFF");
        if (o != null) o.setTitle(inst ? "Open the Tailscale app" : "Get Tailscale (Play Store)");
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String s) {
        EditTextPreference portPref = (EditTextPreference) findPreference("port");
        try {
            Integer.parseInt(portPref.getText());
        } catch (NumberFormatException nfe) {
            portPref.setText("8080");
            sharedPreferences.edit().putString("port", "8080").apply();
        }

        populateResolutions();
        updateSummaries();
    }

    private void enableIpWarning() {
        final CheckBoxPreference ipPref = (CheckBoxPreference) findPreference("allow_all_ips");
        ipPref.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
            @Override
            public boolean onPreferenceChange(Preference preference, Object newValue) {
                if ((Boolean) newValue) {
                    new AlertDialog.Builder(SettingsActivity.this)
                            .setTitle("Are you sure?")
                            .setMessage("Normally, Camera Stream only talks to local (LAN) IPs. Allowing all IPs to access CameraServe poses a security risk because there is no built in authentication or encryption. Are you sure you want to proceed?")
                            .setIcon(android.R.drawable.ic_dialog_alert)
                            .setNegativeButton("No, allow local only", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int button) {
                                    // preference wasn't saved anyway; nothing to do...
                                }
                            })
                            .setPositiveButton("Yes, allow all", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int button) {
                                    ipPref.setChecked(true);
                                }
                            })
                            .create().show();

                    return false;
                }

                return true;
            }
        });
    }

    private void populateDiscoverableId() {
        EditTextPreference idPref = (EditTextPreference) findPreference("ssdp_id");
        String id = idPref.getText();
        if (id == null || id.isEmpty()) {
            id = UUID.randomUUID().toString();
            idPref.setText(id);
        }
    }

    private void populateCameras() {
        ListPreference camPref = (ListPreference) findPreference("cam");
        int cams = Camera.getNumberOfCameras();
        List<CharSequence> camEntries = new ArrayList<>(),
                camEntryValues = new ArrayList<>();
        String[] names = camNames(cams);
        for (int i = 0; i < cams; i++) {
            camEntries.add(names[i]);
            camEntryValues.add(String.valueOf(i));
        }
        CharSequence[] entries = new CharSequence[camEntries.size()],
                entryValues = new CharSequence[camEntryValues.size()];
        entries = camEntries.toArray(entries);
        entryValues = camEntryValues.toArray(entryValues);
        camPref.setEntries(entries);
        camPref.setEntryValues(entryValues);

        populateResolutions();
    }

    /** Child-friendly names: which way each lens looks (Android tells us). */
    static String[] camNames(int cams) {
        String[] out = new String[cams];
        int back = 0, front = 0;
        for (int i = 0; i < cams; i++) {
            boolean isFront = false;
            try {
                Camera.CameraInfo info = new Camera.CameraInfo();
                Camera.getCameraInfo(i, info);
                isFront = info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT;
            } catch (Exception ignored) {
            }
            if (isFront) {
                front++;
                out[i] = "Front camera" + (front > 1 ? " " + front : "") + ": looks at you (selfie side)";
            } else {
                back++;
                out[i] = back == 1 ? "Back camera: looks away from you (the main one)"
                        : "Back camera " + back + ": another lens on the back";
            }
        }
        return out;
    }

    private static final int[][] NAMED = {{640, 480}, {1280, 720}, {1280, 960}, {1440, 1080}, {1920, 1080}};

    /** 2.30: "HD: 1280 x 720 (sharper)" */
    static String sizeName(String v) {
        String n = v.replace("x", " x ");
        if ("640x480".equals(v)) return "Small: " + n + " (least Wi-Fi)";
        if ("1280x720".equals(v)) return "HD: " + n + " (sharper)";
        if ("1280x960".equals(v) || "1440x1080".equals(v)) return "HD tall: " + n + " (sees more above and below)";
        if ("1920x1080".equals(v)) return "Full HD: " + n + " (sharpest, a lot of Wi-Fi)";
        return n;
    }

    private void populateResolutions() {
        ListPreference camPref = (ListPreference) findPreference("cam");
        int camId = Integer.parseInt(camPref.getValue());
        ListPreference resPref = (ListPreference) findPreference("resolution");

        // 2.30: first the sizes with a name, then the other ones of the old camera system
        List<int[]> old = MainActivity.cam1Sizes(camId), all = new ArrayList<>(old);
        if (android.os.Build.VERSION.SDK_INT >= 21) all.addAll(Cam2.sizes(this, camId));
        List<int[]> sizes = new ArrayList<>();
        for (int[] s : NAMED)
            if (MainActivity.hasSize(all, s) && !(s[0] == 1440 && MainActivity.hasSize(all, new int[]{1280, 960}))) sizes.add(s);
        for (int[] s : old) if (!MainActivity.hasSize(sizes, s)) sizes.add(s);

        List<CharSequence> resEntries = new ArrayList<>(),
                resEntryValues = new ArrayList<>();
        for (int i = 0; i < sizes.size(); i++) {
            int[] s = sizes.get(i);
            resEntries.add(sizeName(s[0] + "x" + s[1]));
            resEntryValues.add(s[0] + "x" + s[1]);
        }
        CharSequence[] entries = new CharSequence[resEntries.size()],
                entryValues = new CharSequence[resEntryValues.size()];
        entries = resEntries.toArray(entries);
        entryValues = resEntryValues.toArray(entryValues);
        resPref.setEntries(entries);
        resPref.setEntryValues(entryValues);
    }

    private void updateSummaries() {
        EditTextPreference portPref = (EditTextPreference) findPreference("port");
        portPref.setSummary(portPref.getText() + " (on " + getIp() + ")");

        ListPreference camPref = (ListPreference) findPreference("cam");
        int ci = Integer.parseInt(camPref.getValue());
        String[] cn = camNames(Camera.getNumberOfCameras());
        camPref.setSummary(ci < cn.length ? cn[ci] : "Camera " + (ci + 1));

        ListPreference resPref = (ListPreference) findPreference("resolution");
        if (resPref.getValue() != null) resPref.setSummary(sizeName(resPref.getValue()));
        ListPreference fpsPref = (ListPreference) findPreference("fps");
        fpsPref.setSummary(fpsPref.getEntry());

        ListPreference rotPref = (ListPreference) findPreference("rotation");
        rotPref.setSummary(rotPref.getEntry());

        ListPreference qPref = (ListPreference) findPreference("quality");
        qPref.setSummary(qPref.getEntry());

        ListPreference stPref = (ListPreference) findPreference("stamp_pos");
        boolean tOff = "off".equals(stPref.getValue());
        stPref.setSummary(tOff ? "Off: no date and time in the picture" : stPref.getEntry() + ": where the date and time show in the picture");
        ListPreference dfPref = (ListPreference) findPreference("date_fmt");
        dfPref.setSummary(dfPref.getEntry());
        ListPreference npPref = (ListPreference) findPreference("name_pos");
        String np = npPref.getValue();
        npPref.setSummary("off".equals(np) ? "Off: no camera name in the picture"
                : np != null && np.equals(stPref.getValue()) ? npPref.getEntry() + ": together with the time, on one line"
                : npPref.getEntry() + ": where the camera name shows in the picture");
        ListPreference cpPref = (ListPreference) findPreference("count_pos");   // 2.22
        String cp = cpPref.getValue();
        cpPref.setSummary("off".equals(cp) ? "Off: not in the picture (the baby page shows it anyway)"
                : cp != null && (cp.equals(stPref.getValue()) || cp.equals(np)) ? cpPref.getEntry() + ": on one line with the time or name"
                : cpPref.getEntry() + ": how many are watching and listening");
        EditTextPreference nmPref = (EditTextPreference) findPreference("cam_name");
        String nm = nmPref.getText();
        nmPref.setSummary(nm == null || nm.trim().length() == 0 ? android.os.Build.MODEL + " (phone name, used when empty)" : nm);
        ListPreference lkPref = (ListPreference) findPreference("stamp_look");
        lkPref.setSummary(lkPref.getEntry());

        EditTextPreference idPref = (EditTextPreference) findPreference("ssdp_id");
        idPref.setSummary(idPref.getText());

        EditTextPreference versionPref = (EditTextPreference) findPreference("app_version");
        versionPref.setSummary(BuildConfig.VERSION_NAME);

        // 2.31: the first page says in short what is set inside
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(this);
        Preference rp = findPreference("role_pick");
        SpannableString rs = new SpannableString(StartActivity.roleName(this));
        rs.setSpan(new ForegroundColorSpan(0xff3ddc84), 0, rs.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        rp.setSummary(rs);
        sum("pg_picture", (ci < cn.length ? cut(cn[ci], ":") : "Camera " + (ci + 1)) + ", " + cut(sizeName(String.valueOf(resPref.getValue())), " (") + ", " + ("0".equals(fpsPref.getValue()) ? "automatic speed" : "99".equals(fpsPref.getValue()) ? "as fast as it can" : fpsPref.getValue() + " per second"));
        sum("pg_text", (tOff ? "No time" : "Time: " + low(stPref.getEntry())) + ("off".equals(np) ? "" : ", name: " + low(npPref.getEntry())) + ("off".equals(cp) ? "" : ", viewers: " + low(cpPref.getEntry())));
        sum("pg_sound", "Sound " + (p.getBoolean("sound", false) ? "ON" : "OFF") + ", talk back " + (p.getBoolean("talk_ok", true) ? "ON" : "OFF"));
        sum("pg_run", "Dim the screen, start by itself, harder to exit");
        sum("pg_adv", "Port " + portPref.getText() + ", finding this phone, who may watch");
        sum("pg_about", "Version " + BuildConfig.VERSION_NAME + ", website, source code, coffee");
    }

    private void sum(String key, String t) {
        Preference p = findPreference(key);
        if (p != null) p.setSummary(t);
    }

    private static String cut(String s, String at) { int i = s.indexOf(at); return i > 0 ? s.substring(0, i) : s; }

    private static String low(CharSequence s) { return s == null ? "" : s.toString().toLowerCase();
    }

    private String getIp() {
        WifiManager wifiMgr = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        return Formatter.formatIpAddress(wifiMgr.getConnectionInfo().getIpAddress());
    }
}
