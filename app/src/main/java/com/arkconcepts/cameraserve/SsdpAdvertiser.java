package com.arkconcepts.cameraserve;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.wifi.WifiManager;
import android.os.PowerManager;
import android.preference.PreferenceManager;
import android.text.format.Formatter;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.SocketTimeoutException;

public class SsdpAdvertiser implements Runnable {
    private boolean enabled = false;
    private WifiManager wifiManager;
    private WifiManager.MulticastLock multicastLock;
    private PowerManager powerManager;
    private PowerManager.WakeLock wakeLock;

    private static InetSocketAddress ssdpSocketAddress = new InetSocketAddress("239.255.255.250", 1900);
    private static String serviceType = "urn:arkconcepts-com:service:camera-mjpeg:1";
    private static String responseTemplate = "HTTP/1.1 200 OK\r\n" +
            "Ext: \r\n" +
            "Cache-Control: max-age=120, no-cache=\"Ext\"\r\n" +
            "ST: " + serviceType + "\r\n" +
            "USN: %s::" + serviceType + "\r\n" +
            "Server: CameraStream/" + BuildConfig.VERSION_NAME + "\r\n" +
            "X-Stream-Location: http://%s:%s/stream\r\n\r\n";

    @Override
    public void run() {
        try {
            setup();
            runLoop();
        } finally {
            teardown();
        }
    }

    private void setup() {
        Context ctx = AndroidApplication.getInstance().getApplicationContext();
        wifiManager = (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
        multicastLock = wifiManager.createMulticastLock("SSDP-Lock");
        powerManager = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Multicast-Lock");
    }

    private void runLoop() {
        MulticastSocket receivingSocket = null;
        DatagramPacket packet = new DatagramPacket(new byte[2048], 2048);

        while (true) {
            if (ConnectivityChangeReceiver.Changed) {
                enabled = false;
                ConnectivityChangeReceiver.Changed = false;
            }

            if (!enabled && shouldBeEnabled()) {
                try {
                    if (!multicastLock.isHeld()) multicastLock.acquire();
                    if (!wakeLock.isHeld()) wakeLock.acquire();
                    if (receivingSocket != null && !receivingSocket.isClosed()) receivingSocket.close();
                    receivingSocket = new MulticastSocket(ssdpSocketAddress.getPort());
                    receivingSocket.setReuseAddress(true);
                    receivingSocket.joinGroup(ssdpSocketAddress.getAddress());
                    receivingSocket.setSoTimeout(3000);
                    enabled = true;
                } catch (IOException e) {
                    e.printStackTrace();
                    receivingSocket = null;
                    if (multicastLock.isHeld()) multicastLock.release();
                    if (wakeLock.isHeld()) wakeLock.release();
                    enabled = false;
                }
            } else if (enabled && !shouldBeEnabled()) {
                try {
                    if (receivingSocket != null) {
                        receivingSocket.leaveGroup(ssdpSocketAddress.getAddress());
                        receivingSocket.close();
                        receivingSocket = null;
                    }
                } catch (IOException e) {
                    e.printStackTrace();
                }
                if (multicastLock.isHeld()) multicastLock.release();
                if (wakeLock.isHeld()) wakeLock.release();
                enabled = false;
            }

            if (enabled) {
                try {
                    receivingSocket.receive(packet);
                    processSsdpPacket(packet);
                } catch (SocketTimeoutException ste) {
                    // continue silently
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }

            sleep(700);
        }
    }

    /** Very small M-SEARCH parser (was org.apache.http, which newer Android no longer has). */
    private static java.util.Map<String, String> parseMsearch(byte[] data) {
        String text;
        try {
            text = new String(data, "UTF-8");
        } catch (Exception e) {
            return null;
        }
        String[] lines = text.split("\r?\n");
        if (lines.length == 0 || !lines[0].trim().toUpperCase().startsWith("M-SEARCH * ")) return null;
        java.util.Map<String, String> h = new java.util.HashMap<String, String>();
        for (int k = 1; k < lines.length; k++) {
            int c = lines[k].indexOf(':');
            if (c > 0) h.put(lines[k].substring(0, c).trim().toLowerCase(), lines[k].substring(c + 1).trim());
        }
        return h;
    }

    private void processSsdpPacket(DatagramPacket packet) {
        byte[] data = new byte[packet.getLength()];
        System.arraycopy(packet.getData(), packet.getOffset(), data, 0, packet.getLength());
        java.util.Map<String, String> message = parseMsearch(data);
        if (message == null) return;

        String man = message.get("man");
        if (man == null || !man.equals("\"ssdp:discover\"")) return;
        String st = message.get("st");
        if (st == null) return;

        if (st.equals("ssdp:all") || st.equals(serviceType)) {
            // respond

            String ip = Formatter.formatIpAddress(wifiManager.getConnectionInfo().getIpAddress());
            String response = String.format(responseTemplate, getServiceId(), ip, getPort());
            DatagramPacket responsePacket = new DatagramPacket(response.getBytes(), response.length(), packet.getAddress(), packet.getPort());

            try {
                DatagramSocket sendingSocket = new DatagramSocket();
                sendingSocket.send(responsePacket);
                sendingSocket.close();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    private void teardown() {
        if (multicastLock != null && multicastLock.isHeld())
            multicastLock.release();
        multicastLock = null;

        if (wakeLock != null && wakeLock.isHeld())
            wakeLock.release();
        wakeLock = null;
    }

    private boolean shouldBeEnabled() {
        Context ctx = AndroidApplication.getInstance().getApplicationContext();
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(ctx);

        return preferences.getBoolean("discoverable", true) && !StartActivity.isWatch(ctx);   // 2.31: a phone that only watches is no camera
    }

    private String getServiceId() {
        Context ctx = AndroidApplication.getInstance().getApplicationContext();
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(ctx);

        return preferences.getString("ssdp_id", "UNKNOWN");
    }

    private String getPort() {
        Context ctx = AndroidApplication.getInstance().getApplicationContext();
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(ctx);

        return preferences.getString("port", "8080");
    }

    private void sleep(int msec) {
        try {
            Thread.sleep(msec);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }
}
