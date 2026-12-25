package com.ciunix.sentinella;

/**
 * Collaudi di «Tastiera e mouse»: il descrittore che il computer legge, i tasti di lettere e
 * simboli nelle due disposizioni, i caratteri saltati e i limiti di testo e movimento.
 */
public class HidKeysTest {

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

    private static String said(HidKeys.Stroke stroke) {
        if (stroke == null) {
            return "manca";
        }
        return Integer.toHexString(stroke.modifiers) + "+" + Integer.toHexString(stroke.key);
    }

    public static void main(String[] args) {
        byte[] descriptor = HidKeys.descriptor();
        check("Descrittore: tastiera 47 byte e mouse 54", 101, descriptor.length);
        check("Descrittore: due raccolte aperte e due report", "1 2",
            descriptor[7] + " " + descriptor[54]);
        check("Descrittore: chiuso alla fine", -64, descriptor[descriptor.length - 1]);

        HidKeys.Layout it = HidKeys.Layout.ITALIAN;
        HidKeys.Layout us = HidKeys.Layout.US;
        check("«a» è il tasto 4 senza modificatori", "0+4",
            said(HidKeys.strokeOf('a', it)));
        check("«A» è lo stesso tasto con le Maiuscole", "2+4",
            said(HidKeys.strokeOf('A', us)));
        check("«@»: Maiuscole+2 negli Stati Uniti, AltGr+ò in Italia", "2+1f 40+33",
            said(HidKeys.strokeOf('@', us)) + " " + said(HidKeys.strokeOf('@', it)));
        check("«-» cambia posto fra le disposizioni", "0+2d 0+38",
            said(HidKeys.strokeOf('-', us)) + " " + said(HidKeys.strokeOf('-', it)));
        check("«~» manca nell'italiana, «£» nella statunitense", "manca manca",
            said(HidKeys.strokeOf('~', it)) + " " + said(HidKeys.strokeOf(0xA3, us)));

        HidKeys.Typed typed = HidKeys.type("Ciao~ è\r\n", it);
        check("Un carattere che manca si salta e si conta, \\r\\n è un Invio solo",
            "7 1 false 28", typed.strokes.size() + " " + typed.skipped + " " + typed.cut + " "
            + Integer.toHexString(typed.strokes.get(6).key));
        StringBuilder many = new StringBuilder();
        for (int index = 0; index < 600; index++) {
            many.append('x');
        }
        HidKeys.Typed cut = HidKeys.type(many.toString(), us);
        check("Al massimo 500 caratteri per invio", "500 true", cut.strokes.size() + " "
            + cut.cut);

        byte[] down = HidKeys.keyDown(HidKeys.strokeOf('A', us));
        check("Tasto giù: modificatori, riservato, tasto", "8 2 0 4", down.length + " "
            + down[0] + " " + down[1] + " " + down[2]);
        byte[] move = HidKeys.mouse(HidKeys.LEFT, 400, -400, 0);
        check("Mouse: movimento limitato a ±127 per report", "1 127 -127",
            move[0] + " " + move[1] + " " + move[2]);

        check("Computer e TV sì, cuffie e videocamere no", "true true false false",
            HidKeys.isHost(0x010C) + " " + HidKeys.isHost(0x043C) + " "
            + HidKeys.isHost(0x0418) + " " + HidKeys.mayHost(0x0430));

        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
