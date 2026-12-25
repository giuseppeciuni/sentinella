package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Il telefono come tastiera e mouse Bluetooth: il descrittore HID che il computer legge, e i
 * messaggi (report) di tasti e movimenti. Il computer non riceve lettere ma posizioni di tasti, e
 * le legge con la SUA disposizione: per questo la persona sceglie quella del computer, e un
 * carattere che quella disposizione non ha si salta e si conta. Fonti: «HID Usage Tables» 1.4
 * dell'USB-IF (pagine 0x07 e 0x09) e «Device Class Definition for HID» 1.11, appendice B, per il
 * formato dei report di tastiera e mouse.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
final class HidKeys {

    /** Il numero del report della tastiera e di quello del mouse, come nel descrittore. */
    static final int KEYBOARD = 1;
    static final int MOUSE = 2;
    /** Un invio non scrive più di tanto: un testo incollato per sbaglio non va avanti per ore. */
    static final int MAX_TEXT = 500;
    /** Il movimento di un report: il descrittore dice da -127 a 127. */
    static final int MAX_MOVE = 127;
    static final int LEFT = 1;
    static final int RIGHT = 2;

    static final int SHIFT = 0x02;
    /** Alt destro: con la disposizione italiana è AltGr. */
    static final int ALT_GR = 0x40;

    static final int ENTER = 0x28;
    static final int ESCAPE = 0x29;
    static final int BACKSPACE = 0x2A;
    static final int TAB = 0x2B;
    static final int SPACE = 0x2C;
    static final int ARROW_RIGHT = 0x4F;
    static final int ARROW_LEFT = 0x50;
    static final int ARROW_DOWN = 0x51;
    static final int ARROW_UP = 0x52;

    /** La disposizione di tastiera del computer, scelta dalla persona. */
    enum Layout {
        ITALIAN, US
    }

    /** Un tasto premuto con i suoi modificatori. */
    static final class Stroke {
        final int modifiers;
        final int key;

        Stroke(int modifiers, int key) {
            this.modifiers = modifiers;
            this.key = key;
        }
    }

    /** Un testo tradotto: i tasti, quanti caratteri mancano alla disposizione, se era lungo. */
    static final class Typed {
        final List<Stroke> strokes;
        final int skipped;
        final boolean cut;

        Typed(List<Stroke> strokes, int skipped, boolean cut) {
            this.strokes = Collections.unmodifiableList(strokes);
            this.skipped = skipped;
            this.cut = cut;
        }
    }

    // Tastiera: report 1, otto modificatori, un byte riservato, sei tasti (appendice B.1).
    // Mouse: report 2, tre pulsanti, spostamento x e y, rotella, relativi (appendice B.2).
    private static final int[] DESCRIPTOR = {
        0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, KEYBOARD,
        0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01,
        0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
        0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65,
        0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81, 0x00,
        0xC0,
        0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, MOUSE,
        0x09, 0x01, 0xA1, 0x00,
        0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01,
        0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x05, 0x81, 0x01,
        0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F,
        0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
        0xC0, 0xC0
    };

    private static final Map<Integer, Stroke> ITALIAN = new HashMap<Integer, Stroke>();
    private static final Map<Integer, Stroke> US = new HashMap<Integer, Stroke>();

    static {
        common(ITALIAN);
        common(US);
        // Statunitense: i simboli sopra le cifre e i tasti della punteggiatura
        row(US, 0, "-=[]\\;'`,./", new int[] {0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x33, 0x34, 0x35,
            0x36, 0x37, 0x38});
        row(US, SHIFT, "!@#$%^&*()", new int[] {0x1E, 0x1F, 0x20, 0x21, 0x22, 0x23, 0x24, 0x25,
            0x26, 0x27});
        row(US, SHIFT, "_+{}|:\"~<>?", new int[] {0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x33, 0x34, 0x35,
            0x36, 0x37, 0x38});
        // Italiana (quella di Windows): ` e ~ non ci sono, e si saltano
        row(ITALIAN, 0, "\\'ìè+ùòà<,.-", new int[] {0x35, 0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x33,
            0x34, 0x64, 0x36, 0x37, 0x38});
        row(ITALIAN, SHIFT, "!\"£$%&/()=", new int[] {0x1E, 0x1F, 0x20, 0x21, 0x22, 0x23, 0x24,
            0x25, 0x26, 0x27});
        row(ITALIAN, SHIFT, "|?^é*§ç°>;:_", new int[] {0x35, 0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x33,
            0x34, 0x64, 0x36, 0x37, 0x38});
        row(ITALIAN, ALT_GR, "[]@#€", new int[] {0x2F, 0x30, 0x33, 0x34, 0x08});
        row(ITALIAN, ALT_GR | SHIFT, "{}", new int[] {0x2F, 0x30});
    }

    private HidKeys() {
    }

    /** Lettere, cifre, spazio, a capo e tabulazione: uguali nelle due disposizioni. */
    private static void common(Map<Integer, Stroke> map) {
        for (int index = 0; index < 26; index++) {
            map.put(Integer.valueOf('a' + index), new Stroke(0, 0x04 + index));
            map.put(Integer.valueOf('A' + index), new Stroke(SHIFT, 0x04 + index));
        }
        for (int index = 1; index <= 9; index++) {
            map.put(Integer.valueOf('0' + index), new Stroke(0, 0x1D + index));
        }
        map.put(Integer.valueOf('0'), new Stroke(0, 0x27));
        map.put(Integer.valueOf(' '), new Stroke(0, SPACE));
        map.put(Integer.valueOf('\n'), new Stroke(0, ENTER));
        map.put(Integer.valueOf('\t'), new Stroke(0, TAB));
    }

    private static void row(Map<Integer, Stroke> map, int modifiers, String chars, int[] keys) {
        for (int index = 0; index < keys.length; index++) {
            map.put(Integer.valueOf(chars.charAt(index)), new Stroke(modifiers, keys[index]));
        }
    }

    /** Il descrittore da dare ad Android quando il telefono si presenta come tastiera. */
    static byte[] descriptor() {
        byte[] out = new byte[DESCRIPTOR.length];
        for (int index = 0; index < out.length; index++) {
            out[index] = (byte) DESCRIPTOR[index];
        }
        return out;
    }

    /** Il tasto di un carattere nella disposizione scelta, null se non c'è. */
    static Stroke strokeOf(int codePoint, Layout layout) {
        Map<Integer, Stroke> map = US;
        if (layout == Layout.ITALIAN) {
            map = ITALIAN;
        }
        return map.get(Integer.valueOf(codePoint));
    }

    /**
     * I tasti di un testo, al massimo MAX_TEXT caratteri. Il ritorno a capo di Windows (\r\n)
     * diventa un Invio solo; ciò che la disposizione non ha si salta e si conta.
     */
    static Typed type(String text, Layout layout) {
        List<Stroke> strokes = new ArrayList<Stroke>();
        int skipped = 0;
        int count = 0;
        boolean cut = false;
        int index = 0;
        while (index < text.length()) {
            int point = text.codePointAt(index);
            index = index + Character.charCount(point);
            if (point == '\r') {
                continue;
            }
            if (count == MAX_TEXT) {
                cut = true;
                break;
            }
            count = count + 1;
            Stroke stroke = strokeOf(point, layout);
            if (stroke == null) {
                skipped = skipped + 1;
            } else {
                strokes.add(stroke);
            }
        }
        return new Typed(strokes, skipped, cut);
    }

    /** Il report della tastiera con questo tasto giù, senza il numero del report. */
    static byte[] keyDown(Stroke stroke) {
        byte[] report = new byte[8];
        report[0] = (byte) stroke.modifiers;
        report[2] = (byte) stroke.key;
        return report;
    }

    /** Il report della tastiera con tutti i tasti su. */
    static byte[] keyUp() {
        return new byte[8];
    }

    /** Un movimento si spezza in più report: questo è il pezzo che ci sta in uno. */
    static int clamp(int move) {
        return Math.max(-MAX_MOVE, Math.min(MAX_MOVE, move));
    }

    /** Il report del mouse: pulsanti premuti (LEFT, RIGHT), spostamento e rotella. */
    static byte[] mouse(int buttons, int dx, int dy, int wheel) {
        byte[] report = new byte[4];
        report[0] = (byte) (buttons & 0x07);
        report[1] = (byte) clamp(dx);
        report[2] = (byte) clamp(dy);
        report[3] = (byte) clamp(wheel);
        return report;
    }

    /** Il nome della disposizione, per il selettore. */
    static String nameOf(Layout layout, Lang lang) {
        if (layout == Layout.US) {
            return lang.pick("Statunitense", "US");
        }
        return lang.pick("Italiana", "Italian");
    }

    /**
     * Vero per ciò che dichiara di essere un computer o uno schermo (TV, decoder, console):
     * la scheda di un accoppiato offre «Tastiera e mouse» solo a loro. Classe di Bluetooth
     * «Assigned Numbers», 2.8: le videocamere restano fuori.
     */
    static boolean isHost(int deviceClass) {
        int major = deviceClass & 0x1F00;
        if (major == 0x0100) {
            return true;
        }
        int minor = deviceClass & 0x1FFC;
        return minor == 0x0424 || minor == 0x0438 || minor == 0x043C || minor == 0x0448;
    }

    /**
     * Vero per ciò che si può scegliere nella pagina: in più i tablet, che spesso si dicono
     * telefoni, e chi non dichiara nulla (certi computer con Linux). Cuffie, orologi, apparecchi
     * medici e tutto il resto no.
     */
    static boolean mayHost(int deviceClass) {
        int major = deviceClass & 0x1F00;
        return isHost(deviceClass) || major == 0x0200 || major == 0x1F00 || deviceClass == 0;
    }
}
