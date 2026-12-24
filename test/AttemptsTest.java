package com.ciunix.sentinella;

/**
 * Collaudi dei tentativi di collegarsi: l'ultimo vince, chi chiude prima della fine non cancella
 * un successo, il motivo si legge nelle due lingue, la memoria ha un tetto.
 */
public class AttemptsTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean good) {
        if (good) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failed = failed + 1;
            System.out.println("FAIL " + name);
        }
    }

    private static void testResults() {
        Attempts.clear();
        String key = "ble:AA:BB:CC:DD:EE:FF";
        check("Nessun tentativo", Attempts.of(key) == null);
        Attempts.trying(key, Attempts.Kind.PAIR);
        check("In corso", Attempts.label(Attempts.of(key), Lang.IT).equals("Accoppia: in corso"));
        Attempts.stopped(key, Attempts.Kind.PAIR);
        check("Chiuso a metà: interrotto",
            Attempts.of(key).why == Attempts.Why.STOPPED);
        Attempts.trying(key, Attempts.Kind.RING);
        Attempts.done(key, Attempts.Kind.RING);
        Attempts.stopped(key, Attempts.Kind.RING);
        check("Chiuso dopo il successo: resta riuscito",
            Attempts.of(key).result == Attempts.Result.DONE);
        Attempts.failed(key, Attempts.Kind.READ, Attempts.Why.NO_ANSWER);
        check("Il motivo in italiano", Attempts.label(Attempts.of(key), Lang.IT)
            .equals("Chiedi all'apparecchio: non riuscito · non ha risposto"));
        check("Il motivo in inglese", Attempts.label(Attempts.of(key), Lang.EN)
            .equals("Ask the device: failed · no answer"));
        Attempts.trying("", Attempts.Kind.PAIR);
        check("Una chiave vuota non si segna", Attempts.of("") == null);
    }

    private static void testLimit() {
        Attempts.clear();
        for (int index = 0; index <= Attempts.MAX_KEYS; index++) {
            Attempts.done("ble:" + index, Attempts.Kind.PAIR);
        }
        check("Oltre il tetto se ne va il più vecchio",
            Attempts.of("ble:0") == null && Attempts.of("ble:" + Attempts.MAX_KEYS) != null);
    }

    public static void main(String[] args) {
        testResults();
        testLimit();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
