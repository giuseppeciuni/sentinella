package com.ciunix.sentinella;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Il radar di «Localizza», uno strumento solo per tre modi di cercare. Al centro c'è chi tiene
 * il telefono, rivolto verso l'alto; i quattro cerchi sono le stesse distanze del radar delle
 * sezioni (a pochi passi, nella stanza, nei paraggi, lontano).
 * - avvicinarsi: la direzione non si sa, quindi la cosa è un anello luminoso alla sua distanza,
 *   con il tratteggio del punto più forte raggiunto; sotto, l'andamento o le ultime misure;
 * - da che parte: gli spicchi misurati girano con il telefono, poi uno si accende con la freccia;
 * - per esclusione: l'apparecchio sta sul bordo, perché il telefono non lo sente, e il radar
 *   pulsa a ogni sua risposta; sotto, le ultime risposte.
 */
class FinderView extends View {

    enum Mode { APPROACH, TURN, EXCLUSION }

    /** Una risposta alla domanda "ci sei?", per la striscia sotto il radar. */
    enum Answer { HERE, GONE, UNSURE }

    /** I confini fra le distanze, come RadioRules.nearnessShort. */
    private static final int[] BANDS = {-55, -70, -85};
    private static final long PULSE_MS = 1400L;
    private static final long SONAR_MS = 2200L;
    /** Quante risposte si vedono nella striscia. */
    static final int ANSWERS = 12;

    private final Ui ui;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashed = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF outer = new RectF();
    private final RectF inner = new RectF();
    private Mode mode = Mode.APPROACH;
    private Finder finder = new Finder();
    private double heading = Double.NaN;
    private boolean spots = false;
    /** dB da aggiungere al livello: il 5 GHz arriva più debole. */
    private int shift = 0;
    private Symbol symbol = Symbol.UNKNOWN;
    private List<Answer> answers = new ArrayList<Answer>();
    private long answeredAt = 0;
    private boolean asking = false;
    private boolean gone = false;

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
        Mode wanted = Mode.APPROACH;
        if (isTurning) {
            wanted = Mode.TURN;
        }
        setMode(wanted);
        finder = newFinder;
        heading = newHeading;
        spots = bySpots;
        shift = bandShift;
        invalidate();
    }

    /**
     * Per esclusione: le ultime risposte (la più recente in fondo), quando è arrivata l'ultima,
     * se una domanda è in corso e se è stato dato per staccato.
     */
    void showPresence(Symbol newSymbol, List<Answer> newAnswers, long lastAnswer,
                      boolean isAsking, boolean isGone) {
        setMode(Mode.EXCLUSION);
        symbol = newSymbol;
        answers = newAnswers;
        answeredAt = lastAnswer;
        asking = isAsking;
        gone = isGone;
        invalidate();
    }

    private void setMode(Mode wanted) {
        if (wanted != mode) {
            mode = wanted;
            requestLayout();
        }
    }

    private int side(int width) {
        return Math.min(width, ui.dp(340));
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = side(width);
        if (mode != Mode.TURN) {
            height = height + ui.dp(80);
        }
        setMeasuredDimension(width, resolveSize(height, heightSpec));
    }

    private float centerX() {
        return getWidth() / 2f;
    }

    private float centerY() {
        return side(getWidth()) / 2f;
    }

    /** Il cerchio più esterno: fuori resta posto per la freccia. */
    private float rim() {
        return side(getWidth()) / 2f - ui.dp(30);
    }

    /**
     * Distanza dal centro, da 0 a 1, per un livello in dBm: ogni distanza a parole ha il suo
     * anello, come nel radar delle sezioni.
     */
    static double reach(double level) {
        if (level >= -55) {
            return Math.max(0.06, 0.25 - (level + 55) / 20 * 0.19);
        }
        if (level >= -70) {
            return 0.25 + (-55 - level) / 15 * 0.25;
        }
        if (level >= -85) {
            return 0.5 + (-70 - level) / 15 * 0.25;
        }
        return Math.min(1.0, 0.75 + (-85 - level) / 15 * 0.25);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        drawRings(canvas, false);
        long now = SystemClock.elapsedRealtime();
        if (mode == Mode.TURN) {
            drawWedges(canvas);
            drawThing(canvas, now, true);
        } else if (mode == Mode.EXCLUSION) {
            drawPresence(canvas, now);
        } else {
            drawThing(canvas, now, false);
            // Le distanze sopra l'anello, che altrimenti le coprirebbe
            drawRings(canvas, true);
        }
        drawMe(canvas);
        float top = side(getWidth());
        if (mode == Mode.APPROACH) {
            drawLegend(canvas, top);
            if (spots) {
                drawSpots(canvas, top + ui.dp(36), getHeight() - ui.dp(2));
            } else {
                drawHistory(canvas, top + ui.dp(36), getHeight() - ui.dp(2));
            }
        } else if (mode == Mode.EXCLUSION) {
            drawAnswers(canvas, top + ui.dp(36), getHeight() - ui.dp(2));
        }
    }

    // ---------------------------------------------------------------- radar

    /**
     * I quattro cerchi, oppure (named) sotto il centro il nome di ogni distanza in mezzo al suo
     * anello; il primo sta sul bordo, perché in mezzo c'è chi cerca.
     */
    private void drawRings(Canvas canvas, boolean named) {
        if (!named) {
            stroke.setColor(Ui.NIGHT_LINE);
            stroke.setStrokeWidth(ui.dp(1));
            for (int ring = 1; ring <= 4; ring++) {
                canvas.drawCircle(centerX(), centerY(), rim() * ring / 4f, stroke);
            }
            return;
        }
        int[] levels = {-45, -60, -75, -95};
        for (int ring = 1; ring <= 4; ring++) {
            float y = centerY() + rim() * (ring - 0.5f) / 4f + ui.dp(4);
            if (ring == 1) {
                y = centerY() + rim() / 4f - ui.dp(3);
            }
            drawTag(canvas, RadioRules.nearnessShort(levels[ring - 1], ui.lang), centerX(), y,
                Ui.NIGHT_SOFT, false);
        }
    }

    /** Una scritta piccola sul radar, su un fondo scuro perché resti leggibile sopra le luci. */
    private void drawTag(Canvas canvas, String words, float x, float y, int color, boolean bold) {
        float size = text.getTextSize();
        text.setTextSize(size * 0.85f);
        text.setTypeface(Typeface.DEFAULT);
        if (bold) {
            text.setTypeface(Typeface.DEFAULT_BOLD);
        }
        text.setTextAlign(Paint.Align.CENTER);
        float half = text.measureText(words) / 2 + ui.dp(5);
        fill.setColor(Ui.NIGHT);
        fill.setAlpha(220);
        canvas.drawRoundRect(x - half, y - text.getTextSize(), x + half, y + ui.dp(4), ui.dp(8),
            ui.dp(8), fill);
        text.setColor(color);
        canvas.drawText(words, x, y, text);
        text.setTextSize(size);
    }

    /**
     * La cosa cercata: un anello alla sua distanza, perché da dove arrivi non si sa. Mentre si
     * gira resta più tenue, sotto gli spicchi. Senza segnale il radar ascolta e basta.
     */
    private void drawThing(Canvas canvas, long now, boolean faint) {
        if (!finder.hasSignal()) {
            drawSonar(canvas, now, Ui.NIGHT_AXIS);
            return;
        }
        boolean lost = finder.isLost(now);
        int color = Ui.MINT;
        if (lost) {
            color = Ui.QUIET_GLOW;
        }
        float best = (float) reach(finder.strongest() + shift) * rim();
        canvas.drawCircle(centerX(), centerY(), best, dashed);
        float radius = (float) reach(finder.level() + shift) * rim();
        if (!faint && !lost) {
            stroke.setColor(color);
            stroke.setAlpha(60);
            stroke.setStrokeWidth(ui.dp(14));
            canvas.drawCircle(centerX(), centerY(), radius, stroke);
        }
        stroke.setColor(color);
        stroke.setStrokeWidth(ui.dp(3.5f));
        if (faint) {
            stroke.setAlpha(110);
            stroke.setStrokeWidth(ui.dp(2));
        }
        canvas.drawCircle(centerX(), centerY(), radius, stroke);
        if (!faint) {
            drawTag(canvas, getContext().getString(R.string.localizza_on_ring), centerX(),
                centerY() - radius - ui.dp(12), color, true);
        }
    }

    /** Un'onda che parte dal centro e si spegne sul bordo, come un sonar. */
    private void drawSonar(Canvas canvas, long now, int color) {
        float share = (now % SONAR_MS) / (float) SONAR_MS;
        stroke.setColor(color);
        stroke.setAlpha(Math.round(200 * (1 - share)));
        stroke.setStrokeWidth(ui.dp(2));
        canvas.drawCircle(centerX(), centerY(), ui.dp(20) + share * (rim() - ui.dp(20)), stroke);
    }

    /** Chi tiene il telefono, al centro, rivolto verso l'alto. */
    private void drawMe(Canvas canvas) {
        float x = centerX();
        float y = centerY();
        fill.setColor(Ui.NIGHT);
        canvas.drawCircle(x, y, ui.dp(16), fill);
        stroke.setColor(Ui.NIGHT_TEXT);
        stroke.setStrokeWidth(ui.dp(2));
        canvas.drawCircle(x, y, ui.dp(14), stroke);
        path.reset();
        path.moveTo(x, y - ui.dp(8));
        path.lineTo(x + ui.dp(6), y + ui.dp(6));
        path.lineTo(x, y + ui.dp(2));
        path.lineTo(x - ui.dp(6), y + ui.dp(6));
        path.close();
        fill.setColor(Ui.NIGHT_TEXT);
        canvas.drawPath(path, fill);
    }

    // ---------------------------------------------------------------- avvicinarsi

    /** Che cosa vuol dire il tratteggio, sotto il radar. */
    private void drawLegend(Canvas canvas, float top) {
        if (!finder.hasSignal()) {
            return;
        }
        float y = top + ui.dp(2);
        float start = centerX() - ui.dp(70);
        path.reset();
        path.moveTo(start, y);
        path.lineTo(start + ui.dp(26), y);
        canvas.drawPath(path, dashed);
        text.setTypeface(Typeface.DEFAULT);
        text.setColor(Ui.NIGHT_SOFT);
        text.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(getContext().getString(R.string.find_strongest_so_far),
            start + ui.dp(34), y + ui.dp(4), text);
    }

    private static float yOf(double power, float top, float base) {
        return base - (float) (Waves.height(power) * (base - top));
    }

    /** Andamento dell'ultimo mezzo minuto: adesso è sempre a destra. */
    private void drawHistory(Canvas canvas, float top, float base) {
        text.setTypeface(Typeface.DEFAULT);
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
        text.setTypeface(Typeface.DEFAULT);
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

    // ---------------------------------------------------------------- da che parte

    /**
     * Gli spicchi misurati, più lunghi e più accesi da dove il segnale arriva più forte. In alto
     * c'è sempre ciò che si ha davanti, quindi girano con il telefono.
     */
    private void drawWedges(Canvas canvas) {
        double low = 0;
        double high = -200;
        for (int index = 0; index < Finder.SECTORS; index++) {
            double value = finder.sector(index);
            if (!Double.isNaN(value)) {
                low = Math.min(low, value);
                high = Math.max(high, value);
            }
        }
        // Gli spicchi vanno dal più debole al più forte, ma non ingigantiscono differenze minime
        high = Math.max(high, low + 8);
        double front = heading;
        if (Double.isNaN(front)) {
            front = 0;
        }
        double direction = finder.direction();
        float hole = ui.dp(24);
        float step = 360f / Finder.SECTORS;
        for (int index = 0; index < Finder.SECTORS; index++) {
            double value = finder.sector(index);
            if (!Double.isNaN(value)) {
                float share = (float) ((value - low) / (high - low));
                float reach = hole + ui.dp(12) + share * (rim() - hole - ui.dp(12));
                float start = (float) (index * step - front - 90);
                int color = Ui.MINT;
                int alpha = Math.round(50 + share * 150);
                if (!Double.isNaN(direction)) {
                    alpha = Math.round(30 + share * 60);
                }
                drawPetal(canvas, hole, reach, start + 1.5f, step - 3, color, alpha);
            }
        }
        if (!Double.isNaN(direction)) {
            float at = (float) (direction - front - 90);
            drawPetal(canvas, hole, rim(), at - step / 2, step, Ui.WARN_GLOW, 200);
            drawArrow(canvas, (float) (direction - front));
        }
    }

    private void drawPetal(Canvas canvas, float hole, float reach, float start, float sweep,
                           int color, int alpha) {
        float x = centerX();
        float y = centerY();
        outer.set(x - reach, y - reach, x + reach, y + reach);
        inner.set(x - hole, y - hole, x + hole, y + hole);
        path.reset();
        path.arcTo(outer, start, sweep, true);
        path.arcTo(inner, start + sweep, -sweep);
        path.close();
        fill.setColor(color);
        fill.setAlpha(alpha);
        canvas.drawPath(path, fill);
    }

    private void drawArrow(Canvas canvas, float degrees) {
        canvas.save();
        canvas.rotate(degrees, centerX(), centerY());
        // A cavallo del bordo, lunga e con la coda rientrata: non si può leggere al contrario.
        // Il contorno scuro la stacca dallo spicchio, che ha il suo stesso colore
        float x = centerX();
        float tip = centerY() - rim() - ui.dp(28);
        path.reset();
        path.moveTo(x, tip);
        path.lineTo(x + ui.dp(19), tip + ui.dp(46));
        path.lineTo(x, tip + ui.dp(35));
        path.lineTo(x - ui.dp(19), tip + ui.dp(46));
        path.close();
        stroke.setColor(Ui.NIGHT);
        stroke.setStrokeWidth(ui.dp(8));
        canvas.drawPath(path, stroke);
        fill.setColor(Ui.WARN_GLOW);
        canvas.drawPath(path, fill);
        canvas.restore();
    }

    // ---------------------------------------------------------------- per esclusione

    /**
     * L'apparecchio sul bordo, cavo: il telefono non sente quanto è lontano. A ogni risposta
     * un'onda va dal centro fino a lui.
     */
    private void drawPresence(Canvas canvas, long now) {
        Answer last = null;
        if (!answers.isEmpty()) {
            last = answers.get(answers.size() - 1);
        }
        long age = now - answeredAt;
        if (answeredAt > 0 && age < PULSE_MS) {
            float share = age / (float) PULSE_MS;
            stroke.setColor(colorOf(last));
            stroke.setAlpha(Math.round(230 * (1 - share * share)));
            stroke.setStrokeWidth(ui.dp(3));
            canvas.drawCircle(centerX(), centerY(), ui.dp(20) + share * (rim() - ui.dp(20)),
                stroke);
        } else if (asking) {
            drawSonar(canvas, now, Ui.NIGHT_AXIS);
        }
        float x = centerX();
        float y = centerY() - rim();
        float half = ui.dp(22);
        int ink = Ui.NIGHT_TEXT;
        if (last == Answer.HERE && !gone) {
            ink = Ui.MINT;
        } else if (gone) {
            ink = Ui.WARN_GLOW;
        }
        fill.setColor(Ui.NIGHT);
        canvas.drawCircle(x, y, half, fill);
        if (last == Answer.HERE && age < PULSE_MS + 600) {
            stroke.setColor(Ui.MINT);
            stroke.setAlpha(80);
            stroke.setStrokeWidth(ui.dp(10));
            canvas.drawCircle(x, y, half, stroke);
        }
        if (gone) {
            dashed.setColor(ink);
            dashed.setStrokeWidth(ui.dp(2));
            canvas.drawCircle(x, y, half, dashed);
            dashed.setColor(Ui.NIGHT_TEXT);
            dashed.setStrokeWidth(ui.dp(1.5f));
        } else {
            stroke.setColor(ink);
            stroke.setStrokeWidth(ui.dp(2));
            canvas.drawCircle(x, y, half, stroke);
        }
        Drawable icon = getContext().getDrawable(Ui.drawableOf(symbol));
        if (icon != null) {
            int size = ui.dp(12);
            icon.setTint(ink);
            icon.setBounds(Math.round(x) - size, Math.round(y) - size, Math.round(x) + size,
                Math.round(y) + size);
            icon.draw(canvas);
        }
        drawTag(canvas, getContext().getString(R.string.localizza_unmeasured), x,
            y + half + ui.dp(18), Ui.NIGHT_SOFT, false);
    }

    private static int colorOf(Answer answer) {
        if (answer == Answer.HERE) {
            return Ui.MINT;
        }
        if (answer == Answer.GONE) {
            return Ui.WARN_GLOW;
        }
        return Ui.QUIET_GLOW;
    }

    /**
     * Le ultime risposte una accanto all'altra, la più recente a destra: piena chi ha risposto,
     * vuota chi no, piccola chi non si sa. Si vede subito quando ha smesso.
     */
    private void drawAnswers(Canvas canvas, float top, float base) {
        text.setTypeface(Typeface.DEFAULT);
        text.setTextAlign(Paint.Align.LEFT);
        text.setColor(Ui.NIGHT_SOFT);
        canvas.drawText(getContext().getString(R.string.localizza_answers), 0, top - ui.dp(8),
            text);
        float slot = getWidth() / (float) ANSWERS;
        float y = (top + base) / 2;
        float radius = Math.min(slot / 2 - ui.dp(3), ui.dp(9));
        for (int index = 0; index < answers.size(); index++) {
            Answer answer = answers.get(index);
            float x = getWidth() - (answers.size() - index - 0.5f) * slot;
            if (answer == Answer.HERE) {
                fill.setColor(Ui.MINT);
                canvas.drawCircle(x, y, radius, fill);
            } else if (answer == Answer.GONE) {
                stroke.setColor(Ui.WARN_GLOW);
                stroke.setStrokeWidth(ui.dp(2));
                canvas.drawCircle(x, y, radius - ui.dp(1), stroke);
            } else {
                fill.setColor(Ui.QUIET_GLOW);
                canvas.drawCircle(x, y, radius / 3, fill);
            }
        }
    }
}
