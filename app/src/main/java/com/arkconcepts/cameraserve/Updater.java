package com.arkconcepts.cameraserve;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Settings › Check for updates: asks GitHub for the latest release of ldijkman/camerastream,
 * compares its versionCode, downloads CameraStream.apk and opens the Android installer.
 * Only that repository, only an APK with our own package name (Android itself checks the signing key).
 */
public class Updater {

    static final String MIME = "application/vnd.android.package-archive";
    private static final String API = "https://api.github.com/repos/ldijkman/camerastream/releases/latest";
    private static final String PREFIX = "https://github.com/ldijkman/camerastream/releases/download/";
    private static final String PAGE = "https://github.com/ldijkman/camerastream/releases/latest";
    private static final int MAX = 4 * 1024 * 1024;

    static File apkFile(Context c) {
        return new File(c.getFilesDir(), "update.apk");
    }

    static int myCode(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    static String myName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    public static void check(final Activity a) {
        final Handler ui = new Handler(Looper.getMainLooper());
        final ProgressDialog pd = ProgressDialog.show(a, null, "Asking GitHub for the newest version…", true, true);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject r = new JSONObject(new String(get(API, 512 * 1024), "UTF-8"));
                    Matcher m = Pattern.compile("versionCode:\\s*(\\d+)").matcher(r.optString("body"));
                    final int code = m.find() ? Integer.parseInt(m.group(1)) : 0;
                    final String name = r.optString("name", r.optString("tag_name"));
                    String url = null;
                    long size = 0;
                    JSONArray as = r.optJSONArray("assets");
                    for (int i = 0; as != null && i < as.length(); i++) {
                        JSONObject x = as.getJSONObject(i);
                        if (x.optString("name").endsWith(".apk")) {
                            url = x.optString("browser_download_url");
                            size = x.optLong("size");
                            break;
                        }
                    }
                    final String apk = url;
                    final long kb = (size + 1023) / 1024;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            if (a.isFinishing()) return;
                            if (code <= myCode(a) || apk == null || !apk.startsWith(PREFIX)) {
                                say(a, "No update", "You have the newest version (" + myName(a) + ").");
                                return;
                            }
                            new AlertDialog.Builder(a)
                                    .setTitle("Update available")
                                    .setMessage(name + " (" + kb + " KB) is ready on GitHub. You have " + myName(a) + ".\n\nDownload and install it now? Your settings stay.")
                                    .setPositiveButton("Install", new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface d, int w) {
                                            download(a, apk);
                                        }
                                    })
                                    .setNegativeButton("Later", null)
                                    .show();
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            if (!a.isFinishing()) noGitHub(a, e);
                        }
                    });
                }
            }
        }).start();
    }

    private static void download(final Activity a, final String url) {
        final Handler ui = new Handler(Looper.getMainLooper());
        final ProgressDialog pd = ProgressDialog.show(a, null, "Downloading the update…", true, false);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    byte[] b = get(url, MAX);
                    File f = apkFile(a);
                    f.delete();
                    OutputStream out;
                    if (Build.VERSION.SDK_INT < 24) {
                        // old Android: the installer reads the file itself, so it must be readable for it
                        //noinspection deprecation
                        out = a.openFileOutput(f.getName(), Context.MODE_WORLD_READABLE);
                    } else {
                        out = new FileOutputStream(f);
                    }
                    try {
                        out.write(b);
                    } finally {
                        out.close();
                    }
                    final boolean ok = ownApk(a, f);
                    if (!ok) f.delete();
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            if (a.isFinishing()) return;
                            if (ok) install(a);
                            else say(a, "Update stopped", "The download is not Camera Stream. Nothing was installed.");
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            if (!a.isFinishing()) noGitHub(a, e);
                        }
                    });
                }
            }
        }).start();
    }

    private static void install(Activity a) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            if (Build.VERSION.SDK_INT >= 24) {
                i.setDataAndType(ApkProvider.uri(a), MIME);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                i.setDataAndType(Uri.fromFile(apkFile(a)), MIME);
            }
            a.startActivity(i);
        } catch (Exception e) {
            say(a, "Could not start the installer", String.valueOf(e.getMessage()));
        }
    }

    /** Same package name as this app; same signing key when Android tells us (the installer checks it anyway). */
    @SuppressWarnings("deprecation")
    private static boolean ownApk(Context c, File f) {
        try {
            PackageManager pm = c.getPackageManager();
            PackageInfo p = pm.getPackageArchiveInfo(f.getPath(), PackageManager.GET_SIGNATURES);
            if (p == null || !c.getPackageName().equals(p.packageName)) return false;
            if (p.signatures == null || p.signatures.length == 0) return true;
            Signature[] mine = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES).signatures;
            for (Signature s : p.signatures)
                for (Signature t : mine)
                    if (Arrays.equals(s.toByteArray(), t.toByteArray())) return true;
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    private static void noGitHub(final Activity a, Exception e) {
        String why = e instanceof javax.net.ssl.SSLException || e instanceof java.security.GeneralSecurityException
                ? "This phone is probably too old for GitHub's secure connection."
                : "No answer from GitHub. Is the phone on Wi-Fi with internet?";
        new AlertDialog.Builder(a)
                .setTitle("Can't reach GitHub")
                .setMessage(why + "\n\nAnother way: download CameraStream.apk on a PC or newer phone, copy it to this phone and tap it.\n\n" + PAGE)
                .setPositiveButton("Open the page", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        try {
                            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PAGE)));
                        } catch (Exception ignored) {
                        }
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private static void say(Activity a, String title, String msg) {
        new AlertDialog.Builder(a).setTitle(title).setMessage(msg).setPositiveButton("OK", null).show();
    }

    /** GET over https only, follows redirects (GitHub sends the APK from another host), max bytes. */
    private static byte[] get(String url, int max) throws IOException {
        for (int hop = 0; hop < 5; hop++) {
            if (!url.startsWith("https://")) throw new IOException("not https");
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            if (c instanceof HttpsURLConnection && Build.VERSION.SDK_INT >= 16 && Build.VERSION.SDK_INT < 21)
                ((HttpsURLConnection) c).setSSLSocketFactory(Tls12.get());
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "CameraStream-updater");
            c.setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream");
            int st = c.getResponseCode();
            if (st >= 300 && st < 400) {
                url = c.getHeaderField("Location");
                c.disconnect();
                if (url == null) throw new IOException("redirect without address");
                continue;
            }
            if (st != 200) throw new IOException("HTTP " + st);
            InputStream in = c.getInputStream();
            try {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                    if (bo.size() > max) throw new IOException("too big");
                }
                return bo.toByteArray();
            } finally {
                in.close();
                c.disconnect();
            }
        }
        throw new IOException("too many redirects");
    }

    /** Android 4.1–4.4 can do TLS 1.2 but does not switch it on: GitHub needs it. */
    private static class Tls12 extends SSLSocketFactory {
        private static SSLSocketFactory one;
        private final SSLSocketFactory d;

        static synchronized SSLSocketFactory get() {
            if (one == null) {
                try {
                    SSLContext ctx = SSLContext.getInstance("TLS");
                    ctx.init(null, null, null);
                    one = new Tls12(ctx.getSocketFactory());
                } catch (Exception e) {
                    one = (SSLSocketFactory) SSLSocketFactory.getDefault();
                }
            }
            return one;
        }

        Tls12(SSLSocketFactory d) {
            this.d = d;
        }

        private Socket on(Socket s) {
            if (s instanceof SSLSocket) {
                SSLSocket ss = (SSLSocket) s;
                java.util.List<String> want = new java.util.ArrayList<String>();
                for (String p : ss.getSupportedProtocols())
                    if (p.equals("TLSv1.2") || p.equals("TLSv1.1") || p.equals("TLSv1")) want.add(p);
                if (!want.isEmpty()) ss.setEnabledProtocols(want.toArray(new String[0]));
            }
            return s;
        }

        @Override
        public String[] getDefaultCipherSuites() {
            return d.getDefaultCipherSuites();
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return d.getSupportedCipherSuites();
        }

        @Override
        public Socket createSocket(Socket s, String h, int p, boolean ac) throws IOException {
            return on(d.createSocket(s, h, p, ac));
        }

        @Override
        public Socket createSocket(String h, int p) throws IOException {
            return on(d.createSocket(h, p));
        }

        @Override
        public Socket createSocket(String h, int p, InetAddress la, int lp) throws IOException {
            return on(d.createSocket(h, p, la, lp));
        }

        @Override
        public Socket createSocket(InetAddress h, int p) throws IOException {
            return on(d.createSocket(h, p));
        }

        @Override
        public Socket createSocket(InetAddress h, int p, InetAddress la, int lp) throws IOException {
            return on(d.createSocket(h, p, la, lp));
        }
    }
}
