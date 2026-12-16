package com.ciunix.sentinella;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Collaudo su PC della guida e delle sezioni: ogni capitolo c'è, nelle due lingue.
 * Uso: java -cp OUT com.ciunix.sentinella.GuideTest
 */
public class GuideTest {

    private static int failures = 0;
    private static int passed = 0;

    public static void main(String[] args) {
        testTopics();
        testChapters();
        testPromises();
        testIndex();
        testBook();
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

    private static List<String> texts(Guide.Topic topic, Lang lang) {
        List<String> all = new ArrayList<String>();
        all.add(Guide.title(topic, lang));
        all.add(Guide.intro(topic, lang));
        all.add(Guide.promise(topic, lang));
        for (Guide.Part part : Guide.parts(topic, lang)) {
            all.add(part.heading);
            for (Advice.Step step : part.steps) {
                all.add(step.title);
                all.add(step.text);
            }
        }
        return all;
    }

    private static void testChapters() {
        System.out.println();
        int tooLong = 0;
        int empty = 0;
        int italian = 0;
        for (Guide.Topic topic : Guide.Topic.values()) {
            List<Guide.Part> it = Guide.parts(topic, Lang.IT);
            List<Guide.Part> en = Guide.parts(topic, Lang.EN);
            check("Capitolo non vuoto: " + topic, true, it.size() > 0
                && Guide.steps(topic, Lang.IT).size() > 0);
            boolean same = it.size() == en.size();
            for (int index = 0; same && index < it.size(); index++) {
                same = it.get(index).steps.size() == en.get(index).steps.size()
                    && it.get(index).tutorial == en.get(index).tutorial;
            }
            check("Stesse parti e stessi passi nelle due lingue: " + topic, true, same);
            for (Lang lang : Lang.values()) {
                for (String text : texts(topic, lang)) {
                    if (text.trim().isEmpty()) {
                        empty = empty + 1;
                    }
                    if (text.length() > 260) {
                        tooLong = tooLong + 1;
                        System.out.println("     troppo lungo: " + text);
                    }
                    if (lang == Lang.EN && Pattern.compile("[àèéìòù]").matcher(text).find()) {
                        italian = italian + 1;
                        System.out.println("     italiano in inglese: " + text);
                    }
                }
            }
        }
        check("Nessun testo vuoto", 0, empty);
        check("Nessun testo oltre 260 caratteri", 0, tooLong);
        check("Nessuna lettera italiana nei testi inglesi", 0, italian);
    }

    /** «Sicuro» e «safe» solo negati: l'app non promette mai che un posto lo sia. */
    private static void testPromises() {
        System.out.println();
        Pattern promise = Pattern.compile("(?i)\\b(sicur[oaie]|safe|pulit[oaie]|clean)\\b");
        Pattern negation = Pattern.compile("(?i)\\b(non|not|no|nessun[oa]?|cannot)\\b");
        int broken = 0;
        for (Guide.Topic topic : Guide.Topic.values()) {
            for (Lang lang : Lang.values()) {
                for (String text : texts(topic, lang)) {
                    for (String sentence : text.split("[.:;]")) {
                        if (promise.matcher(sentence).find()
                            && !negation.matcher(sentence).find()) {
                            broken = broken + 1;
                            System.out.println("     promessa: " + sentence);
                        }
                    }
                }
            }
        }
        check("Nessuna promessa di posto sicuro", 0, broken);
        check("Il controllo di sopra vede una promessa", true,
            promise.matcher("Il posto è sicuro").find());
    }

    private static void testIndex() {
        System.out.println();
        List<Guide.Topic> order = Guide.order();
        check("Indice: prima «Se trovi qualcosa»", Guide.Topic.FOUND, order.get(0));
        check("Indice: ogni capitolo una volta", Guide.Topic.values().length, order.size());
        int steps = 0;
        Guide.Topic topic = order.get(0);
        while (topic != null && steps < 20) {
            steps = steps + 1;
            topic = Guide.next(topic);
        }
        check("Indice: il capitolo dopo li percorre tutti", order.size(), steps);
        for (Section section : Section.values()) {
            Guide.Topic chapter = Guide.of(section);
            if (section != Section.CHECK && section != Section.GUIDE) {
                check("Sezione e capitolo si ritrovano: " + section, section,
                    Guide.sectionOf(chapter));
            }
        }
        boolean unheard = false;
        for (Radar.Blip blip : Guide.example(Lang.IT)) {
            if (blip.rssi == Radar.UNHEARD) {
                unheard = true;
            }
        }
        check("Esempio del radar: anche chi non si sente", true, unheard);
        boolean call = false;
        for (Advice.Step step : Guide.steps(Guide.Topic.FOUND, Lang.IT)) {
            if (step.sign == Advice.Sign.CALL && step.text.contains("112")) {
                call = true;
            }
        }
        check("«Se trovi qualcosa» dice del 112", true, call);
    }

    /** Le pagine della guida su GitHub dicono ciò che dice l'app. */
    private static void testBook() {
        System.out.println();
        for (Lang lang : Lang.values()) {
            String written = "";
            try {
                written = new String(Files.readAllBytes(GuideBook.path(lang)),
                    StandardCharsets.UTF_8);
            } catch (IOException missing) {
                written = "";
            }
            boolean same = written.equals(GuideBook.write(lang));
            if (!same) {
                System.out.println("     " + GuideBook.path(lang) + " non segue la classe Guide: "
                    + "rigenerala dalla cartella del progetto con " + GuideBook.HOW);
            }
            check("La guida su GitHub segue Guide: " + GuideBook.path(lang), true, same);
        }
    }
}
