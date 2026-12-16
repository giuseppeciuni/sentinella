package com.ciunix.sentinella;

import java.util.Arrays;
import java.util.Comparator;

/**
 * Cerca nell'immagine a piena risoluzione i puntini chiari e compatti, e ne misura forma,
 * grandezza e forza. Un puntino interessa solo se spicca su tutti gli altri dettagli della scena:
 * i pallini bianchi di una stoffa scura sono tanti e uguali, un riflesso no.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class GlintsSpots {

    /** Diametro, in gradi, oltre il quale è vetro, specchio o lampada. */
    static final double LARGE_DEGREES = 1.2;
    /** Contrasto minimo di un dettaglio e di un puntino da segnare, in livelli di grigio. */
    private static final int DETAIL = 30;
    private static final int CONTRAST = 42;
    /**
     * Quanto deve brillare al buio un puntino per essere una luce sua: meno di così può essere il
     * rumore del pixel più chiaro lì intorno.
     */
    static final int GLOW = 15;
    /** Lunghezza diviso larghezza, dai momenti. */
    private static final double MAX_STRETCH = 1.8;
    /** Quanta parte della sua ellisse deve riempire: le lettere e gli anelli no. */
    private static final double MIN_FILL = 0.72;
    /** Con più dettagli di così forti quasi quanto lui, un puntino non spicca. */
    static final int MANY = 8;
    private static final double ALIKE = 0.6;
    private static final int MAX_SPOTS = 256;
    private static final Comparator<Spot> STRONGER = new Comparator<Spot>() {
        @Override
        public int compare(Spot first, Spot second) {
            return Double.compare(second.power, first.power);
        }
    };

    /** Un puntino misurato, in pixel e livelli di grigio. */
    static class Spot {
        double x;
        double y;
        /** Diametro a metà altezza. */
        double size;
        double peak;
        double ground;
        double stretch;
        double fill;
        /** Contrasto in luce, da 0 a 1, e luce totale: i grigi non sono proporzionali alla luce. */
        double power;
        double flux;
        /** Vero se è più grande di quanto può essere un obiettivo. */
        boolean wide;
        /** Vero se per forma e contrasto può essere un riflesso. */
        boolean shaped;
        /** Vero se brilla anche a torcia spenta: una luce sua, non un riflesso. */
        boolean own;
        /** Vero se in più spicca sugli altri puntini che ci sono solo con la torcia. */
        boolean good;
    }

    private final int width;
    private final int height;
    private final double pixelsPerDegree;
    /** Semilato della finestra in cui si misura un puntino. */
    private final int reach;
    private final int side;
    private final double[] light = new double[256];
    private final int[] stack;
    private final int[] seen;
    private int stamp = 0;
    private byte[] claimed = new byte[0];

    final Spot[] spots = new Spot[MAX_SPOTS];
    int count = 0;
    /** Quanti puntini forti e compatti c'erano nell'ultima ricerca, anche senza spiccare. */
    int bright = 0;

    GlintsSpots(int width, int height, double pixelsPerDegree) {
        this.width = width;
        this.height = height;
        this.pixelsPerDegree = pixelsPerDegree;
        reach = (int) Math.ceil(LARGE_DEGREES / 2 * 1.5 * pixelsPerDegree) + 3;
        side = 2 * reach + 1;
        stack = new int[side * side];
        seen = new int[side * side];
        for (int index = 0; index < MAX_SPOTS; index++) {
            spots[index] = new Spot();
        }
        for (int value = 0; value < light.length; value++) {
            light[value] = Math.pow(value / 255.0, 2.2);
        }
    }

    // ---------------------------------------------------------------- tutta l'immagine

    /**
     * Cerca in tutta l'immagine. ground: i grigi medi di caselle larghe "cell" pixel. dark: un
     * fotogramma a torcia spenta di poco prima, oppure null: ciò che brilla anche lì non conta.
     */
    void find(byte[] luma, byte[] ground, int across, int down, int cell, byte[] dark) {
        count = 0;
        if (claimed.length != ground.length) {
            claimed = new byte[ground.length];
        }
        Arrays.fill(claimed, (byte) 0);
        int far = Math.max(2, (int) Math.round(LARGE_DEGREES * pixelsPerDegree / cell));
        for (int row = 0; row < down; row++) {
            for (int column = 0; column < across; column++) {
                int at = row * across + column;
                if (claimed[at] != 0) {
                    continue;
                }
                int around = around(ground, across, down, column, row, far);
                int limit = around + DETAIL;
                if (limit < 254) {
                    int found = brightest(luma, column * cell, row * cell, cell, limit);
                    if (found >= 0) {
                        examine(luma, found, around, across, down, cell);
                    }
                }
            }
        }
        for (int index = 0; index < count; index++) {
            Spot spot = spots[index];
            spot.own = dark != null && glow(dark, spot.x, spot.y, 0.3 * pixelsPerDegree, spot.size)
                > Math.max(GLOW, 0.35 * (spot.peak - spot.ground));
        }
        compare();
        // I più forti per primi: se le tracce non bastano per tutti, restano a loro
        Arrays.sort(spots, 0, count, STRONGER);
    }

    /** Media dei grigi intorno a una casella, abbastanza lontano da non toccare il puntino. */
    private static int around(byte[] ground, int across, int down, int column, int row, int far) {
        int left = Math.max(0, column - far);
        int right = Math.min(across - 1, column + far);
        int top = Math.max(0, row - far) * across;
        int bottom = Math.min(down - 1, row + far) * across;
        int middle = row * across;
        int sum = (ground[top + left] & 0xFF) + (ground[top + column] & 0xFF)
            + (ground[top + right] & 0xFF) + (ground[middle + left] & 0xFF)
            + (ground[middle + right] & 0xFF) + (ground[bottom + left] & 0xFF)
            + (ground[bottom + column] & 0xFF) + (ground[bottom + right] & 0xFF);
        return sum >> 3;
    }

    /** Posizione del punto più chiaro di una casella, se supera il limite, altrimenti -1. */
    private int brightest(byte[] luma, int left, int top, int cell, int limit) {
        int best = limit;
        int found = -1;
        for (int y = top; y < top + cell; y++) {
            int from = y * width + left;
            for (int at = from; at < from + cell; at++) {
                int value = luma[at] & 0xFF;
                if (value > best) {
                    best = value;
                    found = at;
                }
            }
        }
        return found;
    }

    private void examine(byte[] luma, int found, int around, int across, int down, int cell) {
        int top = climb(luma, found);
        int x = top % width;
        int y = top / width;
        for (int index = 0; index < count; index++) {
            Spot other = spots[index];
            if (Math.hypot(other.x - x, other.y - y) < other.size / 2 + 1.5) {
                return;
            }
        }
        Spot spot = room();
        measure(luma, x, y, around, spot);
        // Una macchia larga occupa solo la sua casella: accanto può esserci un puntino vero
        double radius = spot.size * 0.75 + 1;
        if (spot.wide) {
            radius = 1;
        }
        int left = Math.max(0, (int) ((spot.x - radius) / cell));
        int right = Math.min(across - 1, (int) ((spot.x + radius) / cell));
        int high = Math.max(0, (int) ((spot.y - radius) / cell));
        int low = Math.min(down - 1, (int) ((spot.y + radius) / cell));
        for (int row = high; row <= low; row++) {
            for (int column = left; column <= right; column++) {
                claimed[row * across + column] = 1;
            }
        }
        if (spot.wide || spot.peak - spot.ground < DETAIL) {
            return;
        }
        if (count < MAX_SPOTS) {
            count = count + 1;
        }
    }

    /** Posto per un altro puntino: a elenco pieno, quello del più debole. */
    private Spot room() {
        if (count < MAX_SPOTS) {
            return spots[count];
        }
        Spot weakest = spots[0];
        for (Spot spot : spots) {
            if (spot.power < weakest.power) {
                weakest = spot;
            }
        }
        return weakest;
    }

    /** Sale di pixel in pixel fino al punto più chiaro lì intorno. */
    private int climb(byte[] luma, int from) {
        int at = from;
        for (int step = 0; step < reach; step++) {
            int x = at % width;
            int y = at / width;
            if (x < 1 || y < 1 || x >= width - 1 || y >= height - 1) {
                return at;
            }
            int best = at;
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int next = at + dy * width + dx;
                    if ((luma[next] & 0xFF) > (luma[best] & 0xFF)) {
                        best = next;
                    }
                }
            }
            if (best == at) {
                return at;
            }
            at = best;
        }
        return at;
    }

    /** Decide quali puntini spiccano sugli altri dettagli della stessa immagine. */
    private void compare() {
        bright = 0;
        for (int index = 0; index < count; index++) {
            Spot spot = spots[index];
            // Solo ciò che c'è con la torcia fa concorrenza: lampade e spie accese da sé no
            int alike = 0;
            for (int other = 0; other < count; other++) {
                if (!spots[other].own && spots[other].power >= spot.power * ALIKE) {
                    alike = alike + 1;
                }
            }
            spot.shaped = !spot.own && isCompact(spot) && spot.peak - spot.ground >= CONTRAST;
            if (spot.shaped && spot.peak >= 250) {
                bright = bright + 1;
            }
            spot.good = spot.shaped && alike <= MANY;
        }
    }

    static boolean isCompact(Spot spot) {
        return !spot.wide && spot.stretch <= MAX_STRETCH && spot.fill >= MIN_FILL;
    }

    // ---------------------------------------------------------------- un puntino solo

    /**
     * Misura la macchia chiara che contiene (x, y): tutti i pixel attaccati, più chiari della
     * metà fra il fondo e il punto più alto.
     */
    private void measure(byte[] luma, int x, int y, double around, Spot spot) {
        int peak = luma[y * width + x] & 0xFF;
        spot.x = x + 0.5;
        spot.y = y + 0.5;
        spot.peak = peak;
        spot.ground = around;
        spot.wide = false;
        spot.good = false;
        int level = (int) Math.ceil((around + peak) / 2);
        stamp = stamp + 1;
        int left = x - reach;
        int top = y - reach;
        int waiting = 0;
        stack[waiting] = reach * side + reach;
        seen[stack[waiting]] = stamp;
        waiting = 1;
        int pixels = 0;
        double weight = 0;
        double sumX = 0;
        double sumY = 0;
        double sumXx = 0;
        double sumYy = 0;
        double sumXy = 0;
        double flatX = 0;
        double flatY = 0;
        double flatXx = 0;
        double flatYy = 0;
        double flatXy = 0;
        double flux = 0;
        while (waiting > 0) {
            waiting = waiting - 1;
            int at = stack[waiting];
            int column = at % side;
            int row = at / side;
            if (column == 0 || row == 0 || column == side - 1 || row == side - 1) {
                spot.wide = true;
                spot.size = side;
                return;
            }
            int value = luma[(top + row) * width + left + column] & 0xFF;
            double share = value - level + 1;
            int dx = column - reach;
            int dy = row - reach;
            pixels = pixels + 1;
            weight = weight + share;
            sumX = sumX + share * dx;
            sumY = sumY + share * dy;
            sumXx = sumXx + share * dx * dx;
            sumYy = sumYy + share * dy * dy;
            sumXy = sumXy + share * dx * dy;
            flatX = flatX + dx;
            flatY = flatY + dy;
            flatXx = flatXx + dx * dx;
            flatYy = flatYy + dy * dy;
            flatXy = flatXy + dx * dy;
            flux = flux + light[value];
            for (int way = 0; way < 4; way++) {
                int nextColumn = column;
                int nextRow = row;
                if (way == 0) {
                    nextColumn = column - 1;
                } else if (way == 1) {
                    nextColumn = column + 1;
                } else if (way == 2) {
                    nextRow = row - 1;
                } else {
                    nextRow = row + 1;
                }
                int next = nextRow * side + nextColumn;
                int imageX = left + nextColumn;
                int imageY = top + nextRow;
                if (seen[next] != stamp && imageX >= 0 && imageY >= 0 && imageX < width
                        && imageY < height && (luma[imageY * width + imageX] & 0xFF) >= level) {
                    seen[next] = stamp;
                    stack[waiting] = next;
                    waiting = waiting + 1;
                }
            }
        }
        spot.x = x + 0.5 + sumX / weight;
        spot.y = y + 0.5 + sumY / weight;
        spot.size = 2 * Math.sqrt(pixels / Math.PI);
        spot.wide = spot.size > LARGE_DEGREES * pixelsPerDegree;
        // Un dodicesimo: quanto è largo già un pixel da solo
        double xx = sumXx / weight - sumX / weight * sumX / weight + 1 / 12.0;
        double yy = sumYy / weight - sumY / weight * sumY / weight + 1 / 12.0;
        double xy = sumXy / weight - sumX / weight * sumY / weight;
        double middle = (xx + yy) / 2;
        double half = Math.sqrt((xx - yy) * (xx - yy) / 4 + xy * xy);
        spot.stretch = Math.sqrt((middle + half) / Math.max(1e-6, middle - half));
        xx = flatXx / pixels - flatX / pixels * flatX / pixels + 1 / 12.0;
        yy = flatYy / pixels - flatY / pixels * flatY / pixels + 1 / 12.0;
        xy = flatXy / pixels - flatX / pixels * flatY / pixels;
        spot.fill = pixels / (4 * Math.PI * Math.sqrt(Math.max(1e-6, xx * yy - xy * xy)));
        double dim = light[(int) Math.max(0, Math.min(255, around))];
        spot.power = light[peak] - dim;
        spot.flux = flux - pixels * dim;
    }

    /**
     * Cerca vicino a (x, y) il puntino largo circa "size" e lo misura. Falso se lì, entro
     * "radius" pixel, non c'è niente che superi il fondo di almeno "least" livelli.
     */
    boolean near(byte[] luma, double x, double y, double radius, double size, double least,
                 Spot spot) {
        int left = (int) Math.max(1, Math.floor(x - radius));
        int right = (int) Math.min(width - 2, Math.ceil(x + radius));
        int top = (int) Math.max(1, Math.floor(y - radius));
        int bottom = (int) Math.min(height - 2, Math.ceil(y + radius));
        double best = 0;
        int found = -1;
        for (int row = top; row <= bottom; row++) {
            for (int column = left; column <= right; column++) {
                int at = row * width + column;
                double far = Math.hypot(column + 0.5 - x, row + 0.5 - y);
                if (far <= radius + 0.5) {
                    // Media di tre pixel in croce: un pixel impazzito da solo non conta
                    double value = (luma[at] & 0xFF) * 2 + (luma[at - 1] & 0xFF)
                        + (luma[at + 1] & 0xFF) + (luma[at - width] & 0xFF)
                        + (luma[at + width] & 0xFF);
                    value = value * (1 - 0.15 * far / radius);
                    if (value > best) {
                        best = value;
                        found = at;
                    }
                }
            }
        }
        if (found < 0) {
            return false;
        }
        int peak = climb(luma, found);
        if (Math.hypot(peak % width + 0.5 - x, peak / width + 0.5 - y) > radius + size / 2 + 2) {
            return false;
        }
        double ground = ring(luma, peak % width, peak / width, size / 2 * 1.4 + 4);
        if ((luma[peak] & 0xFF) - ground < least) {
            return false;
        }
        measure(luma, peak % width, peak / width, ground, spot);
        return true;
    }

    /** Grigio di mezzo su una circonferenza. */
    private double ring(byte[] luma, int x, int y, double radius) {
        int sum = 0;
        int count = 0;
        int high = 0;
        int second = 0;
        int third = 0;
        for (int index = 0; index < 16; index++) {
            int column = x + (int) Math.round(radius * Math.cos(index * Math.PI / 8));
            int row = y + (int) Math.round(radius * Math.sin(index * Math.PI / 8));
            if (column >= 0 && row >= 0 && column < width && row < height) {
                int value = luma[row * width + column] & 0xFF;
                sum = sum + value;
                count = count + 1;
                // I tre punti più chiari possono essere un altro riflesso lì accanto
                if (value > high) {
                    third = second;
                    second = high;
                    high = value;
                } else if (value > second) {
                    third = second;
                    second = value;
                } else if (value > third) {
                    third = value;
                }
            }
        }
        if (count < 6) {
            return 0;
        }
        return (sum - high - second - third) / (double) (count - 3);
    }

    /**
     * Quanto il pixel più chiaro entro "radius" da (x, y) supera il grigio tutto intorno. Un pixel
     * solo, non una media: un pixel caldo del sensore è largo uno.
     */
    double glow(byte[] luma, double x, double y, double radius, double size) {
        int left = (int) Math.max(0, Math.floor(x - radius));
        int right = (int) Math.min(width - 1, Math.ceil(x + radius));
        int top = (int) Math.max(0, Math.floor(y - radius));
        int bottom = (int) Math.min(height - 1, Math.ceil(y + radius));
        int best = 0;
        for (int row = top; row <= bottom; row++) {
            for (int column = left; column <= right; column++) {
                if (Math.hypot(column + 0.5 - x, row + 0.5 - y) <= radius) {
                    best = Math.max(best, luma[row * width + column] & 0xFF);
                }
            }
        }
        return best - ring(luma, (int) x, (int) y, radius + size / 2 + 3);
    }
}
