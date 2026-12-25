package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.List;

/**
 * Collaudi di «Avvisami se ricompare»: avvisa chi torna dopo mezz'ora di silenzio o chi non
 * c'era quando è stato scelto, tace per chi resta, e il file rotto non fa danni.
 */
public class ComebackTest {

    private static int passed = 0;
    private static int failed = 0;
    private static final long MIN = 60000L;

    private static void check(String name, boolean good) {
        if (good) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failed = failed + 1;
            System.out.println("FAIL " + name);
        }
    }

    private static List<Trail.Sighting> heard(String... keys) {
        List<Trail.Sighting> things = new ArrayList<Trail.Sighting>();
        for (String key : keys) {
            things.add(new Trail.Sighting(key, Trail.DEVICE, key));
        }
        return things;
    }

    public static void main(String[] args) {
        long now = 1766300000000L;
        Comeback watched = new Comeback();
        watched.watch("ble:AA", now, true);
        watched.watch("mac:BB", now, false);
        check("Chi resta non ricompare", watched.heard(heard("ble:AA"), now + 5 * MIN).isEmpty());
        check("Chi non c'era, alla prima volta sì",
            watched.heard(heard("mac:BB"), now + MIN).size() == 1);
        check("Le altre cose non contano", watched.heard(heard("ble:ZZ"), now + MIN).isEmpty());
        check("Dopo mezz'ora di silenzio ricompare", watched.heard(heard("ble:AA"),
            now + 5 * MIN + Comeback.AWAY_MS).size() == 1);
        Comeback copy = Comeback.parse(watched.serialize() + "rotta\n|5\nble:CC|x\n");
        check("Il file si rilegge, le righe rotte no", copy.isWatched("ble:AA")
            && copy.isWatched("mac:BB") && !copy.isWatched("ble:CC"));
        watched.unwatch("ble:AA");
        check("Tolta non avvisa più",
            watched.heard(heard("ble:AA"), now + 10 * Comeback.AWAY_MS).isEmpty());
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
