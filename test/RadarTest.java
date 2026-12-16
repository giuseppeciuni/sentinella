package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.List;

/**
 * Collaudo su PC del radar: ogni cosa al suo posto, senza sovrapporsi e senza saltare.
 * Uso: java -cp OUT com.ciunix.sentinella.RadarTest
 */
public class RadarTest {

    private static int failures = 0;
    private static int passed = 0;

    public static void main(String[] args) {
        testDistance();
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

    private static void testDistance() {
        List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
        blips.add(new Radar.Blip());
        Radar.Blip near = new Radar.Blip();
        near.key = "ble:1";
        near.rssi = -40;
        blips.add(near);
        new Radar().place(blips);
        check("Chi non si sente sta sul bordo", 1.0, blips.get(0).distance);
        check("Chi è vicino sta verso il centro", true, near.distance < 0.5);
    }
}
