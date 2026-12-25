package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.view.View;

import java.io.File;
import java.util.ArrayList;

import org.junit.After;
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

/**
 * La sezione Stanza: le due azioni, lo stato del controllo guidato, il radar di ciò che è qui, i
 * resoconti; l'inizio snello del controllo e di «Cerca un obiettivo». Immagini s* in build/schermate.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi", shadows = {FakeLens.Builder.class, FakeLens.Request.class, FakeLens.Session.class, FakeLens.Manager.class, FakeLens.Reader.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StanzaLab {
    ActivityController<MainActivity> c;
    MainActivity a;

    @After public void down() {
        Locales.setLanguage(RuntimeEnvironment.getApplication(), ""); java.util.Locale.setDefault(java.util.Locale.ITALIAN);
    }

    void open() throws Exception {
        Aiuti.prepara();
        c = Robolectric.buildActivity(MainActivity.class);
        a = c.get(); c.create().start().resume().visible();
    }
    void stanza() throws Exception { a.goTo(Section.ROOM); Room.settle(); Aiuti.senti(a, Fake.networks(), Fake.bluetooth()); Room.settle(); }
    /** Tutta la pagina: Shot prende la prima ScrollView, che qui è quella della barra laterale. */
    void tutta(String name) throws Exception {
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        View decor = a.getWindow().getDecorView();
        int width = a.getResources().getDisplayMetrics().widthPixels;
        int height = a.getResources().getDisplayMetrics().heightPixels;
        Shot.layout(decor, width, height);
        View scroll = (View) a.root().getParent();
        height = Math.max(height, a.root().getMeasuredHeight() + height - scroll.getMeasuredHeight());
        Shot.layout(decor, width, height);
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888);
        decor.draw(new android.graphics.Canvas(bitmap));
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(new File(Shot.cartella(), name + ".png"))) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
    }
    View tocca(String name) throws Exception {
        View view = Aiuti.descritta(a.root(), name);
        assertNotNull("pulsante: " + name, view);
        view.performClick(); Room.settle();
        return view;
    }

    /**
     * La riga di un resoconto: nome, data e riassunto su più righe. La rete con lo stesso nome,
     * nell'elenco sopra, ha una scheda sua e una descrizione di una riga sola.
     */
    private static View resoconto(View view, String name) {
        CharSequence said = view.getContentDescription();
        if (view.isClickable() && said != null && said.toString().startsWith(name + ", ")
                && said.toString().indexOf('\n') > 0) {
            return view;
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = resoconto(group.getChildAt(i), name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Giro della sezione in tre stati: mai fatto, a metà, con resoconti; e ritorno dal resoconto. */
    void giro(String p) throws Exception {
        boolean en = p.contains("e");
        open(); stanza();
        tutta(p + "1-mai");
        assertNotNull("ogni cosa forte ha il suo Localizza", Aiuti.descritta(a.root(), en ? "Locate" : "Localizza"));
        tocca(en ? "Start" : "Comincia");
        assertEquals("room", a.currentPage());
        Shot.take(a, p + "2-inizio-controllo", true);
        assertNull("i resoconti stanno nella sezione, una volta sola", Aiuti.testo(a.root(), en ? "Checks already done" : "Controlli già fatti"));
        tocca(en ? "Start" : "Comincia");
        tocca(en ? "Skip" : "Salta");
        a.goTo(Section.ROOM); Room.settle();
        assertNotNull("lo stato dice a che punto è", Aiuti.testo(a.root(), en ? "In progress: stop 2 of 10, The ceiling" : "In corso: punto 2 di 10, Il soffitto"));
        Shot.take(a, p + "3-in-corso", false);
        tocca(en ? "Resume" : "Riprendi");
        assertEquals(RoomCheck.Stop.CEILING, new RoomStore(a).current().at);
        // Si chiude, e ce ne sono altri due già fatti
        new RoomStore(a).delete(new RoomStore(a).current());
        Room.past(a, "Casa Vacanze Mare", 2 * 24 * 60 * Room.MIN, true);
        Room.past(a, "", 30 * 24 * 60 * Room.MIN, false);
        a.goTo(Section.ROOM); Room.settle(); Aiuti.senti(a, Fake.networks(), Fake.bluetooth()); Room.settle();
        tutta(p + "4-resoconti");
    }

    @Test public void italiano() throws Exception {
        giro("s");
        assertNotNull("i microfoni Bluetooth", Aiuti.testo(a.root(), "Microfoni Bluetooth"));
        // Un resoconto aperto dalla sezione: Indietro torna alla sezione, non all'inizio del controllo
        View row = resoconto(a.root(), "Casa Vacanze Mare");
        assertNotNull("la riga del resoconto", row);
        row.performClick(); Room.settle();
        assertEquals("room", a.currentPage());
        assertNotNull("è il resoconto", Aiuti.descritta(a.root(), "Condividi il PDF"));
        a.onBackPressed(); Room.settle();
        assertEquals("look", a.currentPage());
        // Eliminato da lì, si torna alla sezione
        tocca("Luogo non indicato");
        tocca("Elimina");
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); Room.settle();
        assertEquals("look", a.currentPage());
        assertEquals(1, new RoomStore(a).all().size());
        // «Guarda da vicino» apre la lente
        tocca("Guarda da vicino");
        Intent lens = Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
        assertTrue(lens.getBooleanExtra("close_up", false));
    }

    // -------------------------------------------------------------- «Cerca un obiettivo», prima della fotocamera

    LensActivity lente(boolean wide) throws Exception {
        Aiuti.prepara();
        FakeLens.reset(); FakeLens.plug(true);
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.CAMERA);
        Intent intent = LensActivity.intent(RuntimeEnvironment.getApplication(), new File(RuntimeEnvironment.getApplication().getFilesDir(), "stanze/sciolte"), false);
        ActivityController<LensActivity> l = Robolectric.buildActivity(LensActivity.class, intent);
        l.create().start().resume().visible();
        return l.get();
    }

    @Test public void lente() throws Exception {
        LensActivity lens = lente(true);
        Shot.take(lens, "s5-lente-inizio", true);
        assertNotNull(Aiuti.testo(lens.getWindow().getDecorView(), "Nessun cerchio non vuol dire nessuna telecamera."));
        assertTrue("prima della fotocamera nessuna richiesta", FakeLens.drain().isEmpty());
        // Il «?» torna a MainActivity e chiede la guida, con le foto già scattate
        ArrayList<String> photos = new ArrayList<String>(); photos.add("foto-1.jpg");
        Fake.set(LensActivity.class, "photos", lens, photos);
        View help = Aiuti.descritta(lens.getWindow().getDecorView(), "Come funziona");
        assertNotNull(help); help.performClick();
        assertTrue(lens.isFinishing());
        Intent result = Shadows.shadowOf(lens).getResultIntent();
        assertTrue(result.getBooleanExtra(LensActivity.RESULT_GUIDE, false));
        assertEquals(photos, result.getStringArrayListExtra(LensActivity.RESULT_PHOTOS));
        assertFalse(result.hasExtra("page"));
    }

}
