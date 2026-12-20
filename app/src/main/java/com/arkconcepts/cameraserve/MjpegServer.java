package com.arkconcepts.cameraserve;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;

public class MjpegServer implements Runnable {
    private static volatile int port = 8080;
    public static void setPort(int portNum) {
        port = portNum;
    }
    public static int getPort() {
        return port;
    }

    private static volatile boolean allIpsAllowed = false;
    public static void setAllIpsAllowed(boolean allowAll) {
        allIpsAllowed = allowAll;
    }

    private static volatile int clients = 0;
    public static int getClients() {
        return clients;
    }
    static synchronized void clientIn() { clients++; }
    static synchronized void clientOut() { if (clients > 0) clients--; }

    private static volatile String error = null;
    public static String getError() {
        return error;
    }

    /** Home network, Tailscale (100.64.0.0/10), this phone itself. */
    static boolean isLocal(InetAddress a) {
        if (a.isSiteLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress()) return true;
        byte[] b = a.getAddress();
        return b.length == 4 && (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64;
    }

    private ServerSocket open() {
        try {
            ServerSocket s = new ServerSocket(port);
            s.setSoTimeout(5000);
            error = null;
            return s;
        } catch (IOException e) {
            error = "Port " + port + " is not free: " + e.getMessage();
            return null;
        }
    }

    @Override
    public void run() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);

        ServerSocket server = null;
        while (true) {
            if (server == null) {
                server = open();
                if (server == null) {
                    try { Thread.sleep(3000); } catch (InterruptedException e) { return; }
                    continue;
                }
            }
            try {
                Socket socket = server.accept();
                if (allIpsAllowed || isLocal(socket.getInetAddress())) {
                    new Thread(new MjpegSocket(socket)).start();
                } else {
                    socket.close();
                }
            } catch (SocketTimeoutException ste) {
                // continue silently
            } catch (IOException ioe) {
                ioe.printStackTrace();
            }

            if (port != server.getLocalPort()) {
                try { server.close(); } catch (IOException e) { e.printStackTrace(); }
                server = null;
            }
        }
    }
}
