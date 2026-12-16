package com.ciunix.sentinella;

/**
 * Segue il movimento di ciò che la fotocamera inquadra, su copie ridotte dell'immagine: di quanto
 * si è spostata la scena fra due fotogrammi, e di quanto la trama proprio intorno a un puntino.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class GlintsMotion {

    /** Livelli ridotti, ognuno con caselle grandi il doppio di quello prima. */
    private static final int LEVELS = 4;
    /** Caselle più fini per grado: da 3,5 a 7, qualunque sia la risoluzione. */
    private static final double CELLS_PER_DEGREE = 7;
    /**
     * Differenze più piccole sono rumore, più grandi valgono tutte uguali: così né la grana né
     * un riflesso fortissimo decidono da soli lo spostamento.
     */
    private static final int NOISE = 1;
    private static final int STRONG = 20;
    /** Caselle cercate intorno alla previsione, dal livello più ridotto al più fine. */
    private static final int REACH = 4;
    /** Caselle cercate per la trama intorno a un puntino. */
    static final int NEAR = 3;

    /** Lato in pixel di una casella del livello più fine. */
    final int cell;
    private final int[] widths = new int[LEVELS];
    private final int[] heights = new int[LEVELS];
    private final int imageWidth;
    /** Grigi medi dell'immagine attuale, e dettagli di quella attuale e di quella di confronto. */
    private final byte[][] plain = new byte[LEVELS][];
    private final byte[][] now = new byte[LEVELS][];
    private final byte[][] before = new byte[LEVELS][];
    private boolean hasBefore = false;
    private final byte[] area;
    private final int[] costs = new int[(2 * NEAR + 1) * (2 * NEAR + 1)];

    /** Spostamento misurato dall'ultimo match, in pixel. */
    double moveX = 0;
    double moveY = 0;
    /** Vero se c'era abbastanza trama e le due immagini combaciano. */
    boolean sure = false;
    /** Vero se c'è trama ma le due immagini non combaciano: movimento troppo veloce. */
    boolean lost = false;

    GlintsMotion(int width, int height, double pixelsPerDegree) {
        int side = 1;
        while (pixelsPerDegree / side >= CELLS_PER_DEGREE && side < 16) {
            side = side * 2;
        }
        cell = side;
        imageWidth = width;
        for (int level = 0; level < LEVELS; level++) {
            widths[level] = (width / cell) >> level;
            heights[level] = (height / cell) >> level;
            plain[level] = new byte[widths[level] * heights[level]];
            now[level] = new byte[plain[level].length];
            before[level] = new byte[plain[level].length];
        }
        int side2 = 2 * (Patch.MAX_HALF + NEAR) + 1;
        area = new byte[side2 * side2];
    }

    // ---------------------------------------------------------------- copie ridotte

    /** Prepara le copie ridotte del fotogramma appena arrivato. */
    void load(byte[] luma) {
        reduce(luma);
        for (int level = 1; level < LEVELS; level++) {
            halve(plain[level - 1], widths[level - 1], plain[level], widths[level],
                heights[level]);
            detail(plain[level], widths[level], heights[level], now[level]);
        }
    }

    /** Media di quattro punti per casella: leggerli tutti costerebbe troppo a ogni fotogramma. */
    private void reduce(byte[] luma) {
        int low = cell / 4;
        int high = low + cell / 2;
        int out = 0;
        for (int y = 0; y < heights[0]; y++) {
            int first = (y * cell + low) * imageWidth + low;
            int second = (y * cell + high) * imageWidth + low;
            int across = high - low;
            for (int x = 0; x < widths[0]; x++) {
                int sum = (luma[first] & 0xFF) + (luma[first + across] & 0xFF)
                    + (luma[second] & 0xFF) + (luma[second + across] & 0xFF);
                plain[0][out] = (byte) (sum >> 2);
                out = out + 1;
                first = first + cell;
                second = second + cell;
            }
        }
    }

    private static void halve(byte[] from, int fromWidth, byte[] to, int width, int height) {
        for (int y = 0; y < height; y++) {
            int in = 2 * y * fromWidth;
            int out = y * width;
            for (int x = 0; x < width; x++) {
                int sum = (from[in] & 0xFF) + (from[in + 1] & 0xFF)
                    + (from[in + fromWidth] & 0xFF) + (from[in + fromWidth + 1] & 0xFF);
                to[out + x] = (byte) ((sum + 2) >> 2);
                in = in + 2;
            }
        }
    }

    /** Differenza di ogni casella dalle vicine: la luce della torcia, che sfuma piano, sparisce. */
    private static void detail(byte[] from, int width, int height, byte[] to) {
        for (int y = 2; y < height - 2; y++) {
            int at = y * width + 2;
            for (int x = 2; x < width - 2; x++) {
                int around = (from[at - 2] & 0xFF) + (from[at + 2] & 0xFF)
                    + (from[at - 2 * width] & 0xFF) + (from[at + 2 * width] & 0xFF);
                to[at] = (byte) limit((4 * (from[at] & 0xFF) - around) / 4);
                at = at + 1;
            }
        }
    }

    private static int limit(int value) {
        if (value > STRONG) {
            return STRONG;
        }
        if (value < -STRONG) {
            return -STRONG;
        }
        if (value >= -NOISE && value <= NOISE) {
            return 0;
        }
        return value;
    }

    /** Luminosità media di ogni fascia orizzontale, dall'alto in basso. */
    void bands(double[] out) {
        int width = widths[1];
        int height = heights[1];
        for (int band = 0; band < out.length; band++) {
            int from = height * band / out.length;
            int to = height * (band + 1) / out.length;
            long sum = 0;
            for (int at = from * width; at < to * width; at++) {
                sum = sum + (plain[1][at] & 0xFF);
            }
            out[band] = sum / (double) ((to - from) * width);
        }
    }

    /** Parte dell'immagine, da 0 a 1, chiara almeno quanto "level". */
    double brighter(int level) {
        int count = 0;
        for (byte value : plain[1]) {
            if ((value & 0xFF) >= level) {
                count = count + 1;
            }
        }
        return count / (double) plain[1].length;
    }

    /** Grigio medio del secondo livello (caselle larghe 2 * cell pixel) e sue misure. */
    byte[] ground() {
        return plain[1];
    }

    int groundWidth() {
        return widths[1];
    }

    int groundHeight() {
        return heights[1];
    }

    // ---------------------------------------------------------------- tutta la scena

    /** Da adesso ci si confronta con l'immagine attuale. */
    void keep() {
        for (int level = 1; level < LEVELS; level++) {
            byte[] swap = before[level];
            before[level] = now[level];
            now[level] = swap;
        }
        hasBefore = true;
    }

    /**
     * Misura lo spostamento dall'immagine tenuta da parte a quella attuale. La previsione, in
     * pixel, serve a non sbagliare con le trame che si ripetono.
     */
    void match(double guessX, double guessY) {
        moveX = 0;
        moveY = 0;
        sure = false;
        lost = false;
        if (!hasBefore) {
            return;
        }
        int top = LEVELS - 1;
        double side = cell << top;
        int startX = (int) Math.round(guessX / side);
        int startY = (int) Math.round(guessY / side);
        int bestX = 0;
        int bestY = 0;
        double best = Double.MAX_VALUE;
        for (int dy = startY - REACH; dy <= startY + REACH; dy++) {
            for (int dx = startX - REACH; dx <= startX + REACH; dx++) {
                double cost = distance(top, dx, dy, 1);
                // La mano che cerca di stare ferma si sposta poco: con una trama che si ripete,
                // fra due minimi quasi uguali vince quello più vicino alla previsione
                cost = cost * (1 + 0.1 * Math.hypot(dx - guessX / side, dy - guessY / side));
                if (cost < best) {
                    best = cost;
                    bestX = dx;
                    bestY = dy;
                }
            }
        }
        for (int level = top - 1; level >= 1; level--) {
            int stride = 1;
            if (level == 1) {
                stride = 2;
            }
            int middleX = bestX * 2;
            int middleY = bestY * 2;
            best = Double.MAX_VALUE;
            for (int dy = middleY - 2; dy <= middleY + 2; dy++) {
                for (int dx = middleX - 2; dx <= middleX + 2; dx++) {
                    double cost = distance(level, dx, dy, stride);
                    if (cost < best) {
                        best = cost;
                        bestX = dx;
                        bestY = dy;
                    }
                }
            }
        }
        double left = distance(1, bestX - 1, bestY, 2);
        double right = distance(1, bestX + 1, bestY, 2);
        double up = distance(1, bestX, bestY - 1, 2);
        double down = distance(1, bestX, bestY + 1, 2);
        // Il minimo vale solo se è netto: lo confronto con la differenza poco più in là, che
        // misura quanta trama c'è davvero a quella scala
        double apart = Math.min(Math.min(distance(1, bestX - 3, bestY, 2),
            distance(1, bestX + 3, bestY, 2)), Math.min(distance(1, bestX, bestY - 3, 2),
            distance(1, bestX, bestY + 3, 2)));
        sure = apart > 1.2 && best < apart * 0.7;
        lost = apart > 2 && best >= apart * 0.85;
        if (sure) {
            moveX = (bestX + between(left, best, right)) * cell * 2;
            moveY = (bestY + between(up, best, down)) * cell * 2;
        }
    }

    /** Differenza media fra l'immagine attuale spostata e quella tenuta da parte. */
    private double distance(int level, int dx, int dy, int stride) {
        int width = widths[level];
        int height = heights[level];
        byte[] a = now[level];
        byte[] b = before[level];
        int fromX = Math.max(2, 2 - dx);
        int toX = Math.min(width - 2, width - 2 - dx);
        int fromY = Math.max(2, 2 - dy);
        int toY = Math.min(height - 2, height - 2 - dy);
        int sum = 0;
        int count = 0;
        for (int y = fromY; y < toY; y = y + stride) {
            int old = y * width + fromX;
            int fresh = (y + dy) * width + fromX + dx;
            for (int x = fromX; x < toX; x = x + stride) {
                sum = sum + Math.abs(a[fresh] - b[old]);
                old = old + stride;
                fresh = fresh + stride;
                count = count + 1;
            }
        }
        if (count < 60) {
            return 1000;
        }
        return sum / (double) count;
    }

    /** Dove sta davvero il minimo fra tre misure vicine, da -0,5 a 0,5. */
    private static double between(double low, double middle, double high) {
        double slope = Math.max(low, high) - middle;
        if (slope <= 0) {
            return 0;
        }
        return Math.max(-0.5, Math.min(0.5, (low - high) / (2 * slope)));
    }

    // ---------------------------------------------------------------- intorno a un puntino

    /** La trama intorno a un puntino com'era quando è stato segnato. */
    static class Patch {
        static final int MAX_HALF = 16;
        private final byte[] key = new byte[(2 * MAX_HALF + 1) * (2 * MAX_HALF + 1)];
        private int half;
        private int hole;
        /** Dove si trova adesso il centro di quella trama, in caselle. */
        double x;
        double y;
        /** Esito dell'ultima misura: spostamento di ogni quadrante, se la sua trama basta. */
        final double[] quarterX = new double[4];
        final double[] quarterY = new double[4];
        final boolean[] good = new boolean[4];
    }

    /** Ricorda la trama intorno a (x, y), in pixel, senza la zona del puntino largo "size". */
    boolean take(Patch patch, double x, double y, double size) {
        patch.hole = (int) Math.ceil(size / 2 / cell * 1.3) + NEAR;
        patch.half = Math.min(Patch.MAX_HALF, Math.max(10, patch.hole + 5));
        int middleX = (int) (x / cell);
        int middleY = (int) (y / cell);
        patch.x = middleX;
        patch.y = middleY;
        return cut(middleX, middleY, patch.half, patch.key);
    }

    /** Copia i dettagli di un quadrato di caselle; falso se esce dall'immagine. */
    private boolean cut(int middleX, int middleY, int half, byte[] out) {
        int width = widths[0];
        if (middleX - half < 2 || middleY - half < 2 || middleX + half >= width - 2
                || middleY + half >= heights[0] - 2) {
            return false;
        }
        byte[] from = plain[0];
        int to = 0;
        for (int y = middleY - half; y <= middleY + half; y++) {
            int at = y * width + middleX - half;
            for (int x = -half; x <= half; x++) {
                int around = (from[at - 2] & 0xFF) + (from[at + 2] & 0xFF)
                    + (from[at - 2 * width] & 0xFF) + (from[at + 2 * width] & 0xFF);
                int value = (4 * (from[at] & 0xFF) - around) / 4;
                out[to] = (byte) Math.max(-STRONG * 2, Math.min(STRONG * 2, value));
                to = to + 1;
                at = at + 1;
            }
        }
        return true;
    }

    /**
     * Cerca la trama ricordata vicino alla posizione prevista (in pixel), un quadrante per volta:
     * se i quadranti sono d'accordo fra loro la misura è buona. Restituisce quanti ne contano.
     */
    int find(Patch patch, double guessX, double guessY) {
        int middleX = (int) Math.round(guessX / cell);
        int middleY = (int) Math.round(guessY / cell);
        int reach = patch.half + NEAR;
        if (!cut(middleX, middleY, reach, area)) {
            return 0;
        }
        int count = 0;
        for (int quarter = 0; quarter < 4; quarter++) {
            patch.good[quarter] = quarter(patch, quarter, middleX, middleY);
            if (patch.good[quarter]) {
                count = count + 1;
            }
        }
        return count;
    }

    private boolean quarter(Patch patch, int quarter, int middleX, int middleY) {
        int half = patch.half;
        int keySide = 2 * half + 1;
        int areaSide = 2 * (half + NEAR) + 1;
        int signX = 1 - 2 * (quarter & 1);
        int signY = 1 - (quarter & 2);
        int side = 2 * NEAR + 1;
        int best = 0;
        for (int index = 0; index < costs.length; index++) {
            int shiftX = index % side;
            int shiftY = index / side;
            int sum = 0;
            for (int dy = 0; dy <= half; dy++) {
                int from = 0;
                if (dy <= patch.hole) {
                    from = patch.hole + 1;
                }
                int keyRow = (half + signY * dy) * keySide + half;
                int areaRow = (half + signY * dy + shiftY) * areaSide + half + shiftX;
                for (int dx = from; dx <= half; dx++) {
                    sum = sum + Math.abs(patch.key[keyRow + signX * dx]
                        - area[areaRow + signX * dx]);
                }
            }
            costs[index] = sum;
            if (sum < costs[best]) {
                best = index;
            }
        }
        int bestX = best % side;
        int bestY = best / side;
        if (bestX == 0 || bestY == 0 || bestX == side - 1 || bestY == side - 1) {
            return false;
        }
        double low = costs[best];
        // Il minimo deve essere netto in tutti i versi: una venatura dritta scivola su sé stessa
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                if ((dx != 0 || dy != 0) && costs[best + dy * side + dx] < low * 1.12 + 8) {
                    return false;
                }
            }
        }
        patch.quarterX[quarter] = middleX + bestX - NEAR
            + between(costs[best - 1], low, costs[best + 1]);
        patch.quarterY[quarter] = middleY + bestY - NEAR
            + between(costs[best - side], low, costs[best + side]);
        return true;
    }
}
