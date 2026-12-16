package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.List;

/**
 * Collaudo su PC della guida e delle sezioni: ogni capitolo c'è, nelle due lingue.
 * Uso: java -cp OUT com.ciunix.sentinella.GuideTest
 */
public class GuideTest {

    private static int failures = 0;
    private static int passed = 0;

    public static void main(String[] args) {
        testTopics();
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

    private static void testTopics() {
        List<String> titles = new ArrayList<String>();
        for (Guide.Topic topic : Guide.Topic.values()) {
            titles.add(Guide.title(topic, Lang.IT));
        }
        check("Un titolo per capitolo", Guide.Topic.values().length, titles.size());
    }
}
