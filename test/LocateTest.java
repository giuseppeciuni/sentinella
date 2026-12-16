package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.List;

/**
 * Collaudo su PC di «Localizza»: quale segnale è di un apparecchio di rete.
 * Uso: java -cp OUT com.ciunix.sentinella.LocateTest
 */
public class LocateTest {

    private static int failures = 0;
    private static int passed = 0;

    public static void main(String[] args) {
        testNothing();
        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failures);
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void check(String name, Object expected, Object actual) {
        if (String.valueOf(expected).equals(String.valueOf(actual))) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failures = failures + 1;
            System.out.println("FAIL " + name + ": atteso " + expected + ", ottenuto " + actual);
        }
    }

    private static void testNothing() {
        List<RadioRules.WifiNet> networks = new ArrayList<RadioRules.WifiNet>();
        NetworkScanner.Device device = new NetworkScanner.Device("192.168.1.7");
        check("Nessun segnale, nessun apparecchio", null,
            SameDevice.find(device, networks, null));
    }
}
