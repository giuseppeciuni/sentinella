package com.ciunix.sentinella;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.View;

import java.util.List;

/**
 * Grafici per trovare a piedi la sorgente di un segnale:
 * - avvicinarsi: una sola grande onda che cresce, con il punto più alto raggiunto finora e
 *   l'andamento dell'ultimo mezzo minuto, oppure, per le reti lette con una ricerca, le
 *   ultime misure una accanto all'altra;
 * - direzione: un ventaglio intorno a chi tiene il telefono, più lungo da dove il segnale
 *   arriva più forte. In alto c'è sempre ciò che si ha davanti.
 */
class FinderView extends View {

    private static final int[] BANDS = {-55, -70, -85};

    private final Ui ui;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashed = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF outer = new RectF();
    private final RectF inner = new RectF();
    private Finder finder = new Finder();
    private double heading = Double.NaN;
    private boolean turning = false;
    private boolean spots = false;
    /** dB da togliere ai confini delle distanze: il 5 GHz arriva più debole. */
    private int shift = 0;

    FinderView(Context context, Ui ui) {
        super(context);
        this.ui = ui;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        dashed.setStyle(Paint.Style.STROKE);
        dashed.setColor(Ui.NIGHT_TEXT);
        dashed.setStrokeWidth(ui.dp(1.5f));
        dashed.setPathEffect(new DashPathEffect(new float[] {ui.dp(6), ui.dp(5)}, 0));
        text.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13,
            getResources().getDisplayMetrics()));
    }

    /** bySpots: misure a punti invece dell'andamento; bandShift: vedi Finder.nearLevel. */
    void show(Finder newFinder, double newHeading, boolean isTurning, boolean bySpots,
              int bandShift) {
        finder = newFinder;
        heading = newHeading;
        turning = isTurning;
        spots = bySpots;
        shift = bandShift;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = ui.dp(380);
        if (turning) {
            height = Math.min(width, ui.dp(360));
        }
        setMeasuredDimension(width, resolveSize(height, heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (turning) {
            drawRose(canvas);
        } else {
            drawApproach(canvas);
        }
    }

    // ---------------------------------------------------------------- avvicinarsi

    private void drawApproach(Canvas canvas) {
        float history = ui.dp(64);
        float base = getHeight() - history - ui.dp(44);
        float top = ui.dp(22);
        stroke.setStrokeWidth(ui.dp(1));
        stroke.setColor(Ui.NIGHT_LINE);
        text.setTypeface(Typeface.DEFAULT);
        text.setColor(Ui.NIGHT_SOFT);
        text.setTextAlign(Paint.Align.RIGHT);
        for (int band : BANDS) {
            float y = yOf(band - shift, top, base);
            canvas.drawLine(0, y, getWidth(), y, stroke);
            canvas.drawText(RadioRules.nearnessShort(band, ui.lang), getWidth(), y - ui.dp(6),
                text);
        }
        if (finder.hasSignal()) {
            boolean lost = finder.isLost(SystemClock.elapsedRealtime());
            int color = Ui.MINT;
            if (lost) {
                color = Ui.QUIET_GLOW;
            }
            float center = getWidth() * 0.44f;
            float half = getWidth() * 0.36f;
            float height = base - yOf(finder.level(), top, base);
            path.reset();
            path.moveTo(center - half, base);
            path.quadTo(center, base - 2 * height, center + half, base);
            fill.setColor(color);
            fill.setAlpha(60);
            canvas.drawPath(path, fill);
            stroke.setColor(color);
            stroke.setStrokeWidth(ui.dp(3));
            canvas.drawPath(path, stroke);
            float best = yOf(finder.strongest(), top, base);
            path.reset();
            path.moveTo(0, best);
            path.lineTo(getWidth(), best);
            canvas.drawPath(path, dashed);
            text.setTextAlign(Paint.Align.LEFT);
            text.setColor(Ui.NIGHT_TEXT);
            canvas.drawText(getContext().getString(R.string.find_strongest_so_far), 0,
                best - ui.dp(6), text);
        }
        stroke.setColor(Ui.NIGHT_AXIS);
        stroke.setStrokeWidth(ui.dp(1.5f));
        canvas.drawLine(0, base, getWidth(), base, stroke);
        if (spots) {
            drawSpots(canvas, getHeight() - history, getHeight() - ui.dp(2));
        } else {
            drawHistory(canvas, getHeight() - history, getHeight() - ui.dp(2));
        }
    }

    private static float yOf(double power, float top, float base) {
        return base - (float) (Waves.height(power) * (base - top));
    }

    /** Andamento dell'ultimo mezzo minuto: adesso è sempre a destra. */
    private void drawHistory(Canvas canvas, float top, float base) {
        text.setTextAlign(Paint.Align.LEFT);
        text.setColor(Ui.NIGHT_SOFT);
        canvas.drawText(getContext().getString(R.string.find_last_half_minute), 0, top - ui.dp(8),
            text);
        List<Finder.Sample> samples = finder.history();
        stroke.setColor(Ui.NIGHT_AXIS);
        stroke.setStrokeWidth(ui.dp(1));
        canvas.drawLine(0, base, getWidth(), base, stroke);
        if (samples.isEmpty()) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        float room = getWidth() - ui.dp(7);
        path.reset();
        float firstX = 0;
        float lastX = 0;
        float lastY = base;
        for (int index = 0; index < samples.size(); index++) {
            Finder.Sample sample = samples.get(index);
            float age = (float) (now - sample.time) / Finder.HISTORY_MS;
            lastX = room * Math.max(0, 1 - age);
            lastY = yOf(sample.level, top, base);
            if (index == 0) {
                firstX = lastX;
                path.moveTo(lastX, lastY);
            } else {
                path.lineTo(lastX, lastY);
            }
        }
        stroke.setColor(Ui.MINT);
        stroke.setStrokeWidth(ui.dp(2));
        canvas.drawPath(path, stroke);
        path.lineTo(lastX, base);
        path.lineTo(firstX, base);
        path.close();
        fill.setColor(Ui.MINT);
        fill.setAlpha(36);
        canvas.drawPath(path, fill);
        fill.setColor(Ui.NIGHT);
        canvas.drawCircle(lastX, lastY, ui.dp(7), fill);
        fill.setColor(Ui.MINT);
        canvas.drawCircle(lastX, lastY, ui.dp(5), fill);
    }

    /**
     * Le ultime misure come barre separate, la più recente a destra: quattro valori ogni due
     * minuti non fanno una curva. La più forte da quando si cerca è piena, le altre velate.
     */
    private void drawSpots(Canvas canvas, float top, float base) {
        text.setTextAlign(Paint.Align.LEFT);
        text.setColor(Ui.NIGHT_SOFT);
        canvas.drawText(getContext().getString(R.string.find_last_spots), 0, top - ui.dp(8),
            text);
        stroke.setColor(Ui.NIGHT_AXIS);
        stroke.setStrokeWidth(ui.dp(1));
        canvas.drawLine(0, base, getWidth(), base, stroke);
        List<Finder.Sample> samples = finder.spots();
        float slot = getWidth() / (float) Finder.SPOTS;
        float gap = ui.dp(6);
        for (int index = 0; index < samples.size(); index++) {
            Finder.Sample sample = samples.get(index);
            float right = getWidth() - (samples.size() - 1 - index) * slot;
            float y = yOf(sample.level, top + ui.dp(4), base);
            fill.setColor(Ui.MINT);
            fill.setAlpha(90);
            if (sample.level >= finder.bestSpot()) {
                fill.setAlpha(255);
            }
            canvas.drawRect(right - slot + gap, y, right - gap, base, fill);
        }
    }

    // ---------------------------------------------------------------- direzione

    private void drawRose(Canvas canvas) {
        float centerX = getWidth() / 2f;
        float centerY = getHeight() / 2f;
        float radius = Math.min(centerX, centerY) - ui.dp(40);
        float hole = ui.dp(34);
        stroke.setColor(Ui.NIGHT_LINE);
        stroke.setStrokeWidth(ui.dp(1));
        canvas.drawCircle(centerX, centerY, radius, stroke);
        canvas.drawCircle(centerX, centerY, (radius + hole) / 2, stroke);

        double low = 0;
        double high = -200;
        for (int index = 0; index < Finder.SECTORS; index++) {
            double value = finder.sector(index);
            if (!Double.isNaN(value)) {
                low = Math.min(low, value);
                high = Math.max(high, value);
            }
        }
        // Il ventaglio va dal più debole al più forte, ma non ingigantisce differenze minime
        high = Math.max(high, low + 8);
        double front = heading;
        if (Double.isNaN(front)) {
            front = 0;
        }
        float step = 360f / Finder.SECTORS;
        for (int index = 0; index < Finder.SECTORS; index++) {
            double value = finder.sector(index);
            if (!Double.isNaN(value)) {
                float share = (float) ((value - low) / (high - low));
                float reach = hole + ui.dp(14) + share * (radius - hole - ui.dp(14));
                float start = (float) (index * step - front - 90);
                drawPetal(canvas, centerX, centerY, hole, reach, start + 1.5f, step - 3,
                    Math.round(70 + share * 185));
            }
        }
        double direction = finder.direction();
        if (!Double.isNaN(direction)) {
            drawArrow(canvas, centerX, centerY, radius, (float) (direction - front));
        }
        drawMe(canvas, centerX, centerY);
    }

    private void drawPetal(Canvas canvas, float centerX, float centerY, float hole, float reach,
                           float start, float sweep, int alpha) {
        outer.set(centerX - reach, centerY - reach, centerX + reach, centerY + reach);
        inner.set(centerX - hole, centerY - hole, centerX + hole, centerY + hole);
        path.reset();
        path.arcTo(outer, start, sweep, true);
        path.arcTo(inner, start + sweep, -sweep);
        path.close();
        fill.setColor(Ui.MINT);
        fill.setAlpha(alpha);
        canvas.drawPath(path, fill);
    }

    private void drawArrow(Canvas canvas, float centerX, float centerY, float radius,
                           float degrees) {
        canvas.save();
        canvas.rotate(degrees, centerX, centerY);
        // Fuori dal cerchio, lunga e con la coda rientrata: non si può leggere al contrario
        float tip = centerY - radius - ui.dp(39);
        path.reset();
        path.moveTo(centerX, tip);
        path.lineTo(centerX + ui.dp(14), tip + ui.dp(34));
        path.lineTo(centerX, tip + ui.dp(26));
        path.lineTo(centerX - ui.dp(14), tip + ui.dp(34));
        path.close();
        fill.setColor(Ui.WARN_GLOW);
        canvas.drawPath(path, fill);
        canvas.restore();
    }

    /** Chi tiene il telefono, al centro, rivolto verso l'alto. */
    private void drawMe(Canvas canvas, float centerX, float centerY) {
        fill.setColor(Ui.NIGHT);
        canvas.drawCircle(centerX, centerY, ui.dp(26), fill);
        stroke.setColor(Ui.NIGHT_TEXT);
        stroke.setStrokeWidth(ui.dp(2));
        canvas.drawCircle(centerX, centerY, ui.dp(24), stroke);
        path.reset();
        path.moveTo(centerX, centerY - ui.dp(13));
        path.lineTo(centerX + ui.dp(9), centerY + ui.dp(9));
        path.lineTo(centerX, centerY + ui.dp(4));
        path.lineTo(centerX - ui.dp(9), centerY + ui.dp(9));
        path.close();
        fill.setColor(Ui.NIGHT_TEXT);
        canvas.drawPath(path, fill);
    }
}
