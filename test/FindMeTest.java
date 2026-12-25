package com.ciunix.sentinella;

import java.util.Arrays;
import java.util.UUID;

/**
 * Collaudi di «Trova il telefono»: suona solo per un apparecchio scelto e per una scrittura di un
 * byte 1 o 2; 0 lo ferma; non più di una sveglia ogni GAP_MS; si ferma dopo RING_MS; la funzione
 * del produttore vale solo se scelta fra quelle offerte; il file rotto non fa danni.
 */
public class FindMeTest {

    private static int passed = 0;
    private static int failed = 0;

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
        UUID level = FindMe.ALERT_LEVEL;
        FindMe choices = new FindMe();
        choices.watch("ble:AA", "Chiavi | casa");
        FindMe.Bell bell = new FindMe.Bell();
        long now = 1000000L;

        check("Chi non è scelto non suona", "NOTHING",
            bell.written(choices, "ble:BB", level, false, 0, new byte[] {2}, now));
        check("Misura sbagliata, valore 3, a pezzi, altra funzione: niente",
            "NOTHING NOTHING NOTHING NOTHING NOTHING",
            bell.written(choices, "ble:AA", level, false, 0, new byte[] {2, 0}, now) + " "
            + bell.written(choices, "ble:AA", level, false, 0, new byte[] {3}, now) + " "
            + bell.written(choices, "ble:AA", level, true, 0, new byte[] {2}, now) + " "
            + bell.written(choices, "ble:AA", level, false, 1, new byte[] {2}, now) + " "
            + bell.written(choices, "ble:AA", BleRules.id("2a19"), false, 0, new byte[] {2},
                now));
        check("Zero senza suono: niente", "NOTHING",
            bell.written(choices, "ble:AA", level, false, 0, new byte[] {0}, now));
        check("Forte: suona, e un'altra scrittura non ricomincia", "RING NOTHING",
            bell.written(choices, "ble:AA", level, false, 0, new byte[] {2}, now) + " "
            + bell.written(choices, "ble:AA", level, false, 0, new byte[] {1}, now + 10));
        check("Zero lo ferma", "STOP false",
            bell.written(choices, "ble:AA", level, false, 0, new byte[] {0}, now + 500) + " "
            + bell.isRinging());
        check("Subito dopo non risuona; dopo la pausa sì", "NOTHING RING",
            bell.written(choices, "ble:AA", level, false, 0, new byte[] {1}, now + 1000) + " "
            + bell.written(choices, "ble:AA", level, false, 0, new byte[] {1},
                now + FindMe.GAP_MS));
        check("Si ferma da solo dopo mezzo minuto", "false true",
            bell.expired(now + FindMe.GAP_MS + FindMe.RING_MS - 1) + " "
            + bell.expired(now + FindMe.GAP_MS + FindMe.RING_MS));

        String button = FindMe.targetOf(BleRules.id("ffe0"), BleRules.id("ffe1"), 0);
        String other = FindMe.targetOf(BleRules.id("180f"), BleRules.id("2a19"), 0);
        check("Una funzione non offerta non si sceglie", "false",
            choices.setButton("ble:AA", button));
        choices.offer("ble:AA", Arrays.asList(button, other, "rotta", button));
        check("Si offrono solo nomi ben fatti, una volta", "2", choices.offered("ble:AA").size());
        FindMe.Bell press = new FindMe.Bell();
        check("Notizia senza scelta: niente", "NOTHING",
            press.notified(choices, "ble:AA", button, new byte[] {1}, now));
        check("Scelta: la sua funzione sì, un'altra no", "true NOTHING RING",
            choices.setButton("ble:AA", button) + " "
            + press.notified(choices, "ble:AA", other, new byte[] {1}, now) + " "
            + press.notified(choices, "ble:AA", button, new byte[] {1}, now));
        check("Il «su» dello stesso tocco non ferma; il tocco dopo sì", "NOTHING STOP",
            press.notified(choices, "ble:AA", button, new byte[] {0}, now + 200) + " "
            + press.notified(choices, "ble:AA", button, new byte[] {1}, now + FindMe.GAP_MS));
        check("Una notizia troppo lunga non è un tasto", "NOTHING",
            press.notified(choices, "ble:AA", button, new byte[FindMe.MAX_NOTICE + 1],
                now + 10 * FindMe.GAP_MS));

        FindMe copy = FindMe.parse(choices.serialize() + "rotta\na|b\n|x|y|z\n");
        check("Il file si rilegge, le righe rotte no", "[ble:AA] Chiavi   casa true",
            copy.keys() + " " + copy.nameOf("ble:AA") + " "
            + copy.buttonOf("ble:AA").equals(button));
        check("Il nome di una funzione del produttore e di una dello standard",
            "Funzione 0xFFE1, servizio 0xFFE0 Function 0x2A19, service 0x180F",
            FindMe.nameOfTarget(button, Lang.of("it")) + " "
            + FindMe.nameOfTarget(other, Lang.of("en")));
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
