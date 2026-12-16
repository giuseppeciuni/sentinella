package com.ciunix.sentinella;

import static org.junit.Assert.*;

import android.Manifest;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowLooper;

/** Le pagine di «Cerca un obiettivo»: si guardano tutte insieme, su un foglio solo. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w380dp-h800dp-xhdpi", shadows = {FakeLens.Builder.class, FakeLens.Request.class, FakeLens.Session.class, FakeLens.Manager.class, FakeLens.Reader.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LensShots {
    ActivityController<LensActivity> c;
    LensActivity a;

    @Before public void up() { FakeLens.reset(); }
    @After public void down() {
        if (c != null) { LensCamera camera = camera(); c.pause().stop().destroy(); FakeLens.settle(camera); }
        Locales.setLanguage(RuntimeEnvironment.getApplication(), ""); java.util.Locale.setDefault(java.util.Locale.ITALIAN);
    }

    LensCamera camera() { try { return (LensCamera) Fake.get(LensActivity.class, "camera", a); } catch (Exception e) { throw new RuntimeException(e); } }

    void open(boolean closeUp, boolean permission) throws Exception {
        Aiuti.prepara();
        if (permission) Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.CAMERA);
        else Shadows.shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(Manifest.permission.CAMERA);
        Intent intent = LensActivity.intent(RuntimeEnvironment.getApplication(), new File(RuntimeEnvironment.getApplication().getFilesDir(), "stanze/sciolte"), closeUp);
        c = Robolectric.buildActivity(LensActivity.class, intent); a = c.get();
        c.create().start().resume().visible();
    }

    void shot(String name, boolean tall) throws Exception { Shot.take(a, name, tall); }
    static Object constant(String type, String name) throws Exception {
        for (Class<?> k : LensActivity.class.getDeclaredClasses()) if (k.getSimpleName().equals(type)) for (Object o : k.getEnumConstants()) if (((Enum<?>) o).name().equals(name)) return o;
        throw new AssertionError(type + "." + name);
    }
    void show(String page) throws Exception { Object p = constant("Page", page); Fake.call(a, "show", new Class<?>[] {p.getClass()}, p); FakeLens.settle(camera()); }
    void light(String light) throws Exception { Fake.set(LensActivity.class, "light", a, constant("Light", light)); }
    LensCamera.Watcher watcher() throws Exception { return (LensCamera.Watcher) Aiuti.ascoltatore(LensActivity.class, a); }

    // -------------------------------------------------------------- scena: parete, presa, caricabatterie, vaso lucido

    static final int W = 1440, H = 1920;
    static Bitmap scene() {
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); Canvas k = new Canvas(b); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        k.drawColor(Color.rgb(64, 62, 58));
        p.setColor(Color.rgb(92, 78, 60)); k.drawRect(0, 1500, W, H, p); p.setColor(Color.rgb(70, 58, 44)); for (int y = 1540; y < H; y += 60) k.drawRect(0, y, W, y + 4, p);
        p.setColor(Color.rgb(140, 138, 132)); k.drawRoundRect(330, 620, 1010, 1010, 40, 40, p); p.setColor(Color.rgb(118, 116, 110)); k.drawRoundRect(370, 660, 660, 970, 30, 30, p); k.drawRoundRect(690, 660, 970, 970, 30, 30, p);
        p.setColor(Color.rgb(30, 30, 30)); k.drawCircle(515, 760, 24, p); k.drawCircle(515, 870, 24, p);
        p.setColor(Color.rgb(156, 154, 150)); k.drawRoundRect(720, 690, 940, 940, 26, 26, p); p.setColor(Color.rgb(40, 40, 40)); k.drawRoundRect(780, 860, 880, 896, 8, 8, p); p.setColor(Color.rgb(24, 24, 26)); k.drawCircle(830, 770, 13, p);
        p.setColor(Color.rgb(100, 98, 94)); k.drawCircle(350, 815, 14, p);
        p.setShader(new LinearGradient(1060, 0, 1330, 0, new int[] {Color.rgb(34, 44, 50), Color.rgb(96, 112, 120), Color.rgb(30, 38, 44)}, null, Shader.TileMode.CLAMP)); k.drawRoundRect(1060, 1120, 1330, 1700, 110, 110, p); p.setShader(null);
        p.setColor(Color.WHITE); k.drawCircle(830, 770, 6, p); k.drawCircle(350, 815, 5, p); k.drawRoundRect(1168, 1300, 1180, 1318, 5, 5, p);
        p.setShader(new RadialGradient(W / 2f, H / 2f, 1150, new int[] {0x00000000, 0x00000000, 0xE0000000}, new float[] {0, 0.45f, 1}, Shader.TileMode.CLAMP)); k.drawRect(0, 0, W, H, p);
        return b;
    }
    /** La stessa scena come la dà il sensore: coricata, righe di 1920 punti, e scurita di due stop. */
    static ByteBuffer greys(Bitmap upright) {
        int[] px = new int[W * H]; upright.getPixels(px, 0, W, 0, 0, W, H); byte[] luma = new byte[W * H];
        for (int y = 0; y < W; y++) for (int x = 0; x < H; x++) { int c = px[x * W + (W - 1 - y)]; int g = (Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c)) / 10; luma[y * H + x] = (byte) (g > 245 ? g : g * 6 / 10); }
        return ByteBuffer.wrap(luma);
    }
    static Glints.Mark mark(int id, int x, int y, int views, boolean sliding) { return new Glints.Mark(id, y / (double) H, 1 - x / (double) W, 0.007, views, sliding); }
    static List<Glints.Mark> marks() { return new ArrayList<Glints.Mark>(Arrays.asList(mark(1, 830, 770, 2, false), mark(2, 350, 815, 1, false), mark(3, 1174, 1309, 1, true))); }

    void sight(Glints.Hint hint, List<Glints.Mark> marks, boolean blank) throws Exception {
        LensCamera.Sight s = new LensCamera.Sight(); s.hint = hint; s.marks = marks; s.progress = 0.6; s.blank = blank;
        s.width = 1920; s.height = 1440; s.rate = 29; s.lit = 61.4; s.dark = 3.1; s.speed = 0.034; s.focus = 0.52;
        Fake.call(a, "showSight", new Class<?>[] {LensCamera.Sight.class}, s);
    }

    void search(String light, Bitmap scene) throws Exception {
        light(light); show("SEARCH"); watcher().onLive();
        if (scene != null) ((GlintView) Fake.get(LensActivity.class, "glintView", a)).offer(greys(scene), H, W, marks());
        ShadowLooper.idleMainLooper();
    }

    // -------------------------------------------------------------- fogli

    @Test public void italiano() throws Exception {
        FakeLens.plug(true); open(false, true);
        shot("l01-inizio", true);
        Bitmap scene = scene();
        search("BLINKING", scene);
        for (Glints.Hint h : Glints.Hint.values()) {
            List<Glints.Mark> m = h == Glints.Hint.CHECK ? marks() : new ArrayList<Glints.Mark>();
            ((GlintView) Fake.get(LensActivity.class, "glintView", a)).offer(greys(scene), H, W, m); ShadowLooper.idleMainLooper();
            sight(h, m, false); shot("l1" + h.ordinal() + "-" + h.name().toLowerCase(), false);
        }
        sight(Glints.Hint.TOO_DARK, new ArrayList<Glints.Mark>(), true); shot("l19-nero", false);
        a.onBackPressed(); shot("l20-dopo-con-segni", true);
        closeLook(scene); shot("l30-da-vicino", false);
        show("STEPS"); shot("l40-passi", true);
        for (LensCamera.Problem p : LensCamera.Problem.values()) { Fake.call(a, "renderProblem", new Class<?>[] {LensCamera.Problem.class}, p); shot("l5" + p.ordinal() + "-" + p.name().toLowerCase(), false); }
    }

    void closeLook(Bitmap scene) throws Exception {
        show("CLOSE_UP"); watcher().onLive();
        // Robolectric non disegna la SurfaceView: al suo posto metto la scena, ingrandita come farebbe 2x
        View surface = (View) Fake.get(LensActivity.class, "surface", a); FrameLayout box = (FrameLayout) surface.getParent();
        ImageView image = new ImageView(a); image.setImageBitmap(Bitmap.createBitmap(scene, 470, 290, 720, 960)); image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        box.addView(image, 1, new FrameLayout.LayoutParams(-1, -1));
    }

    @Test public void tecnica() throws Exception {
        Inspector.preferences(RuntimeEnvironment.getApplication()).edit().putBoolean(MainActivity.KEY_TECHNICAL, true).apply();
        FakeLens.plug(true); open(false, true); search("STEADY", scene());
        List<Glints.Mark> only = new ArrayList<Glints.Mark>(Arrays.asList(marks().get(2)));
        ((GlintView) Fake.get(LensActivity.class, "glintView", a)).offer(greys(scene()), H, W, only); ShadowLooper.idleMainLooper();
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(2));
        sight(Glints.Hint.CHECK, only, false); shot("l18-tecnica", false);
        a.onBackPressed(); Fake.set(LensActivity.class, "marked", a, false); show("START"); shot("l21-dopo-senza-segni", false);
        Inspector.preferences(a).edit().putBoolean(MainActivity.KEY_TECHNICAL, false).apply();
    }

    @Test public void inglese() throws Exception {
        Locales.setLanguage(RuntimeEnvironment.getApplication(), "en"); FakeLens.plug(true); open(false, true); shot("l02-en", true);
        Bitmap scene = scene(); search("BLINKING", scene); sight(Glints.Hint.CHECK, marks(), false); shot("l22-en-ricerca", false); closeLook(scene); shot("l31-en-da-vicino", false);
    }

    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi", fontScale = 1.3f) public void stretto() throws Exception {
        FakeLens.plug(true); open(false, true); shot("l03-stretto", true);
        Bitmap scene = scene(); search("BLINKING", scene);
        sight(Glints.Hint.MOVE, new ArrayList<Glints.Mark>(), false); shot("l23-stretto-sposta", false);
        sight(Glints.Hint.CHECK, marks(), false); shot("l24-stretto-cerchi", false);
        closeLook(scene); shot("l32-stretto-da-vicino", false);
        Fake.call(a, "renderProblem", new Class<?>[] {LensCamera.Problem.class}, LensCamera.Problem.NO_TORCH); shot("l57-stretto-senza-torcia", false);
    }

    // -------------------------------------------------------------- permesso e superficie

    /** Rifiutato, rifiutato per sempre, poi dato dalle impostazioni. */
    @Test public void permesso() throws Exception {
        FakeLens.plug(true); open(true, false);
        ShadowActivity.PermissionsRequest asked = Shadows.shadowOf(a).getLastRequestedPermission();
        assertEquals(Manifest.permission.CAMERA, asked.requestedPermissions[0]);
        assertTrue("senza permesso non si apre nulla", FakeLens.drain().isEmpty());
        Shadows.shadowOf(a.getPackageManager()).setShouldShowRequestPermissionRationale(Manifest.permission.CAMERA, true);
        a.onRequestPermissionsResult(1, asked.requestedPermissions, new int[] {-1}); assertNotNull(text("Consenti")); shot("l60-permesso", false);
        Shadows.shadowOf(a.getPackageManager()).setShouldShowRequestPermissionRationale(Manifest.permission.CAMERA, false);
        a.onRequestPermissionsResult(1, new String[0], new int[0]); assertNotNull(text("Apri le impostazioni dell'app")); shot("l61-permesso-impostazioni", false);
        text("Apri le impostazioni dell'app").performClick();
        assertEquals("android.settings.APPLICATION_DETAILS_SETTINGS", Shadows.shadowOf(a).getNextStartedActivity().getAction());
        c.pause().stop(); Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.CAMERA);
        c.restart().resume(); FakeLens.settle(camera());   // restart: con start Android crederebbe di essere ancora fermo
        assertNotNull("ora l'anteprima c'è", Fake.get(LensActivity.class, "surface", a));
        assertTrue("ma senza Surface non si apre", FakeLens.drain().isEmpty());
        int w = camera().specs().preview.getWidth(), h = camera().specs().preview.getHeight();
        surface(w, h, true); FakeLens.settle(camera()); assertEquals(Arrays.asList("apri", "ripeti ON"), FakeLens.drain());
        surface(0, 0, false); assertEquals(Arrays.asList("chiudi lettore"), FakeLens.drain());
        surface(h, w, true); FakeLens.settle(camera()); assertTrue("misura sbagliata", FakeLens.drain().isEmpty());
        // La torcia si è appena spenta: per la regola dei 400 ms riparte spenta, poi si accende
        surface(w, h, true); FakeLens.settle(camera()); assertEquals(Arrays.asList("apri", "ripeti off"), FakeLens.drain());
        FakeLens.pass(camera(), 400); assertEquals(Arrays.asList("ripeti ON"), FakeLens.drain());
        // Una foto, poi Android chiude la schermata: il risultato non si perde
        watcher().onPhoto("foto-1.jpg"); c.pause().stop(); FakeLens.settle(camera()); assertEquals(Arrays.asList("chiudi lettore"), FakeLens.drain());
        android.os.Bundle saved = new android.os.Bundle(); c.saveInstanceState(saved); LensCamera old = camera(); c.destroy(); FakeLens.settle(old);
        c = Robolectric.buildActivity(LensActivity.class, a.getIntent()); a = c.get(); c.create(saved).start().resume().visible();
        a.finish(); assertEquals(Arrays.asList("foto-1.jpg"), Shadows.shadowOf(a).getResultIntent().getStringArrayListExtra(LensActivity.RESULT_PHOTOS));
        assertEquals(android.app.Activity.RESULT_OK, Shadows.shadowOf(a).getResultCode());
    }

    /** Una SurfaceView finta non avvisa da sola: lo faccio io, con una Surface vera. */
    void surface(final int w, final int h, boolean there) throws Exception {
        android.view.SurfaceView view = (android.view.SurfaceView) Fake.get(LensActivity.class, "surface", a);
        final android.view.SurfaceHolder holder = view.getHolder();
        for (android.view.SurfaceHolder.Callback k : ((org.robolectric.shadows.ShadowSurfaceView) org.robolectric.shadow.api.Shadow.extract(view)).getFakeSurfaceHolder().getCallbacks()) {
            if (there) { k.surfaceCreated(holder); k.surfaceChanged(holder, 1, w, h); } else k.surfaceDestroyed(holder);
        }
    }

    View text(String wanted) { return Aiuti.descritta(a.getWindow().getDecorView(), wanted); }
}
