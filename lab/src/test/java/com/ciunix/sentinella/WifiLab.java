package com.ciunix.sentinella;

import static org.junit.Assert.*;

import android.view.View;
import android.view.ViewGroup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.List;

/**
 * La sezione Wi-Fi e la scheda di una cosa trovata. Protegge ciò che il proprietario ha chiesto
 * dall'inizio: «Lo conosco» a un tocco dall'elenco, un «Localizza» su ogni dispositivo, la scheda
 * che parte dalle azioni e manda alla guida per «Che cosa fare», l'elenco delle reti vicine che
 * non scappa da sotto il dito. Le immagini w* si guardano.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WifiLab {
    private static final String CAMERA = "mac:44:19:B6:12:34:56";
    private static final String NEWCOMER = "mac:DA:A1:19:7C:00:07";
    private MainActivity a;

    private void start(boolean technical) throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        c.create().start().resume().visible();
        Fake.install(a);
        Inspector.relocalize(a);
        if (technical) {
            Fake.call(a, "setTechnical", new Class<?>[] {boolean.class}, true);
        }
        a.goTo(Section.WIFI);
        Aiuti.senti(a, Fake.networks(), Fake.bluetooth());
    }

    private View root() {
        return a.getWindow().getDecorView();
    }

    private void tab(int index) throws Exception {
        Object pages = Fake.get(MainActivity.class, "wifiPages", a);
        Fake.set(WifiPages.class, "tab", pages, index);
        a.render();
        Aiuti.senti(a, Fake.networks(), Fake.bluetooth());
    }

    /** Le descrizioni dei pulsanti «Localizza», nell'ordine in cui stanno nella pagina. */
    private static void locates(View view, List<String> found) {
        if (view.isClickable() && view.getContentDescription() != null
                && view.getContentDescription().toString().startsWith("Localizza ")) {
            found.add(view.getContentDescription().toString());
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                locates(group.getChildAt(i), found);
            }
        }
    }

    /**
     * La pagina intera, senza barre: Shot trova per prima la ScrollView della barra laterale,
     * quindi qui si allunga quella che contiene la pagina.
     */
    private void tutta(String name) throws Exception {
        Shot.take(a, name, false);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        View page = a.root();
        int width = page.getWidth();
        page.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        page.layout(0, 0, width, page.getMeasuredHeight());
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(width,
            page.getMeasuredHeight(), android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
        canvas.drawColor(Ui.PAGE);
        page.draw(canvas);
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                new java.io.File(Shot.cartella(), name + "-tutta.png"))) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private void tutte(String prefix) throws Exception {
        tutta(prefix + "1-in-rete");
        View away = Aiuti.descritta(root(), "Adesso non ci sono");
        if (away != null) {
            away.performClick();
            tutta(prefix + "1-in-rete-aperto");
        }
        a.openDetail(CAMERA);
        tutta(prefix + "2-scheda-telecamera");
        a.openDetail(NEWCOMER);
        tutta(prefix + "3-scheda-nuovo");
        a.openDetail("mac:9E:22:71:40:5D:11");
        tutta(prefix + "4-scheda-conosciuto");
        a.openDetail("wifi:0C:8C:24:11:22:33");
        tutta(prefix + "5-scheda-rete");
        a.goTo(Section.WIFI);
        tab(WifiPages.TAB_NEARBY);
        tutta(prefix + "6-reti-vicine");
        tab(WifiPages.TAB_MOVEMENTS);
        tutta(prefix + "7-movimenti");
        tab(WifiPages.TAB_ONLINE);
    }

    @Test public void italiano() throws Exception {
        start(false);
        // Ogni dispositivo in rete ha il suo «Localizza»
        assertNotNull(Aiuti.descritta(root(), "Localizza IPC Salotto"));
        // «Lo conosco» a un tocco dall'elenco
        View know = Aiuti.descritta(root(), "Conosco ");
        assertNotNull("«Lo conosco» nell'elenco", know);
        know.performClick();
        assertEquals(MainActivity.PAGE_NAME, a.currentPage());
        a.goTo(Section.WIFI);
        // La scheda: niente prova della spina (sta in «Localizza»), la riga per la telecamera,
        // e «Che cosa fare» apre la guida
        a.openDetail(CAMERA);
        assertNull(Aiuti.testo(root(), a.getString(R.string.dev_presence_ask)));
        assertNotNull(Aiuti.testo(root(), a.getString(R.string.wifi_card_dont_touch)));
        assertNotNull(Aiuti.descritta(root(), a.getString(R.string.locate_action)));
        Aiuti.descritta(root(), a.getString(R.string.dev_what_to_do)).performClick();
        assertEquals(MainActivity.PAGE_CHAPTER, a.currentPage());
        a.goTo(Section.WIFI);
        tutte("w");
    }

    /** Mentre i segnali cambiano le righe delle reti restano dove sono. */
    @Test public void retiFerme() throws Exception {
        start(false);
        tab(WifiPages.TAB_NEARBY);
        List<String> before = new ArrayList<String>();
        locates(root(), before);
        assertTrue(before.size() > 3);
        List<RadioRules.WifiNet> changed = Fake.networks();
        for (RadioRules.WifiNet net : changed) {
            net.rssi = -130 - net.rssi;
        }
        changed.remove(changed.size() - 1);
        changed.add(Fake.net("Ospiti", "10:20:30:00:00:09", -30, 2437, 0, 20, "[ESS]", false));
        Aiuti.senti(a, changed, Fake.bluetooth());
        List<String> after = new ArrayList<String>();
        locates(root(), after);
        assertEquals(before, after.subList(0, before.size()));
        assertEquals("Localizza Ospiti", after.get(after.size() - 1));
    }

    @Test public void tecnica() throws Exception {
        start(true);
        tutte("wt");
    }

    @Test @Config(qualifiers = "it-w330dp-h700dp-xhdpi") public void stretto() throws Exception {
        RuntimeEnvironment.setFontScale(1.3f);
        start(false);
        tutte("ws");
    }

    @Test @Config(qualifiers = "en-w411dp-h891dp-xhdpi") public void inglese() throws Exception {
        start(false);
        tutte("we");
    }
}
