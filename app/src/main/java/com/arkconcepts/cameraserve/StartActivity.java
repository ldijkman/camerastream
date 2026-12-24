package com.arkconcepts.cameraserve;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 2.31: the first question on a new phone: "What is this phone?" Camera / Baby camera / Watch.
 * Also Settings > What is this phone. Pref "role" = cam | watch; a baby camera is a camera with Sound on.
 * An update never asks: that phone simply stays the camera it was.
 */
public class StartActivity extends Activity {

    static SharedPreferences prefs(Context c) { return PreferenceManager.getDefaultSharedPreferences(c); }

    /** This phone only watches (a parent's phone): the camera does not start. */
    static boolean isWatch(Context c) { return "watch".equals(prefs(c).getString("role", "")); }

    /** Not chosen yet, on a new install. */
    static boolean mustAsk(Context c) {
        if (prefs(c).contains("role")) return false;
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return p.firstInstallTime == p.lastUpdateTime;
        } catch (Exception e) {
            return false;
        }
    }

    static String roleName(Context c) {
        return isWatch(c) ? "Watch: see, hear and talk to a camera"
                : prefs(c).getBoolean("sound", false) ? "Baby camera: picture and sound" : "Camera: picture only";
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xff0b1220);
        sv.setFillViewport(true);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setPadding(dp(18), dp(12), dp(18), dp(12));
        sv.addView(l);

        TextView h = new TextView(this);
        h.setText("What is this phone?");
        h.setTextColor(0xff3ddc84);
        h.setTextSize(26);
        h.setGravity(Gravity.CENTER);
        l.addView(h);
        TextView s = new TextView(this);
        s.setText("You can change it later in Settings.");
        s.setTextColor(0xffcccccc);
        s.setTextSize(15);
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, dp(2), 0, dp(6));
        l.addView(s);

        add(l, android.R.drawable.ic_menu_camera, "Camera", "Garden, door, pets: a live picture on your Wi-Fi. No sound.", "cam", false);
        add(l, android.R.drawable.ic_btn_speak_now, "Baby camera", "Picture and sound. Keep the phone and its cable at least 1 meter from the crib.", "cam", true);
        add(l, android.R.drawable.ic_menu_view, "Watch", "My own phone: see, hear and talk to a camera phone.", "watch", false);
        setContentView(sv);
    }

    private void add(LinearLayout l, int icon, String name, String what, final String role, final boolean sound) {
        TextView t = new TextView(this);
        SpannableString x = new SpannableString(name + "\n" + what);
        x.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), 0, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        x.setSpan(new RelativeSizeSpan(1.45f), 0, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        x.setSpan(new ForegroundColorSpan(0xffcccccc), name.length(), x.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        t.setText(x);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        GradientDrawable d = new GradientDrawable();
        d.setColor(0xff1b2740);
        d.setCornerRadius(dp(16));
        d.setStroke(dp(1), 0xff3ddc84);
        t.setBackgroundDrawable(d);
        Drawable i = getResources().getDrawable(icon);
        i.setBounds(0, 0, dp(40), dp(40));
        t.setCompoundDrawables(i, null, null, null);
        t.setCompoundDrawablePadding(dp(14));
        t.setClickable(true);
        t.setFocusable(true);
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { choose(role, sound); }
        });
        int w = Math.min(getResources().getDisplayMetrics().widthPixels - dp(36), dp(560));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, -2);
        lp.topMargin = dp(8);
        l.addView(t, lp);
    }

    private void choose(String role, boolean sound) {
        SharedPreferences.Editor e = prefs(this).edit().putString("role", role);
        if ("cam".equals(role)) e.putBoolean("sound", sound);
        e.commit();
        // the camera screen (it opens Watch itself when this phone only watches); Settings above it closes
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
}
