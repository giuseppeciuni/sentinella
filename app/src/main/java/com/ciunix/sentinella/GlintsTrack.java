package com.ciunix.sentinella;

/**
 * Un puntino seguito da un fotogramma all'altro: candidato finché id è zero, poi segno. Tiene
 * anche la trama che gli sta intorno, per capire se il puntino scivola sulla superficie.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class GlintsTrack {

    /** Un obiettivo è largo pochi millimetri: il suo riflesso non può scivolare più di così. */
    private static final double SLIDE_DEGREES = 0.45;
    private static final int SLIDE_FRAMES = 4;

    int id = 0;
    double x;
    double y;
    /** Quanto si scosta, a ogni fotogramma, dal movimento del resto della scena. */
    double ownX = 0;
    double ownY = 0;
    double size;
    double contrast;
    double flux;
    long absent = 0;
    /** Fotogrammi con la luce in cui c'era e in cui mancava, dall'ultimo buio. */
    int seen = 0;
    int missed = 0;
    int positives = 0;
    int glows = 0;
    int passes = 0;
    int good = 0;
    int views = 0;
    boolean sliding = false;
    boolean present = true;
    /** Di quanto si è spostato attraverso l'ultimo buio. */
    double gapX = 0;
    double gapY = 0;

    private final GlintsMotion.Patch patch = new GlintsMotion.Patch();
    private boolean hasPatch = false;
    /** Posizione del puntino rispetto alla trama quando è stata ricordata, in caselle. */
    private double offsetX;
    private double offsetY;
    /** Scivolamento misurato con le trame ricordate prima di questa. */
    private double slidX = 0;
    private double slidY = 0;
    private int blind = 0;
    private int slides = 0;

    /** Un confronto nuovo: si ricomincia a contare. */
    void restart() {
        seen = 0;
        missed = 0;
        positives = 0;
        glows = 0;
        passes = 0;
        good = 0;
    }

    /**
     * Confronta il movimento del puntino con quello della trama proprio intorno a lui. Il riflesso
     * di una superficie lucida scivola, quello di un obiettivo resta dentro l'obiettivo. Senza
     * abbastanza trama tutto intorno non si dice nulla. old: dov'era nel fotogramma prima.
     */
    void slide(GlintsMotion motion, double pixelsPerDegree, double oldX, double oldY) {
        if (sliding) {
            return;
        }
        double cell = motion.cell;
        if (!hasPatch) {
            takePatch(motion);
            return;
        }
        int count = motion.find(patch, patch.x * cell + motion.moveX,
            patch.y * cell + motion.moveY);
        if (count < 3) {
            // Trama persa (mosso, bordo): suppongo che il puntino sia rimasto fermo sull'oggetto
            patch.x = patch.x + (x - oldX) / cell;
            patch.y = patch.y + (y - oldY) / cell;
            blind = blind + 1;
            if (blind > 12 && present) {
                takePatch(motion);
            }
            return;
        }
        blind = 0;
        double middleX = 0;
        double middleY = 0;
        for (int quarter = 0; quarter < 4; quarter++) {
            if (patch.good[quarter]) {
                middleX = middleX + patch.quarterX[quarter] / count;
                middleY = middleY + patch.quarterY[quarter] / count;
            }
        }
        double spread = 0;
        for (int quarter = 0; quarter < 4; quarter++) {
            if (patch.good[quarter]) {
                spread = Math.max(spread, Math.hypot(patch.quarterX[quarter] - middleX,
                    patch.quarterY[quarter] - middleY));
            }
        }
        patch.x = middleX;
        patch.y = middleY;
        if (!present) {
            return;
        }
        double slid = Math.hypot(slidX + x / cell - middleX - offsetX,
            slidY + y / cell - middleY - offsetY);
        double limit = Math.max(SLIDE_DEGREES * pixelsPerDegree,
            size + 0.15 * pixelsPerDegree) / cell;
        if (slid > limit && spread < 0.35 * slid) {
            slides = slides + 1;
            if (slides >= SLIDE_FRAMES) {
                sliding = true;
            }
        } else {
            slides = Math.max(0, slides - 1);
        }
    }

    /** Ricorda la trama intorno al puntino, tenendo conto di quanto era già scivolato. */
    void takePatch(GlintsMotion motion) {
        double cell = motion.cell;
        if (hasPatch) {
            slidX = slidX + x / cell - patch.x - offsetX;
            slidY = slidY + y / cell - patch.y - offsetY;
        }
        hasPatch = motion.take(patch, x, y, size);
        offsetX = x / cell - patch.x;
        offsetY = y / cell - patch.y;
        blind = 0;
    }
}
