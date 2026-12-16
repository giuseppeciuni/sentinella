package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Collaudo su PC della ricerca dei riflessi, senza Android: una piccola scena finta ripresa da una
 * mano che trema, con la torcia che risponde in ritardo a ciò che chiede il motore.
 * Uso: java -cp OUT com.ciunix.sentinella.GlintsTest
 */
public class GlintsTest {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 360;
    private static final double DEGREES = 50;
    private static final double FRAME_S = 1 / 30.0;
    private static final long MS = 1000000L;

    private static int failures = 0;
    private static int passed = 0;

    public static void main(String[] args) {
        testLensInTheDark();
        testOwnLights();
        testAmongLights();
        testShapes();
        testLatency();
        testStepAside();
        testBrightRoom();
        testSliding();
        testSteadyLight();
        testAmongScrews();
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

    private static void testLensInTheDark() {
        Room room = new Room(1, 3, true);
        room.lens = room.add(Spot.LENS, 225, 165, 3.5, 0);
        room.run(5);
        check("obiettivo al buio con la mano che trema: segnato", true, room.marked(room.lens));
        room.step(6);
        room.run(2.5);
        check("obiettivo seguito mentre la mano si sposta", true, room.marked(room.lens));
        check("mai due accensioni a meno di 500 ms", true, room.closest >= 500 * MS);
    }

    private static void testOwnLights() {
        Room room = new Room(2, 3, true);
        room.add(Spot.LAMP, 150, 150, 6, 0);
        room.add(Spot.LED, 315, 195, 3, 0);
        room.run(6);
        check("lampada accesa e spia che lampeggia da sé: nessun segno", 0, room.marks());
        check("ha confrontato davvero", true, room.checks > 0);
    }

    private static void testAmongLights() {
        Room room = new Room(8, 3, true);
        room.lens = room.add(Spot.LENS, 240, 180, 3.5, 0);
        for (int index = 0; index < 20; index++) {
            room.add(Spot.LAMP, 60 + (index % 5) * 90, 60 + (index / 5) * 75, 3, 0);
        }
        room.run(6);
        check("obiettivo fra venti spie accese da sé: segnato", true, room.marked(room.lens));
        check("obiettivo fra venti spie: solo lui", 1, room.marks());
    }

    private static void testShapes() {
        Room room = new Room(3, 3, true);
        room.add(Spot.STREAK, 188, 150, 3, 0);
        room.add(Spot.WIDE, 315, 210, 30, 0);
        room.run(6);
        check("riflesso allungato e riflesso largo: nessun segno", 0, room.marks());
    }

    private static void testLatency() {
        for (int late : new int[] {2, 12}) {
            Room room = new Room(4, late, true);
            room.lens = room.add(Spot.LENS, 248, 188, 3, 0);
            room.run(6);
            check("obiettivo trovato con la torcia in ritardo di " + late + " fotogrammi", true,
                room.marked(room.lens));
            check("ritardo " + late + ": mai due accensioni a meno di 500 ms", true,
                room.closest >= 500 * MS);
        }
    }

    private static void testStepAside() {
        Room room = new Room(9, 3, true);
        room.run(5);
        int before = room.checks;
        // Passo di lato tenendo inquadrato lo stesso oggetto: l'immagine torna quasi dov'era
        room.step(2);
        room.run(0.4);
        room.step(-2);
        room.run(2);
        check("passo di lato e di nuovo fermi: un altro confronto", true, room.checks > before);
    }

    private static void testBrightRoom() {
        Room room = new Room(5, 3, true);
        room.ambient = 12;
        room.add(Spot.LENS, 248, 188, 3, 0);
        room.run(4);
        check("stanza chiara: lo dice", Glints.Hint.TOO_BRIGHT, room.glints.hint());
        int before = room.switches;
        room.run(3);
        check("stanza chiara: smette di lampeggiare", before, room.switches);
    }

    private static void testSliding() {
        Room room = new Room(6, 3, true);
        room.lens = room.add(Spot.LENS, 195, 180, 3, 0);
        Spot gloss = room.add(Spot.GLOSS, 300, 172, 3, 0.8);
        room.run(5);
        check("il riflesso lucido, da fermi, è da controllare", true, room.marked(gloss));
        room.step(4);
        room.run(1.5);
        room.step(4);
        room.run(1.5);
        check("il riflesso che scivola è segnalato", true, room.sliding(gloss));
        check("l'obiettivo non scivola", false, room.sliding(room.lens));
    }

    private static void testSteadyLight() {
        Room room = new Room(7, 3, false);
        room.lens = room.add(Spot.LENS, 225, 195, 3.5, 0);
        room.run(6);
        check("luce fissa: la torcia non si spegne mai", 0, room.offs);
        check("luce fissa: obiettivo segnato", true, room.marked(room.lens));
    }

    private static void testAmongScrews() {
        Room room = new Room(10, 3, true);
        // Quattro teste di vite: brillano solo con la torcia e da ogni posto, come un obiettivo
        for (int index = 0; index < 4; index++) {
            room.add(Spot.LENS, 120 + index * 80, 110, 2.5, 0);
        }
        room.run(5);
        // Dopo il passo di lato l'obiettivo entra nel suo cono: le viti hanno già più viste
        room.lens = room.add(Spot.LENS, 250, 230, 4, 0);
        room.step(3);
        room.run(5);
        check("obiettivo dopo quattro viti già segnate: è fra i segni", true,
            room.marked(room.lens));
    }

    // ---------------------------------------------------------------- scena

    /** Un puntino luminoso attaccato alla trama dell'oggetto. */
    private static final class Spot {
        static final int LENS = 0;
        static final int LAMP = 1;
        static final int LED = 2;
        static final int STREAK = 3;
        static final int WIDE = 4;
        static final int GLOSS = 5;

        int kind;
        double x;
        double y;
        double size;
        /** Per GLOSS: quanta parte dello spostamento della mano segue invece della trama. */
        double slide;
        double screenX;
        double screenY;
    }

    /** La stanza, la mano, la torcia e la fotocamera, in pixel dell'immagine. */
    private static final class Room {
        final Glints glints;
        final Random random;
        final int late;
        final List<Spot> spots = new ArrayList<Spot>();
        final float[] texture = new float[1024 * 1024];
        final float[] grain = new float[1 << 16];
        final byte[] luma = new byte[WIDTH * HEIGHT];
        final List<Boolean> asked = new ArrayList<Boolean>();
        Spot lens;
        /** Luce della stanza; quella della torcia vale 0,5 al centro. */
        double ambient = 0.02;
        /** Esposizione automatica: si ferma durante i confronti. */
        double gain = 400;
        double time = 0;
        int frame = 0;
        /** Dove guarda la mano, in pixel, e dove vuole andare. */
        double handX = 0;
        double handY = 0;
        double aimX = 0;
        double driftX = 0;
        double driftY = 0;
        int switches = 0;
        int offs = 0;
        int checks = 0;
        long lastOn = -10000 * MS;
        long closest = Long.MAX_VALUE;
        boolean checking = false;

        Room(long seed, int late, boolean blinking) {
            random = new Random(seed);
            this.late = late;
            glints = new Glints(WIDTH, HEIGHT, DEGREES, blinking);
            // Trama di legno e stoffa: rumore a due scale, fra 0,25 e 0,6
            float[] coarse = new float[64 * 64];
            for (int index = 0; index < coarse.length; index++) {
                coarse[index] = random.nextFloat();
            }
            for (int index = 0; index < grain.length; index++) {
                grain[index] = (float) (random.nextGaussian() * 1.5);
            }
            for (int y = 0; y < 1024; y++) {
                for (int x = 0; x < 1024; x++) {
                    double big = smooth(coarse, x / 16.0, y / 16.0);
                    texture[y * 1024 + x] = (float) (0.25 + 0.25 * big + 0.1 * random.nextFloat());
                }
            }
        }

        private static double smooth(float[] grid, double x, double y) {
            int left = (int) x;
            int top = (int) y;
            double fx = x - left;
            double fy = y - top;
            double a = grid[(top & 63) * 64 + (left & 63)];
            double b = grid[(top & 63) * 64 + ((left + 1) & 63)];
            double c = grid[((top + 1) & 63) * 64 + (left & 63)];
            double d = grid[((top + 1) & 63) * 64 + ((left + 1) & 63)];
            return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy;
        }

        Spot add(int kind, double x, double y, double size, double slide) {
            Spot spot = new Spot();
            spot.kind = kind;
            spot.x = x;
            spot.y = y;
            spot.size = size;
            spot.slide = slide;
            spots.add(spot);
            return spot;
        }

        /** La mano si sposta di lato: la scena scorre di "degrees" gradi. */
        void step(double degrees) {
            aimX = aimX + degrees * WIDTH / DEGREES;
        }

        void run(double seconds) {
            double end = time + seconds;
            while (time < end) {
                frame();
            }
        }

        private void frame() {
            // Deriva lenta e tremore a 8-10 Hz, come una mano che cerca di stare ferma
            driftX = driftX * 0.97 + random.nextGaussian() * 0.25;
            driftY = driftY * 0.97 + random.nextGaussian() * 0.25;
            // Un passo di lato dura quasi un secondo
            handX = handX + Math.max(-3, Math.min(3, aimX - handX));
            double shakeX = 0.6 * Math.sin(time * 2 * Math.PI * 8.3) + driftX;
            double shakeY = 0.6 * Math.sin(time * 2 * Math.PI * 9.1 + 1) + driftY;
            double viewX = handX + shakeX;
            double viewY = handY + shakeY;
            double torch = 1;
            int from = Math.max(0, asked.size() - late);
            if (asked.size() >= late && !asked.get(from)) {
                torch = 0;
            }
            draw(viewX, viewY, torch);
            long now = (long) (time * 1e9) + 1000 * MS;
            glints.add(luma, now);
            boolean on = glints.torch();
            if (on && !asked.isEmpty() && !asked.get(asked.size() - 1)) {
                switches = switches + 1;
                closest = Math.min(closest, now - lastOn);
                lastOn = now;
            }
            if (!on) {
                offs = offs + 1;
            }
            asked.add(on);
            if (glints.checking() && !checking) {
                checks = checks + 1;
            }
            checking = glints.checking();
            time = time + FRAME_S;
            frame = frame + 1;
        }

        private void draw(double viewX, double viewY, double torch) {
            int noise = random.nextInt(grain.length);
            double sum = 0;
            for (int y = 0; y < HEIGHT; y++) {
                double fy = y + viewY + 200;
                int top = (int) fy;
                double partY = fy - top;
                double dy = (y - HEIGHT / 2.0) / HEIGHT;
                for (int x = 0; x < WIDTH; x++) {
                    double fx = x + viewX + 200;
                    int left = (int) fx;
                    double partX = fx - left;
                    int at = ((top & 1023) << 10) + (left & 1023);
                    int below = (((top + 1) & 1023) << 10) + (left & 1023);
                    double albedo = (texture[at] * (1 - partX)
                        + texture[(at & ~1023) + ((left + 1) & 1023)] * partX) * (1 - partY)
                        + (texture[below] * (1 - partX)
                        + texture[(below & ~1023) + ((left + 1) & 1023)] * partX) * partY;
                    double dx = (x - WIDTH / 2.0) / WIDTH;
                    double beam = torch * Math.exp(-(dx * dx + dy * dy) * 3);
                    double value = gain * albedo * (ambient + 0.5 * beam);
                    sum = sum + value;
                    noise = (noise + 40503) & (grain.length - 1);
                    luma[y * WIDTH + x] = (byte) clamp(value + grain[noise]);
                }
            }
            if (!glints.checking()) {
                gain = gain * Math.pow(60 * WIDTH * HEIGHT / sum, 0.5);
            }
            for (Spot spot : spots) {
                double sx = spot.x - viewX + spot.slide * handX;
                double sy = spot.y - viewY;
                spot.screenX = sx;
                spot.screenY = sy;
                double level = torch;
                if (spot.kind == Spot.LAMP) {
                    level = 1;
                } else if (spot.kind == Spot.LED) {
                    level = ((int) (time / 0.55)) % 2;
                }
                if (level > 0) {
                    paint(spot, sx, sy, level);
                }
            }
        }

        private void paint(Spot spot, double cx, double cy, double level) {
            double across = spot.size / 2.2;
            double along = across;
            double strength = 600 * level * gain / 400;
            if (spot.kind == Spot.STREAK) {
                along = across * 5;
            } else if (spot.kind == Spot.WIDE) {
                strength = 120 * level * gain / 400;
            }
            int reach = (int) Math.ceil(along * 3 + 2);
            for (int y = (int) cy - reach; y <= (int) cy + reach; y++) {
                for (int x = (int) cx - reach; x <= (int) cx + reach; x++) {
                    if (x < 0 || y < 0 || x >= WIDTH || y >= HEIGHT) {
                        continue;
                    }
                    double u = (x + 0.5 - cx) / along;
                    double v = (y + 0.5 - cy) / across;
                    double add = strength * Math.exp(-(u * u + v * v) / 2);
                    int at = y * WIDTH + x;
                    luma[at] = (byte) clamp((luma[at] & 0xFF) + add);
                }
            }
        }

        private static int clamp(double value) {
            return (int) Math.max(0, Math.min(255, Math.round(value)));
        }

        int marks() {
            return glints.marks().size();
        }

        private Glints.Mark near(Spot spot) {
            for (Glints.Mark mark : glints.marks()) {
                double far = Math.hypot(mark.x * WIDTH - spot.screenX, mark.y * HEIGHT
                    - spot.screenY);
                if (far < 0.6 * WIDTH / DEGREES) {
                    return mark;
                }
            }
            return null;
        }

        boolean marked(Spot spot) {
            return near(spot) != null;
        }

        boolean sliding(Spot spot) {
            Glints.Mark mark = near(spot);
            return mark != null && mark.sliding;
        }
    }
}
