package com.ciunix.sentinella;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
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
 */
class GlintView extends View {

    /** La ricerca scurisce le immagini per non abbagliarsi: per l'occhio le rischiaro un po'. */
    private static final float BRIGHTER = 1.7f;

    private final Ui ui;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Paint picture = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private int turn = 90;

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
        for (Glints.Mark mark : marks) {
            float[] center = place(mark.x, mark.y, turn, width, height, getWidth(), getHeight());
            drawRing(canvas, mark, center, (float) mark.size * length / 2);
        }
    }

    /** Il cerchio sta largo intorno al puntino: deve indicarlo, non coprirlo. */
    private void drawRing(Canvas canvas, Glints.Mark mark, float[] center, float radius) {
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
