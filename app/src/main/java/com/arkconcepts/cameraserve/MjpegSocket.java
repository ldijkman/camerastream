package com.arkconcepts.cameraserve;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;

/**
 * One visitor. Addresses:
 *   /stream (also /video, /mjpeg, anything else)  live MJPEG stream
 *   /snapshot.jpg (also /snapshot, /shot.jpg)       one picture
 *   /                                               a small page with the live picture
 *   /status                                         JSON for apps
 */
public class MjpegSocket implements Runnable {
    private final Socket socket;
    private static final String boundary = "CameraStreamBoundary";
    private static final String NO_CACHE = "Cache-Control: no-store, no-cache, must-revalidate, max-age=0\r\n" +
            "Pragma: no-cache\r\nExpires: 0\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n";

    public MjpegSocket(Socket socket) {
        this.socket = socket;
    }

    private static String server() {
        return "Server: CameraStream/" + BuildConfig.VERSION_NAME + "\r\n";
    }

    @Override
    public void run() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        String path = "/stream";
        try {
            socket.setSoTimeout(5000);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()), 2048);
            String line = in.readLine();
            if (line != null) {
                String[] parts = line.split(" ");
                if (parts.length > 1) path = parts[1];
                // read (and ignore) the headers
                String h;
                int n = 0;
                while ((h = in.readLine()) != null && h.length() > 0 && n++ < 100) { }
            }
            socket.setSoTimeout(0);
        } catch (Exception e) {
            // no request line: old clients that just connect still get the stream
        }
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        path = path.toLowerCase();

        try {
            OutputStream out = socket.getOutputStream();
            if (path.equals("/snapshot.jpg") || path.equals("/snapshot") || path.equals("/shot.jpg") || path.equals("/jpg") || path.equals("/photo.jpg")) {
                snapshot(out);
            } else if (path.equals("/") || path.equals("/index.html")) {
                page(out);
            } else if (path.equals("/status") || path.equals("/status.json")) {
                status(out);
            } else if (path.equals("/favicon.ico")) {
                out.write(("HTTP/1.0 404 Not Found\r\n" + server() + "Connection: close\r\n\r\n").getBytes());
            } else {
                stream(out);
            }
            out.flush();
        } catch (Exception e) {
            // visitor left
        } finally {
            try { socket.close(); } catch (Exception e) { }
        }
    }

    private void snapshot(OutputStream out) throws Exception {
        long t = MainActivity.getFrameTime();
        // a frame older than a second: ask the camera for a new one
        byte[] frame = System.currentTimeMillis() - t < 1000 ? MainActivity.getJpegFrame() : MainActivity.waitForFrame(t, 2500);
        if (frame == null) {
            byte[] msg = "No picture yet: is the Camera Stream app open on the phone?".getBytes();
            out.write(("HTTP/1.0 503 Service Unavailable\r\n" + server() + NO_CACHE +
                    "Content-Type: text/plain\r\nContent-Length: " + msg.length + "\r\n\r\n").getBytes());
            out.write(msg);
            return;
        }
        out.write(("HTTP/1.0 200 OK\r\n" + server() + NO_CACHE +
                "Content-Type: image/jpeg\r\nContent-Length: " + frame.length + "\r\n\r\n").getBytes());
        out.write(frame);
    }

    private void stream(OutputStream out) throws Exception {
        out.write(("HTTP/1.0 200 OK\r\n" + server() + NO_CACHE +
                "Content-Type: multipart/x-mixed-replace; boundary=" + boundary + "\r\n\r\n" +
                "--" + boundary + "\r\n").getBytes());
        out.flush();
        MjpegServer.clientIn();
        try {
            long sent = 0;
            while (true) {
                long t = MainActivity.getFrameTime();
                byte[] frame = t > sent ? MainActivity.getJpegFrame() : MainActivity.waitForFrame(sent, 5000);
                long now = MainActivity.getFrameTime();
                if (frame == null || now <= sent) {
                    continue;   // no new frame yet (camera busy or app in the background)
                }
                sent = now;
                out.write(("Content-Type: image/jpeg\r\nContent-Length: " + frame.length + "\r\n\r\n").getBytes());
                out.write(frame);
                out.write(("\r\n--" + boundary + "\r\n").getBytes());
                out.flush();
            }
        } finally {
            MjpegServer.clientOut();
        }
    }

    private void page(OutputStream out) throws Exception {
        String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
                "<title>Camera Stream</title><style>body{margin:0;background:#0b1220;color:#ddd;font:15px sans-serif;text-align:center}" +
                "img{max-width:100%;max-height:85vh;display:block;margin:0 auto;background:#000}a{color:#f5a623}p{margin:10px}</style></head><body>" +
                "<img src=\"/stream\" alt=\"Live camera\">" +
                "<p>Live: <a href=\"/stream\">/stream</a> &middot; Picture: <a href=\"/snapshot.jpg\">/snapshot.jpg</a></p>" +
                "<p style=\"opacity:.7\">Camera Stream " + BuildConfig.VERSION_NAME + " &middot; an old phone as camera, no cloud</p>" +
                "<p>Watch it in our free app: <a href=\"https://ldijkman.github.io/Tasmota-android-test/\" target=\"_blank\" rel=\"noopener\">Shelly &amp; Tasmota Scan &amp; Control</a>" +
                " &middot; <a href=\"https://github.com/ldijkman/camerastream\" target=\"_blank\" rel=\"noopener\">Camera Stream on GitHub</a></p></body></html>";
        byte[] b = html.getBytes("UTF-8");
        out.write(("HTTP/1.0 200 OK\r\n" + server() + NO_CACHE +
                "Content-Type: text/html; charset=utf-8\r\nContent-Length: " + b.length + "\r\n\r\n").getBytes());
        out.write(b);
    }

    private void status(OutputStream out) throws Exception {
        String json = "{\"name\":\"Camera Stream\",\"version\":\"" + BuildConfig.VERSION_NAME + "\"," +
                "\"stream\":\"/stream\",\"snapshot\":\"/snapshot.jpg\",\"clients\":" + MjpegServer.getClients() + "}";
        byte[] b = json.getBytes("UTF-8");
        out.write(("HTTP/1.0 200 OK\r\n" + server() + NO_CACHE +
                "Content-Type: application/json\r\nContent-Length: " + b.length + "\r\n\r\n").getBytes());
        out.write(b);
    }
}
