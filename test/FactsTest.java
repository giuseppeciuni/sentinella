package com.ciunix.sentinella;

/**
 * Collaudo su PC delle schede tecniche: ciò che un apparecchio dichiara si legge giusto, e un
 * annuncio rovinato o costruito apposta non fa danni.
 * Uso: java -cp OUT com.ciunix.sentinella.FactsTest
 */
public class FactsTest {

    private static int failures = 0;
    private static int passed = 0;

    public static void main(String[] args) {
        testText();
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

    private static void testText() {
        Facts facts = new Facts();
        facts.group("Vuoto");
        facts.group("Segnale").add("Potenza", "-50 dBm").add("Niente", "");
        check("Solo le voci con un valore", "Segnale\nPotenza: -50 dBm\n", facts.text());
    }
}
