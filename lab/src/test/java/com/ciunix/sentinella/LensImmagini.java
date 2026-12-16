package com.ciunix.sentinella;

import static org.junit.Assert.*;

import android.Manifest;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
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
import org.robolectric.shadows.ShadowLooper;

/** Lente sul riflesso, «Salva immagine» e prove registrate: le pagine e i file che producono. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w380dp-h800dp-xhdpi", shadows = {FakeLens.Builder.class, FakeLens.Request.class, FakeLens.Session.class, FakeLens.Manager.class, FakeLens.Reader.class, FakeYuv.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LensImmagini {
    ActivityController<LensActivity> c;
    LensActivity a;
    File folder;

    @Before public void up() { FakeLens.reset(); }
    @After public void down() {
        if (c != null) { LensCamera camera = camera(); c.pause().stop().destroy(); FakeLens.settle(camera); }
        Locales.setLanguage(RuntimeEnvironment.getApplication(), ""); java.util.Locale.setDefault(java.util.Locale.ITALIAN);
        Inspector.preferences(RuntimeEnvironment.getApplication()).edit().putBoolean(MainActivity.KEY_TECHNICAL, false).apply();
    }

    LensCamera camera() { try { return (LensCamera) Fake.get(LensActivity.class, "camera", a); } catch (Exception e) { throw new RuntimeException(e); } }

    void open(boolean technical) throws Exception {
        Aiuti.prepara();
        Inspector.preferences(RuntimeEnvironment.getApplication()).edit().putBoolean(MainActivity.KEY_TECHNICAL, technical).apply();
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.CAMERA);
        FakeLens.plug(true);
        folder = new File(RuntimeEnvironment.getApplication().getFilesDir(), "stanze/sciolte");
        Intent intent = LensActivity.intent(RuntimeEnvironment.getApplication(), folder, false);
        c = Robolectric.buildActivity(LensActivity.class, intent); a = c.get();
        c.create().start().resume().visible();
    }

    void show(String page) throws Exception { Object p = LensShots.constant("Page", page); Fake.call(a, "show", new Class<?>[] {p.getClass()}, p); FakeLens.settle(camera()); }
    LensCamera.Watcher watcher() throws Exception { return (LensCamera.Watcher) Aiuti.ascoltatore(LensActivity.class, a); }
    GlintView glints() throws Exception { return (GlintView) Fake.get(LensActivity.class, "glintView", a); }

    /** Ricerca accesa con la scena di LensShots e i suoi tre segni. */
    void search(List<Glints.Mark> marks) throws Exception {
        Fake.set(LensActivity.class, "light", a, LensShots.constant("Light", "BLINKING"));
        show("SEARCH"); watcher().onLive();
        glints().offer(LensShots.greys(LensShots.scene()), LensShots.H, LensShots.W, marks); ShadowLooper.idleMainLooper();
        LensCamera.Sight s = new LensCamera.Sight(); s.hint = Glints.Hint.CHECK; s.marks = marks; s.width = 1920; s.height = 1440; s.rate = 29;
        Fake.call(a, "showSight", new Class<?>[] {LensCamera.Sight.class}, s);
    }

    void shot(String name, boolean tall) throws Exception { Shot.take(a, name, tall); }

    View text(String wanted) { return Aiuti.testo(a.getWindow().getDecorView(), wanted); }

    /** Aspetta un thread a parte, lasciando lavorare quello grafico. */
    static void await(java.util.concurrent.Callable<Boolean> done) throws Exception {
        for (int i = 0; i < 400 && !done.call(); i++) { Thread.sleep(25); Shadows.shadowOf(Looper.getMainLooper()).idle(); }
        assertTrue("non è finito in tempo", done.call());
    }

    // -------------------------------------------------------------- prove

    @Test public void semplice() throws Exception {
        open(false); search(LensShots.marks()); shot("i10-lente-semplice", false);
        // Un segno solo, in basso a destra: il tondo va in alto a sinistra
        List<Glints.Mark> one = new ArrayList<Glints.Mark>(); one.add(LensShots.mark(1, 1174, 1700, 1, false));
        glints().offer(LensShots.greys(LensShots.scene()), LensShots.H, LensShots.W, one); ShadowLooper.idleMainLooper(); shot("i11-lente-in-alto", false);

        search(LensShots.marks());
        Aiuti.tocca(text("Salva immagine"));
        assertNotNull("mentre salva lo dice", text("Salvo…"));
        @SuppressWarnings("unchecked") final List<String> photos = (List<String>) Fake.get(LensActivity.class, "photos", a);
        await(new java.util.concurrent.Callable<Boolean>() { public Boolean call() { return !photos.isEmpty(); } });
        String name = photos.get(0);
        assertTrue(name, name.matches("foto-[0-9]+\\.jpg") && RoomCheck.isPhoto(name));
        assertEquals("nessun file provvisorio", 1, folder.list().length);
        File saved = new File(folder, name);
        Bitmap read = BitmapFactory.decodeFile(saved.getPath());
        assertNotNull("si apre come immagine", read);
        assertEquals("dritta, alla risoluzione piena", 1440, read.getWidth());
        assertTrue("sotto, i punti ingranditi", read.getHeight() > 1920);
        Intent result = Shadows.shadowOf(a).getResultIntent();
        assertEquals(name, result.getStringArrayListExtra(LensActivity.RESULT_PHOTOS).get(0));
        copy(saved, "i12-immagine-salvata.jpg");
        assertNotNull("di nuovo pronto", text("Salva immagine"));
    }

    @Test public void prova() throws Exception {
        open(true); search(LensShots.marks()); shot("i20-tecnica", false);
        Aiuti.tocca(text("Registra una prova"));
        // Nessuno ridisegna questa pagina: la scelta deve vedersi da sola appena toccata
        Aiuti.tocca(text("Sì"));
        assertTrue("la risposta toccata si vede", text("Sì").isSelected());
        assertFalse("quella di prima si spegne", text("Non so").isSelected());
        shot("i21-domande", true);
        ((TextView) Aiuti.campo(a.getWindow().getDecorView())).setText("presa\tbianca\ncon obiettivo");
        Aiuti.tocca(text("Continua")); FakeLens.settle(camera());
        watcher().onLive();
        glints().offer(LensShots.greys(LensShots.scene()), LensShots.H, LensShots.W, LensShots.marks()); ShadowLooper.idleMainLooper();
        shot("i22-pronta", false);
        Aiuti.tocca(text("Inizia a registrare"));
        assertNotNull(text("Registro… resta fermo"));
        final LensRecorder recorder = (LensRecorder) Fake.get(LensActivity.class, "recorder", a);
        assertNotNull(recorder);
        // Il thread della fotocamera: immagini vere della scena, una ogni 33 ms, per più di 5 s
        ByteBuffer scene = LensShots.greys(LensShots.scene()); byte[] luma = scene.array();
        Glints engine = new Glints(1920, 1440, 60, true);
        for (int i = 0; i < 170; i++) { long t = 1000000000L + i * 33333333L; engine.add(luma, t); recorder.offer(luma, t, engine.torch(), engine, engine.marks()); Thread.sleep(3); }
        await(new java.util.concurrent.Callable<Boolean>() { public Boolean call() throws Exception { return Fake.get(LensActivity.class, "recorder", a) == null; } });
        assertNotNull("avviso: " + org.robolectric.shadows.ShadowToast.getTextOfLatestToast(), Fake.get(LensActivity.class, "trialFile", a));
        shot("i23-registrata", true);
        File zipFile = (File) Fake.get(LensActivity.class, "trialFile", a);
        assertTrue(LensRecorder.isTrial(zipFile.getName()));
        assertTrue("sotto i 30 MB", zipFile.length() < 30L * 1024 * 1024);
        try (ZipFile zip = new ZipFile(zipFile)) {
            Trial trial = Trial.read(new InputStreamReader(zip.getInputStream(zip.getEntry(Trial.TEXT)), StandardCharsets.UTF_8));
            assertEquals(Trial.Answer.YES, trial.answer);
            assertEquals("presa bianca con obiettivo", trial.note);
            assertEquals(1280, trial.width); assertEquals(960, trial.height);
            int saved = 0;
            for (Trial.Frame f : trial.frames) if (f.saved()) {
                saved++;
                ZipEntry e = zip.getEntry(f.file);
                Bitmap frame = BitmapFactory.decodeStream(zip.getInputStream(e));
                assertEquals(1280, frame.getWidth()); assertEquals(960, frame.getHeight());
            }
            assertEquals(trial.frames.size(), saved + trial.skipped);
            assertTrue("al più cinque secondi", trial.frames.size() <= 152);
            System.out.println("Prova: " + trial.frames.size() + " immagini, salvate " + saved + ", " + zipFile.length() / 1024 + " kB");
            copyEntry(zip, trial, "i24-fotogramma.jpg");
        }
        // Condividi: solo quel file, solo in lettura
        Aiuti.tocca(text("Condividi la prova"));
        Intent chooser = Shadows.shadowOf(a).getNextStartedActivity();
        Intent send = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
        android.net.Uri uri = send.getParcelableExtra(Intent.EXTRA_STREAM);
        assertEquals("content://com.ciunix.sentinella.resoconti/prove/" + zipFile.getName(), uri.toString());
        assertTrue((send.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        ReportProvider provider = Robolectric.setupContentProvider(ReportProvider.class, "com.ciunix.sentinella.resoconti");
        assertEquals("application/zip", provider.getType(uri));
        assertNull("niente fuori dalla cartella", provider.getType(android.net.Uri.parse("content://com.ciunix.sentinella.resoconti/prove/..%2Fx.zip")));
        Aiuti.tocca(text("Scarta"));
        assertFalse(zipFile.exists());
    }

    /** La pagina si chiude a metà registrazione: non resta nulla. */
    @Test public void chiusaAMeta() throws Exception {
        open(true); search(LensShots.marks());
        Fake.set(LensActivity.class, "pending", a, new Trial());
        Fake.call(a, "record", new Class<?>[0]);
        LensRecorder recorder = (LensRecorder) Fake.get(LensActivity.class, "recorder", a);
        byte[] luma = LensShots.greys(LensShots.scene()).array(); Glints engine = new Glints(1920, 1440, 60, true);
        for (int i = 0; i < 10; i++) { engine.add(luma, i * 33333333L); recorder.offer(luma, i * 33333333L, true, engine, engine.marks()); }
        a.onBackPressed(); Thread.sleep(500); ShadowLooper.idleMainLooper();
        final File prove = LensRecorder.folder(a);
        String[] left = prove.list();
        assertTrue("rimasto: " + java.util.Arrays.toString(left), left == null || left.length == 0);
    }

    @Test public void inglese() throws Exception {
        Locales.setLanguage(RuntimeEnvironment.getApplication(), "en"); open(true); search(LensShots.marks()); shot("i30-en-ricerca", false);
        show("TRIAL"); shot("i31-en-domande", true);
    }

    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi", fontScale = 1.3f) public void stretto() throws Exception {
        open(true); search(LensShots.marks()); shot("i40-stretto-ricerca", false);
        show("TRIAL"); shot("i41-stretto-domande", true);
        Aiuti.tocca(text("Continua")); FakeLens.settle(camera()); watcher().onLive();
        glints().offer(LensShots.greys(LensShots.scene()), LensShots.H, LensShots.W, LensShots.marks()); ShadowLooper.idleMainLooper();
        shot("i42-stretto-pronta", false);
        Fake.call(a, "record", new Class<?>[0]); Fake.set(LensActivity.class, "saving", a, true); Fake.call(a, "fillSave", new Class<?>[0]);
        shot("i43-stretto-registra-e-salva", false);
        assertNotNull(Aiuti.descritta(a.getWindow().getDecorView(), "Registro… resta fermo")); assertNotNull(Aiuti.descritta(a.getWindow().getDecorView(), "Salvo…"));
    }

    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi", fontScale = 1.3f) public void strettoSemplice() throws Exception {
        open(false); search(LensShots.marks()); shot("i44-stretto-semplice", false);
        assertNotNull("icona con nome", Aiuti.descritta(a.getWindow().getDecorView(), "Salva immagine"));
    }

    static void copy(File from, String name) throws Exception { java.nio.file.Files.copy(from.toPath(), new File(Shot.cartella(), name).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
    static void copyEntry(ZipFile zip, Trial trial, String name) throws Exception {
        for (Trial.Frame f : trial.frames) if (f.saved()) {
            try (java.io.InputStream in = zip.getInputStream(zip.getEntry(f.file)); FileOutputStream out = new FileOutputStream(new File(Shot.cartella(), name))) { in.transferTo(out); }
            return;
        }
    }
}
