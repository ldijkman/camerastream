package com.arkconcepts.cameraserve;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.util.Size;
import android.view.Surface;
import android.view.SurfaceHolder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 2.30: Android's newer camera system (Android 5+), only used for picture sizes the old one does not offer:
 * on newer phones the old one often stops at 640x480. Gives the same NV21 pictures as the old preview callback,
 * so rotation, time stamp and JPEG stay the same code.
 * Only touch this class when Build.VERSION.SDK_INT >= 21.
 */
@TargetApi(21)
final class Cam2 {
    private static final String TAG = "Cam2";

    interface Frames {
        /** Somebody is watching (or just asked for a picture) and it is time for the next one. */
        boolean wanted();
        /** One picture (camera thread). The array is used again for the next one. */
        void frame(byte[] nv21, int w, int h);
        /** Did not start or stopped by itself (any thread). lost = another app took the camera. */
        void stopped(boolean lost, String why);
    }

    private static Handler bg;   // one camera thread for as long as the app runs
    private final Frames frames;
    private int gen = 0;         // goes up at every open / close: answers for an older one are ignored
    private String key;          // what is open (or opening): "cam widthxheight"
    private CameraDevice device;
    private CameraCaptureSession session;
    private ImageReader reader;

    Cam2(Frames f) {
        frames = f;
        if (bg == null) {
            HandlerThread t = new HandlerThread("cam2");
            t.start();
            bg = new Handler(t.getLooper());
        }
    }

    /** The old camera numbers (0, 1, 2...) as a camera id of the new system: same number if it looks the same way. */
    private static String idOf(CameraManager m, int cam) throws CameraAccessException {
        String[] ids = m.getCameraIdList();
        android.hardware.Camera.CameraInfo ci = new android.hardware.Camera.CameraInfo();
        android.hardware.Camera.getCameraInfo(cam, ci);
        int want = ci.facing == android.hardware.Camera.CameraInfo.CAMERA_FACING_FRONT
                ? CameraCharacteristics.LENS_FACING_FRONT : CameraCharacteristics.LENS_FACING_BACK;
        for (String id : ids) if (id.equals(String.valueOf(cam)) && facing(m, id) == want) return id;
        for (String id : ids) if (facing(m, id) == want) return id;
        return null;
    }

    private static int facing(CameraManager m, String id) throws CameraAccessException {
        Integer f = m.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
        return f == null ? -1 : f;
    }

    /** Sizes this camera can give as live picture and on the screen, up to Full HD; empty when unknown. */
    static List<int[]> sizes(Context c, int cam) {
        List<int[]> out = new ArrayList<int[]>();
        try {
            CameraManager m = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
            String id = idOf(m, cam);
            if (id == null) return out;
            StreamConfigurationMap map = m.getCameraCharacteristics(id).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map == null) return out;
            Size[] yuv = map.getOutputSizes(ImageFormat.YUV_420_888), scr = map.getOutputSizes(SurfaceHolder.class);
            if (yuv == null || scr == null) return out;
            List<Size> onScreen = Arrays.asList(scr);
            for (Size s : yuv)
                if (s.getWidth() <= 1920 && s.getHeight() <= 1080 && onScreen.contains(s))
                    out.add(new int[]{s.getWidth(), s.getHeight()});
        } catch (Throwable e) {
            Log.w(TAG, "sizes", e);
        }
        return out;
    }

    synchronized boolean isOpen(int cam, int w, int h) {
        return (cam + " " + w + "x" + h).equals(key);
    }

    synchronized boolean isOpen() {
        return key != null;
    }

    @SuppressLint("MissingPermission")   // MainActivity only comes here with the camera permission
    synchronized void open(Context c, int cam, final int w, final int h, final Surface screen) {
        close();
        final int g = ++gen;
        key = cam + " " + w + "x" + h;
        try {
            final CameraManager m = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
            final String id = idOf(m, cam);
            if (id == null) throw new IllegalStateException("camera not found");
            final ImageReader r = ImageReader.newInstance(w, h, ImageFormat.YUV_420_888, 3);
            reader = r;
            r.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
                private byte[] nv21;

                @Override
                public void onImageAvailable(ImageReader rd) {
                    Image img = null;
                    try {
                        img = rd.acquireLatestImage();
                        if (img == null) return;
                        if (!mine(g) || !frames.wanted()) return;
                        if (nv21 == null) nv21 = new byte[w * h * 3 / 2];
                        Image.Plane[] p = img.getPlanes();
                        Yuv.toNv21(p[0].getBuffer(), p[0].getRowStride(), p[1].getBuffer(), p[2].getBuffer(),
                                p[1].getRowStride(), p[1].getPixelStride(), w, h, nv21);
                        img.close();
                        img = null;
                        frames.frame(nv21, w, h);
                    } catch (Throwable e) {
                        Log.w(TAG, "frame", e);
                    } finally {
                        if (img != null) img.close();
                    }
                }
            }, bg);

            m.openCamera(id, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice d) {
                    synchronized (Cam2.this) {
                        if (g != gen) {   // closed again while it was opening
                            d.close();
                            return;
                        }
                        device = d;
                        try {
                            start(d, g, m.getCameraCharacteristics(id), screen, r.getSurface());
                            return;
                        } catch (Throwable e) {
                            Log.w(TAG, "start", e);
                        }
                    }
                    stop(g, false, "did not start");
                }

                @Override
                public void onDisconnected(CameraDevice d) {
                    d.close();
                    stop(g, true, "another app uses the camera");
                }

                @Override
                public void onError(CameraDevice d, int error) {
                    d.close();
                    stop(g, error == ERROR_CAMERA_IN_USE || error == ERROR_MAX_CAMERAS_IN_USE, "camera error " + error);
                }
            }, bg);
        } catch (Throwable e) {
            Log.w(TAG, "open", e);
            close();
            boolean busy = e instanceof CameraAccessException
                    && ((CameraAccessException) e).getReason() != CameraAccessException.CAMERA_ERROR;
            frames.stopped(busy, String.valueOf(e.getMessage()));
        }
    }

    private void start(final CameraDevice d, final int g, final CameraCharacteristics ch, final Surface screen, final Surface pics)
            throws CameraAccessException {
        d.createCaptureSession(Arrays.asList(screen, pics), new CameraCaptureSession.StateCallback() {
            @Override
            public void onConfigured(CameraCaptureSession s) {
                synchronized (Cam2.this) {
                    if (g != gen) return;   // the device is closed already, and the session with it
                    session = s;
                    try {
                        CaptureRequest.Builder b = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        b.addTarget(screen);
                        b.addTarget(pics);
                        int[] af = ch.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
                        if (af != null) for (int a : af)
                            if (a == CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                                b.set(CaptureRequest.CONTROL_AF_MODE, a);
                        s.setRepeatingRequest(b.build(), null, bg);
                        return;
                    } catch (Throwable e) {
                        Log.w(TAG, "repeat", e);
                    }
                }
                stop(g, false, "did not start");
            }

            @Override
            public void onConfigureFailed(CameraCaptureSession s) {
                stop(g, false, "size not possible");
            }
        }, bg);
    }

    private synchronized boolean mine(int g) {
        return g == gen;
    }

    private void stop(int g, boolean lost, String why) {
        synchronized (this) {
            if (g != gen) return;
            close();
        }
        frames.stopped(lost, why);
    }

    synchronized void close() {
        gen++;
        key = null;
        try {
            if (session != null) session.close();
        } catch (Throwable e) {
            Log.w(TAG, "close", e);
        }
        session = null;
        try {
            if (device != null) device.close();
        } catch (Throwable e) {
            Log.w(TAG, "close", e);
        }
        device = null;
        final ImageReader r = reader;
        reader = null;
        // on the camera thread, so never in the middle of a picture
        if (r != null) bg.post(new Runnable() {
            @Override
            public void run() {
                r.close();
            }
        });
    }
}
