package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Il database delle posizioni con il SQLite vero: le cuffie sentite tutta la notte fanno una
 * riga sola, il tracker che va a Ostia sale in cima con la sua distanza, e quando le righe
 * lontane scadono il riassunto torna giusto. Nessuna immagine: non c'è ancora una pagina.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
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
}
