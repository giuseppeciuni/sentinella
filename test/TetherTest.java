package com.ciunix.sentinella;

/**
 * Collaudi di «Avvisami se mi allontano»: un avviso per allontanamento, dopo la conferma; nessun
 * avviso se torna subito o se il Bluetooth del telefono è spento; il file rotto non fa danni.
 */
public class TetherTest {

    private static int passed = 0;
    private static int failed = 0;
    private static final long S = 1000L;

    private static void check(String name, Object expected, Object actual) {
        if (String.valueOf(expected).equals(String.valueOf(actual))) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failed = failed + 1;
            System.out.println("FAIL " + name + ": atteso «" + expected + "», ottenuto «"
                + actual + "»");
        }
    }

    public static void main(String[] args) {
        long now = 1766300000000L;
        Tether chip = new Tether();
        chip.watch("ble:AA", now, "Chiavi | casa");
        chip.lost("ble:AA", now + 10 * S);
        check("Il chip lo perde: prima della conferma nessun avviso", "[]",
            chip.due(now + 20 * S, true));
        chip.heard("ble:AA", now + 30 * S);
        check("Torna prima della conferma: nessun avviso", "[]", chip.due(now + 90 * S, true));
        chip.lost("ble:AA", now + 100 * S);
        check("Perso e confermato: un avviso", "[ble:AA]",
            chip.due(now + 100 * S + Tether.CONFIRM_MS, true));
        check("Uno solo per allontanamento", "[]", chip.due(now + 1000 * S, true));
        check("Quando torna si toglie l'avviso", "true", chip.heard("ble:AA", now + 1100 * S));
        check("Con il chip, il solo silenzio non basta", "[]",
            chip.due(now + 1100 * S + 10 * Tether.AWAY_MS, true));

        Tether batch = new Tether();
        batch.watch("ble:BB", now, "Tile");
        check("Senza il chip: avviso dopo il silenzio", "[] [ble:BB]",
            batch.due(now + Tether.AWAY_MS - S, false) + " "
            + batch.due(now + Tether.AWAY_MS, false));
        batch.heard("ble:BB", now + 10 * Tether.AWAY_MS);
        batch.pause(now + 20 * Tether.AWAY_MS);
        check("Bluetooth del telefono spento: si ricomincia, nessun avviso", "[]",
            batch.due(now + 20 * Tether.AWAY_MS + S, false));

        batch.woke(20000);
        batch.woke(20000);
        Tether copy = Tether.parse(chip.serialize() + batch.serialize() + "rotta\nx|y|z|w|v\n");
        check("Il file si rilegge, le righe rotte no", "true true Chiavi   casa -1",
            copy.isWatched("ble:AA") + " " + copy.isWatched("ble:BB") + " "
            + copy.nameOf("ble:AA") + " " + copy.keys().indexOf("x"));
        check("I risvegli di oggi, e domani si riparte", "2 0",
            Tether.parse(batch.serialize()).wakesOn(20000) + " "
            + Tether.parse(batch.serialize()).wakesOn(20001));
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
