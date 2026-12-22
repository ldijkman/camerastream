package com.arkconcepts.cameraserve;

import android.content.Context;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;

import java.net.InetAddress;

/** 2.24: which Wi-Fi the camera phone is on, and how the viewer reaches it. */
class Wifi {
    String name;   // null when Android hides it (8.1+ without location permission)
    String ghz;    // "2.4", "5", "6" or null
    int rssi = -127;
    String signal = "";   // good / ok / weak, empty = not on Wi-Fi

    static Wifi now() {
        Wifi w = new Wifi();
        try {
            Context c = AndroidApplication.getInstance().getApplicationContext();
            WifiManager wm = (WifiManager) c.getSystemService(Context.WIFI_SERVICE);
            WifiInfo i = wm == null ? null : wm.getConnectionInfo();
            if (i == null || i.getNetworkId() == -1 && i.getRssi() <= -127) return w;
            String s = i.getSSID();
            if (s != null) {
                if (s.length() > 1 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1);
                if (s.length() > 0 && !s.equals("<unknown ssid>") && !s.equals("0x")) w.name = s;
            }
            if (Build.VERSION.SDK_INT >= 21) {
                int f = i.getFrequency();
                w.ghz = f >= 5925 ? "6" : f >= 4900 ? "5" : f >= 2400 ? "2.4" : null;
            }
            w.rssi = i.getRssi();
            if (w.rssi > -127 && w.rssi < 0) w.signal = w.rssi >= -60 ? "good" : w.rssi >= -72 ? "ok" : "weak";
        } catch (Exception e) {
            // no Wi-Fi info: leave it empty
        }
        return w;
    }

    /** "Ziggo-Home · 5 GHz · signal good" (name left out when Android hides it). */
    String line() {
        if (signal.length() == 0) return null;
        StringBuilder b = new StringBuilder();
        if (name != null) b.append(name).append(" \u00B7 ");
        if (ghz != null) b.append(ghz).append(" GHz \u00B7 ");
        return b.append("signal ").append(signal).toString();
    }

    /** How a viewer at this address reaches the camera. */
    static String via(InetAddress a) {
        if (a == null) return "";
        if (a.isLoopbackAddress()) return "this phone";
        byte[] b = a.getAddress();
        if (b.length == 4 && (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64) return "away (Tailscale)";
        if (a.isSiteLocalAddress() || a.isLinkLocalAddress()) return "home Wi-Fi";
        return "internet";
    }

    static String json(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder("\"");
        for (int k = 0; k < s.length(); k++) {
            char ch = s.charAt(k);
            if (ch == '"' || ch == '\\') b.append('\\').append(ch);
            else if (ch < 0x20 || ch == '<' || ch == '>') b.append(String.format("\\u%04x", (int) ch));
            else b.append(ch);
        }
        return b.append('"').toString();
    }
}
