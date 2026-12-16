package com.ciunix.sentinella;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.view.Surface;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** L'ordine delle richieste e delle chiusure, con una fotocamera finta che le registra. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = {FakeLens.Builder.class, FakeLens.Request.class, FakeLens.Session.class, FakeLens.Manager.class, FakeLens.Reader.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LensLife {
    final List<String> told = Collections.synchronizedList(new ArrayList<String>());
    LensCamera camera;
    GlintView view;
    File folder;
    long time = 1000000000L;
    android.media.ImageReader reader;

    final LensCamera.Watcher watcher = new LensCamera.Watcher() {
        public void onLive() { told.add("live"); }
        public void onSight(LensCamera.Sight s) { last = s; }
        public void onPhoto(String name) { told.add("foto " + name.replaceAll("\\d+", "N")); photo = name; }
        public void onPhotoFailed(boolean noRoom) { told.add("foto no " + noRoom); }
        public void onTorchLost() { told.add("torcia persa"); }
        public void onProblem(LensCamera.Problem p) { told.add("problema " + p); }
        public void onFree() { told.add("libera"); }
    };
    LensCamera.Sight last;
    String photo;

    /** Un motore che dice ciò che vuole il test. */
    static class Script extends Glints {
        volatile boolean torch = true, checking = false, visible = true; volatile int added = 0; volatile int again = 0; byte[] seen;
        Script() { super(4, 4, 60, true); }
        @Override public synchronized void add(byte[] luma, long t) { added++; seen = luma.clone(); }
        @Override public synchronized boolean torch() { return torch; }
        @Override public synchronized boolean checking() { return checking; }
        @Override public synchronized boolean visible() { return visible; }
        @Override public synchronized void again() { again++; }
    }

    @Before public void up() throws Exception {
        FakeLens.reset(); FakeLens.plug(true);
        camera = new LensCamera(RuntimeEnvironment.getApplication());
        view = new GlintView(RuntimeEnvironment.getApplication(), new Ui(RuntimeEnvironment.getApplication()));
        folder = new File(RuntimeEnvironment.getApplication().getFilesDir(), "stanze/prova");
        assertNotNull(camera.specs());
    }
    @After public void down() { camera.release(); }

    static void same(String... expected) { assertEquals(Arrays.asList(expected), FakeLens.drain()); }

    Script script(LensSearch search) throws Exception { Script s = new Script(); Fake.set(LensSearch.class, "glints", search, s); return s; }

    void frame(LensSearch search) {
        // Riga più lunga dell'immagine: lo spazio in fondo non deve finire nei grigi
        int w = camera.specs().search.getWidth(), h = camera.specs().search.getHeight(), stride = w + 64;
        byte[] bytes = new byte[stride * (h - 1) + w]; Arrays.fill(bytes, (byte) 99);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x += 97) bytes[y * stride + x] = (byte) (x + y);
        time += 33000000L;
        FakeLens.FakeImage image = new FakeLens.FakeImage(bytes, stride, w, h, time);
        FakeLens.IMAGES.add(image);
        if (search.reader != null) reader = search.reader;            // dopo la chiusura resta quello di prima
        FakeLens.onCamera(camera, () -> search.onImageAvailable(reader));
        assertTrue("immagine restituita", image.closed);
    }

    // ---------------------------------------------------------------- ricerca

    @Test public void richiesteDellaRicerca() throws Exception {
        LensSearch search = camera.search(view, true, watcher); FakeLens.settle(camera);
        same("apri", "ripeti ON");
        Map<String, Object> v = FakeLens.BUILT.get(FakeLens.repeating);
        assertEquals(1, v.get("android.control.aeMode")); assertEquals(4, v.get("android.control.afMode"));
        assertEquals(-12, v.get("android.control.aeExposureCompensation")); assertEquals("[30, 30]", v.get("android.control.aeTargetFpsRange").toString());
        assertEquals(0, v.get("android.control.videoStabilizationMode")); assertEquals(1, ((List<?>) v.get("targets")).size());
        Script glints = script(search);
        frame(search); same();                                         // nulla di cambiato, nulla da mandare
        assertEquals((byte) (97 + 5), glints.seen[5 * 1920 + 97]); assertEquals(1920 * 1440, glints.seen.length);
        glints.checking = true; frame(search); frame(search);
        same("una ON ae awb START", "ripeti ON ae awb");               // il comando al fuoco una volta sola
        FakeLens.pass(camera, 300);
        glints.torch = false; frame(search); same("ripeti off ae awb");
        glints.torch = true; frame(search); same();                    // 300 ms dall'ultima accensione: troppo presto
        FakeLens.pass(camera, 99); same();
        FakeLens.pass(camera, 1); same("ripeti ON ae awb");            // a 400 esatti, da sola
        glints.torch = false; frame(search); glints.torch = true; frame(search); glints.torch = false; frame(search);
        FakeLens.pass(camera, 1000); same("ripeti off ae awb");        // ci ha ripensato: l'accensione in attesa decade
        glints.torch = true; glints.checking = false; frame(search);
        same("una ON CANCEL", "ripeti ON");
        search.again(); FakeLens.settle(camera); assertEquals(1, glints.again);
        assertEquals(Arrays.asList("live"), told);
        camera.stop(); FakeLens.settle(camera); same("chiudi lettore");
    }

    @Test public void fermaMentreSiApreERicomincia() throws Exception {
        FakeLens.hold = true;
        camera.search(view, true, watcher); FakeLens.settle(camera); same("apri");
        android.hardware.camera2.CameraDevice.StateCallback first = FakeLens.owner;
        camera.stop(); camera.stop();
        camera.search(view, false, watcher); FakeLens.settle(camera);
        same();                                                        // la prima non ha ancora risposto: aspetta
        FakeLens.answer(camera);
        same("apri", "ripeti ON");                                     // ricevuta e chiusa la prima, parte la seconda
        assertNotSame(first, FakeLens.owner);
        assertTrue(told.toString(), told.isEmpty());
        camera.stop(); camera.release(); FakeLens.settle(camera);
        Thread.sleep(50);
        assertFalse("il thread se ne va", FakeLens.looper(camera).getThread().isAlive());
    }

    @Test public void presaDaUnAltraAppEPoiRestituita() throws Exception {
        camera.search(view, true, watcher); FakeLens.settle(camera); FakeLens.drain();
        FakeLens.onCamera(camera, () -> FakeLens.owner.onDisconnected(FakeLens.device));
        assertEquals(Arrays.asList("problema BUSY"), told);
        assertEquals(1, FakeLens.WATCHES.size()); android.hardware.camera2.CameraManager.AvailabilityCallback w = FakeLens.WATCHES.get(0);
        FakeLens.onCamera(camera, () -> w.onCameraAvailable("0")); FakeLens.pass(camera, 3000);
        assertEquals("libera prima di essere occupata non conta", 1, told.size());
        FakeLens.onCamera(camera, () -> { w.onCameraUnavailable("0"); w.onCameraAvailable("0"); w.onCameraUnavailable("0"); }); FakeLens.pass(camera, 3000);
        assertEquals("ripresa subito", 1, told.size());
        FakeLens.onCamera(camera, () -> { w.onCameraAvailable("1"); w.onCameraAvailable("0"); }); FakeLens.pass(camera, 1000);
        assertEquals(Arrays.asList("problema BUSY", "libera"), told);
        camera.stop(); FakeLens.settle(camera); assertEquals(0, FakeLens.WATCHES.size());
    }

    @Test public void eccezioneEOnErrorSonoUnProblemaSolo() throws Exception {
        FakeLens.refuse = new CameraAccessException(CameraAccessException.CAMERA_DISABLED);
        camera.search(view, true, watcher); FakeLens.settle(camera);
        assertEquals(Arrays.asList("problema DISABLED"), told);
        camera.search(view, true, watcher); FakeLens.settle(camera);
        same("apri", "apri", "ripeti ON");
    }

    @Test public void silenzio() throws Exception {
        LensSearch search = camera.search(view, true, watcher); FakeLens.settle(camera); reader = search.reader;
        for (int i = 0; i < 7; i++) FakeLens.pass(camera, 1000);
        assertTrue(told.isEmpty());
        for (int i = 0; i < 3; i++) FakeLens.pass(camera, 1000);
        assertEquals(Arrays.asList("problema BROKEN"), told);
        frame(search); assertEquals(1, told.size());
    }

    @Test public void torciaSpentaDaSola() throws Exception {
        LensSearch search = camera.search(view, true, watcher); FakeLens.settle(camera);
        // Chi non ha mai detto «accesa» non viene creduto
        for (int i = 0; i < 30; i++) { FakeLens.result(camera, true, CaptureResult.FLASH_STATE, 2); FakeLens.pass(camera, 100); }
        frame(search); assertEquals(Arrays.asList("live"), told);
        FakeLens.result(camera, true, CaptureResult.FLASH_STATE, 3, CaptureResult.LENS_FOCUS_DISTANCE, 2f);
        for (int i = 0; i < 14; i++) { FakeLens.result(camera, true, CaptureResult.FLASH_STATE, 2); FakeLens.pass(camera, 100); }
        assertEquals(1, told.size());
        for (int i = 0; i < 4; i++) { FakeLens.result(camera, true, CaptureResult.FLASH_STATE, 2); FakeLens.pass(camera, 100); }
        assertEquals(Arrays.asList("live", "problema TORCH_LOST"), told);
    }

    @Test public void neroUniforme() throws Exception {
        LensSearch search = camera.search(view, true, watcher); FakeLens.settle(camera); script(search);
        int w = camera.specs().search.getWidth(), h = camera.specs().search.getHeight();
        byte[] black = new byte[w * h]; Arrays.fill(black, (byte) 16);
        for (int i = 0; i < 2; i++) {
            FakeLens.IMAGES.add(new FakeLens.FakeImage(black, w, w, h, time += 33000000L));
            if (search.reader != null) reader = search.reader;            // dopo la chiusura resta quello di prima
        FakeLens.onCamera(camera, () -> search.onImageAvailable(reader));
            assertEquals("giro " + i, i == 1, last.blank);
            FakeLens.pass(camera, 1100);
        }
        frame(search); assertFalse(last.blank);
    }

    // ---------------------------------------------------------------- da vicino

    static byte[] jpeg() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Bitmap.createBitmap(8, 6, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, out);
        return out.toByteArray();
    }

    /** Il tempo passa con l'anteprima che va avanti: ogni quarto di secondo un risultato. */
    void flow(long ms, Object... pairs) {
        for (long t = 0; t < ms; t += 250) { FakeLens.result(camera, true, pairs); FakeLens.pass(camera, 250); }
    }

    LensCloseUp look() throws Exception {
        LensCloseUp look = camera.closeUp(new Surface(new SurfaceTexture(0)), folder, 2, true, watcher); FakeLens.settle(camera);
        FakeLens.result(camera, true, CaptureResult.CONTROL_AF_STATE, 2, CaptureResult.FLASH_STATE, 3);
        return look;
    }

    @Test public void foto() throws Exception {
        LensCloseUp look = look();
        same("apri", "ripeti ON");
        Map<String, Object> v = FakeLens.BUILT.get(FakeLens.repeating);
        assertFalse(v.containsKey("android.control.aeExposureCompensation")); assertEquals("Rect(1000, 750 - 3000, 2250)", v.get("android.scaler.cropRegion").toString());
        look.setZoom(4); FakeLens.settle(camera); same("ripeti ON");
        look.takePhoto(93); FakeLens.settle(camera); same("una ON START");
        FakeLens.result(camera, true, CaptureResult.CONTROL_AF_STATE, 1); same();    // fuoco ancora in moto
        FakeLens.result(camera, true, CaptureResult.CONTROL_AF_STATE, 4); same("foto ON");
        v = FakeLens.BUILT.get(FakeLens.once);
        assertEquals(180, v.get("android.jpeg.orientation")); assertEquals("Rect(1500, 1125 - 2500, 1875)", v.get("android.scaler.cropRegion").toString());
        byte[] jpeg = jpeg();
        // Un falso inizio davanti, come fanno certi Samsung
        byte[] dirty = new byte[jpeg.length + 9]; dirty[0] = (byte) 0xFF; dirty[1] = (byte) 0xD8; dirty[2] = (byte) 0xFF; dirty[3] = (byte) 0xE1; System.arraycopy(jpeg, 0, dirty, 9, jpeg.length);
        FakeLens.IMAGES.add(new FakeLens.FakeImage(dirty, 0, 8, 6, 1)); FakeLens.onCamera(camera, () -> look.onImageAvailable(look.reader));
        assertEquals(Arrays.asList("live", "foto foto-N.jpg"), told); same("una ON CANCEL");
        assertEquals(Arrays.asList(photo), Arrays.asList(folder.list()));
        assertArrayEquals(jpeg, Files.readAllBytes(new File(folder, photo).toPath()));
        // Nessun fuoco e nessuna immagine: la foto parte lo stesso, e poi lo dice
        Thread.sleep(2); look.takePhoto(-1); FakeLens.settle(camera); same("una ON START");
        flow(1500, CaptureResult.CONTROL_AF_STATE, 1); same("foto ON"); flow(4500, CaptureResult.CONTROL_AF_STATE, 1);
        assertEquals("foto no false", told.get(2)); same("una ON CANCEL");
        // Scattata mentre la pagina se ne va: non resta nulla di cui nessuno sa
        look.takePhoto(0); FakeLens.settle(camera); FakeLens.result(camera, true, CaptureResult.CONTROL_AF_STATE, 5);
        FakeLens.IMAGES.add(new FakeLens.FakeImage(jpeg, 0, 8, 6, 2));
        camera.camera.post(() -> look.onImageAvailable(look.reader)); org.robolectric.Shadows.shadowOf(FakeLens.looper(camera)).idle();
        assertEquals(2, folder.list().length);
        camera.stop(); FakeLens.settle(camera);
        assertEquals(1, folder.list().length); assertEquals(3, told.size());
    }

    @Test public void fermareAspettaCheLaSuperficieSiaLibera() throws Exception {
        LensCloseUp look = look(); FakeLens.drain();
        camera.stop();                                                 // senza settle: come in surfaceDestroyed
        assertEquals(0, look.released.getCount());
        same("chiudi lettore");
        look.setTorch(true); look.setZoom(2); look.takePhoto(0); FakeLens.settle(camera); same();
        assertEquals(Arrays.asList("live"), told);
    }

    @Test public void torciaFissa() throws Exception {
        LensCloseUp look = look(); FakeLens.drain(); FakeLens.pass(camera, 100);
        look.setTorch(false); look.setTorch(true); FakeLens.settle(camera); same("ripeti off");
        FakeLens.pass(camera, 400); same("ripeti ON");
        // Dopo una foto la torcia cade: la riaccendo io una volta, poi lo dico
        look.takePhoto(0); FakeLens.settle(camera); flow(6000, CaptureResult.FLASH_STATE, 3); FakeLens.drain(); told.clear();
        for (int i = 0; i < 17; i++) { FakeLens.result(camera, true, CaptureResult.FLASH_STATE, 2); FakeLens.pass(camera, 100); }
        same("ripeti off"); FakeLens.pass(camera, 400); same("ripeti ON"); assertTrue(told.isEmpty());
        for (int i = 0; i < 17; i++) { FakeLens.result(camera, true, CaptureResult.FLASH_STATE, 2); FakeLens.pass(camera, 100); }
        same("ripeti off"); assertEquals(Arrays.asList("torcia persa"), told);
    }

    // ---------------------------------------------------------------- conti

    static void at(float x, float y, float[] got) { assertEquals(x, got[0], 0.01f); assertEquals(y, got[1], 0.01f); }

    /** Vista 300×400. L'angolo (0,0) del sensore: in alto a sinistra, a destra, in basso a destra, a sinistra. */
    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") public void angoli() {
        at(0, 87.5f, GlintView.place(0, 0, 0, 1920, 1440, 300, 400)); at(300, 312.5f, GlintView.place(1, 1, 0, 1920, 1440, 300, 400));
        at(300, 0, GlintView.place(0, 0, 90, 1920, 1440, 300, 400)); at(300, 400, GlintView.place(1, 0, 90, 1920, 1440, 300, 400)); at(0, 0, GlintView.place(0, 1, 90, 1920, 1440, 300, 400));
        at(300, 312.5f, GlintView.place(0, 0, 180, 1920, 1440, 300, 400)); at(0, 87.5f, GlintView.place(1, 1, 180, 1920, 1440, 300, 400));
        at(0, 400, GlintView.place(0, 0, 270, 1920, 1440, 300, 400)); at(0, 0, GlintView.place(1, 0, 270, 1920, 1440, 300, 400)); at(300, 400, GlintView.place(0, 1, 270, 1920, 1440, 300, 400));
        assertEquals(90, LensSpecs.turn(90, 0)); assertEquals(0, LensSpecs.turn(90, 90)); assertEquals(180, LensSpecs.turn(90, 270)); assertEquals(270, LensSpecs.turn(270, 0));
        assertEquals(90, camera.specs().photoTurn(0)); assertEquals(90, camera.specs().photoTurn(350)); assertEquals(0, camera.specs().photoTurn(268));
        LensSpecs specs = camera.specs();
        assertEquals("1920x1440 1440x1080 3264x2448", specs.search + " " + specs.preview + " " + specs.photo);
        assertEquals(67.8, specs.degrees, 0.1); assertEquals(LensSpecs.USUAL_DEGREES, LensSpecs.degrees(4, Double.NaN, 1.3, 1.3), 0);
        assertEquals(0, LensJob.torchWait(-400, 0)); assertEquals(400, LensJob.torchWait(5000, 5000)); assertEquals(1, LensJob.torchWait(5000, 5399)); assertEquals(0, LensJob.torchWait(5000, 5400));
    }

    /** Android 8: prima della fotocamera va chiusa la sessione. */
    @Test public void androidOtto() throws Exception {
        // Robolectric qui non ha Android 8: basta che il codice creda di esserci
        LensSearch search = camera.search(view, true, watcher); FakeLens.settle(camera);
        same("apri", "ripeti ON");
        frame(search);
        org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build.VERSION.class, "SDK_INT", 27);
        try {
            camera.stop(); FakeLens.settle(camera);
            same("chiudi sessione", "chiudi lettore"); assertEquals(Arrays.asList("live"), told);
        } finally {
            org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build.VERSION.class, "SDK_INT", 34);
        }
    }
}
