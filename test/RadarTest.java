package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Collaudo su PC del radar: ogni cosa al suo posto, senza sovrapporsi e senza saltare.
 * Uso: java -cp OUT com.ciunix.sentinella.RadarTest
 */
public class RadarTest {

    private static int failures = 0;
    private static int passed = 0;

    public static void main(String[] args) {
        testBands();
        testApart();
        testStill();
        testCrowd();
        testEven();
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

    private static Radar.Blip blip(String key, int rssi, Waves.Tone tone) {
        Radar.Blip blip = new Radar.Blip();
        blip.key = key;
        blip.rssi = rssi;
        blip.tone = tone;
        return blip;
    }

    /** Le fasce dicono la stessa cosa delle parole; più debole vuol dire più lontano. */
    private static void testBands() {
        String[] names = {"a pochi passi", "nella stanza", "nei paraggi", "lontano"};
        boolean same = true;
        boolean outward = true;
        double last = 0;
        for (int rssi = -20; rssi >= -110; rssi--) {
            String words = RadioRules.nearnessShort(rssi, Lang.of("it"));
            if (!names[Radar.band(rssi)].equals(words)) {
                same = false;
            }
            double distance = Radar.distanceOf(rssi);
            if (distance < last || distance >= 1) {
                outward = false;
            }
            last = distance;
        }
        check("La fascia segue le soglie di nearnessShort", true, same);
        check("Più debole è il segnale, più lontano dal centro", true, outward);
        check("Dentro una fascia la distanza cresce ancora", true,
            Radar.distanceOf(-58) < Radar.distanceOf(-68));
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        blips.add(blip("router", Radar.UNHEARD, Waves.Tone.NORMAL));
        new Radar().place(blips);
        check("Chi non si sente sta sul bordo", 1.0 + " " + Radar.RIM,
            blips.get(0).distance + " " + blips.get(0).band);
    }

    /** Trenta cose a caso: nessun simbolo sopra un altro, nessuno sulle scritte. */
    private static void testApart() {
        Random random = new Random(7);
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        for (int index = 0; index < 30; index++) {
            int rssi = -40 - random.nextInt(60);
            if (index % 6 == 0) {
                rssi = Radar.UNHEARD;
            }
            blips.add(blip("b" + index, rssi, Waves.Tone.NORMAL));
        }
        Radar radar = new Radar();
        radar.setBadge(0.28);
        radar.keepOut(-0.2, -0.7, 0.2, -0.6);
        radar.place(blips);
        check("Nessun simbolo si sovrappone", "", overlaps(blips, 0.28));
        boolean clear = true;
        for (Radar.Blip one : blips) {
            double x = Math.sin(one.angle) * one.distance;
            double y = -Math.cos(one.angle) * one.distance;
            double nearX = Math.max(-0.2, Math.min(0.2, x));
            double nearY = Math.max(-0.7, Math.min(-0.6, y));
            if (!one.dot && Math.hypot(x - nearX, y - nearY) < 0.14) {
                clear = false;
            }
        }
        check("Nessun simbolo sopra le scritte dei cerchi", true, clear);
    }

    private static String overlaps(List<Radar.Blip> blips, double size) {
        for (Radar.Blip one : blips) {
            for (Radar.Blip two : blips) {
                if (one == two || one.dot || two.dot) {
                    continue;
                }
                double gap = Math.hypot(
                    Math.sin(one.angle) * one.distance - Math.sin(two.angle) * two.distance,
                    Math.cos(one.angle) * one.distance - Math.cos(two.angle) * two.distance);
                if (gap < size) {
                    return one.key + "/" + two.key;
                }
            }
        }
        return "";
    }

    /** Segnali che ballano, cose che arrivano e se ne vanno: chi resta non si muove. */
    private static void testStill() {
        Radar radar = new Radar();
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        for (int index = 0; index < 12; index++) {
            blips.add(blip("s" + index, -45 - index * 4, Waves.Tone.NORMAL));
        }
        radar.place(blips);
        Map<String, String> before = new HashMap<String, String>();
        for (Radar.Blip one : blips) {
            before.put(one.key, one.angle + " " + one.distance);
        }
        List<Radar.Blip> later = new ArrayList<Radar.Blip>();
        for (int index = 3; index < 12; index++) {
            int wobble = 2;
            if (index % 2 == 0) {
                wobble = -2;
            }
            // Senza cambiare fascia: le soglie sono a -55, -70 e -85
            int rssi = -45 - index * 4 + wobble;
            if (Radar.band(rssi) != Radar.band(-45 - index * 4)) {
                rssi = -45 - index * 4;
            }
            later.add(blip("s" + index, rssi, Waves.Tone.NORMAL));
        }
        later.add(blip("nuovo1", -60, Waves.Tone.NORMAL));
        later.add(blip("nuovo2", -50, Waves.Tone.ALERT));
        radar.place(later);
        boolean still = true;
        for (Radar.Blip one : later) {
            String was = before.get(one.key);
            if (was != null && !was.equals(one.angle + " " + one.distance)) {
                still = false;
                System.out.println("     mosso " + one.key + ": " + was + " -> " + one.angle
                    + " " + one.distance);
            }
        }
        check("Chi resta non si muove, anche se il segnale balla di 2 dB", true, still);
        check("I nuovi non si sovrappongono ai vecchi", "", overlaps(later, 0.28));
    }

    /** Troppi: i sospetti restano simboli, i puntini sono i più deboli fra gli altri. */
    private static void testCrowd() {
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        for (int index = 0; index < 70; index++) {
            blips.add(blip("c" + index, -40 - index % 60, Waves.Tone.NORMAL));
        }
        blips.add(blip("telecamera", -99, Waves.Tone.ALERT));
        blips.add(blip("tracker", Radar.UNHEARD, Waves.Tone.WARN));
        Radar radar = new Radar();
        radar.place(blips);
        int dots = 0;
        int[] weakestBadge = new int[Radar.RIM + 1];
        int[] strongestDot = {-1000, -1000, -1000, -1000, -1000};
        boolean flaggedShown = true;
        for (Radar.Blip one : blips) {
            if (one.dot) {
                dots = dots + 1;
                strongestDot[one.band] = Math.max(strongestDot[one.band], one.rssi);
            } else if (!Radar.isFlagged(one)) {
                weakestBadge[one.band] = Math.min(weakestBadge[one.band], one.rssi);
            }
            if (Radar.isFlagged(one) && one.dot) {
                flaggedShown = false;
            }
        }
        check("Con 72 cose qualcuna diventa un puntino", true, dots > 0);
        check("Il radar dice quanti puntini", dots, radar.dots());
        check("I sospetti non diventano mai puntini", true, flaggedShown);
        boolean weakest = true;
        for (int band = 0; band <= Radar.RIM; band++) {
            if (strongestDot[band] > weakestBadge[band]) {
                weakest = false;
            }
        }
        check("I puntini sono i più deboli della loro fascia", true, weakest);
        boolean everyBand = true;
        for (int band = 0; band <= Radar.RIM; band++) {
            if (strongestDot[band] > -1000 && weakestBadge[band] == 0) {
                everyBand = false;
            }
        }
        check("Una fascia piena non spegne le altre", true, everyBand);
        check("Neanche fra tanti si sovrappongono", "", overlaps(blips, 0.28));
    }

    /** Quattro cose nuove nella stessa fascia: a un quarto di giro l'una dall'altra. */
    private static void testEven() {
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        for (int index = 0; index < 4; index++) {
            blips.add(blip("e" + index, -62, Waves.Tone.NORMAL));
        }
        new Radar().place(blips);
        double least = 10;
        for (Radar.Blip one : blips) {
            for (Radar.Blip two : blips) {
                if (one != two) {
                    double turn = Math.abs(one.angle - two.angle);
                    least = Math.min(least, Math.min(turn, 2 * Math.PI - turn));
                }
            }
        }
        check("Sparsi in modo uniforme", true, Math.abs(least - Math.PI / 2) < 0.01);
    }
}
