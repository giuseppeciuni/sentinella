package com.ciunix.sentinella;

/**
 * Collaudi della posizione del telefono: letture che non reggono si scartano, la distanza è
 * quella vera, la zona è di circa un chilometro anche lontano dall'equatore, e una zona rovinata
 * non fa danni.
 */
public class FixTest {

    private static int passed = 0;
    private static int failed = 0;

    private static final long NOW = 1766300000000L;
    private static final long FIVE_MIN = 5L * 60000L;

    private static void check(String name, boolean good) {
        if (good) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failed = failed + 1;
            System.out.println("FAIL " + name);
        }
    }

    private static Fix at(double lat, double lon) {
        return Fix.of(lat, lon, 10f, NOW, Fix.GPS);
    }

    private static void testReadings() {
        check("Una lettura vera", at(41.9028, 12.4964) != null);
        check("0,0 vuol dire che non sa nulla", at(0, 0) == null);
        check("Fuori dal mondo", at(91, 12) == null && at(41, 181) == null);
        check("Precisione di decine di chilometri", Fix.of(41.9, 12.5, 30000f, NOW, "gps") == null);
        check("Senza precisione", Fix.of(41.9, 12.5, 0f, NOW, "gps") == null);
        check("Numeri non numeri", Fix.of(Double.NaN, 12.5, 5f, NOW, "gps") == null);
        check("Una fonte sconosciuta conta come rete",
            Fix.NETWORK.equals(Fix.of(41.9, 12.5, 5f, NOW, "mock").source));
    }

    private static void testDistance() {
        // Roma, Colosseo - Milano, Duomo: circa 477 km in linea d'aria
        double far = at(41.8902, 12.4922).distance(at(45.4642, 9.1900));
        check("Roma-Milano circa 477 km", Math.abs(far - 477000) < 3000);
        double near = at(45.0, 9.0).distance(at(45.0, 9.0 + 0.001));
        check("Un millesimo di grado a 45 gradi: circa 79 m", Math.abs(near - 78.6) < 2);
        check("Da sé a sé: zero", at(45, 9).distance(at(45, 9)) == 0);
    }

    private static void testZone() {
        Fix rome = at(41.9028, 12.4964);
        check("Stesso punto, stessa zona", rome.zone().equals(at(41.9028, 12.4964).zone()));
        check("A 300 m di solito la stessa zona o quella accanto",
            Fix.zoneMeters(rome.zone(), at(41.9055, 12.4964).zone()) < 1600);
        check("A 5 km una zona diversa", !rome.zone().equals(at(41.948, 12.4964).zone()));
        double[] center = Fix.center(rome.zone());
        check("Il centro della zona sta entro 800 m dalla lettura",
            center != null && Fix.meters(center[0], center[1], rome.lat, rome.lon) < 800);
        // A Oslo le colonne si stringono: il lato est-ovest resta di circa un chilometro
        Fix oslo = at(59.91, 10.75);
        double[] c = Fix.center(oslo.zone());
        double side = Fix.meters(c[0], c[1], c[0], c[1] + Fix.ZONE_DEG / Math.cos(
            Math.toRadians(c[0])));
        check("A Oslo la zona è ancora di circa 1 km", Math.abs(side - 1000) < 60);
        check("Roma-Milano dai centri delle zone",
            Math.abs(Fix.zoneMeters(rome.zone(), at(45.4642, 9.19).zone()) - 477000) < 4000);
        check("Vicino al polo la zona non esplode", at(89.999, 179.9).zone() != null
            && Fix.center(at(89.999, 179.9).zone()) != null);
        check("Zone rovinate: nessun danno", Fix.zoneMeters("x:y", rome.zone()) == -1
            && Fix.center("") == null && Fix.center("1:2:3") == null
            && Fix.center("-4:5") == null && Fix.center("99999999999999999999999") == null
            && Fix.center(null) == null);
    }

    private static void testBetter() {
        Fix gps = Fix.of(41.9, 12.5, 8f, NOW - 60000L, Fix.GPS);
        Fix cell = Fix.of(41.9, 12.5, 600f, NOW, Fix.NETWORK);
        check("Al chiuso tengo il GPS di un minuto fa", Fix.better(gps, cell) == gps);
        Fix old = Fix.of(41.9, 12.5, 8f, NOW - 10L * 60000L, Fix.GPS);
        check("Ma non quello di dieci minuti fa", Fix.better(old, cell) == cell);
        check("Con una sola lettura, quella", Fix.better(null, cell) == cell);
        check("Fresca e scaduta", cell.freshAt(NOW + 60000L, FIVE_MIN)
            && !cell.freshAt(NOW + 6L * 60000L, FIVE_MIN));
    }

    private static void testText() {
        String it = at(41.9, 12.5).describe(NOW + 60000L, Lang.IT);
        check("Si dice la precisione, mai le coordinate",
            it.startsWith("± 10 m, GPS") && !it.contains("41") && !it.contains("12,5"));
        check("Anche in inglese",
            Fix.of(41.9, 12.5, 40f, NOW, "network").describe(NOW, Lang.EN).contains("network"));
    }

    public static void main(String[] args) {
        testReadings();
        testDistance();
        testZone();
        testBetter();
        testText();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
