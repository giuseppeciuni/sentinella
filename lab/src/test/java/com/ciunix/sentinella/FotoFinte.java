package com.ciunix.sentinella;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.Random;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Quattro foto da 8 megapixel, come quelle di un telefono, disegnate alla prima richiesta in
 * build/foto-finte: soffitto con rilevatore, sveglia, presa, soffitto più piccolo. La prima è
 * salvata di lato con l'orientamento EXIF 6, come fanno molti telefoni. Il triangolo indica
 * l'alto. Protegge il resoconto PDF e la consegna delle foto dal dipendere da file esterni.
 */
class FotoFinte {

    private static final int LONG = 3264;
    private static final int SHORT = 2448;

    /** Il file foto-numero.jpg, da 1 a 4. */
    static synchronized File foto(int numero) throws Exception {
        File dir = new File(System.getProperty("foto.dir"));
        File file = new File(dir, "foto-" + numero + ".jpg");
        if (file.exists()) {
            return file;
        }
        dir.mkdirs();
        BufferedImage image;
        if (numero == 1) {
            image = diLato(soffitto(SHORT, LONG, 760));
        } else if (numero == 2) {
            image = sveglia(LONG, SHORT);
        } else if (numero == 3) {
            image = presa(LONG, SHORT);
        } else {
            image = soffitto(SHORT, LONG, 520);
        }
        byte[] jpeg = jpeg(image);
        if (numero == 1) {
            jpeg = conOrientamento(jpeg, 6);
        }
        File temp = new File(dir, file.getName() + ".tmp");
        Files.write(temp.toPath(), jpeg);
        temp.renameTo(file);
        return file;
    }

    private static BufferedImage base(int w, int h, Color top, Color bottom) {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setPaint(new GradientPaint(0, 0, top, 0, h, bottom));
        g.fillRect(0, 0, w, h);
        g.dispose();
        // Un po' di grana, come un sensore vero: senza, il JPEG sarebbe troppo piccolo
        Random random = new Random(7);
        for (int y = 0; y < h; y += 2) {
            for (int x = 0; x < w; x += 2) {
                int rgb = image.getRGB(x, y);
                int n = random.nextInt(15) - 7;
                int r = clamp(((rgb >> 16) & 0xFF) + n);
                int gr = clamp(((rgb >> 8) & 0xFF) + n);
                int b = clamp((rgb & 0xFF) + n);
                image.setRGB(x, y, (r << 16) | (gr << 8) | b);
            }
        }
        return image;
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    private static Graphics2D pennello(BufferedImage image) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        return g;
    }

    private static void alto(Graphics2D g) {
        g.setColor(new Color(120, 60, 40));
        g.fill(new Polygon(new int[] {60, 160, 260}, new int[] {220, 60, 220}, 3));
    }

    private static BufferedImage soffitto(int w, int h, int r) {
        BufferedImage image = base(w, h, new Color(236, 232, 224), new Color(186, 180, 168));
        Graphics2D g = pennello(image);
        int cx = w / 2;
        int cy = h / 2;
        g.setColor(new Color(150, 146, 136));
        g.fillOval(cx - r + 50, cy - r + 70, 2 * r, 2 * r);
        g.setColor(new Color(246, 246, 242));
        g.fillOval(cx - r, cy - r, 2 * r, 2 * r);
        g.setColor(new Color(214, 212, 204));
        for (int k = 0; k < 5; k++) {
            int d = 70 * k + 40;
            g.drawOval(cx - r + d, cy - r + d, 2 * (r - d), 2 * (r - d));
        }
        g.setColor(new Color(18, 18, 22));
        g.fillOval(cx + r / 2 - 26, cy + r / 4 - 26, 52, 52);
        g.setColor(new Color(230, 235, 245));
        g.fillOval(cx + r / 2 - 16, cy + r / 4 - 18, 10, 10);
        alto(g);
        g.dispose();
        return image;
    }

    private static BufferedImage sveglia(int w, int h) {
        BufferedImage image = base(w, h, new Color(206, 196, 180), new Color(150, 132, 110));
        Graphics2D g = pennello(image);
        g.setColor(new Color(104, 74, 50));
        g.fillRect(0, h * 72 / 100, w, h);
        g.setColor(new Color(34, 36, 40));
        g.fillRoundRect(w * 28 / 100, h * 36 / 100, w * 44 / 100, h * 38 / 100, 120, 120);
        g.setColor(new Color(12, 14, 16));
        g.fillRoundRect(w * 31 / 100, h * 41 / 100, w * 38 / 100, h * 25 / 100, 60, 60);
        g.setColor(new Color(240, 90, 60));
        for (int i = 0; i < 4; i++) {
            g.fillRect(w * (34 + 8 * i) / 100, h * 47 / 100, w * 5 / 100, h * 12 / 100);
        }
        alto(g);
        g.dispose();
        return image;
    }

    private static BufferedImage presa(int w, int h) {
        BufferedImage image = base(w, h, new Color(222, 218, 208), new Color(196, 190, 178));
        Graphics2D g = pennello(image);
        g.setColor(new Color(248, 248, 245));
        g.fillRoundRect(w / 5, h * 3 / 10, w * 3 / 5, h * 2 / 5, 100, 100);
        g.setColor(new Color(40, 40, 44));
        for (int x : new int[] {33, 50, 67}) {
            for (int dy : new int[] {-7, 0, 7}) {
                g.fillOval(w * x / 100 - 34, h * (50 + dy) / 100 - 34, 68, 68);
            }
        }
        alto(g);
        g.dispose();
        return image;
    }

    /** Ruota di 90 gradi in senso antiorario: l'EXIF 6 dice di girarla indietro per vederla. */
    private static BufferedImage diLato(BufferedImage upright) {
        int w = upright.getWidth();
        int h = upright.getHeight();
        BufferedImage side = new BufferedImage(h, w, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = side.createGraphics();
        g.translate(0, w);
        g.rotate(-Math.PI / 2);
        g.drawImage(upright, 0, 0, null);
        g.dispose();
        return side;
    }

    private static byte[] jpeg(BufferedImage image) throws Exception {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(0.92f);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(out);
            writer.write(null, new IIOImage(image, null, null), param);
        }
        writer.dispose();
        return bytes.toByteArray();
    }

    /** Aggiunge subito dopo l'inizio del JPEG un blocco EXIF con il solo orientamento. */
    private static byte[] conOrientamento(byte[] jpeg, int orientation) {
        byte[] exif = {
            (byte) 0xFF, (byte) 0xE1, 0, 34, 'E', 'x', 'i', 'f', 0, 0,
            'M', 'M', 0, 0x2A, 0, 0, 0, 8,
            0, 1,
            0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0,
            0, 0, 0, 0
        };
        byte[] out = new byte[jpeg.length + exif.length];
        System.arraycopy(jpeg, 0, out, 0, 2);
        System.arraycopy(exif, 0, out, 2, exif.length);
        System.arraycopy(jpeg, 2, out, 2 + exif.length, jpeg.length - 2);
        return out;
    }
}
