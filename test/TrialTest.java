package com.ciunix.sentinella;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Collaudo su PC delle prove di «Cerca un obiettivo»: prova.txt si scrive e si rilegge uguale, e
 * un file venuto da fuori non porta altrove. Prepara anche una prova finta, un obiettivo che brilla
 * solo con la torcia, su cui far girare tools/ProvaRiflessi.java.
 * Uso: java -cp OUT com.ciunix.sentinella.TrialTest
 */
public class TrialTest {

    private static final int WIDTH = 320;
    private static final int HEIGHT = 240;
    private static final long FRAME_NS = 33333333L;

    private static int failures = 0;
    private static int passed = 0;

    public static void main(String[] args) throws IOException {
        testRoundTrip();
        testHostile();
        testNarrower();
        File made = synthetic(new File(System.getProperty("java.io.tmpdir"),
            "sentinella-prova-finta.zip"));
        System.out.println("Prova finta: " + made);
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

    // ---------------------------------------------------------------- prove

    private static void testRoundTrip() throws IOException {
        Trial trial = new Trial();
        trial.model = "Google Pixel 7";
        trial.android = "15";
        trial.width = 1280;
        trial.height = 960;
        trial.degrees = 49.5;
        trial.orientation = 90;
        trial.compensation = -6;
        trial.blinking = false;
        trial.answer = Trial.Answer.YES;
        trial.note = "telecamera IP bianca,\tobiettivo\nin alto";
        trial.skipped = 1;
        List<Glints.Mark> marks = Arrays.asList(new Glints.Mark(3, 0.5123, 0.25, 0.006, 2, false),
            new Glints.Mark(4, 0.1, 0.9, 0.01, 1, true));
        trial.frames.add(new Trial.Frame(0, Trial.fileOf(0), true, false, true, true, "HOLD",
            new ArrayList<Glints.Mark>()));
        trial.frames.add(new Trial.Frame(33333333L, "-", true, true, false, true, "CHECKING",
            marks));
        StringWriter out = new StringWriter();
        trial.write(out);
        Trial back = Trial.read(new StringReader(out.toString()));
        check("rilettura: modello e misure", "Google Pixel 7 1280x960 90 -6",
            back.model + " " + back.width + "x" + back.height + " " + back.orientation + " "
            + back.compensation);
        check("rilettura: luce, risposta e saltate", "false YES 1",
            back.blinking + " " + back.answer + " " + back.skipped);
        check("la nota resta su una riga", "telecamera IP bianca, obiettivo in alto", back.note);
        check("rilettura: immagini", 2, back.frames.size());
        Trial.Frame second = back.frames.get(1);
        check("rilettura: immagine saltata e stato", "false 33333333 true true false CHECKING",
            second.saved() + " " + second.time + " " + second.torch + " " + second.hold + " "
            + second.asks + " " + second.hint);
        Glints.Mark mark = second.marks.get(0);
        check("rilettura: segni", "2 3 0.5123 0.25 2 false true",
            second.marks.size() + " " + mark.id + " " + mark.x + " " + mark.y + " " + mark.views
            + " " + mark.sliding + " " + second.marks.get(1).sliding);
    }

    private static void testHostile() {
        check("un nome che porta fuori dallo zip è rifiutato", true,
            fails("sentinella-prova\t1\nmisure\t10\t10\nf\t0\t../x.jpg\t1\t0\t1\t1\tHOLD\t-\n"));
        check("un file qualsiasi non è una prova", true, fails("ciao\n"));
        check("misure assurde rifiutate", true, fails("sentinella-prova\t1\nmisure\t0\t99999\n"));
    }

    private static boolean fails(String text) {
        try {
            Trial.read(new StringReader(text));
            return false;
        } catch (IOException error) {
            return true;
        }
    }

    private static void testNarrower() {
        check("metà larghezza di 90 gradi: 53,1 gradi", "53.1",
            String.format(java.util.Locale.ROOT, "%.1f", Trial.narrower(90, 640, 1280)));
    }

    // ---------------------------------------------------------------- prova finta

    /**
     * Una parete scura con la sua trama e un obiettivo che rimanda la torcia, ripresa da ferma
     * per quattro secondi. La torcia risponde con due immagini di ritardo; Glints decide come sul
     * telefono, e ciò che dice finisce in prova.txt come lo scriverebbe l'app.
     */
    private static File synthetic(File target) throws IOException {
        Random random = new Random(5);
        Glints glints = new Glints(WIDTH, HEIGHT, 50, true);
        Trial trial = new Trial();
        trial.model = "prova finta";
        trial.android = "-";
        trial.width = WIDTH;
        trial.height = HEIGHT;
        trial.degrees = 50;
        trial.answer = Trial.Answer.YES;
        trial.note = "obiettivo al centro";
        float[] wall = new float[WIDTH * HEIGHT];
        for (int at = 0; at < wall.length; at++) {
            wall[at] = 0.3f + 0.2f * random.nextFloat();
        }
        boolean[] asked = new boolean[200];
        byte[] luma = new byte[WIDTH * HEIGHT];
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(target))) {
            for (int index = 0; index < 120; index++) {
                boolean torch = index < 2 || asked[index - 2];
                for (int at = 0; at < luma.length; at++) {
                    double light = 0.04;
                    if (torch) {
                        light = light + 0.5;
                    }
                    luma[at] = (byte) clamp(200 * wall[at] * light + random.nextGaussian());
                }
                if (torch) {
                    spot(luma, 165, 118);
                }
                long time = index * FRAME_NS;
                glints.add(luma, time);
                asked[index] = glints.torch();
                String file = Trial.fileOf(index);
                zip.putNextEntry(new ZipEntry(file));
                zip.write(jpeg(luma));
                zip.closeEntry();
                trial.frames.add(new Trial.Frame(time, file, torch, glints.checking(),
                    glints.torch(), glints.visible(), glints.hint().name(), glints.marks()));
            }
            zip.putNextEntry(new ZipEntry(Trial.TEXT));
            trial.write(new OutputStreamWriter(zip, StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        check("prova finta: il motore ha segnato l'obiettivo", true,
            !glints.marks().isEmpty());
        return target;
    }

    private static void spot(byte[] luma, int cx, int cy) {
        for (int y = cy - 4; y <= cy + 4; y++) {
            for (int x = cx - 4; x <= cx + 4; x++) {
                double far = (x - cx) * (x - cx) + (y - cy) * (y - cy);
                int at = y * WIDTH + x;
                luma[at] = (byte) clamp((luma[at] & 0xFF) + 600 * Math.exp(-far / 2.4));
            }
        }
    }

    private static int clamp(double value) {
        return (int) Math.max(0, Math.min(255, Math.round(value)));
    }

    /** JPEG grigio di qualità 95, come lo scrive il telefono. */
    private static byte[] jpeg(byte[] luma) throws IOException {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_BYTE_GRAY);
        image.getRaster().setDataElements(0, 0, WIDTH, HEIGHT, luma);
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(0.95f);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
            writer.setOutput(stream);
            writer.write(null, new IIOImage(image, null, null), param);
        }
        writer.dispose();
        return out.toByteArray();
    }
}
