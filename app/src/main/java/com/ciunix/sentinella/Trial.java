package com.ciunix.sentinella;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Una prova registrata con «Cerca un obiettivo»: le immagini che la fotocamera ha dato davvero
 * durante un confronto, con ciò che ne ha detto il motore e la risposta di chi l'ha registrata.
 * Serve a far girare di nuovo Glints su un PC, con immagini vere invece che simulate.
 *
 * Sta in uno zip: le immagini, JPEG grigi, e prova.txt, che si scrive e si legge da qui. Righe di
 * testo in UTF-8, campi separati da una tabulazione:
 * <pre>
 *   sentinella-prova  1
 *   modello           Pixel 7
 *   android           14
 *   misure            1280  960
 *   gradi             49.50         (ampiezza della parte salvata, nel senso della larghezza)
 *   orientamento      90            (gradi di cui va girata l'immagine per essere dritta)
 *   compensazione     -6
 *   luce              lampeggia | fissa
 *   obiettivo         si | no | non-so
 *   nota              testo libero
 *   saltate           3
 *   f  tempo  file  torcia  tiene  chiede  visibile  suggerimento  segni
 * </pre>
 * Una riga "f" per immagine, in ordine: tempo in nanosecondi dalla prima, file "-" se saltata
 * per non rallentare la ricerca, poi 1 o 0 per torcia chiesta alla fotocamera, esposizione tenuta,
 * torcia voluta dal motore, immagine illuminata; segni "-" oppure id,x,y,diametro,viste,scivola
 * separati da ";", come in Glints.Mark.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Trial {

    public static final int VERSION = 1;
    /** Nome del testo dentro lo zip. */
    public static final String TEXT = "prova.txt";
    private static final String MAGIC = "sentinella-prova";
    private static final int MAX_FRAMES = 2000;
    private static final int MAX_LINE = 4000;
    private static final int MAX_MARKS = 60;
    private static final int MAX_NOTE = 200;
    private static final int MAX_NAME = 60;

    /** Che cosa dice chi registra: c'è un obiettivo vero nell'inquadratura? */
    public enum Answer {
        YES("si"), NO("no"), UNKNOWN("non-so");

        public final String word;

        Answer(String word) {
            this.word = word;
        }
    }

    /** Un'immagine della prova e ciò che il motore ne ha detto. */
    public static class Frame {
        /** Nanosecondi dalla prima immagine. */
        public final long time;
        /** Nome dentro lo zip; "-" se non è stata salvata. */
        public final String file;
        public final boolean torch;
        public final boolean hold;
        public final boolean asks;
        public final boolean visible;
        public final String hint;
        public final List<Glints.Mark> marks;

        public Frame(long time, String file, boolean torch, boolean hold, boolean asks,
                     boolean visible, String hint, List<Glints.Mark> marks) {
            this.time = time;
            this.file = file;
            this.torch = torch;
            this.hold = hold;
            this.asks = asks;
            this.visible = visible;
            this.hint = hint;
            this.marks = marks;
        }

        public boolean saved() {
            return !file.equals("-");
        }
    }

    public String model = "";
    public String android = "";
    public int width = 0;
    public int height = 0;
    public double degrees = 0;
    public int orientation = 0;
    public int compensation = 0;
    public boolean blinking = true;
    public Answer answer = Answer.UNKNOWN;
    public String note = "";
    public int skipped = 0;
    public final List<Frame> frames = new ArrayList<Frame>();

    /** Nome dentro lo zip dell'immagine numero index. */
    public static String fileOf(int index) {
        return String.format(Locale.ROOT, "f%04d.jpg", index);
    }

    /**
     * Ampiezza in gradi di una parte larga part, al centro di un'immagine larga whole che ne
     * abbraccia degrees: non è una semplice proporzione, l'obiettivo proietta su un piano.
     */
    public static double narrower(double degrees, int part, int whole) {
        double half = Math.tan(Math.toRadians(degrees) / 2) * part / whole;
        return Math.toDegrees(2 * Math.atan(half));
    }

    /** Una riga sola, senza tabulazioni né caratteri di controllo, e corta. */
    public static String clean(String text, int max) {
        StringBuilder out = new StringBuilder();
        for (int at = 0; at < text.length() && out.length() < max; at++) {
            char c = text.charAt(at);
            if (Character.isISOControl(c)) {
                c = ' ';
            }
            out.append(c);
        }
        return out.toString().trim();
    }

    // ---------------------------------------------------------------- scrivere

    public void write(Writer out) throws IOException {
        line(out, MAGIC, String.valueOf(VERSION));
        line(out, "modello", clean(model, MAX_NAME));
        line(out, "android", clean(android, MAX_NAME));
        line(out, "misure", width + "\t" + height);
        line(out, "gradi", String.format(Locale.ROOT, "%.2f", degrees));
        line(out, "orientamento", String.valueOf(orientation));
        line(out, "compensazione", String.valueOf(compensation));
        String light = "fissa";
        if (blinking) {
            light = "lampeggia";
        }
        line(out, "luce", light);
        line(out, "obiettivo", answer.word);
        line(out, "nota", clean(note, MAX_NOTE));
        line(out, "saltate", String.valueOf(skipped));
        for (Frame frame : frames) {
            line(out, "f", frame.time + "\t" + frame.file + "\t" + bit(frame.torch) + "\t"
                + bit(frame.hold) + "\t" + bit(frame.asks) + "\t" + bit(frame.visible) + "\t"
                + frame.hint + "\t" + marksText(frame.marks));
        }
        out.flush();
    }

    private static void line(Writer out, String key, String value) throws IOException {
        out.write(key + "\t" + value + "\n");
    }

    private static String bit(boolean value) {
        if (value) {
            return "1";
        }
        return "0";
    }

    private static String marksText(List<Glints.Mark> marks) {
        if (marks.isEmpty()) {
            return "-";
        }
        StringBuilder text = new StringBuilder();
        for (Glints.Mark mark : marks) {
            if (text.length() > 0) {
                text.append(';');
            }
            text.append(String.format(Locale.ROOT, "%d,%.4f,%.4f,%.4f,%d,%s", mark.id, mark.x,
                mark.y, mark.size, mark.views, bit(mark.sliding)));
        }
        return text.toString();
    }

    // ---------------------------------------------------------------- leggere

    /** Legge prova.txt. Viene da fuori: righe, immagini e segni hanno un limite. */
    public static Trial read(Reader in) throws IOException {
        BufferedReader lines = new BufferedReader(in);
        Trial trial = new Trial();
        String first = lines.readLine();
        if (first == null || !first.startsWith(MAGIC + "\t")) {
            throw new IOException("Non è una prova di Sentinella");
        }
        String line = lines.readLine();
        while (line != null) {
            if (line.length() > MAX_LINE) {
                throw new IOException("Riga troppo lunga");
            }
            trial.take(line.split("\t", -1));
            line = lines.readLine();
        }
        if (trial.width <= 0 || trial.height <= 0) {
            throw new IOException("Misure mancanti");
        }
        return trial;
    }

    private void take(String[] field) throws IOException {
        String key = field[0];
        String value = "";
        if (field.length > 1) {
            value = field[1];
        }
        try {
            if (key.equals("modello")) {
                model = clean(value, MAX_NAME);
            } else if (key.equals("android")) {
                android = clean(value, MAX_NAME);
            } else if (key.equals("misure") && field.length == 3) {
                width = size(field[1]);
                height = size(field[2]);
            } else if (key.equals("gradi")) {
                degrees = Double.parseDouble(value);
            } else if (key.equals("orientamento")) {
                orientation = Integer.parseInt(value);
            } else if (key.equals("compensazione")) {
                compensation = Integer.parseInt(value);
            } else if (key.equals("luce")) {
                blinking = !value.equals("fissa");
            } else if (key.equals("obiettivo")) {
                answer = answerOf(value);
            } else if (key.equals("nota")) {
                note = clean(value, MAX_NOTE);
            } else if (key.equals("saltate")) {
                skipped = Integer.parseInt(value);
            } else if (key.equals("f") && field.length == 9) {
                if (frames.size() >= MAX_FRAMES) {
                    throw new IOException("Troppe immagini");
                }
                frames.add(frameOf(field));
            }
            // Le righe che non conosco vengono da una versione più nuova: si saltano
        } catch (NumberFormatException error) {
            throw new IOException("Numero non valido: " + key);
        }
    }

    private static int size(String text) throws IOException {
        int value = Integer.parseInt(text);
        if (value <= 0 || value > 8192) {
            throw new IOException("Misura fuori dai limiti");
        }
        return value;
    }

    private static Answer answerOf(String word) {
        for (Answer answer : Answer.values()) {
            if (answer.word.equals(word)) {
                return answer;
            }
        }
        return Answer.UNKNOWN;
    }

    private static Frame frameOf(String[] field) throws IOException {
        String file = field[2];
        // Il nome si usa per leggere dallo zip: mai un percorso
        if (!file.equals("-") && !file.matches("f[0-9]{4,5}\\.jpg")) {
            throw new IOException("Nome di immagine non valido");
        }
        return new Frame(Long.parseLong(field[1]), file, field[3].equals("1"),
            field[4].equals("1"), field[5].equals("1"), field[6].equals("1"),
            clean(field[7], 20), marksOf(field[8]));
    }

    private static List<Glints.Mark> marksOf(String text) throws IOException {
        List<Glints.Mark> marks = new ArrayList<Glints.Mark>();
        if (text.equals("-")) {
            return marks;
        }
        String[] items = text.split(";");
        if (items.length > MAX_MARKS) {
            throw new IOException("Troppi segni");
        }
        for (String item : items) {
            String[] part = item.split(",");
            if (part.length != 6) {
                throw new IOException("Segno non valido");
            }
            marks.add(new Glints.Mark(Integer.parseInt(part[0]), Double.parseDouble(part[1]),
                Double.parseDouble(part[2]), Double.parseDouble(part[3]),
                Integer.parseInt(part[4]), part[5].equals("1")));
        }
        return marks;
    }
}
