package com.arkconcepts.cameraserve;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;

/**
 * 2.14: Tailscale on / off, like our Scan & Control app does it. Camera Stream does not contain Tailscale itself:
 * it asks the Tailscale app (com.tailscale.ipn) to connect or disconnect, with the broadcasts that app accepts.
 */
final class Ts {
    static final String PKG = "com.tailscale.ipn";

    static boolean installed(Context c) {
        try { c.getPackageManager().getPackageInfo(PKG, 0); return true; } catch (Exception e) { return false; }
    }

    /** This phone's Tailscale address (100.64.0.0/10) while Tailscale is connected, else null */
    static String ip() {
        try {
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            while (en != null && en.hasMoreElements()) {
                NetworkInterface ni = en.nextElement();
                String n = ni.getName();
                if (n == null || !(n.startsWith("tun") || n.startsWith("tailscale")) || !ni.isUp()) continue;
                Enumeration<InetAddress> ad = ni.getInetAddresses();
                while (ad.hasMoreElements()) {
                    byte[] b = ad.nextElement().getAddress();
                    if (b.length == 4 && (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64)
                        return (b[0] & 0xff) + "." + (b[1] & 0xff) + "." + (b[2] & 0xff) + "." + (b[3] & 0xff);
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    static void send(Context c, boolean on) {
        try {
            Intent i = new Intent(on ? PKG + ".CONNECT_VPN" : PKG + ".DISCONNECT_VPN");
            i.setClassName(PKG, PKG + ".IPNReceiver");
            c.sendBroadcast(i);
        } catch (Exception ignored) { }
    }

    /** Opens the Tailscale app, or its page in the Play Store when it is not installed */
    static void open(Context c) {
        try {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(PKG);
            if (i == null) {
                i = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + PKG));
                if (c.getPackageManager().resolveActivity(i, 0) == null)
                    i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + PKG));
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Exception ignored) { }
    }
}
