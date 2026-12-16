package com.ciunix.sentinella;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Ciò che vede la fotocamera durante la ricerca, in grigio sul fondo della notte, con un cerchio
 * intorno a ogni riflesso da controllare. Immagine e cerchi vengono dallo stesso fotogramma, così
 * i cerchi restano al loro posto anche mentre il telefono si muove.
 * Il primo riflesso fermo si vede anche ingrandito in un tondo, nell'angolo più lontano: il
 * fotogramma ha più dettagli di quanti ne mostri lo schermo, e un obiettivo si distingue da una
 * vite.
 */
class GlintView extends View {

    /** La ricerca scurisce le immagini per non abbagliarsi: per l'occhio le rischiaro un po'. */
    private static final float BRIGHTER = 1.7f;
    private static final float LOUPE_ZOOM = 4;
    private static final int LOUPE_DP = 110;
    /** In alto a destra c'è l'interruttore dei beep: il tondo sta più in basso. */
    private static final int LOUPE_TOP_DP = 66;
    private static final int LOUPE_SIDE_DP = 10;

    private final Ui ui;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Paint picture = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final Matrix loupe = new Matrix();
    private final Path round = new Path();
    private int turn = 90;
    /** Quanto spazio lasciare in alto dalla parte dei pulsanti, prima del tondo. */
    private int endTopDp = LOUPE_TOP_DP;

    /**
     * Due immagini che si danno il cambio: mentre una è sullo schermo l'altra si riempie. waiting
     * dice di chi è la seconda: falso, del thread della fotocamera; vero, del thread grafico.
     */
    private Bitmap shown = null;
    private Bitmap spare = null;
    private List<Glints.Mark> marks = new ArrayList<Glints.Mark>();
    private List<Glints.Mark> spareMarks = marks;
    private volatile boolean waiting = false;

    private final Runnable swap = new Runnable() {
        @Override
        public void run() {
            Bitmap old = shown;
            shown = spare;
            marks = spareMarks;
            spare = old;
            waiting = false;
            invalidate();
        }
    };

    GlintView(Context context, Ui ui) {
        super(context);
        this.ui = ui;
        // I grigi fanno da trasparenza: più è chiaro il punto, più si vede questo colore
        picture.setColor(Ui.NIGHT_TEXT);
        ColorMatrix brighter = new ColorMatrix();
        brighter.setScale(1, 1, 1, BRIGHTER);
        picture.setColorFilter(new ColorMatrixColorFilter(brighter));
        ring.setStyle(Paint.Style.STROKE);
    }

    /** Sopra l'immagine, dalla parte destra, i pulsanti arrivano fin qui: il tondo sta sotto. */
    void keepEndFree(int topDp) {
        endTopDp = topDp;
        invalidate();
    }

    /** Ciò che c'è sullo schermo in un momento: i grigi interi, i cerchi e come girarli. */
    static class Snapshot {
        final Bitmap greys;
        final List<Glints.Mark> marks;
        final int turn;

        Snapshot(Bitmap greys, List<Glints.Mark> marks, int turn) {
            this.greys = greys;
            this.marks = marks;
            this.turn = turn;
        }
    }

    /** Gradi di cui va girata l'immagine del sensore, in senso orario, per essere dritta. */
    void setTurn(int degrees) {
        turn = degrees;
        invalidate();
    }

    /**
     * Un'immagine nuova con i suoi cerchi, dal thread della fotocamera: luma si può riusare subito
     * dopo. Se lo schermo non ha ancora preso quella di prima questa si salta, fra poco ne arriva
     * un'altra.
     */
    void offer(ByteBuffer luma, int width, int height, List<Glints.Mark> found) {
        if (waiting) {
            return;
        }
        if (spare == null || spare.getWidth() != width || spare.getHeight() != height) {
            spare = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8);
        }
        luma.rewind();
        spare.copyPixelsFromBuffer(luma);
        spareMarks = found;
        waiting = true;
        main.post(swap);
    }

    /** Vero se sullo schermo c'è già un'immagine. */
    boolean hasPicture() {
        return shown != null;
    }

    /**
     * Una copia di ciò che si vede adesso, da salvare. Dal thread grafico: è lui che decide quale
     * immagine è sullo schermo. null se non ce n'è ancora una, o se manca la memoria.
     */
    Snapshot snapshot() {
        if (shown == null) {
            return null;
        }
        Bitmap copy = shown.copy(Bitmap.Config.ALPHA_8, false);
        if (copy == null) {
            return null;
        }
        return new Snapshot(copy, new ArrayList<Glints.Mark>(marks), turn);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (shown == null) {
            return;
        }
        int width = shown.getWidth();
        int height = shown.getHeight();
        float[] first = place(0, 0, turn, width, height, getWidth(), getHeight());
        float[] across = place(1, 0, turn, width, height, getWidth(), getHeight());
        float[] down = place(0, 1, turn, width, height, getWidth(), getHeight());
        // Tre angoli bastano a girare, spostare e ingrandire: gli stessi conti dei cerchi
        matrix.setPolyToPoly(new float[] {0, 0, width, 0, 0, height}, 0,
            new float[] {first[0], first[1], across[0], across[1], down[0], down[1]}, 0, 3);
        canvas.drawBitmap(shown, matrix, picture);
        float length = Math.abs(across[0] - first[0]) + Math.abs(across[1] - first[1]);
        int count = marks.size();
        float[][] centers = new float[count][];
        float[] wides = new float[count];
        Glints.Mark still = null;
        float[] stillCenter = null;
        for (int index = 0; index < count; index++) {
            Glints.Mark mark = marks.get(index);
            centers[index] = place(mark.x, mark.y, turn, width, height, getWidth(), getHeight());
            wides[index] = drawRing(canvas, mark, centers[index], (float) mark.size * length / 2);
            if (still == null && !mark.sliding) {
                still = mark;
                stillCenter = centers[index];
            }
        }
        if (still != null) {
            // L'angolo opposto al primo: l'immagine può essere girata
            float[] corner = {across[0] + down[0] - first[0], across[1] + down[1] - first[1]};
            float left = Math.min(first[0], corner[0]);
            float top = Math.min(first[1], corner[1]);
            float right = Math.max(first[0], corner[0]);
            float bottom = Math.max(first[1], corner[1]);
            float[] spot = loupePlace(stillCenter, centers, wides, left, top, right, bottom);
            if (spot != null) {
                drawLoupe(canvas, stillCenter, spot);
            }
        }
    }

    /**
     * Il cerchio sta largo intorno al puntino: deve indicarlo, non coprirlo. Restituisce il
     * raggio, bordo compreso.
     */
    private float drawRing(Canvas canvas, Glints.Mark mark, float[] center, float radius) {
        int color = Ui.WARN_GLOW;
        float thickness = 3;
        if (mark.sliding) {
            color = Ui.QUIET_GLOW;
            thickness = 1.5f;
        } else if (mark.views >= 2) {
            thickness = 6;
        }
        float wide = Math.max(ui.dp(22), radius + ui.dp(14));
        // Sotto un bordo scuro: il cerchio deve staccarsi anche da una superficie chiara
        ring.setColor(Ui.NIGHT);
        ring.setStrokeWidth(ui.dp(thickness + 3));
        canvas.drawCircle(center[0], center[1], wide, ring);
        ring.setColor(color);
        ring.setStrokeWidth(ui.dp(thickness));
        canvas.drawCircle(center[0], center[1], wide, ring);
        return wide + ui.dp(thickness + 3) / 2;
    }

    /**
     * Centro del tondo: l'angolo dell'immagine più lontano dal riflesso fra quelli dove non copre
     * nessun cerchio. null se non c'è posto.
     */
    private float[] loupePlace(float[] target, float[][] centers, float[] wides, float left,
                               float top, float right, float bottom) {
        float half = ui.dp(LOUPE_DP) / 2f;
        float side = ui.dp(LOUPE_SIDE_DP) + half;
        float[] xs = {left + side, right - side};
        float start = top + ui.dp(LOUPE_TOP_DP) + half;
        float end = top + ui.dp(endTopDp) + half;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float[] best = null;
        double bestFar = -1;
        for (int column = 0; column < xs.length; column++) {
            float x = xs[column];
            float high = start;
            if ((column == 1) != rtl) {
                high = end;
            }
            for (float y : new float[] {high, bottom - side}) {
                double far = Math.hypot(x - target[0], y - target[1]);
                boolean inside = y <= bottom - side;
                if (inside && far > bestFar && isClear(x, y, half, centers, wides)) {
                    best = new float[] {x, y};
                    bestFar = far;
                }
            }
        }
        return best;
    }

    private static boolean isClear(float x, float y, float half, float[][] centers,
                                   float[] wides) {
        for (int index = 0; index < centers.length; index++) {
            if (Math.hypot(x - centers[index][0], y - centers[index][1]) < half + wides[index]) {
                return false;
            }
        }
        return true;
    }

    /** I dintorni del riflesso, ingranditi, presi dallo stesso fotogramma: nessuna copia. */
    private void drawLoupe(Canvas canvas, float[] target, float[] spot) {
        float half = ui.dp(LOUPE_DP) / 2f;
        canvas.save();
        round.reset();
        round.addCircle(spot[0], spot[1], half, Path.Direction.CW);
        canvas.clipPath(round);
        canvas.drawColor(Ui.NIGHT);
        loupe.set(matrix);
        loupe.postScale(LOUPE_ZOOM, LOUPE_ZOOM, target[0], target[1]);
        loupe.postTranslate(spot[0] - target[0], spot[1] - target[1]);
        canvas.drawBitmap(shown, loupe, picture);
        canvas.restore();
        ring.setColor(Ui.NIGHT);
        ring.setStrokeWidth(ui.dp(4));
        canvas.drawCircle(spot[0], spot[1], half, ring);
        ring.setColor(Ui.WARN_GLOW);
        ring.setStrokeWidth(ui.dp(1.5f));
        canvas.drawCircle(spot[0], spot[1], half, ring);
    }

    /**
     * Dove cade, in una vista larga viewWidth e alta viewHeight, un punto dell'immagine del
     * sensore. x, y: da 0 a 1, frazioni di larghezza e altezza dell'immagine; turn: di quanti
     * gradi va girata in senso orario per essere dritta. L'immagine sta tutta intera e al centro.
     */
    static float[] place(double x, double y, int turn, int width, int height, int viewWidth,
                         int viewHeight) {
        double right = x;
        double low = y;
        double across = width;
        double down = height;
        if (turn == 90) {
            right = 1 - y;
            low = x;
        } else if (turn == 180) {
            right = 1 - x;
            low = 1 - y;
        } else if (turn == 270) {
            right = y;
            low = 1 - x;
        }
        if (turn == 90 || turn == 270) {
            across = height;
            down = width;
        }
        double scale = Math.min(viewWidth / across, viewHeight / down);
        return new float[] {
            (float) ((viewWidth - across * scale) / 2 + right * across * scale),
            (float) ((viewHeight - down * scale) / 2 + low * down * scale)
        };
    }
}
