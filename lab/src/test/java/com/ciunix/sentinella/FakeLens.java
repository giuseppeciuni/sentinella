package com.ciunix.sentinella;

import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.impl.CameraCaptureSessionImpl;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.Looper;
import android.util.Range;
import android.util.Rational;
import android.util.Size;
import android.util.SizeF;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Executor;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowCameraCharacteristics;
import org.robolectric.shadows.ShadowCameraManager;
import org.robolectric.shadows.ShadowImageReader;
import org.robolectric.shadows.ShadowTotalCaptureResult;
import org.robolectric.shadows.StreamConfigurationMapBuilder;

/** Una fotocamera finta che registra ogni richiesta e risponde quando vuole il test. */
class FakeLens {
    /** Tutto ciò che è stato chiesto alla fotocamera, in ordine. */
    static final List<String> LOG = Collections.synchronizedList(new ArrayList<String>());
    static final Map<Object, Map<String, Object>> BUILT = Collections.synchronizedMap(new IdentityHashMap<Object, Map<String, Object>>());
    static final List<CameraManager.AvailabilityCallback> WATCHES = Collections.synchronizedList(new ArrayList<CameraManager.AvailabilityCallback>());
    static final ArrayDeque<Image> IMAGES = new ArrayDeque<Image>();
    static final List<Runnable> HELD = Collections.synchronizedList(new ArrayList<Runnable>());
    static volatile boolean hold;
    static volatile CameraAccessException refuse;
    static volatile CameraCaptureSession session;
    static volatile CaptureRequest repeating, once;
    static volatile CameraCaptureSession.CaptureCallback repeatingCallback, onceCallback;
    static volatile CameraDevice.StateCallback owner;
    static volatile CameraDevice device;

    static void reset() {
        LOG.clear(); BUILT.clear(); WATCHES.clear(); IMAGES.clear(); HELD.clear();
        hold = false; refuse = null; session = null; repeating = null; once = null; owner = null; device = null;
    }

    static CameraCharacteristics facts(boolean torch) {
        CameraCharacteristics facts = ShadowCameraCharacteristics.newCameraCharacteristics();
        ShadowCameraCharacteristics s = Shadow.extract(facts);
        StreamConfigurationMapBuilder map = StreamConfigurationMapBuilder.newBuilder();
        for (Size size : new Size[] {new Size(4000, 3000), new Size(3264, 2448), new Size(1920, 1440), new Size(1920, 1080), new Size(1440, 1080), new Size(640, 480)}) {
            map.addOutputSize(ImageFormat.YUV_420_888, size).addOutputSize(0x21, size);   // JPEG, nel formato interno (BLOB)
            if (size.getWidth() <= 1920) map.addOutputSize(size);
        }
        s.set(CameraCharacteristics.LENS_FACING, CameraCharacteristics.LENS_FACING_BACK);
        s.set(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP, map.build());
        s.set(CameraCharacteristics.FLASH_INFO_AVAILABLE, torch);
        s.set(CameraCharacteristics.SENSOR_ORIENTATION, 90);
        s.set(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE, new Rect(0, 0, 4000, 3000));
        s.set(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE, new Size(4000, 3000));
        s.set(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE, new SizeF(5.64f, 4.23f));
        s.set(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS, new float[] {4.2f});
        s.set(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES, new Range[] {Range.create(15, 30), Range.create(30, 30), Range.create(60, 60)});
        s.set(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE, Range.create(-12, 12));
        s.set(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP, new Rational(1, 6));
        s.set(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES, new int[] {0, 1, 2, 3, 4});
        s.set(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE, 10f);
        s.set(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION, 1);
        s.set(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE, true);
        s.set(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE, true);
        s.set(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM, 8f);
        return facts;
    }

    static void plug(boolean torch) {
        CameraManager manager = (CameraManager) RuntimeEnvironment.getApplication().getSystemService("camera");
        ((ShadowCameraManager) Shadow.extract(manager)).addCamera("0", facts(torch));
    }

    // -------------------------------------------------------------- tempo e thread

    static Looper looper(LensCamera camera) { return camera.camera.getLooper(); }

    /** Lascia lavorare i due thread finché non hanno più nulla da fare adesso. */
    static void settle(LensCamera camera) {
        for (int i = 0; i < 6; i++) {
            try {
                if (looper(camera).getThread().isAlive()) Shadows.shadowOf(looper(camera)).idle();
            } catch (IllegalStateException quitting) {
                // Il thread della fotocamera se ne sta andando: è ciò che si voleva
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }

    static void pass(LensCamera camera, long ms) {
        Shadows.shadowOf(looper(camera)).idleFor(Duration.ofMillis(ms));
        settle(camera);
    }

    static void onCamera(final LensCamera camera, Runnable work) { camera.camera.post(work); settle(camera); }

    /** Consegna le risposte trattenute. */
    static void answer(LensCamera camera) {
        hold = false;
        List<Runnable> now = new ArrayList<Runnable>(HELD); HELD.clear();
        for (Runnable r : now) r.run();
        settle(camera);
    }

    static List<String> drain() { List<String> all = new ArrayList<String>(LOG); LOG.clear(); return all; }

    static void result(final LensCamera camera, final boolean of, Object... pairs) {
        final TotalCaptureResult result = ShadowTotalCaptureResult.newTotalCaptureResult();
        ShadowTotalCaptureResult s = Shadow.extract(result);
        for (int i = 0; i < pairs.length; i += 2) put(s, pairs[i], pairs[i + 1]);
        final CaptureRequest request = of ? repeating : once;
        final CameraCaptureSession.CaptureCallback callback = of ? repeatingCallback : onceCallback;
        onCamera(camera, () -> callback.onCaptureCompleted(session, request, result));
    }

    @SuppressWarnings("unchecked")
    private static void put(ShadowTotalCaptureResult s, Object key, Object value) { s.set((CaptureResult.Key<Object>) key, value); }

    // -------------------------------------------------------------- immagini

    static class FakeImage extends Image {
        final ByteBuffer data; final int stride, width, height; final long time; boolean closed;
        FakeImage(byte[] bytes, int stride, int width, int height, long time) {
            data = ByteBuffer.allocateDirect(bytes.length); data.put(bytes); data.rewind();
            this.stride = stride; this.width = width; this.height = height; this.time = time;
        }
        @Override public int getFormat() { return 0; }
        @Override public int getWidth() { return width; }
        @Override public int getHeight() { return height; }
        @Override public long getTimestamp() { return time; }
        @Override public int getTransform() { return 0; }
        @Override public int getScalingMode() { return 0; }
        @Override public android.hardware.HardwareBuffer getHardwareBuffer() { return null; }
        @Override public Plane[] getPlanes() {
            return new Plane[] {new Plane() {
                @Override public int getRowStride() { return stride; }
                @Override public int getPixelStride() { return 1; }
                @Override public ByteBuffer getBuffer() { return data; }
            }};
        }
        @Override public void close() { closed = true; }
    }

    // -------------------------------------------------------------- sagome

    static String describe(CaptureRequest request) {
        Map<String, Object> v = BUILT.get(request);
        StringBuilder t = new StringBuilder();
        Object flash = v.get("android.flash.mode");
        t.append(Integer.valueOf(2).equals(flash) ? "ON" : "off");
        if (Boolean.TRUE.equals(v.get("android.control.aeLock"))) t.append(" ae");
        if (Boolean.TRUE.equals(v.get("android.control.awbLock"))) t.append(" awb");
        Object trigger = v.get("android.control.afTrigger");
        if (Integer.valueOf(1).equals(trigger)) t.append(" START");
        if (Integer.valueOf(2).equals(trigger)) t.append(" CANCEL");
        return t.toString();
    }

    @Implements(CaptureRequest.Builder.class)
    public static class Builder {
        private final Map<String, Object> values = new TreeMap<String, Object>();
        private final List<Surface> targets = new ArrayList<Surface>();
        @Implementation protected void addTarget(Surface surface) { targets.add(surface); }
        @Implementation protected <T> void set(CaptureRequest.Key<T> key, T value) { values.put(key.getName(), value); }
        @Implementation protected CaptureRequest build() {
            CaptureRequest request = Shadow.newInstanceOf(CaptureRequest.class);
            Map<String, Object> copy = new TreeMap<String, Object>(values); copy.put("targets", new ArrayList<Surface>(targets));
            BUILT.put(request, copy);
            return request;
        }
    }

    @Implements(CaptureRequest.class)
    public static class Request {
        @RealObject private CaptureRequest real;
        @SuppressWarnings("unchecked")
        @Implementation protected <T> T get(CaptureRequest.Key<T> key) { return (T) BUILT.get(real).get(key.getName()); }
    }

    @Implements(value = CameraCaptureSessionImpl.class, isInAndroidSdk = false)
    public static class Session {
        @RealObject private CameraCaptureSessionImpl real;
        @Implementation protected int setRepeatingRequest(CaptureRequest request, CameraCaptureSession.CaptureCallback callback, Handler handler) {
            session = real; repeating = request; repeatingCallback = callback; LOG.add("ripeti " + describe(request)); return 1;
        }
        @Implementation protected int capture(CaptureRequest request, CameraCaptureSession.CaptureCallback callback, Handler handler) {
            session = real; once = request; onceCallback = callback;
            LOG.add((BUILT.get(request).containsKey("android.jpeg.orientation") ? "foto " : "una ") + describe(request)); return 1;
        }
        @Implementation protected void close() { if (!byCollector()) LOG.add("chiudi sessione"); }
    }

    @Implements(CameraManager.class)
    public static class Manager extends ShadowCameraManager {
        @Implementation(minSdk = 34, maxSdk = 34)
        protected CameraDevice openCameraDeviceUserAsync(String id, CameraDevice.StateCallback callback, final Executor executor, int uid, int oom, boolean override) {
            LOG.add("apri");
            owner = callback;
            if (refuse != null) {
                // Come Android: prima l'eccezione, poi anche onError
                final CameraAccessException why = refuse; refuse = null;
                final int code = why.getReason() == CameraAccessException.CAMERA_DISABLED ? 3 : 1;
                final CameraDevice dead = super.openCameraDeviceUserAsync(id, new CameraDevice.StateCallback() {
                    @Override public void onOpened(CameraDevice d) { }
                    @Override public void onDisconnected(CameraDevice d) { }
                    @Override public void onError(CameraDevice d, int e) { }
                }, executor, uid, oom, override);
                executor.execute(() -> callback.onError(dead, code));
                throw sneaky(why);
            }
            Executor slow = r -> { if (hold) HELD.add(() -> executor.execute(r)); else executor.execute(r); };
            device = super.openCameraDeviceUserAsync(id, callback, slow, uid, oom, override);
            return device;
        }
        @Implementation protected void registerAvailabilityCallback(CameraManager.AvailabilityCallback callback, Handler handler) { WATCHES.add(callback); }
        @Implementation protected void unregisterAvailabilityCallback(CameraManager.AvailabilityCallback callback) { WATCHES.remove(callback); }
    }

    /**
     * Lettori e sessioni che nessuno usa più li chiude il garbage collector, quando vuole lui e
     * anche se erano già chiusi: non è l'app, e nel registro di un altro test non deve finire.
     */
    static boolean byCollector() { return Thread.currentThread().getName().startsWith("Finalizer"); }

    @SuppressWarnings("unchecked")
    static <T extends Throwable> RuntimeException sneaky(Throwable t) throws T { throw (T) t; }

    /** Il lettore dà le immagini messe in fila dal test, e dice quando viene chiuso. */
    @Implements(ImageReader.class)
    public static class Reader extends ShadowImageReader {
        @Implementation protected Image acquireNextImage() { return IMAGES.poll(); }
        @Implementation protected Image acquireLatestImage() { Image last = null; while (!IMAGES.isEmpty()) { if (last != null) last.close(); last = IMAGES.poll(); } return last; }
        @Implementation protected void close() { if (!byCollector()) LOG.add("chiudi lettore"); }
    }
}
