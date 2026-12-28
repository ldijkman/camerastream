package com.arkconcepts.cameraserve;

import java.io.BufferedInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;

/**
 * One visitor. Addresses:
 *   /stream (also /video, /mjpeg, anything else)  live MJPEG stream
 *   /snapshot.jpg (also /snapshot, /shot.jpg)       one picture
 *   /                                               a small page with the live picture
 *   /status                                         JSON for apps
 *   /audio.wav (also /audio, /sound.wav)            2.16: live sound, when Sound is ON on the phone
 *   POST /lullaby?song=-1&min=30&vol=0 (or ?stop)   2.34: lullaby on this phone's speaker (song -1 = all);
 *        2.37: &loud=1..100 instead of vol, &sound=0 organ / 1 music box (2.38: 2 flute, 3 humming, 4 harp, 5 soft strings); only ?loud=N = the slider while it plays
 *   POST /talk                                      2.28: talk back from the Watch screen (plays on this phone's speaker)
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
        String path = "/stream", method = "GET";
        int rate = 16000;
        InputStream in = null;
        try {
            socket.setSoTimeout(5000);
            in = new BufferedInputStream(socket.getInputStream(), 2048);
            String line = line(in);
            if (line != null) {
                String[] parts = line.split(" ");
                method = parts[0];
                if (parts.length > 1) path = parts[1];
                // the headers: only X-Rate is used (2.28 talk back); the body (sound) stays in 'in'
                String h;
                int n = 0;
                while ((h = line(in)) != null && h.length() > 0 && n++ < 100) {
                    if (h.toLowerCase().startsWith("x-rate:")) try { rate = Integer.parseInt(h.substring(7).trim()); } catch (Exception e) { }
                }
            }
            socket.setSoTimeout(0);
        } catch (Exception e) {
            // no request line: old clients that just connect still get the stream
        }
        int q = path.indexOf('?');
        String query = q >= 0 ? path.substring(q + 1) : "";
        if (q >= 0) path = path.substring(0, q);
        path = path.toLowerCase();

        try {
            OutputStream out = socket.getOutputStream();
            if (path.equals("/talk")) {
                talk(out, in, method, rate);
            } else if (path.equals("/lullaby")) {
                lullaby(out, method, query);
            } else if (path.equals("/snapshot.jpg") || path.equals("/snapshot") || path.equals("/shot.jpg") || path.equals("/jpg") || path.equals("/photo.jpg")) {
                snapshot(out);
            } else if (path.equals("/") || path.equals("/index.html")) {
                page(out);
            } else if (path.equals("/status") || path.equals("/status.json")) {
                status(out);
            } else if (path.equals("/audio.wav") || path.equals("/audio") || path.equals("/sound.wav")) {
                audio(out);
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

    /** One header line (bytes up to \n), without the \r\n. Read byte by byte so the body stays in the stream. */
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

    // 2.28: talk back. Body = plain 16-bit mono sound until the talker lets go. Settings › Talk back can switch it off.
    private void talk(OutputStream out, InputStream in, String method, int rate) throws Exception {
        String why = null;
        if (!"POST".equals(method)) why = "Use POST";
        else if (in == null) why = "No sound";
        else if (!talkAllowed()) why = "Talk back is off on the camera phone (Settings \u203A Sound and talk)";
        if (why == null) {
            socket.setSoTimeout(10000);   // a talker that goes quiet for 10 s is gone
            if (Speaker.play(in, rate, you())) {
                out.write(("HTTP/1.0 200 OK\r\n" + server() + NO_CACHE + "Content-Length: 0\r\n\r\n").getBytes());
                return;
            }
            why = "Someone else is talking";
        }
        byte[] msg = why.getBytes("UTF-8");
        out.write(("HTTP/1.0 409 Conflict\r\n" + server() + NO_CACHE +
                "Content-Type: text/plain; charset=utf-8\r\nContent-Length: " + msg.length + "\r\n\r\n").getBytes());
        out.write(msg);
    }

    // 2.34: start, change or stop the music box. The same switch as Talk back: both use this phone's speaker.
    private void lullaby(OutputStream out, String method, String query) throws Exception {
        String why = null;
        if (!"POST".equals(method)) why = "Use POST";
        else if (query.startsWith("stop")) Lullaby.stop();
        else if (!talkAllowed()) why = "Talk and lullaby are off on the camera phone (Settings \u203A Sound and talk)";
        else if (!MainActivity.isOpen()) why = "Open the camera screen on the camera phone first";
        else {
            int loud = num(query, "loud", 0);
            if (loud <= 0) loud = Lullaby.OLD[Math.max(0, Math.min(2, num(query, "vol", 0)))];   // Camera Watch before 2.37
            if (query.startsWith("loud=")) Lullaby.setLoud(loud);
            else Lullaby.play(num(query, "song", -1), num(query, "min", 30), loud, num(query, "sound", MusicBox.ORGAN));
        }
        byte[] b = (why == null ? Lullaby.json() : why).getBytes("UTF-8");
        out.write((("HTTP/1.0 " + (why == null ? "200 OK" : "409 Conflict") + "\r\n") + server() + NO_CACHE + "Content-Type: " +
                (why == null ? "application/json" : "text/plain; charset=utf-8") + "\r\nContent-Length: " + b.length + "\r\n\r\n").getBytes());
        out.write(b);
    }

    private static int num(String query, String key, int def) {
        for (String p : query.split("&")) if (p.startsWith(key + "=")) try { return Integer.parseInt(p.substring(key.length() + 1)); } catch (Exception e) { }
        return def;
    }

    static boolean talkAllowed() {
        try {
            android.content.Context c = AndroidApplication.getInstance().getApplicationContext();
            return android.preference.PreferenceManager.getDefaultSharedPreferences(c).getBoolean("talk_ok", true);
        } catch (Exception e) { return true; }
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

    // 2.16: endless WAV (16-bit mono). Browsers, VLC and most players start playing straight away.
    private void audio(OutputStream out) throws Exception {
        if (!Mic.isOn() || Mic.getRate() == 0) {
            // the microphone may just be starting: wait a moment
            for (int i = 0; i < 15 && Mic.isOn() && Mic.getRate() == 0; i++) Thread.sleep(100);
        }
        if (!Mic.isOn() || Mic.getRate() == 0) {
            byte[] msg = ("Sound is off. Switch it on on the camera phone: Sound in the bar at the bottom." +
                    (Mic.getError() != null ? " (" + Mic.getError() + ")" : "")).getBytes("UTF-8");
            out.write(("HTTP/1.0 503 Service Unavailable\r\n" + server() + NO_CACHE +
                    "Content-Type: text/plain; charset=utf-8\r\nContent-Length: " + msg.length + "\r\n\r\n").getBytes());
            out.write(msg);
            return;
        }
        out.write(("HTTP/1.0 200 OK\r\n" + server() + NO_CACHE + "Content-Type: audio/wav\r\n\r\n").getBytes());
        out.write(Mic.wavHeader(Mic.getRate()));
        out.flush();
        Mic.listenerIn();
        try {
            long[] last = {Mic.now()};
            while (true) {
                byte[] b = Mic.next(last);
                if (b == null) break;   // sound switched off
                out.write(b);
                out.flush();
            }
        } finally {
            Mic.listenerOut();
        }
    }

    private void page(OutputStream out) throws Exception {
        String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
                "<title>" + esc(camName()) + " \u00B7 Camera Stream</title><style>body{margin:0;background:#0b1220;color:#ddd;font:15px sans-serif;text-align:center}" +
                "img{max-width:100%;max-height:85vh;display:block;margin:0 auto;background:#000}a{color:#f5a623}p{margin:10px}</style></head><body>" +
                "<h1 style=\"margin:8px 10px 6px;font-size:19px;color:#3ddc84\">" + esc(camName()) + "</h1>" +
                "<img src=\"/stream\" alt=\"Live camera\">" +
                "<p id=\"wf\" style=\"margin:8px 10px 0;font-size:14px\">" + wifiHtml(Wifi.now()) + "</p>" +
                "<p style=\"margin:2px 10px;font-size:14px;opacity:.8\">You: " + esc(you()) + " &middot; " + esc(Wifi.via(socket.getInetAddress())) + "</p>" +
                "<script>function wf(){if(!window.fetch)return;fetch('/status',{cache:'no-store'}).then(function(r){return r.json()}).then(function(j){var w=j.wifi||{},e=document.getElementById('wf');" +
                "if(!w.signal){e.textContent='\uD83D\uDCF6 Camera: not on Wi-Fi';e.style.color='#ff6b6b';return}" +
                "e.textContent='\uD83D\uDCF6 Camera Wi-Fi: '+(w.name?w.name+' \u00B7 ':'')+(w.ghz?w.ghz+' GHz \u00B7 ':'')+'signal '+w.signal;" +
                "e.style.color=w.signal=='weak'?'#ff6b6b':w.signal=='ok'?'#f5a623':'#3ddc84'}).catch(function(){})}setInterval(wf,5000)</script>" +
                (Mic.isOn()
                        ? "<p><button id=\"lsn\" type=\"button\" style=\"font-size:20px;font-weight:bold;padding:12px 26px;border:0;border-radius:26px;background:#3ddc84;color:#062b14;cursor:pointer\">\uD83D\uDD0A Listen</button></p>" +
                          "<script>var on=false,ctx=null,rd=null,nt=0,b=document.getElementById('lsn');function show(){b.textContent=on?'\u23F9 Stop listening':'\uD83D\uDD0A Listen';b.style.background=on?'#ff6b6b':'#3ddc84'}function stop(){on=false;try{if(rd)rd.cancel()}catch(e){}rd=null;try{if(ctx)ctx.close()}catch(e){}ctx=null;show()}function retry(){if(!on)return;stop();start()}function start(){var AC=window.AudioContext||window.webkitAudioContext;if(!AC||!window.fetch||!window.ReadableStream){location.href='/audio.wav';return}on=true;show();ctx=new AC();if(ctx.resume)ctx.resume();nt=0;fetch('/audio.wav?'+Date.now(),{cache:'no-store'}).then(function(r){rd=r.body.getReader();var h=new Uint8Array(0),rate=16000,left=null,hd=true;function pump(){return rd.read().then(function(x){if(!on)return;if(x.done){setTimeout(retry,1500);return}var d=x.value;if(hd){var t=new Uint8Array(h.length+d.length);t.set(h);t.set(d,h.length);h=t;if(h.length<44)return pump();rate=h[24]|h[25]<<8|h[26]<<16|h[27]<<24;d=h.subarray(44);hd=false}if(left){var u=new Uint8Array(left.length+d.length);u.set(left);u.set(d,left.length);d=u;left=null}if(d.length&1){left=new Uint8Array(d.subarray(d.length-1));d=d.subarray(0,d.length-1)}var n=d.length>>1,now=ctx.currentTime;if(n&&nt<=now+1){var buf=ctx.createBuffer(1,n,rate),f=buf.getChannelData(0),v=new DataView(d.buffer,d.byteOffset,d.length);for(var i=0;i<n;i++)f[i]=v.getInt16(2*i,true)/32768;if(nt<now+0.05)nt=now+0.25;var sn=ctx.createBufferSource();sn.buffer=buf;sn.connect(ctx.destination);sn.start(nt);nt+=buf.duration;window.__played=(window.__played||0)+n}return pump()})}return pump()}).catch(function(){if(on)setTimeout(retry,1500)})}b.onclick=function(){if(on)stop();else start()};</script>" +
                          "<p>Sound <span id=\"lv\" style=\"display:inline-block;width:160px;height:12px;background:#333;border-radius:6px;vertical-align:middle;overflow:hidden\">" +
                          "<span id=\"lb\" style=\"display:block;height:100%;width:0;background:#3ddc84\"></span></span> <span id=\"lt\"></span></p>" +
                          "<p style=\"opacity:.7;font-size:13px\">Tap Listen. The sound is a moment behind the picture. Not in the same room: the microphone would hear this speaker (echo).</p>" +
                          "<script>function u(){fetch('/status',{cache:'no-store'}).then(function(r){return r.json()}).then(function(j){" +
                          "var l=j.level<0?0:j.level,b=document.getElementById('lb');b.style.width=l+'%';" +
                          "b.style.background=l>70?'#ff6b6b':l>40?'#f5a623':'#3ddc84';" +
                          "document.getElementById('lt').textContent=j.sound?(l>70?'loud':l>40?'some sound':'quiet'):'sound is off'}).catch(function(){})}" +
                          "u();setInterval(u,1000)</script>"
                        : "<p style=\"opacity:.7\">Sound is off (switch it on on the camera phone: Sound in the bar at the bottom).</p>") +
                "<p>Live: <a href=\"/stream\">/stream</a> &middot; Picture: <a href=\"/snapshot.jpg\">/snapshot.jpg</a>" +
                (Mic.isOn() ? " &middot; Sound: <a href=\"/audio.wav\">/audio.wav</a>" : "") + "</p>" +
                "<p style=\"opacity:.7\">Camera Stream " + BuildConfig.VERSION_NAME + " &middot; an old phone as camera, no cloud</p>" +
                "<p>Watch it in our free app: <a href=\"https://ldijkman.github.io/Tasmota-android-test/\" target=\"_blank\" rel=\"noopener\">Shelly &amp; Tasmota Scan &amp; Control</a>" +
                " &middot; <a href=\"https://github.com/ldijkman/camerastream\" target=\"_blank\" rel=\"noopener\">Camera Stream on GitHub</a></p></body></html>";
        byte[] b = html.getBytes("UTF-8");
        out.write(("HTTP/1.0 200 OK\r\n" + server() + NO_CACHE +
                "Content-Type: text/html; charset=utf-8\r\nContent-Length: " + b.length + "\r\n\r\n").getBytes());
        out.write(b);
    }

    // 2.24: first draw of the camera's Wi-Fi line (the page refreshes it every 5 s from /status)
    private static String wifiHtml(Wifi w) {
        String l = w.line();
        if (l == null) return "<span style=\"color:#ff6b6b\">\uD83D\uDCF6 Camera: not on Wi-Fi</span>";
        String c = "weak".equals(w.signal) ? "#ff6b6b" : "ok".equals(w.signal) ? "#f5a623" : "#3ddc84";
        return "<span style=\"color:" + c + "\">\uD83D\uDCF6 Camera Wi-Fi: " + esc(l) + "</span>";
    }

    // 2.27: Settings › Camera name, empty = the phone model (same as the name in the picture)
    static String camName() {
        try {
            android.content.Context c = AndroidApplication.getInstance().getApplicationContext();
            String n = android.preference.PreferenceManager.getDefaultSharedPreferences(c).getString("cam_name", "");
            if (n != null && n.trim().length() > 0) return n.trim();
        } catch (Exception e) { }
        return android.os.Build.MODEL;
    }

    private String you() {
        return socket.getInetAddress() == null ? "?" : socket.getInetAddress().getHostAddress();
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private void status(OutputStream out) throws Exception {
        Wifi w = Wifi.now();   // 2.24
        String you = socket.getInetAddress() == null ? null : socket.getInetAddress().getHostAddress();
        String json = "{\"name\":\"Camera Stream\",\"camera\":" + Wifi.json(camName()) + ",\"version\":\"" + BuildConfig.VERSION_NAME + "\"," +
                "\"stream\":\"/stream\",\"snapshot\":\"/snapshot.jpg\",\"clients\":" + MjpegServer.getClients() + "," +
                "\"live\":" + MainActivity.isLive() + ",\"sound\":" + Mic.alive() + ",\"audio\":\"/audio.wav\",\"level\":" + Mic.getLevel() + ",\"recent\":" + Mic.recent() + ",\"listeners\":" + Mic.getListeners() +
                ",\"talk\":" + talkAllowed() + ",\"talking\":" + (Speaker.talker() != null) + ",\"lullaby\":" + Lullaby.json() +
                ",\"wifi\":{\"name\":" + Wifi.json(w.name) + ",\"ghz\":" + Wifi.json(w.ghz) + ",\"rssi\":" + w.rssi + ",\"signal\":" + Wifi.json(w.signal) + "}" +
                ",\"you\":" + Wifi.json(you) + ",\"via\":" + Wifi.json(Wifi.via(socket.getInetAddress())) + "}";
        byte[] b = json.getBytes("UTF-8");
        out.write(("HTTP/1.0 200 OK\r\n" + server() + NO_CACHE +
                "Content-Type: application/json\r\nContent-Length: " + b.length + "\r\n\r\n").getBytes());
        out.write(b);
    }
}
