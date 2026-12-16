package com.ciunix.sentinella;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Scrive un PDF 1.4 con il minimo che serve a un resoconto: testo che va a capo e prosegue sulla
 * pagina dopo, riquadri, foto, numeri di pagina. Il PdfDocument di Android salva le foto senza
 * comprimerle e un resoconto peserebbe decine di megabyte: qui ogni JPEG entra così com'è, e va
 * subito nel flusso, quindi in memoria ce n'è uno solo per volta.
 * Usa Helvetica, che ogni lettore di PDF ha già e che copre l'Europa occidentale: gli altri
 * caratteri diventano "?".
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class Pdf {

    /** Che cos'è un blocco: ne decide l'aspetto. */
    public enum Kind {
        TITLE, HEADING, ENTRY, TEXT, BULLET,
        /** Nome di una cosa, seguito dai suoi dettagli. */
        NAME,
        /** Frase in un riquadro; in ambra se è WARNING. */
        NOTICE, WARNING,
        /** Nome a sinistra (text) e valore a destra (value). */
        FACT,
        /** Foto: didascalia (text) e nome del file (value). Si aggiunge con addPhoto. */
        PHOTO
    }

    /** Un pezzo del documento. */
    public static class Block {
        public final Kind kind;
        public final String text;
        public final String value;

        Block(Kind kind, String text, String value) {
            this.kind = kind;
            this.text = text;
            this.value = value;
        }
    }

    // Misure in punti: un foglio A4 con due centimetri di margine
    private static final double PAGE_WIDTH = 595.28;
    private static final double PAGE_HEIGHT = 841.89;
    private static final double SIDE = 56;
    private static final double TOP = PAGE_HEIGHT - 56;
    private static final double BOTTOM = 64;
    private static final double FOOTER = 38;
    private static final double COLUMN = PAGE_WIDTH - 2 * SIDE;
    private static final double NAMES = 170;
    /** Così in una pagina stanno due foto con le loro didascalie. */
    private static final double PHOTO_HEIGHT = 300;
    private static final double LEADING = 1.38;
    private static final double BODY = 10.5;
    private static final double PANEL = 12.5;
    private static final double TINY = 8;

    private static final int TEXT = 0x14201D;
    private static final int SOFT = 0x465651;
    private static final int LINE = 0xD3DFDB;
    private static final int BRAND = 0x0F5C50;
    private static final int BRAND_TINT = 0xD6E8E3;
    private static final int WARN = 0x8F5200;
    private static final int WARN_TINT = 0xFBE6C8;

    // Oggetti con un numero fisso: si scrivono per ultimi, ma le pagine li nominano già
    private static final int CATALOG = 1;
    private static final int PAGES = 2;
    private static final int REGULAR = 3;
    private static final int BOLD = 4;
    private static final int TOTAL = 5;
    private static final int INFO = 6;

    /** Caratteri da 128 a 159 in WinAnsi; "?" dove il posto è vuoto. */
    private static final String HIGH = "€?‚ƒ„…†‡ˆ‰"
        + "Š‹Œ?Ž??‘’“”•–—˜™"
        + "š›œ?žŸ";

    // Larghezze dei caratteri WinAnsi da 32 a 255, in millesimi del corpo (file AFM di Adobe)
    private static final int[] WIDTHS = {
        278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
        556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
        1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
        667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
        333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
        556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584, 0,
        556, 0, 222, 556, 333, 1000, 556, 556, 333, 1000, 667, 333, 1000, 0, 611, 0,
        0, 222, 222, 333, 333, 350, 556, 1000, 333, 1000, 500, 333, 944, 0, 500, 667,
        278, 333, 556, 556, 556, 556, 260, 556, 333, 737, 370, 556, 584, 333, 737, 333,
        400, 584, 333, 333, 333, 556, 537, 278, 333, 333, 365, 556, 834, 834, 834, 611,
        667, 667, 667, 667, 667, 667, 1000, 722, 667, 667, 667, 667, 278, 278, 278, 278,
        722, 722, 778, 778, 778, 778, 778, 584, 778, 722, 722, 722, 722, 667, 667, 611,
        556, 556, 556, 556, 556, 556, 889, 500, 556, 556, 556, 556, 278, 278, 278, 278,
        556, 556, 556, 556, 556, 556, 556, 584, 611, 556, 556, 556, 556, 500, 556, 500
    };
    private static final int[] BOLD_WIDTHS = {
        278, 333, 474, 556, 556, 889, 722, 238, 333, 333, 389, 584, 278, 333, 278, 278,
        556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 333, 333, 584, 584, 584, 611,
        975, 722, 722, 722, 722, 667, 611, 778, 722, 278, 556, 722, 611, 833, 722, 778,
        667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 333, 278, 333, 584, 556,
        333, 556, 611, 556, 611, 556, 333, 611, 611, 278, 278, 556, 278, 889, 611, 611,
        611, 611, 389, 556, 333, 611, 556, 778, 556, 556, 500, 389, 280, 389, 584, 0,
        556, 0, 278, 556, 500, 1000, 556, 556, 333, 1000, 667, 333, 1000, 0, 611, 0,
        0, 278, 278, 500, 500, 350, 556, 1000, 333, 1000, 556, 333, 944, 0, 500, 667,
        278, 333, 556, 556, 556, 556, 280, 556, 333, 737, 370, 556, 584, 333, 737, 333,
        400, 584, 333, 333, 333, 611, 556, 278, 333, 333, 365, 556, 834, 834, 834, 611,
        722, 722, 722, 722, 722, 722, 1000, 722, 667, 667, 667, 667, 278, 278, 278, 278,
        722, 722, 778, 778, 778, 778, 778, 584, 778, 722, 722, 722, 722, 667, 667, 611,
        556, 556, 556, 556, 556, 556, 889, 556, 556, 556, 556, 556, 278, 278, 278, 278,
        611, 611, 611, 611, 611, 611, 611, 584, 611, 611, 611, 611, 611, 556, 611, 556
    };

    private final OutputStream out;
    private final String title;
    private final Lang lang;
    private final ZonedDateTime created;
    private long position = 0;
    /** Dove comincia ogni oggetto: il numero 1 sta al posto 0. */
    private final List<Long> offsets = new ArrayList<Long>();
    private final List<Integer> pages = new ArrayList<Integer>();
    /** Comandi della pagina in corso, e le foto che nomina. */
    private StringBuilder page = new StringBuilder();
    private final List<Integer> photos = new ArrayList<Integer>();
    /** Fin dove è piena la pagina, contando dal basso. */
    private double y = TOP;
    /** L'ultimo blocco aggiunto. */
    private Kind last = null;

    /** title: compare nelle proprietà del documento e in fondo a ogni pagina. */
    public Pdf(OutputStream out, String title, Lang lang, ZonedDateTime created)
            throws IOException {
        this.out = out;
        this.title = title;
        this.lang = lang;
        this.created = created;
        while (offsets.size() < INFO) {
            newObject();
        }
        // I quattro caratteri strani dicono a chi lo trasmette che il file non è solo testo
        write("%PDF-1.4\n%âãÏÓ\n");
    }

    // ---------------------------------------------------------------- blocchi

    /** Aggiunge un blocco di testo; per le foto c'è addPhoto. */
    public void add(Block block) throws IOException {
        switch (block.kind) {
            case TITLE:
                flow(block.text, 0, true, 22, BRAND, 0);
                break;
            case HEADING:
                // Né un titolo né un nome restano soli in fondo alla pagina
                need(96);
                if (y < TOP) {
                    space(16);
                    rectangle(SIDE, y, COLUMN, 0.7, LINE);
                }
                flow(block.text, 0, true, 14, BRAND, 10);
                break;
            case ENTRY:
                need(64);
                flow(block.text, 0, true, 11.5, TEXT, 12);
                break;
            case NAME:
                need(56);
                flow(block.text, 0, true, BODY, TEXT, 8);
                break;
            case BULLET:
                need(BODY * LEADING + 3);
                space(3);
                draw("\u0095", SIDE, y - BODY, false, BODY, SOFT);
                flow(block.text, 12, false, BODY, TEXT, 0);
                break;
            case NOTICE:
                panel(block.text, BRAND, BRAND_TINT);
                break;
            case WARNING:
                panel(block.text, WARN, WARN_TINT);
                break;
            case FACT:
                // Le righe di una tabella stanno vicine; la prima si stacca da ciò che c'è sopra
                if (last != Kind.FACT && last != Kind.HEADING) {
                    space(8);
                }
                fact(block.text, block.value);
                break;
            default:
                flow(block.text, 0, false, BODY, TEXT, 5);
                break;
        }
        last = block.kind;
    }

    /** Aggiunge una foto già ridotta, con la didascalia e una riga in piccolo sotto. */
    public void addPhoto(byte[] jpeg, String caption, String small) throws IOException {
        int[] size = measure(jpeg);
        double scale = Math.min(COLUMN / size[0], PHOTO_HEIGHT / size[1]);
        double width = size[0] * scale;
        double height = size[1] * scale;
        need(height + 52);
        space(12);
        y = y - height;
        String colors = "/DeviceRGB";
        if (size[2] == 1) {
            colors = "/DeviceGray";
        }
        int number = newObject();
        stream(number, "/Type /XObject /Subtype /Image /Width " + size[0] + " /Height " + size[1]
            + " /ColorSpace " + colors + " /BitsPerComponent 8 /Filter /DCTDecode", jpeg);
        photos.add(number);
        page.append("q ").append(decimal(width)).append(" 0 0 ").append(decimal(height)).append(' ')
            .append(decimal(SIDE)).append(' ').append(decimal(y)).append(" cm /P").append(number)
            .append(" Do Q\n");
        flow(caption, 0, false, BODY, TEXT, 4);
        flow(small, 0, false, TINY, SOFT, 1);
        last = Kind.PHOTO;
    }

    private void fact(String name, String value) throws IOException {
        List<String> left = wrap(encode(name), false, BODY, NAMES - 10);
        List<String> right = wrap(encode(value), false, BODY, COLUMN - NAMES);
        space(4);
        for (int index = 0; index < Math.max(left.size(), right.size()); index++) {
            double baseline = row(BODY);
            if (index < left.size()) {
                draw(left.get(index), SIDE, baseline, false, BODY, SOFT);
            }
            if (index < right.size()) {
                draw(right.get(index), SIDE + NAMES, baseline, false, BODY, TEXT);
            }
        }
    }

    private void panel(String text, int ink, int tint) throws IOException {
        List<String> lines = wrap(encode(text), true, PANEL, COLUMN - 32);
        double height = lines.size() * PANEL * LEADING + 20;
        need(height + 12);
        space(12);
        rectangle(SIDE, y - height, COLUMN, height, tint);
        rectangle(SIDE, y - height, 4, height, ink);
        y = y - 10;
        for (String line : lines) {
            draw(line, SIDE + 18, row(PANEL), true, PANEL, TEXT);
        }
        y = y - 10;
    }

    // ---------------------------------------------------------------- impaginazione

    /** Scrive un testo che va a capo da solo, staccato dal precedente di before punti. */
    private void flow(String text, double indent, boolean bold, double size, int color,
                      double before) throws IOException {
        space(before);
        for (String line : wrap(encode(text), bold, size, COLUMN - indent)) {
            draw(line, SIDE + indent, row(size), bold, size, color);
        }
    }

    /** Lascia un po' di spazio, ma non in cima alla pagina. */
    private void space(double points) {
        if (y < TOP) {
            y = y - points;
        }
    }

    /** Se in fondo non c'è abbastanza posto passa alla pagina dopo. */
    private void need(double height) throws IOException {
        if (y - height < BOTTOM) {
            endPage();
        }
    }

    /** Fa posto a una riga e dice a che altezza poggiano le lettere. */
    private double row(double size) throws IOException {
        need(size * LEADING);
        double baseline = y - size;
        y = y - size * LEADING;
        return baseline;
    }

    private void endPage() throws IOException {
        rectangle(SIDE, BOTTOM - 12, COLUMN, 0.7, LINE);
        double room = 20;
        String left = wrap(encode(title), false, TINY, COLUMN - 120).get(0);
        draw(left, SIDE, FOOTER, false, TINY, SOFT);
        String right = encode(lang.pick("Pagina ", "Page ") + (pages.size() + 1));
        double edge = PAGE_WIDTH - SIDE - room;
        draw(right, edge - width(right, false, TINY), FOOTER, false, TINY, SOFT);
        // Quante pagine sono si sa solo alla fine: ogni foglio mostra lo stesso oggetto
        page.append("q 1 0 0 1 ").append(decimal(edge)).append(' ').append(decimal(FOOTER))
            .append(" cm /Total Do Q\n");
        int content = newObject();
        stream(content, "", page.toString().getBytes(StandardCharsets.ISO_8859_1));
        StringBuilder images = new StringBuilder("/Total " + TOTAL + " 0 R");
        for (int photo : photos) {
            images.append(" /P").append(photo).append(' ').append(photo).append(" 0 R");
        }
        int sheet = newObject();
        object(sheet, "<< /Type /Page /Parent " + PAGES + " 0 R /MediaBox [0 0 "
            + decimal(PAGE_WIDTH) + " " + decimal(PAGE_HEIGHT) + "] /Contents " + content
            + " 0 R /Resources << " + fonts() + " /XObject << " + images + " >> >> >>");
        pages.add(sheet);
        page = new StringBuilder();
        photos.clear();
        y = TOP;
    }

    /** Chiude l'ultima pagina e il documento, ma non il flusso. */
    public void finish() throws IOException {
        endPage();
        draw(encode(lang.pick(" di ", " of ") + pages.size()), 0, 0, false, TINY, SOFT);
        stream(TOTAL, "/Type /XObject /Subtype /Form /BBox [0 -4 60 12] /Resources << " + fonts()
            + " >>", page.toString().getBytes(StandardCharsets.ISO_8859_1));
        object(REGULAR, font("Helvetica"));
        object(BOLD, font("Helvetica-Bold"));
        StringBuilder kids = new StringBuilder();
        for (int sheet : pages) {
            kids.append(sheet).append(" 0 R ");
        }
        object(PAGES, "<< /Type /Pages /Count " + pages.size() + " /Kids [" + kids + "] >>");
        object(INFO, "<< /Title " + unicode(title) + " /Creator (Sentinella) /Producer "
            + "(Sentinella) /CreationDate (D:" + date() + ") >>");
        object(CATALOG, "<< /Type /Catalog /Pages " + PAGES + " 0 R /Lang ("
            + lang.pick("it", "en") + ") >>");
        long index = position;
        write("xref\n0 " + (offsets.size() + 1) + "\n0000000000 65535 f \n");
        for (long offset : offsets) {
            String digits = "000000000" + offset;
            write(digits.substring(digits.length() - 10) + " 00000 n \n");
        }
        write("trailer\n<< /Size " + (offsets.size() + 1) + " /Root " + CATALOG + " 0 R /Info "
            + INFO + " 0 R >>\nstartxref\n" + index + "\n%%EOF\n");
        out.flush();
    }

    // ---------------------------------------------------------------- disegno

    /** text: già passato da encode. */
    private void draw(String text, double x, double baseline, boolean bold, double size,
                      int color) {
        String font = "/F1 ";
        if (bold) {
            font = "/F2 ";
        }
        page.append("BT ").append(font).append(decimal(size)).append(" Tf ").append(rgb(color))
            .append(" 1 0 0 1 ").append(decimal(x)).append(' ').append(decimal(baseline))
            .append(" Tm (").append(text.replace("\\", "\\\\").replace("(", "\\(")
                .replace(")", "\\)")).append(") Tj ET\n");
    }

    private void rectangle(double x, double bottom, double width, double height, int color) {
        page.append(rgb(color)).append(' ').append(decimal(x)).append(' ').append(decimal(bottom))
            .append(' ').append(decimal(width)).append(' ').append(decimal(height))
            .append(" re f\n");
    }

    private static String rgb(int color) {
        return decimal((color >> 16 & 0xFF) / 255.0) + " " + decimal((color >> 8 & 0xFF) / 255.0)
            + " " + decimal((color & 0xFF) / 255.0) + " rg";
    }

    /** Due decimali e sempre il punto, qualunque sia la lingua del telefono. */
    private static String decimal(double value) {
        return String.valueOf(Math.round(value * 100) / 100.0);
    }

    // ---------------------------------------------------------------- testo

    /** Il testo con un carattere per ogni codice WinAnsi: "?" per quelli che non ci sono. */
    static String encode(String text) {
        // Un accento può arrivare staccato dalla sua lettera: qui tornano un carattere solo
        String whole = Normalizer.normalize(text, Normalizer.Form.NFC);
        StringBuilder out = new StringBuilder();
        int at = 0;
        while (at < whole.length()) {
            int letter = whole.codePointAt(at);
            at = at + Character.charCount(letter);
            int type = Character.getType(letter);
            boolean plain = (letter >= ' ' && letter < 127) || (letter >= 160 && letter < 256);
            if (plain || letter == '\n') {
                out.append((char) letter);
            } else if (letter < 160) {
                out.append(' ');
            } else if (HIGH.indexOf(letter) >= 0) {
                out.append((char) (128 + HIGH.indexOf(letter)));
            } else if (type != Character.FORMAT && type != Character.NON_SPACING_MARK) {
                // I segni invisibili che accompagnano le faccine non contano come caratteri
                out.append('?');
            }
        }
        return out.toString();
    }

    static double width(String encoded, boolean bold, double size) {
        int[] widths = WIDTHS;
        if (bold) {
            widths = BOLD_WIDTHS;
        }
        int sum = 0;
        for (int index = 0; index < encoded.length(); index++) {
            sum = sum + widths[encoded.charAt(index) - ' '];
        }
        return sum * size / 1000;
    }

    private static List<String> wrap(String encoded, boolean bold, double size, double room) {
        List<String> lines = new ArrayList<String>();
        for (String paragraph : encoded.split("\n", -1)) {
            String line = "";
            for (String word : paragraph.split(" ")) {
                String longer = word;
                if (!line.isEmpty()) {
                    longer = line + " " + word;
                }
                if (width(longer, bold, size) <= room) {
                    line = longer;
                } else {
                    if (!line.isEmpty()) {
                        lines.add(line);
                    }
                    line = cut(word, bold, size, room, lines);
                }
            }
            lines.add(line);
        }
        return lines;
    }

    /** Una parola più larga della riga, come un indirizzo, si spezza. Restituisce l'avanzo. */
    private static String cut(String word, boolean bold, double size, double room,
                              List<String> lines) {
        String rest = word;
        while (width(rest, bold, size) > room) {
            int length = 1;
            while (width(rest.substring(0, length + 1), bold, size) <= room) {
                length = length + 1;
            }
            lines.add(rest.substring(0, length));
            rest = rest.substring(length);
        }
        return rest;
    }

    // ---------------------------------------------------------------- oggetti del file

    private int newObject() {
        offsets.add(0L);
        return offsets.size();
    }

    private void object(int number, String content) throws IOException {
        offsets.set(number - 1, position);
        write(number + " 0 obj\n" + content + "\nendobj\n");
    }

    private void stream(int number, String entries, byte[] content) throws IOException {
        offsets.set(number - 1, position);
        write(number + " 0 obj\n<< " + entries + " /Length " + content.length
            + " >>\nstream\n");
        out.write(content);
        position = position + content.length;
        write("\nendstream\nendobj\n");
    }

    private void write(String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.ISO_8859_1);
        out.write(bytes);
        position = position + bytes.length;
    }

    private static String font(String name) {
        return "<< /Type /Font /Subtype /Type1 /BaseFont /" + name
            + " /Encoding /WinAnsiEncoding >>";
    }

    private static String fonts() {
        return "/Font << /F1 " + REGULAR + " 0 R /F2 " + BOLD + " 0 R >>";
    }

    /** Testo delle proprietà: qui non valgono i limiti di Helvetica. */
    private static String unicode(String text) {
        StringBuilder out = new StringBuilder("<FEFF");
        for (byte half : text.getBytes(StandardCharsets.UTF_16BE)) {
            out.append(Character.forDigit(half >> 4 & 15, 16));
            out.append(Character.forDigit(half & 15, 16));
        }
        return out.append('>').toString();
    }

    /** La data come la vuole il PDF: 20261216160200+01'00'. */
    private String date() {
        return created.format(DateTimeFormatter.ofPattern("yyyyMMddHHmmssxxx", Locale.ROOT))
            .replace(":", "'") + "'";
    }

    /** Larghezza, altezza e numero di colori, letti dall'intestazione di un JPEG. */
    static int[] measure(byte[] jpeg) throws IOException {
        int at = 2;
        while (at + 9 < jpeg.length && jpeg[at] == (byte) 0xFF) {
            int marker = jpeg[at + 1] & 0xFF;
            // Da C0 a CF c'è la descrizione dell'immagine, tranne tre codici che dicono altro
            boolean frame = marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8
                && marker != 0xCC;
            if (frame) {
                return new int[] {word(jpeg, at + 7), word(jpeg, at + 5), jpeg[at + 9]};
            }
            at = at + 2 + word(jpeg, at + 2);
        }
        throw new IOException("JPEG non valido");
    }

    private static int word(byte[] bytes, int at) {
        return (bytes[at] & 0xFF) << 8 | bytes[at + 1] & 0xFF;
    }
}
