package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import android.content.ClipboardManager;
import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Il database delle posizioni con il SQLite vero: le cuffie sentite tutta la notte fanno una
 * riga sola, il tracker che va a Ostia sale in cima con la sua distanza, e quando le righe
 * lontane scadono il riassunto torna giusto. Poi la pagina: dal Controllo all'elenco, chi
 * ti segue in cima, le posizioni di una cosa e «Copia». Le immagini pos*.png si guardano.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PosizioniLab {

    private static final long DAY = Trail.DAY_MS;

    private static Fix at(double lat, double lon, long time) {
        return Fix.of(lat, lon, 15f, time, Fix.GPS);
    }

    private static List<Trail.Sighting> one(String key, int kind, String label) {
        return new ArrayList<Trail.Sighting>(Arrays.asList(new Trail.Sighting(key, kind, label)));
    }

    @Test public void posizioni() {
        TrailDb db = TrailDb.get(RuntimeEnvironment.getApplication());
        db.clear();
        long now = System.currentTimeMillis();
        long start = now - 3 * DAY;
        // Le cuffie del vicino, tutta la notte nello stesso posto
        for (int i = 0; i < 30; i++) {
            db.record(one("ble:CU:FF", Trail.DEVICE, "Cuffie"), at(41.9028, 12.4964, start),
                start + i * 60000L, null);
        }
        assertEquals("una riga sola", 1, db.points("ble:CU:FF", 50).size());
        assertEquals("sentite 30 volte", 30, db.points("ble:CU:FF", 50).get(0).count);
        // Una rete da telecamera
        db.record(one("wifi:CA:ME", Trail.FINDING, "Telecamera"), at(41.9028, 12.4964, start),
            start, null);
        // Il tracker: a Roma tre giorni fa, oggi a Ostia
        db.record(one("ble:TA:G1", Trail.TRACKER, ""), at(41.9028, 12.4964, start), start,
            null);
        db.record(one("ble:TA:G1", Trail.TRACKER, ""), at(41.7330, 12.2870, now), now, null);
        // Un tracker fermo
        db.record(one("ble:TA:G2", Trail.TRACKER, "SmartTag"), at(41.9028, 12.4964, now), now,
            null);
        List<TrailDb.Thing> top = db.top(0, Trail.PAGE);
        assertEquals(4, top.size());
        assertEquals("in cima chi si è spostato con me", "ble:TA:G1", top.get(0).key);
        assertTrue("circa 25 km", Math.abs(top.get(0).far - 25000) < 2500);
        assertEquals("due zone", 2, top.get(0).zones);
        assertEquals("poi il tracker fermo", "ble:TA:G2", top.get(1).key);
        assertEquals("poi la cosa da verificare", "wifi:CA:ME", top.get(2).key);
        assertEquals("in fondo le cuffie", "ble:CU:FF", top.get(3).key);
        assertEquals("una pagina dopo, niente", 0, db.top(Trail.PAGE, Trail.PAGE).size());
        // Le righe di più di un giorno scadono: il tracker resta solo a Ostia, non più lontano
        long[] keep = {DAY, DAY, DAY, DAY};
        db.purge(now, keep);
        top = db.top(0, Trail.PAGE);
        assertEquals("cuffie e telecamera scadute", 2, top.size());
        TrailDb.Thing tag = top.get(0);
        if (!tag.key.equals("ble:TA:G1")) {
            tag = top.get(1);
        }
        assertEquals("ble:TA:G1", tag.key);
        assertEquals("non segue più: le righe lontane sono scadute", 0.0, tag.far, 1);
        assertEquals(1, tag.zones);
        // Un tracker fermo, letto una volta con il GPS e una con la rete a 2 km di errore
        db.record(one("ble:TA:G3", Trail.TRACKER, ""), at(41.9028, 12.4964, now), now - 60 * 60000L,
            null);
        db.record(one("ble:TA:G3", Trail.TRACKER, ""), Fix.of(41.92, 12.52, 1800f, now, "network"),
            now, null);
        TrailDb.Thing still = null;
        for (TrailDb.Thing thing : db.top(0, Trail.PAGE)) {
            if (thing.key.equals("ble:TA:G3")) {
                still = thing;
            }
        }
        assertEquals("la lettura imprecisa non lo fa viaggiare", 0.0, still.far, 1);
        assertEquals(0.0, db.travels(Arrays.asList("ble:TA:G3")).get("ble:TA:G3").far, 1);
        db.clear();
        assertEquals(0, db.things());
    }

    @Test public void pagina() throws Exception {
        Aiuti.prepara();
        Fake.set(Inspector.class, "lastOutcome", null, null);
        TrailDb db = TrailDb.get(RuntimeEnvironment.getApplication());
        db.clear();
        // L'elenco deve usare l'indice: senza, con molte cose, la pagina si apre a fatica
        android.database.Cursor plan = db.getReadableDatabase().rawQuery("SELECT name FROM"
            + " sqlite_master WHERE type = 'index' AND name IN ('things_last', 'things_list')",
            null);
        assertEquals("i due indici delle pagine", 2, plan.getCount());
        plan.close();
        long now = System.currentTimeMillis();
        long start = now - 2 * 60 * 60000L;
        db.record(one("ble:TA:G1", Trail.TRACKER, "AirTag"), at(41.9028, 12.4964, start), start,
            null);
        db.record(one("ble:TA:G1", Trail.TRACKER, ""), at(41.8500, 12.4100, start + 40 * 60000L),
            start + 40 * 60000L, null);
        db.record(one("ble:TA:G1", Trail.TRACKER, ""), at(41.7330, 12.2870, now - 60000L),
            now - 60000L, null);
        db.record(one("wifi:CA:ME", Trail.FINDING, "Telecamera Wi-Fi"), at(41.9028, 12.4964,
            start), start, null);
        db.record(one("net:Hotel Centrale|192.168.1.1", Trail.NETWORK, "Hotel Centrale"),
            at(41.9028, 12.4964, start), start, null);
        for (int i = 0; i < 12; i++) {
            db.record(one("ble:CU:FF", Trail.DEVICE, "Cuffie Sony"), at(41.9028, 12.4964, start),
                start + i * 5 * 60000L, null);
        }
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        MainActivity a = c.get();
        c.create().start().resume().visible();
        Aiuti.tocca(Aiuti.testo(a.root(), "Posizioni"));
        Shot.take(a, "pos1-elenco", true);
        assertTrue("chi ti segue lo dice", contiene(a.root(), "ti segue: a 25 km dal primo posto"));
        Aiuti.tocca(Aiuti.testo(a.root(), "AirTag"));
        Shot.take(a, "pos2-tracker", true);
        assertTrue("tre posizioni, con le coordinate", Aiuti.testo(a.root(), "41.73300, 12.28700")
            != null && Aiuti.testo(a.root(), "41.90280, 12.49640") != null);
        Aiuti.tocca(Aiuti.testo(a.root(), "Copia le coordinate"));
        ClipboardManager clip = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
        assertEquals("41.73300, 12.28700", clip.getPrimaryClip().getItemAt(0).getText()
            .toString());
        a.onBackPressed();
        Aiuti.tocca(Aiuti.testo(a.root(), "Cuffie Sony"));
        Shot.take(a, "pos3-cuffie", true);
        // Una riga per giorno: a cavallo della mezzanotte sono due, e va bene così
        int righe = db.points("ble:CU:FF", 50).size();
        int volte = 0;
        for (TrailDb.Point p : db.points("ble:CU:FF", 50)) {
            volte = volte + p.count;
        }
        assertTrue("dodici volte, al massimo una riga per giorno", volte == 12 && righe <= 2);
        assertTrue("la riga lo dice", contiene(a.root(), "sentito " + db.points("ble:CU:FF", 50)
            .get(0).count + " volte"));
        db.clear();
    }

    private static boolean contiene(android.view.View view, String part) {
        if (view instanceof android.widget.TextView
                && ((android.widget.TextView) view).getText().toString().contains(part)) {
            return true;
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (contiene(group.getChildAt(i), part)) {
                    return true;
                }
            }
        }
        return false;
    }
}
