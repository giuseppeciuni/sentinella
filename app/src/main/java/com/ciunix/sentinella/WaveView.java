package com.ciunix.sentinella;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Grafico a onde: ogni segnale è una parabola con la concavità verso il basso, tanto più alta
 * quanto più il segnale è forte. Tre aspetti:
 * - semplice: un'onda accanto all'altra, con il simbolo in cima e il nome sotto;
 * - compatto, per la pagina iniziale: solo onde e simboli;
 * - tecnico: ogni rete sul proprio canale, larga quanto la banda che occupa, con la scala.
 */
class WaveView extends View {

    /** Riceve l'onda toccata. */
    interface Picker {
        void onPick(Waves.Wave wave);
    }

    private static final int SLOT_DP = 88;
    private static final int BADGE_DP = 34;
    private static final double EASE_MS = 140;

    private final Ui ui;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Map<String, Double> shown = new HashMap<String, Double>();
    private final Map<String, Drawable> icons = new HashMap<String, Drawable>();
    private List<Waves.Wave> waves = new ArrayList<Waves.Wave>();
    private Waves.Axis axis = null;
    private boolean compact = false;
    private boolean busy = false;
    private String selected = "";
    private Picker picker = null;
    private long lastFrame = 0;
    private float downX = 0;
    private float downY = 0;

    WaveView(Context context, Ui ui) {
        super(context);
        this.ui = ui;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }

    /** Onde una accanto all'altra; compact: senza nomi. */
    void showSide(List<Waves.Wave> newWaves, boolean isCompact) {
        compact = isCompact;
        show(newWaves, null);
    }

    /** Onde al loro posto sull'asse delle frequenze. */
    void showOnAxis(List<Waves.Wave> newWaves, Waves.Axis newAxis) {
        compact = false;
        show(newWaves, newAxis);
    }

    private void show(List<Waves.Wave> newWaves, Waves.Axis newAxis) {
        boolean resized = newWaves.size() != waves.size();
        waves = newWaves;
        axis = newAxis;
        describe();
        if (resized) {
            requestLayout();
        }
        invalidate();
    }

    /** Durante un controllo le onde salgono e scendono: dicono solo che sto lavorando. */
    void setBusy(boolean isBusy) {
        busy = isBusy;
        invalidate();
    }

    void select(String key) {
        selected = key;
        invalidate();
    }

    void setPicker(Picker newPicker) {
        picker = newPicker;
        setClickable(newPicker != null);
    }

    private void describe() {
        if (waves.isEmpty()) {
            setContentDescription(getContext().getString(R.string.wave_none));
            return;
        }
        Waves.Wave best = waves.get(0);
        for (Waves.Wave wave : waves) {
            if (wave.rssi > best.rssi) {
                best = wave;
            }
        }
        setContentDescription(getContext().getString(R.string.wave_description,
            waves.size(), best.label, RadioRules.nearnessShort(best.rssi, ui.lang)));
    }

    // ---------------------------------------------------------------- misure

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        if (MeasureSpec.getMode(widthSpec) != MeasureSpec.EXACTLY && axis == null && !compact) {
            // Dentro lo scorrimento orizzontale: ogni onda ha il suo spazio
            width = Math.max(width, waves.size() * ui.dp(SLOT_DP));
        }
        setMeasuredDimension(width, resolveSize(ui.dp(220), heightSpec));
    }

    private float top() {
        return ui.dp(BADGE_DP + 4);
    }

    private float base() {
        if (axis != null) {
            return getHeight() - sp(12) - ui.dp(12);
        }
        if (compact) {
            return getHeight() - ui.dp(2);
        }
        return getHeight() - sp(12) * 2 - ui.dp(22);
    }

    private float left() {
        if (axis != null) {
            return ui.dp(34);
        }
        return 0;
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
            getResources().getDisplayMetrics());
    }

    private float centerOf(int index) {
        if (axis != null) {
            float room = getWidth() - left() - ui.dp(6);
            return left() + (float) (axis.position(waves.get(index).center) * room);
        }
        return (index + 0.5f) * getWidth() / waves.size();
    }

    private float halfWidthOf(int index) {
        if (axis != null) {
            float room = getWidth() - left() - ui.dp(6);
            float half = (float) (axis.span(waves.get(index).width) * room / 2);
            return Math.max(ui.dp(7), half);
        }
        return Math.min(ui.dp(72), getWidth() * 0.82f / waves.size());
    }

    private float peakOf(int index) {
        Double height = shown.get(waves.get(index).key);
        if (height == null) {
            height = 0.0;
        }
        return base() - (float) (height * (base() - top()));
    }

    // ---------------------------------------------------------------- disegno

    @Override
    protected void onDraw(Canvas canvas) {
        if (busy) {
            drawBusy(canvas);
            return;
        }
        boolean moving = ease();
        if (axis != null) {
            drawScale(canvas);
        }
        for (int index = 0; index < waves.size(); index++) {
            if (!waves.get(index).key.equals(selected)) {
                drawWave(canvas, index);
            }
        }
        for (int index = 0; index < waves.size(); index++) {
            if (waves.get(index).key.equals(selected)) {
                drawWave(canvas, index);
            }
        }
        drawBase(canvas);
        if (axis != null) {
            drawNames(canvas);
        } else {
            for (int index = 0; index < waves.size(); index++) {
                drawBadge(canvas, index);
                if (!compact) {
                    drawCaption(canvas, index);
                }
            }
        }
        if (moving) {
            postInvalidateOnAnimation();
        }
    }

    /** Porta ogni onda verso la sua altezza. Restituisce vero finché qualcosa si muove. */
    private boolean ease() {
        long now = SystemClock.uptimeMillis();
        double step = 1 - Math.exp(-Math.min(60, Math.max(1, now - lastFrame)) / EASE_MS);
        lastFrame = now;
        // Chi ha spento le animazioni del telefono vede subito le onde al loro posto
        if (!ValueAnimator.areAnimatorsEnabled()) {
            step = 1;
        }
        boolean moving = false;
        for (Waves.Wave wave : waves) {
            double target = Waves.height(wave.rssi);
            Double current = shown.get(wave.key);
            if (current == null) {
                current = 0.0;
            }
            double next = current + (target - current) * step;
            if (Math.abs(target - next) < 0.004) {
                next = target;
            } else {
                moving = true;
            }
            shown.put(wave.key, next);
        }
        return moving;
    }

    private void drawWave(Canvas canvas, int index) {
        Waves.Wave wave = waves.get(index);
        int color = Ui.glowOf(wave.tone);
        boolean isSelected = wave.key.equals(selected);
        boolean faded = !selected.isEmpty() && !isSelected;
        float center = centerOf(index);
        float half = halfWidthOf(index);
        float peak = peakOf(index);
        // Una curva quadratica è una parabola esatta: il punto di controllo sta al doppio
        // dell'altezza del vertice
        path.reset();
        path.moveTo(center - half, base());
        path.quadTo(center, base() - 2 * (base() - peak), center + half, base());
        fill.setColor(color);
        fill.setAlpha(alpha(56, isSelected, faded));
        canvas.drawPath(path, fill);
        stroke.setColor(color);
        stroke.setAlpha(alpha(230, isSelected, faded));
        stroke.setStrokeWidth(ui.dp(2));
        if (isSelected) {
            stroke.setStrokeWidth(ui.dp(3));
        }
        canvas.drawPath(path, stroke);
    }

    private static int alpha(int normal, boolean isSelected, boolean faded) {
        if (isSelected) {
            return Math.min(255, normal * 3 / 2);
        }
        if (faded) {
            return normal / 2;
        }
        return normal;
    }

    private void drawBase(Canvas canvas) {
        stroke.setColor(Ui.NIGHT_AXIS);
        stroke.setAlpha(255);
        stroke.setStrokeWidth(ui.dp(1.5f));
        canvas.drawLine(left(), base(), getWidth(), base(), stroke);
    }

    private void drawBadge(Canvas canvas, int index) {
        Waves.Wave wave = waves.get(index);
        int color = Ui.glowOf(wave.tone);
        boolean faded = !selected.isEmpty() && !wave.key.equals(selected);
        float center = centerOf(index);
        float peak = peakOf(index);
        float radius = ui.dp(BADGE_DP) / 2f;
        fill.setColor(Ui.NIGHT);
        canvas.drawCircle(center, peak, radius, fill);
        stroke.setColor(color);
        stroke.setAlpha(alpha(230, false, faded));
        stroke.setStrokeWidth(ui.dp(1.5f));
        canvas.drawCircle(center, peak, radius, stroke);
        Drawable icon = iconOf(wave.symbol, color);
        int half = ui.dp(10);
        icon.setBounds(Math.round(center) - half, Math.round(peak) - half,
            Math.round(center) + half, Math.round(peak) + half);
        icon.setAlpha(alpha(255, false, faded));
        icon.draw(canvas);
    }

    private Drawable iconOf(Symbol symbol, int color) {
        String key = symbol.name() + color;
        Drawable icon = icons.get(key);
        if (icon == null) {
            icon = getContext().getDrawable(Ui.drawableOf(symbol)).mutate();
            icon.setTint(color);
            icons.put(key, icon);
        }
        return icon;
    }

    /** Sotto l'onda: il nome e, a parole, quanto è vicina. */
    private void drawCaption(Canvas canvas, int index) {
        Waves.Wave wave = waves.get(index);
        float slot = (float) getWidth() / waves.size() - ui.dp(8);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextSize(sp(12));
        text.setColor(Ui.NIGHT_TEXT);
        float line = base() + sp(12) + ui.dp(6);
        canvas.drawText(fit(wave.label, slot), centerOf(index), line, text);
        text.setTypeface(Typeface.DEFAULT);
        text.setColor(Ui.NIGHT_SOFT);
        canvas.drawText(fit(RadioRules.nearnessShort(wave.rssi, ui.lang), slot), centerOf(index),
            line + sp(12) + ui.dp(4), text);
    }

    private String fit(String value, float width) {
        return TextUtils.ellipsize(value, text, width, TextUtils.TruncateAt.END).toString();
    }

    /** Scala del grafico tecnico: potenza in dBm a sinistra, canali in basso. */
    private void drawScale(Canvas canvas) {
        text.setTypeface(Typeface.MONOSPACE);
        text.setTextSize(sp(11));
        text.setColor(Ui.NIGHT_SOFT);
        stroke.setColor(Ui.NIGHT_LINE);
        stroke.setAlpha(255);
        stroke.setStrokeWidth(ui.dp(1));
        for (int power = -40; power >= -80; power = power - 20) {
            float y = base() - (float) (Waves.height(power) * (base() - top()));
            canvas.drawLine(left(), y, getWidth(), y, stroke);
            text.setTextAlign(Paint.Align.LEFT);
            canvas.drawText(String.valueOf(power), 0, y + sp(4), text);
        }
        text.setTextAlign(Paint.Align.CENTER);
        float room = getWidth() - left() - ui.dp(6);
        for (Waves.Tick tick : axis.ticks) {
            canvas.drawText(String.valueOf(tick.channel),
                left() + (float) (tick.position * room), base() + sp(11) + ui.dp(6), text);
        }
    }

    /** Nomi in cima alle onde, dalla più forte, finché non si pestano i piedi. */
    private void drawNames(Canvas canvas) {
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextSize(sp(12));
        text.setTextAlign(Paint.Align.CENTER);
        List<Integer> order = new ArrayList<Integer>();
        for (int index = 0; index < waves.size(); index++) {
            int position = order.size();
            while (position > 0 && before(index, order.get(position - 1))) {
                position = position - 1;
            }
            order.add(position, index);
        }
        List<float[]> taken = new ArrayList<float[]>();
        for (Integer index : order) {
            Waves.Wave wave = waves.get(index);
            String name = fit(wave.label, ui.dp(130));
            float half = text.measureText(name) / 2;
            float x = Math.max(left() + half, Math.min(getWidth() - half, centerOf(index)));
            float y = peakOf(index) - ui.dp(7);
            float[] box = {x - half - ui.dp(3), y - sp(12), x + half + ui.dp(3), y + ui.dp(3)};
            if (isFree(box, taken)) {
                taken.add(box);
                text.setColor(Ui.NIGHT_TEXT);
                canvas.drawText(name, x, y, text);
            }
        }
    }

    private boolean before(int first, int second) {
        Waves.Wave one = waves.get(first);
        Waves.Wave two = waves.get(second);
        if (one.key.equals(selected) != two.key.equals(selected)) {
            return one.key.equals(selected);
        }
        if (Waves.isFlagged(one) != Waves.isFlagged(two)) {
            return Waves.isFlagged(one);
        }
        return one.rssi > two.rssi;
    }

    private static boolean isFree(float[] box, List<float[]> taken) {
        for (float[] other : taken) {
            boolean apart = box[2] < other[0] || box[0] > other[2] || box[3] < other[1]
                || box[1] > other[3];
            if (!apart) {
                return false;
            }
        }
        return true;
    }

    private void drawBusy(Canvas canvas) {
        float foot = getHeight() - ui.dp(2);
        double phase = SystemClock.uptimeMillis() / 420.0;
        boolean animated = ValueAnimator.areAnimatorsEnabled();
        if (!animated) {
            phase = 2;
        }
        int count = 7;
        float slot = (float) getWidth() / count;
        for (int index = 0; index < count; index++) {
            double lift = Math.max(0, Math.sin(phase - index * 0.6));
            float height = (float) (foot * (0.16 + 0.7 * lift));
            float center = (index + 0.5f) * slot;
            path.reset();
            path.moveTo(center - slot * 0.9f, foot);
            path.quadTo(center, foot - 2 * height, center + slot * 0.9f, foot);
            fill.setColor(Ui.MINT);
            fill.setAlpha(46);
            canvas.drawPath(path, fill);
            stroke.setColor(Ui.MINT);
            stroke.setAlpha(210);
            stroke.setStrokeWidth(ui.dp(2));
            canvas.drawPath(path, stroke);
        }
        if (animated) {
            postInvalidateOnAnimation();
        }
    }

    // ---------------------------------------------------------------- tocco

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (picker == null || waves.isEmpty()) {
            return super.onTouchEvent(event);
        }
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if (Math.abs(event.getX() - downX) < slop && Math.abs(event.getY() - downY) < slop) {
                pick(event.getX(), event.getY());
            }
        }
        return super.onTouchEvent(event);
    }

    private void pick(float x, float y) {
        double[] peakX = new double[waves.size()];
        double[] peakY = new double[waves.size()];
        for (int index = 0; index < waves.size(); index++) {
            peakX[index] = centerOf(index);
            peakY[index] = peakOf(index);
        }
        int found = Waves.pick(x, y, peakX, peakY, ui.dp(48));
        if (found >= 0) {
            picker.onPick(waves.get(found));
        }
    }
}
