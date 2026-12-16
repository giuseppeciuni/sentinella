import com.ciunix.sentinella.Glints;
import com.ciunix.sentinella.Trial;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.imageio.ImageIO;

/**
 * Rifà girare il motore dei riflessi (Glints) sulle prove registrate con «Cerca un obiettivo»
 * ("Registra una prova", nella grafica tecnica). Per ogni immagine scrive che cosa ha detto il
 * telefono e che cosa dice adesso il motore, accanto alla risposta di chi ha registrato; poi
 * salva accanto alla prova due PNG: l'ultima immagine illuminata con i cerchi, e la differenza
 * fra l'ultima illuminata e l'ultima al buio.
 *
 * Uso, da riga di comando con un JDK 11 o successivo, dalla cartella del progetto:
 *   SRC=app/src/main/java/com/ciunix/sentinella
 *   javac -d /tmp/prove $SRC/Glints*.java $SRC/Trial.java tools/ProvaRiflessi.java
 *   java -cp /tmp/prove ProvaRiflessi prova-1765900000000.zip [altre prove...]
 *
 * Le prove vengono da un telefono, ma vanno trattate come file qualsiasi: dimensioni limitate.
 * Le immagini saltate sul telefono qui mancano: il motore le vede come fotogrammi persi.
 */
public class ProvaRiflessi {

    private static final long MAX_TEXT = 1024 * 1024;
    private static final long MAX_IMAGE = 16 * 1024 * 1024;
    private static final double MS = 1e6;

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.err.println("Uso: java -cp CLASSI ProvaRiflessi prova.zip [altre...]");
            System.exit(2);
        }
        for (String name : args) {
            replay(new File(name));
        }
    }

    private static void replay(File file) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            Trial trial = Trial.read(new InputStreamReader(new ByteArrayInputStream(
                bytes(zip, Trial.TEXT, MAX_TEXT)), StandardCharsets.UTF_8));
            System.out.println("== " + file.getName());
            System.out.println(String.format(Locale.ROOT,
                "%s, Android %s, %dx%d, %.1f gradi, orientamento %d, compensazione %d, luce %s",
                trial.model, trial.android, trial.width, trial.height, trial.degrees,
                trial.orientation, trial.compensation, lightOf(trial)));
            System.out.println("Risposta: obiettivo " + trial.answer.word + ". Nota: "
                + trial.note);
            System.out.println("Immagini " + trial.frames.size() + ", saltate sul telefono "
                + trial.skipped);
            System.out.println("n\ttempo ms\ttelefono: torcia suggerimento segni"
                + "\t| qui: torcia suggerimento segni");
            run(zip, file, trial);
        }
    }

    private static void run(ZipFile zip, File file, Trial trial) throws IOException {
        int width = trial.width;
        int height = trial.height;
        Glints glints = new Glints(width, height, trial.degrees, trial.blinking);
        byte[] luma = new byte[width * height];
        byte[] lit = null;
        byte[] dark = null;
        List<Glints.Mark> litMarks = null;
        int differ = 0;
        for (int index = 0; index < trial.frames.size(); index++) {
            Trial.Frame frame = trial.frames.get(index);
            String phone = bit(frame.asks) + " " + frame.hint + " " + marksText(frame.marks);
            if (!frame.saved()) {
                System.out.println(String.format(Locale.ROOT, "%d\t%.0f\t%s\t| saltata", index,
                    frame.time / MS, phone));
                continue;
            }
            if (!readGreys(bytes(zip, frame.file, MAX_IMAGE), width, height, luma)) {
                System.out.println(index + "\timmagine illeggibile o di misura diversa");
                continue;
            }
            glints.add(luma, frame.time);
            boolean torch = glints.torch();
            String mark = "";
            if (torch != frame.asks) {
                differ = differ + 1;
                mark = "\t<- torcia diversa";
            }
            System.out.println(String.format(Locale.ROOT, "%d\t%.0f\t%s\t| %s %s %s%s", index,
                frame.time / MS, phone, bit(torch), glints.hint(),
                marksText(glints.marks()), mark));
            if (glints.visible()) {
                lit = luma.clone();
                litMarks = glints.marks();
            } else {
                dark = luma.clone();
            }
        }
        System.out.println("Torcia diversa da quella del telefono in " + differ + " immagini");
        System.out.println("Alla fine: " + glints.hint() + ", segni " + marksText(glints.marks())
            + "; risposta: obiettivo " + trial.answer.word);
        String base = file.getPath().replaceAll("\\.zip$", "");
        if (lit != null) {
            File out = new File(base + "-ultima.png");
            ImageIO.write(withRings(lit, width, height, litMarks), "png", out);
            System.out.println("Scritta " + out);
            if (dark != null) {
                File diff = new File(base + "-differenza.png");
                ImageIO.write(difference(lit, dark, width, height), "png", diff);
                System.out.println("Scritta " + diff);
            }
        }
        System.out.println();
    }

    private static String lightOf(Trial trial) {
        if (trial.blinking) {
            return "che lampeggia";
        }
        return "fissa";
    }

    private static String bit(boolean on) {
        if (on) {
            return "accesa";
        }
        return "spenta";
    }

    /** Segni come id@x,y (in punti dell'immagine) ⌀diametro, con * se scivolano. */
    private static String marksText(List<Glints.Mark> marks) {
        if (marks.isEmpty()) {
            return "-";
        }
        StringBuilder text = new StringBuilder();
        for (Glints.Mark mark : marks) {
            if (text.length() > 0) {
                text.append(' ');
            }
            text.append(String.format(Locale.ROOT, "%d@%.3f,%.3f⌀%.4f v%d", mark.id, mark.x,
                mark.y, mark.size, mark.views));
            if (mark.sliding) {
                text.append('*');
            }
        }
        return text.toString();
    }

    private static byte[] bytes(ZipFile zip, String name, long limit) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null) {
            throw new IOException("Manca " + name);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = zip.getInputStream(entry)) {
            byte[] buffer = new byte[64 * 1024];
            int read = in.read(buffer);
            while (read > 0) {
                out.write(buffer, 0, read);
                if (out.size() > limit) {
                    throw new IOException("Troppo grande: " + name);
                }
                read = in.read(buffer);
            }
        }
        return out.toByteArray();
    }

    /** I grigi dell'immagine in luma; falso se non si legge o non ha le misure della prova. */
    private static boolean readGreys(byte[] jpeg, int width, int height, byte[] luma)
            throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(jpeg));
        if (image == null || image.getWidth() != width || image.getHeight() != height) {
            return false;
        }
        int[] rgb = image.getRGB(0, 0, width, height, null, 0, width);
        for (int at = 0; at < rgb.length; at++) {
            // Il colore è neutro: i tre canali portano lo stesso grigio
            luma[at] = (byte) ((rgb[at] >> 8) & 0xFF);
        }
        return true;
    }

    private static BufferedImage grey(byte[] luma, int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int value = luma[y * width + x] & 0xFF;
                image.setRGB(x, y, value * 0x010101);
            }
        }
        return image;
    }

    /** Come il sensore la dà, non girata: i segni hanno le stesse coordinate. */
    private static BufferedImage withRings(byte[] luma, int width, int height,
                                           List<Glints.Mark> marks) {
        BufferedImage image = grey(luma, width, height);
        Graphics2D pen = image.createGraphics();
        pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        float unit = width / 360f;
        pen.setStroke(new BasicStroke(2 * unit));
        pen.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.round(14 * unit)));
        for (Glints.Mark mark : marks) {
            pen.setColor(new Color(0xFFC061));
            if (mark.sliding) {
                pen.setColor(new Color(0x8FB0A7));
            }
            float x = (float) (mark.x * width);
            float y = (float) (mark.y * height);
            float radius = Math.max(16 * unit, (float) (mark.size * width / 2) + 10 * unit);
            pen.drawOval(Math.round(x - radius), Math.round(y - radius), Math.round(2 * radius),
                Math.round(2 * radius));
            pen.drawString(String.valueOf(mark.id), x + radius, y - radius);
        }
        pen.dispose();
        return image;
    }

    /** Ciò che c'è in più con la torcia accesa, raddoppiato perché si veda. */
    private static BufferedImage difference(byte[] lit, byte[] dark, int width, int height) {
        byte[] diff = new byte[width * height];
        for (int at = 0; at < diff.length; at++) {
            int value = 2 * ((lit[at] & 0xFF) - (dark[at] & 0xFF));
            diff[at] = (byte) Math.max(0, Math.min(255, value));
        }
        return grey(diff, width, height);
    }
}
