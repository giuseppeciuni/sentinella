package com.ciunix.sentinella;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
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
 * Disegna il radar: i cerchi con il loro nome, chi tiene il telefono al centro, e intorno ciò
 * che c'è. Un impulso lento parte dal centro come un sonar: niente lancetta che gira, perché
 * prometterebbe una direzione che il telefono non conosce.
 */
class RadarView extends View {

    /** Avvisa quando si tocca un punto. */
    interface Picker {
        void onPick(Radar.Blip blip);
    }

    private static final int BADGE_DP = 36;
    // Con tante cose i simboli si stringono un po': quelli vicini restano simboli più a lungo
    private static final int CROWD_BADGE_DP = 30;
    private static final int CROWD = 14;
    private static final int COMPACT_BADGE_DP = 28;
    private static final int DOT_DP = 7;
    private static final int COMPACT_DOT_DP = 5;
    private static final double EASE_MS = 220;
    private static final double PULSE_MS = 3600;
    private static final double BUSY_PULSE_MS = 1300;
    private static final long PULSE_FRAME_MS = 66;
    // Mezzo bersaglio da 48 dp: il dito vicino a un simbolo lo prende comunque
    private static final int REACH_DP = 28;

    private final Ui ui;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Map<String, double[]> shown = new HashMap<String, double[]>();
    private final Map<String, Drawable> icons = new HashMap<String, Drawable>();
    private final DashPathEffect dashes;
    private List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
    private String selected = "";
    private boolean busy = false;
    private boolean compact = false;
    private boolean placed = false;
    private Picker picker;
    private RadialGradient glow = null;
    private long lastFrame = 0;
    private long pulseStart = SystemClock.uptimeMillis();
    private float downX = 0;
    private float downY = 0;
    private boolean visibleWindow = true;
    private Radar radar = new Radar();
    private int cornerWidth = 0;
    private int cornerHeight = 0;

    RadarView(Context context, Ui ui) {
        super(context);
        this.ui = ui;
        stroke.setStyle(Paint.Style.STROKE);
        dashes = new DashPathEffect(new float[] {ui.dp(3), ui.dp(4)}, 0);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        describe();
    }

    void show(List<Radar.Blip> newBlips) {
        blips = new ArrayList<Radar.Blip>(newBlips);
        placed = false;
        if (getWidth() > 0) {
            arrange();
        }
        describe();
        invalidate();
    }

    void select(String key) {
        selected = key;
        describe();
        invalidate();
    }

    /** Vero mentre un controllo è in corso: l'impulso si fa più svelto, il resto si spegne. */
    void setBusy(boolean isBusy) {
        busy = isBusy;
        invalidate();
    }

    /** Vero dove il radar è piccolo, accanto ad altro: niente scritte, simboli piccoli. */
    void setCompact(boolean isCompact) {
        compact = isCompact;
        placed = false;
        glow = null;
        requestLayout();
        invalidate();
    }

    void setPicker(Picker newPicker) {
        picker = newPicker;
        setClickable(newPicker != null);
    }

    /** Il motore che ricorda i posti: chi ridisegna la pagina lo passa al radar nuovo. */
    void setRadar(Radar kept) {
        if (kept != null) {
            radar = kept;
            placed = false;
            invalidate();
        }
    }

    /** Un angolo in alto a destra coperto da altro (i tasti della vista): lì niente simboli. */
    void keepTopEnd(int width, int height) {
        cornerWidth = width;
        cornerHeight = height;
        placed = false;
        invalidate();
    }

    /** Quanti sono diventati puntini: troppo deboli per un simbolo, stanno nell'elenco. */
    int dots() {
        return radar.dots();
    }

    // ---------------------------------------------------------------- misure

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int side = ui.dp(290);
        if (compact) {
            side = ui.dp(136);
        }
        setMeasuredDimension(resolveSize(side, widthSpec), resolveSize(side, heightSpec));
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        glow = null;
        placed = false;
    }

    private float badgeSize() {
        if (compact) {
            return ui.dp(COMPACT_BADGE_DP);
        }
        if (blips.size() > CROWD) {
            return ui.dp(CROWD_BADGE_DP);
        }
        return ui.dp(BADGE_DP);
    }

    private float dotSize() {
        if (compact) {
            return ui.dp(COMPACT_DOT_DP);
        }
        return ui.dp(DOT_DP);
    }

    private float radius() {
        float room = Math.min(getWidth(), getHeight()) / 2f - ui.dp(BADGE_DP) / 2f - ui.dp(3);
        if (compact) {
            room = Math.min(getWidth(), getHeight()) / 2f - ui.dp(COMPACT_BADGE_DP) / 2f
                - ui.dp(3);
        }
        return Math.max(ui.dp(20), room);
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
            getResources().getDisplayMetrics());
    }

    /** Chiede al motore i posti, lasciando libere le scritte dei cerchi. */
    private void arrange() {
        float radius = radius();
        radar.setBadge(badgeSize() / radius);
        radar.setDot(dotSize() / radius);
        radar.setOnlyFlagged(compact);
        radar.clearKeepOut();
        if (!compact) {
            for (int band = 0; band < 4; band++) {
                if (hasRingName(band)) {
                    float half = ringNameWidth(band) / 2f + ui.dp(4);
                    float tall = ringTextSize() / 2f + ui.dp(3);
                    double at = -Radar.ring(band);
                    if (band == 3) {
                        at = Radar.ring(band);
                    }
                    radar.keepOut(-half / radius, at - tall / radius, half / radius,
                        at + tall / radius);
                }
            }
        }
        if (!compact && blips.size() > CROWD) {
            // Dove si scrive quanti sono puntini, se ce ne saranno
            float right = getWidth() / 2f - ui.dp(20) - getWidth() / 2f;
            float bottom = ringTextSize() + ui.dp(6) - getHeight() / 2f;
            radar.keepOut(-10, -10, right / radius, bottom / radius);
        }
        if (cornerWidth > 0) {
            float left = getWidth() - cornerWidth - getWidth() / 2f;
            float bottom = cornerHeight - getHeight() / 2f;
            radar.keepOut(left / radius, -10, 10, bottom / radius);
        }
        radar.place(blips);
        placed = true;
    }

    // ---------------------------------------------------------------- scritte dei cerchi

    private String ringName(int band) {
        if (band == 0) {
            return RadioRules.nearnessShort(-50, ui.lang);
        }
        if (band == 1) {
            return RadioRules.nearnessShort(-60, ui.lang);
        }
        if (band == 2) {
            return RadioRules.nearnessShort(-80, ui.lang);
        }
        return getContext().getString(R.string.radar_unheard);
    }

    /** Il bordo ha un nome solo se qualcuno ci sta sopra. */
    private boolean hasRingName(int band) {
        if (band < 3) {
            return true;
        }
        for (Radar.Blip blip : blips) {
            if (blip.rssi == Radar.UNHEARD) {
                return true;
            }
        }
        return false;
    }

    private float ringNameWidth(int band) {
        ringPaint();
        return Math.min(text.measureText(ringName(band)), radius() * 1.6f);
    }

    /** Con i caratteri grandi le scritte dei cerchi crescono meno: fra due cerchi c'è poco. */
    private float ringTextSize() {
        return Math.min(sp(11), ui.dp(13));
    }

    private void ringPaint() {
        text.setTypeface(Typeface.DEFAULT);
        text.setTextSize(ringTextSize());
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(Ui.NIGHT_SOFT);
    }

    // ---------------------------------------------------------------- disegno

    @Override
    protected void onDraw(Canvas canvas) {
        if (!placed) {
            arrange();
        }
        boolean moving = ease();
        float centerX = getWidth() / 2f;
        float centerY = getHeight() / 2f;
        float radius = radius();
        drawGround(canvas, centerX, centerY, radius);
        boolean animated = ValueAnimator.areAnimatorsEnabled();
        drawPulse(canvas, centerX, centerY, radius, animated);
        drawRings(canvas, centerX, centerY, radius);
        drawPerson(canvas, centerX, centerY);
        int dim = 255;
        if (busy) {
            dim = 110;
        }
        for (Radar.Blip blip : blips) {
            if (blip.dot) {
                drawDot(canvas, blip, dim);
            }
        }
        Radar.Blip chosen = null;
        for (Radar.Blip blip : blips) {
            if (blip.dot) {
                continue;
            }
            if (blip.key.equals(selected)) {
                chosen = blip;
            } else {
                drawBadge(canvas, blip, false, dim);
            }
        }
        if (chosen != null) {
            drawBadge(canvas, chosen, true, dim);
        }
        if (!compact && !busy) {
            drawNames(canvas);
        }
        if (!compact && radar.dots() > 0) {
            drawDotCount(canvas);
        }
        if (moving) {
            postInvalidateOnAnimation();
        } else if (animated && isShown() && visibleWindow) {
            // L'impulso è lento: ridisegnarlo sessanta volte al secondo costerebbe solo batteria
            postInvalidateDelayed(PULSE_FRAME_MS);
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        // Nessuno guarda: l'impulso si ferma, e riparte quando la pagina torna davanti
        visibleWindow = visibility == View.VISIBLE;
        if (visibleWindow) {
            invalidate();
        }
    }

    /** Il fondo: appena più chiaro vicino a chi tiene il telefono. */
    private void drawGround(Canvas canvas, float centerX, float centerY, float radius) {
        if (glow == null) {
            glow = new RadialGradient(centerX, centerY, radius,
                new int[] {Ui.NIGHT_RAISED, 0xFF0E302A, Ui.NIGHT},
                new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        }
        fill.setShader(glow);
        fill.setAlpha(255);
        canvas.drawCircle(centerX, centerY, radius, fill);
        fill.setShader(null);
    }

    /** Un'onda che parte dal centro e si spegne sul bordo; ferma se le animazioni sono spente. */
    private void drawPulse(Canvas canvas, float centerX, float centerY, float radius,
                           boolean animated) {
        if (!animated) {
            return;
        }
        double period = PULSE_MS;
        if (busy) {
            period = BUSY_PULSE_MS;
        }
        double phase = ((SystemClock.uptimeMillis() - pulseStart) % period) / period;
        float reach = (float) (ui.dp(8) + phase * (radius - ui.dp(8)));
        int alpha = (int) (110 * (1 - phase) * (1 - phase));
        stroke.setPathEffect(null);
        stroke.setColor(Ui.MINT);
        stroke.setAlpha(alpha);
        stroke.setStrokeWidth(ui.dp(2));
        canvas.drawCircle(centerX, centerY, reach, stroke);
        fill.setColor(Ui.MINT);
        fill.setAlpha(alpha / 6);
        canvas.drawCircle(centerX, centerY, reach, fill);
    }

    /** I cerchi fra una fascia e l'altra; il nome sta sul cerchio, in cima, e lo interrompe. */
    private void drawRings(Canvas canvas, float centerX, float centerY, float radius) {
        stroke.setStrokeWidth(ui.dp(1));
        for (int band = 0; band < 4; band++) {
            float ring = (float) (Radar.ring(band) * radius);
            stroke.setPathEffect(null);
            stroke.setColor(Ui.NIGHT_AXIS);
            stroke.setAlpha(255);
            if (band == 3) {
                stroke.setPathEffect(dashes);
                stroke.setColor(Ui.NIGHT_AXIS);
            }
            box.set(centerX - ring, centerY - ring, centerX + ring, centerY + ring);
            if (compact || !hasRingName(band)) {
                canvas.drawCircle(centerX, centerY, ring, stroke);
                continue;
            }
            float half = ringNameWidth(band) / 2f + ui.dp(5);
            float gap = (float) Math.toDegrees(2 * Math.asin(Math.min(1, half / ring)));
            // Il bordo ha il nome in basso: in alto starebbe troppo vicino a «nei paraggi»
            float middle = -90;
            float y = centerY - ring;
            if (band == 3) {
                middle = 90;
                y = centerY + ring;
            }
            canvas.drawArc(box, middle + gap / 2, 360 - gap, false, stroke);
            ringPaint();
            String name = TextUtils.ellipsize(ringName(band), text, radius * 1.6f,
                TextUtils.TruncateAt.END).toString();
            canvas.drawText(name, centerX, y + ringTextSize() * 0.36f, text);
        }
        stroke.setPathEffect(null);
    }

    private void drawPerson(Canvas canvas, float centerX, float centerY) {
        float size = ui.dp(6);
        if (compact) {
            size = ui.dp(4);
        }
        fill.setColor(Ui.MINT);
        fill.setAlpha(60);
        canvas.drawCircle(centerX, centerY, size * 2, fill);
        fill.setColor(Ui.NIGHT_TEXT);
        fill.setAlpha(255);
        canvas.drawCircle(centerX, centerY, size, fill);
    }

    /** Porta ogni punto verso il suo posto. Restituisce vero finché qualcosa si muove. */
    private boolean ease() {
        long now = SystemClock.uptimeMillis();
        double step = 1 - Math.exp(-Math.min(60, Math.max(1, now - lastFrame)) / EASE_MS);
        lastFrame = now;
        // Chi ha spento le animazioni del telefono vede subito i punti al loro posto
        if (!ValueAnimator.areAnimatorsEnabled()) {
            step = 1;
        }
        boolean moving = false;
        for (Radar.Blip blip : blips) {
            double[] where = shown.get(blip.key);
            if (where == null) {
                // Chi arriva compare al suo posto, senza volare dal centro
                where = new double[] {blip.angle, blip.distance, 0};
                shown.put(blip.key, where);
            }
            double turn = blip.angle - where[0];
            while (turn > Math.PI) {
                turn = turn - 2 * Math.PI;
            }
            while (turn < -Math.PI) {
                turn = turn + 2 * Math.PI;
            }
            where[0] = where[0] + turn * step;
            where[1] = where[1] + (blip.distance - where[1]) * step;
            where[2] = where[2] + (1 - where[2]) * step;
            if (Math.abs(turn) > 0.002 || Math.abs(blip.distance - where[1]) > 0.002
                || where[2] < 0.995) {
                moving = true;
            } else {
                where[0] = blip.angle;
                where[1] = blip.distance;
                where[2] = 1;
            }
        }
        return moving;
    }

    private double[] where(Radar.Blip blip) {
        double[] where = shown.get(blip.key);
        if (where == null) {
            where = new double[] {blip.angle, blip.distance, 1};
        }
        return where;
    }

    private float xOf(Radar.Blip blip) {
        double[] where = where(blip);
        return getWidth() / 2f + (float) (Math.sin(where[0]) * where[1] * radius());
    }

    private float yOf(Radar.Blip blip) {
        double[] where = where(blip);
        return getHeight() / 2f - (float) (Math.cos(where[0]) * where[1] * radius());
    }

    private void drawDot(Canvas canvas, Radar.Blip blip, int dim) {
        fill.setColor(Ui.glowOf(blip.tone));
        fill.setAlpha((int) (dim * 0.6 * where(blip)[2]));
        canvas.drawCircle(xOf(blip), yOf(blip), dotSize() / 2f, fill);
    }

    private void drawBadge(Canvas canvas, Radar.Blip blip, boolean lit, int dim) {
        int ink = Ui.glowOf(blip.tone);
        float x = xOf(blip);
        float y = yOf(blip);
        float half = badgeSize() / 2f;
        int alpha = (int) (dim * where(blip)[2]);
        if (lit) {
            half = half * 1.12f;
            fill.setColor(ink);
            fill.setAlpha(alpha / 4);
            canvas.drawCircle(x, y, half + ui.dp(7), fill);
        }
        boolean heard = blip.rssi != Radar.UNHEARD;
        fill.setColor(Ui.NIGHT);
        fill.setAlpha(alpha);
        canvas.drawCircle(x, y, half, fill);
        if (heard) {
            fill.setColor(ink);
            fill.setAlpha(alpha * 38 / 255);
            canvas.drawCircle(x, y, half, fill);
        }
        stroke.setColor(ink);
        stroke.setAlpha(alpha);
        stroke.setStrokeWidth(ui.dp(1.5f));
        if (lit) {
            stroke.setStrokeWidth(ui.dp(3));
        }
        // Chi non si sente è vuoto, con il bordo a trattini: la sua distanza non si sa
        if (!heard) {
            stroke.setPathEffect(dashes);
        }
        canvas.drawCircle(x, y, half, stroke);
        stroke.setPathEffect(null);
        Drawable icon = iconOf(blip.symbol, ink);
        int side = Math.round(half * 0.56f);
        icon.setAlpha(alpha);
        icon.setBounds(Math.round(x) - side, Math.round(y) - side, Math.round(x) + side,
            Math.round(y) + side);
        icon.draw(canvas);
        drawMark(canvas, blip, x + half * 0.72f, y + half * 0.72f, ink, alpha);
    }

    /** Il contrassegno: il colore da solo non basta a chi non lo distingue. */
    private void drawMark(Canvas canvas, Radar.Blip blip, float x, float y, int ink, int alpha) {
        String mark = markOf(blip);
        if (mark.isEmpty()) {
            return;
        }
        float half = ui.dp(7);
        if (compact) {
            half = ui.dp(5);
        }
        fill.setColor(ink);
        fill.setAlpha(alpha);
        canvas.drawCircle(x, y, half, fill);
        stroke.setColor(Ui.NIGHT);
        stroke.setAlpha(alpha);
        stroke.setStrokeWidth(ui.dp(1.5f));
        canvas.drawCircle(x, y, half, stroke);
        if (mark.equals(Ui.CHECK)) {
            Drawable check = checkIcon();
            int side = Math.round(half * 0.7f);
            check.setAlpha(alpha);
            check.setBounds(Math.round(x) - side, Math.round(y) - side, Math.round(x) + side,
                Math.round(y) + side);
            check.draw(canvas);
            return;
        }
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextSize(half * 1.5f);
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(Ui.NIGHT);
        text.setAlpha(alpha);
        canvas.drawText(mark, x, y + half * 0.52f, text);
        text.setAlpha(255);
    }

    /** Come Ui.badge: "!" da guardare subito, "?" da verificare, la spunta per ciò che è tuo. */
    static String markOf(Radar.Blip blip) {
        if (blip.finding != null) {
            if (blip.finding.trusted) {
                return Ui.CHECK;
            }
            if (blip.finding.isActive() && blip.finding.level == Verdict.Level.ALERT) {
                return "!";
            }
            if (blip.finding.isActive()) {
                return "?";
            }
            return "";
        }
        if (blip.tone == Waves.Tone.ALERT) {
            return "!";
        }
        if (blip.tone == Waves.Tone.WARN) {
            return "?";
        }
        if (blip.tone == Waves.Tone.OWN) {
            return Ui.CHECK;
        }
        return "";
    }

    private Drawable checkIcon() {
        Drawable icon = icons.get("check");
        if (icon == null) {
            icon = getContext().getDrawable(R.drawable.ic_check).mutate();
            icon.setTint(Ui.NIGHT);
            icons.put("check", icon);
        }
        return icon;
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

    /** Accanto a ciò che va guardato, il nome, se c'è posto senza coprire nulla. */
    private void drawNames(Canvas canvas) {
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextSize(sp(11));
        List<RectF> taken = new ArrayList<RectF>();
        for (Radar.Blip blip : blips) {
            float half = badgeSize() / 2f + ui.dp(2);
            if (!blip.dot) {
                taken.add(new RectF(xOf(blip) - half, yOf(blip) - half, xOf(blip) + half,
                    yOf(blip) + half));
            }
        }
        for (int band = 0; band < 4; band++) {
            if (hasRingName(band)) {
                float half = ringNameWidth(band) / 2f;
                float y = getHeight() / 2f - (float) Radar.ring(band) * radius();
                if (band == 3) {
                    y = getHeight() / 2f + (float) Radar.ring(band) * radius();
                }
                taken.add(new RectF(getWidth() / 2f - half, y - ringTextSize() / 2f,
                    getWidth() / 2f + half, y + ringTextSize() / 2f));
            }
        }
        if (cornerWidth > 0) {
            taken.add(new RectF(getWidth() - cornerWidth, 0, getWidth(), cornerHeight));
        }
        for (Radar.Blip blip : blips) {
            if (blip.dot || !Radar.isFlagged(blip)) {
                continue;
            }
            float half = badgeSize() / 2f + ui.dp(5);
            float top = yOf(blip) - sp(11) * 0.7f;
            float bottom = yOf(blip) + sp(11) * 0.5f;
            // A destra se c'è posto, poi a sinistra; il nome si accorcia fino a 56 dp
            String name = null;
            RectF spot = null;
            for (int side = 0; side < 2 && spot == null; side++) {
                float room = getWidth() - ui.dp(4) - xOf(blip) - half;
                if (side == 1) {
                    room = xOf(blip) - half - ui.dp(4);
                }
                room = Math.min(room, ui.dp(120));
                if (room < ui.dp(56)) {
                    continue;
                }
                String fitted = TextUtils.ellipsize(blip.label, text, room,
                    TextUtils.TruncateAt.END).toString();
                float wide = text.measureText(fitted);
                RectF place = new RectF(xOf(blip) + half, top, xOf(blip) + half + wide, bottom);
                if (side == 1) {
                    place = new RectF(xOf(blip) - half - wide, top, xOf(blip) - half, bottom);
                }
                if (!fitted.isEmpty() && fits(place, taken)) {
                    spot = place;
                    name = fitted;
                }
            }
            if (spot == null) {
                continue;
            }
            taken.add(spot);
            text.setTextAlign(Paint.Align.LEFT);
            text.setColor(Ui.glowOf(blip.tone));
            canvas.drawText(name, spot.left, yOf(blip) + sp(11) * 0.36f, text);
        }
    }

    private boolean fits(RectF spot, List<RectF> taken) {
        if (spot.left < 0 || spot.right > getWidth()) {
            return false;
        }
        for (RectF other : taken) {
            if (RectF.intersects(spot, other)) {
                return false;
            }
        }
        return true;
    }

    /** In alto a sinistra: quanti sono puntini, che nell'elenco ci sono tutti. */
    private void drawDotCount(Canvas canvas) {
        text.setTypeface(Typeface.DEFAULT);
        text.setTextSize(ringTextSize());
        text.setTextAlign(Paint.Align.LEFT);
        text.setColor(Ui.NIGHT_SOFT);
        String line = getContext().getString(R.string.radar_dots, radar.dots());
        float y = ringTextSize() + ui.dp(2);
        fill.setColor(Ui.NIGHT_SOFT);
        fill.setAlpha(150);
        canvas.drawCircle(ui.dp(6), y - ringTextSize() * 0.36f, dotSize() / 2f, fill);
        float room = getWidth() / 2f - ui.dp(20);
        canvas.drawText(TextUtils.ellipsize(line, text, room, TextUtils.TruncateAt.END)
            .toString(), ui.dp(6) + dotSize() + ui.dp(5), y, text);
    }

    // ---------------------------------------------------------------- per chi non vede

    private void describe() {
        Context context = getContext();
        StringBuilder said = new StringBuilder();
        said.append(context.getString(R.string.radar_described, blips.size()));
        StringBuilder flagged = new StringBuilder();
        Radar.Blip chosen = null;
        for (Radar.Blip blip : blips) {
            if (Radar.isFlagged(blip)) {
                if (flagged.length() > 0) {
                    flagged.append(", ");
                }
                flagged.append(blip.label);
            }
            if (blip.key.equals(selected)) {
                chosen = blip;
            }
        }
        if (flagged.length() > 0) {
            said.append(' ').append(context.getString(R.string.radar_described_flagged,
                flagged.toString()));
        }
        if (chosen != null) {
            said.append(' ').append(context.getString(R.string.radar_described_chosen,
                chosen.label, nearness(chosen)));
        }
        setContentDescription(said.toString());
    }

    /** Quanto è vicino, a parole. */
    String nearness(Radar.Blip blip) {
        if (blip.rssi == Radar.UNHEARD) {
            return getContext().getString(R.string.radar_unheard);
        }
        return RadioRules.nearnessShort(blip.rssi, ui.lang);
    }

    // ---------------------------------------------------------------- tocco

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (picker == null) {
            return super.onTouchEvent(event);
        }
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if (Math.abs(event.getX() - downX) < slop && Math.abs(event.getY() - downY) < slop) {
                Radar.Blip nearest = pick(event.getX(), event.getY());
                if (nearest != null) {
                    picker.onPick(nearest);
                }
            }
        }
        return super.onTouchEvent(event);
    }

    /** Il simbolo più vicino al dito, se è a portata; i puntini non si scelgono. */
    Radar.Blip pick(float x, float y) {
        Radar.Blip nearest = null;
        double best = Math.max(ui.dp(REACH_DP), badgeSize() / 2f + ui.dp(6));
        for (Radar.Blip blip : blips) {
            if (blip.dot) {
                continue;
            }
            double gap = Math.hypot(x - xOf(blip), y - yOf(blip));
            if (gap < best) {
                best = gap;
                nearest = blip;
            }
        }
        return nearest;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
