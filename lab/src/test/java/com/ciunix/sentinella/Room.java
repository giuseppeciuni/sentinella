package com.ciunix.sentinella;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Controllo guidato: schermate, giro con chiusure dell'app, PDF vero, consegna dei file. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w380dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Room {
    static final long MIN = 60000L;
    ActivityController<MainActivity> c;
    MainActivity a;

    void open() throws Exception {
        Aiuti.prepara();
        c = Robolectric.buildActivity(MainActivity.class);
        a = c.get(); c.create().start().resume().visible();
    }

    /** Come se Android avesse chiuso l'app: tutto ciò che stava in memoria è perso. */
    void killed() throws Exception {
        c.pause().stop().destroy();
        for (String f : new String[] {"lastOutcome", "census", "shownCensus"}) Fake.set(Inspector.class, f, null, null);
        open();
    }

    RoomPages pages() throws Exception { return (RoomPages) Fake.get(MainActivity.class, "roomPages", a); }
    RoomCheck current() throws Exception { return new RoomStore(a).current(); }
    void go(String page) throws Exception { Fake.call(a, "goTo", new Class<?>[] {String.class}, page); settle(); }

    static void settle() throws Exception {
        for (int i = 0; i < 6; i++) { ShadowLooper.idleMainLooper(); Thread.sleep(60); }
        ShadowLooper.idleMainLooper();
    }

    void tap(String name) throws Exception {
        View view = Aiuti.descritta(a.root(), name);
        assertNotNull("pulsante: " + name, view);
        view.performClick(); settle();
    }

    /** Ciò che fa LensActivity: mette la foto nella cartella ricevuta e ne restituisce il nome. */
    ArrayList<String> shoot(int... numbers) throws Exception {
        Intent lens = Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
        assertEquals(LensActivity.class.getName(), lens.getComponent().getClassName());
        File folder = new File(lens.getStringExtra("folder"));
        folder.mkdirs();
        ArrayList<String> names = new ArrayList<String>();
        for (int number : numbers) {
            String name = "foto-" + (1766390000000L + number) + ".jpg";
            Files.copy(FotoFinte.foto(number).toPath(), new File(folder, name).toPath(), StandardCopyOption.REPLACE_EXISTING);
            names.add(name);
        }
        return names;
    }
    void deliver(ArrayList<String> names) throws Exception {
        Intent data = new Intent(); data.putStringArrayListExtra(LensActivity.RESULT_PHOTOS, names);
        a.onActivityResult(4, Activity.RESULT_OK, data); settle();
    }

    static RoomCheck past(MainActivity a, String place, long ago, boolean found) {
        RoomCheck check = new RoomCheck(System.currentTimeMillis() - ago, ZoneId.systemDefault());
        check.place = place;
        for (RoomCheck.Stop stop : RoomCheck.Stop.values()) check.setAnswer(stop, RoomCheck.Answer.FINE, check.started + MIN);
        if (found) check.setAnswer(RoomCheck.Stop.OBJECTS, RoomCheck.Answer.SOMETHING, check.started + MIN);
        check.setAnswer(RoomCheck.Stop.DOOR, RoomCheck.Answer.SKIPPED, check.started + MIN);
        check.finished = check.started + 11 * MIN;
        new RoomStore(a).save(check);
        return check;
    }

    /** Tutto il giro con i pulsanti veri; a ogni parte una fotografia della schermata. */
    void walk(String prefix, boolean kill) throws Exception {
        boolean en = prefix.startsWith("en");
        open();
        past(a, "Casa Vacanze Mare", 9 * 24 * 60 * MIN, false);
        past(a, "", 40 * 24 * 60 * MIN, true);
        go("room");
        Aiuti.campo(a.root()).setText("Hotel Mare, stanza 214");
        Shot.take(a, prefix + "-1-inizio", true);
        if (kill) { killed(); go("room"); }
        assertEquals("il posto scritto resta", "Hotel Mare, stanza 214", Aiuti.campo(a.root()).getText().toString());
        tap(en ? "Start" : "Comincia");
        assertEquals("Hotel Mare, stanza 214", current().place);
        // Rete: l'esito arriva da Inspector
        pagesCheck().waiting = RoomCheck.Stop.NETWORK;
        pagesCheck().waitingSince = 1;
        Fake.install(a); Inspector.relocalize(a);
        Inspector.setKnown(a, "mac:D8:1F:12:60:3B:20", "Presa", Symbol.SMART);
        a.render(); settle();
        assertEquals(RoomCheck.Answer.SOMETHING, current().point(RoomCheck.Stop.NETWORK).answer);
        Shot.take(a, prefix + "-2-rete", true);
        if (kill) {
            Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, true);
            Shot.take(a, prefix + "-2b-rete-tecnica", true);
            Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, false);
        }
        tap(en ? "Continue" : "Continua");
        assertEquals(RoomCheck.Stop.CEILING, current().at);
        tap(en ? "Take a photo" : "Fai una foto");
        ArrayList<String> names = shoot(1, 4);
        if (kill) killed();
        deliver(names);
        assertEquals("room", a.currentPage());
        assertEquals("le foto tornano al punto che le ha chieste", 2, current().point(RoomCheck.Stop.CEILING).photos.size());
        Aiuti.campo(a.root()).setText("Il rilevatore sopra il letto ha un forellino lucido, rivolto verso il cuscino.");
        a.render(); settle();
        assertTrue("la nota resta dopo un ridisegno", Aiuti.campo(a.root()).getText().toString().startsWith("Il rilevatore"));
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue("la nota è su file", current().point(RoomCheck.Stop.CEILING).note.startsWith("Il rilevatore"));
        Shot.take(a, prefix + "-3-punto", true);
        tap(en ? "There is something" : "C'è qualcosa");
        Shot.take(a, prefix + "-4-qualcosa", true);
        tap(en ? "Continue" : "Continua");
        for (int i = 0; i < 4; i++) tap(en ? "Nothing strange" : "Niente di strano");
        assertEquals(RoomCheck.Stop.DARK, current().at);
        tap(en ? "Find a lens" : "Cerca un obiettivo");
        deliver(shoot(2));
        assertEquals(1, current().point(RoomCheck.Stop.DARK).photos.size());
        assertEquals("una foto non è una risposta", RoomCheck.Answer.NONE, current().point(RoomCheck.Stop.DARK).answer);
        tap(en ? "Nothing strange" : "Niente di strano");
        tap(en ? "Nothing strange" : "Niente di strano");
        tap(en ? "Skip" : "Salta");
        assertEquals(RoomCheck.Stop.BELONGINGS, current().at);
        a.onBackPressed(); settle();
        assertEquals("Indietro torna al punto di prima", RoomCheck.Stop.CABLES, current().at);
        tap(en ? "Go to the end" : "Vai alla fine");
        Shot.take(a, prefix + "-5-fine", true);
        tap(en ? "Close and go" : "Chiudi e vai");
        assertNull(current());
        Shot.take(a, prefix + "-6-resoconto", true);
    }
    RoomCheck pagesCheck() throws Exception { return (RoomCheck) Fake.get(RoomPages.class, "current", pages()); }

    /** Il punto della rete si risponde da solo: qui un controllo vero, ma senza Wi-Fi. */
    @Test public void rete() throws Exception {
        open(); go("room"); tap("Comincia");
        Shot.take(a, "64-rete-prima", true);
        Fake.set(Inspector.class, "manualPending", null, true);
        a.render(); settle();
        Shot.take(a, "64-rete-durante", true);
        Fake.set(Inspector.class, "manualPending", null, false);
        a.render(); settle();
        // Qui il controllo vero dura un attimo: vado avanti subito, senza aspettare
        Aiuti.descritta(a.root(), "Controlla la rete").performClick();
        View on = Aiuti.descritta(a.root(), "Intanto vai avanti");
        if (on != null) { on.performClick(); assertEquals(RoomCheck.Stop.CEILING, current().at); }
        System.out.println("RETE avanti mentre controlla: " + (on != null));
        for (int i = 0; i < 1200 && Inspector.isRunning(); i++) { Thread.sleep(50); ShadowLooper.idleMainLooper(); }
        settle();
        assertEquals(RoomCheck.Answer.PARTIAL, current().point(RoomCheck.Stop.NETWORK).answer);
        assertNull("nessuno aspetta più", current().waiting);
        System.out.println("RETE " + org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
        if (current().at != RoomCheck.Stop.NETWORK) tap("La rete Wi-Fi");
        Shot.take(a, "64-rete-dopo", true);
    }

    @Test public void italiano() throws Exception { walk("60-it", true); }

    @Test public void inglese() throws Exception {
        Locales.setLanguage(RuntimeEnvironment.getApplication(), "en");
        try { walk("en-61", false); } finally {
            Locales.setLanguage(RuntimeEnvironment.getApplication(), ""); java.util.Locale.setDefault(java.util.Locale.ITALIAN);
        }
    }

    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi", fontScale = 1.3f) public void stretto() throws Exception { walk("62-stretto", false); }

    /** Foto fatta dal menu: senza controllo in corso ne nasce uno; se il risultato si perde, si ritrova. */
    @Test public void fotoDalMenu() throws Exception {
        open();
        go("home"); go("room"); go("home");
        assertEquals("nessun controllo vuoto", 0, new RoomStore(a).all().size());
        go("lens");
        assertEquals("aprire la fotocamera non crea controlli", 0, new RoomStore(a).all().size());
        deliver(shoot(2));
        assertEquals("room", a.currentPage());
        assertEquals(RoomCheck.Answer.SOMETHING, current().point(RoomCheck.Stop.DARK).answer);
        assertEquals(1, current().photos().size());
        assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast().contains("Al buio"));
        // Giro in corso, fotocamera dal menu, risultato mai arrivato: la foto va al buio, non al punto corrente
        tap("Continua"); a.onBackPressed(); settle();
        tap("Le tue cose"); go("lens"); shoot(3); killed(); go("room");
        assertEquals(2, current().point(RoomCheck.Stop.DARK).photos.size());
        // Togliere una foto toglie anche il file
        tap("Al buio"); tap("Elimina la foto 1");
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle();
        assertEquals(1, current().photos().size());
        assertEquals(1, RoomStore.photosIn(new RoomStore(a).folder(current())).size());
    }

    /** Mentre si scrive, un ridisegno non toglie né il testo né il cursore. */
    @Test public void scrittura() throws Exception {
        open(); go("room"); tap("Comincia"); tap("Il soffitto");
        EditText field = Aiuti.campo(a.root());
        field.requestFocus(); field.setText("forellino"); field.setSelection(3); settle();
        a.render(); settle();
        EditText again = Aiuti.campo(a.root());
        assertNotSame(field, again);
        assertTrue(again.hasFocus()); assertEquals(3, again.getSelectionEnd()); assertEquals("forellino", again.getText().toString());
        tap("Niente di strano");
        assertFalse("al punto dopo la tastiera non serve", Aiuti.campo(a.root()).hasFocus());
    }

    @Test public void pdf() throws Exception {
        walk("63-pdf", false);
        RoomStore store = new RoomStore(a);
        RoomCheck check = store.all().get(0);
        ReportPage page = (ReportPage) Fake.get(RoomPages.class, "reportPage", pages());
        Fake.set(ReportPage.class, "report", page, new Report(a, check, null, null));
        Fake.set(ReportPage.class, "progressPhoto", page, 2); Fake.set(ReportPage.class, "progressTotal", page, 6);
        a.render(); Shot.take(a, "63-pdf-7-preparo", false);
        Fake.set(ReportPage.class, "report", page, null); a.render();
        while (Shadows.shadowOf(a).getNextStartedActivity() != null) { }
        Aiuti.descritta(a.root(), "Condividi il PDF").performClick();
        ShadowLooper.idleMainLooper();
        Intent chooser = null;
        for (int i = 0; i < 400 && chooser == null; i++) { Thread.sleep(50); ShadowLooper.idleMainLooper(); chooser = Shadows.shadowOf(a).getNextStartedActivity(); }
        assertNotNull("pannello di condivisione", chooser);
        Intent send = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
        Uri uri = send.getParcelableExtra(Intent.EXTRA_STREAM);
        System.out.println("CONDIVIDO " + send.getAction() + " " + send.getType() + " " + uri + " permesso " + ((send.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0) + " clip " + send.getClipData().getItemAt(0).getUri());
        byte[] got = read(uri);
        Files.write(new File(Shot.cartella(), "63-resoconto.pdf").toPath(), got);
        assertArrayEquals(Files.readAllBytes(store.report(check).toPath()), got);
        // Foto originali: stessi byte, nome con il numero del resoconto
        tap("Condividi le foto originali");
        Intent photos = ((Intent) Shadows.shadowOf(a).getNextStartedActivity().getParcelableExtra(Intent.EXTRA_INTENT));
        ArrayList<Uri> uris = photos.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
        System.out.println("FOTO " + photos.getAction() + " " + uris);
        assertEquals(3, uris.size()); assertEquals(3, photos.getClipData().getItemCount());
        assertArrayEquals(Files.readAllBytes(FotoFinte.foto(1).toPath()), read(uris.get(0)));
        assertEquals("image/jpeg", a.getContentResolver().getType(uris.get(0)));
        // Salvataggio nel punto scelto, con la schermata rifatta nel frattempo
        tap("Salva il PDF");
        Intent save = Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
        System.out.println("SALVO " + save.getAction() + " " + save.getStringExtra(Intent.EXTRA_TITLE));
        killed();
        Uri target = Uri.parse("content://prova/documento");
        ByteArrayOutputStream saved = new ByteArrayOutputStream();
        Shadows.shadowOf(a.getContentResolver()).registerOutputStream(target, saved);
        a.onActivityResult(10, Activity.RESULT_OK, new Intent().setData(target));
        for (int i = 0; i < 400 && saved.size() == 0; i++) { Thread.sleep(50); ShadowLooper.idleMainLooper(); }
        settle();
        assertEquals("PDF salvato", org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
        assertTrue(new String(saved.toByteArray(), "ISO-8859-1").startsWith("%PDF-1.4"));
        // Eliminare toglie tutto, PDF compreso
        tap("Elimina");
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle();
        assertFalse(store.folder(check).exists()); assertFalse(store.report(check).getParentFile().exists());
        assertNull(store.read(check.started));
    }

    byte[] read(Uri uri) throws Exception {
        try (InputStream in = new FileInputStream(provider().openFile(uri, "r").getFileDescriptor())) { return in.readAllBytes(); }
    }
    ReportProvider provider = null;
    ReportProvider provider() {
        if (provider == null) provider = Robolectric.buildContentProvider(ReportProvider.class).create("com.ciunix.sentinella.resoconti").get();
        return provider;
    }

    /** Il fornitore consegna solo PDF e foto dei controlli. */
    @Test public void consegna() throws Exception {
        open();
        RoomStore store = new RoomStore(a);
        RoomCheck check = past(a, "Hotel Mare", 60 * MIN, true);
        File photo = store.photo(check, "foto-1.jpg");
        Files.copy(FotoFinte.foto(1).toPath(), photo.toPath());
        File pdf = store.report(check); pdf.getParentFile().mkdirs();
        Files.write(pdf.toPath(), "%PDF".getBytes());
        File secret = new File(a.getFilesDir(), "censimento.txt");
        Files.write(secret.toPath(), "segreto".getBytes());
        Files.createSymbolicLink(new File(photo.getParentFile(), "foto-2.jpg").toPath(), secret.toPath());
        Files.createSymbolicLink(new File(pdf.getParentFile(), "Sentinella-finto.pdf").toPath(), secret.toPath());
        store.loose().mkdirs(); Files.copy(photo.toPath(), new File(store.loose(), "foto-3.jpg").toPath());
        Uri good = ReportProvider.report(check);
        try (Cursor cursor = provider().query(good, new String[] {OpenableColumns.SIZE, "_data", OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            cursor.moveToFirst();
            assertEquals(2, cursor.getColumnCount()); assertEquals(4, cursor.getLong(0));
            assertEquals(check.fileName() + ".pdf", cursor.getString(1));
        }
        assertEquals("application/pdf", provider().getType(good));
        assertEquals(4, read(good).length);
        read(ReportProvider.photo(check, "foto-1.jpg", "Sentinella-foto-1.jpg"));
        String base = "content://com.ciunix.sentinella.resoconti/";
        String id = String.valueOf(check.started);
        for (String path : new String[] {
                "foto/" + id + "/controllo.txt/x.jpg", "foto/" + id + "/controllo.txt", "resoconti/" + id + "/controllo.txt",
                "resoconti/" + id + "/../../../files/censimento.txt", "resoconti/" + id + "/..%2F..%2F..%2Ffiles%2Fcensimento.txt",
                "resoconti/..%2F..%2Ffiles/censimento.txt", "foto/../censimento.txt/x.jpg", "foto/sciolte/foto-3.jpg/x.jpg",
                "foto/" + id + "/foto-2.jpg/x.jpg", "resoconti/" + id + "/Sentinella-finto.pdf", "foto/" + id + "/foto-1.jpg",
                "foto/" + id + "/foto-1.jpg/a%2Fb.jpg", "resoconti/" + id, "", "foto/" + id + "/foto-9.jpg/x.jpg", "altro/" + id + "/foto-1.jpg/x.jpg"}) {
            Uri uri = Uri.parse(base + path);
            try { provider().openFile(uri, "r"); fail("consegnato: " + path); } catch (FileNotFoundException expected) { }
            assertNull(path, provider().query(uri, null, null, null, null)); assertNull(path, provider().getType(uri));
        }
        try { provider().openFile(good, "rw"); fail("scrivibile"); } catch (FileNotFoundException expected) { }
    }
}
