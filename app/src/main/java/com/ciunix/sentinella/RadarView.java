package com.ciunix.sentinella;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** Disegna il radar: i cerchi, chi tiene il telefono al centro, e ciò che c'è intorno. */
class RadarView extends View {

    /** Avvisa quando si tocca un punto. */
    interface Picker {
        void onPick(Radar.Blip blip);
    }

    private static final int BADGE_DP = 38;

    private final Ui ui;
    private final Radar radar = new Radar();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<Radar.Blip> blips = new ArrayList<Radar.Blip>();
    private String selected = "";
    private boolean busy = false;
    private boolean compact = false;
    private Picker picker;

    RadarView(Context context, Ui ui) {
        super(context);
        this.ui = ui;
        stroke.setStyle(Paint.Style.STROKE);
    }

    void show(List<Radar.Blip> newBlips) {
        blips = newBlips;
        radar.place(blips);
        invalidate();
    }

    void select(String key) {
        selected = key;
        invalidate();
    }

    /** Vero mentre un controllo è in corso. */
    void setBusy(boolean isBusy) {
        busy = isBusy;
        invalidate();
    }

    /** Vero dove il radar è piccolo, accanto ad altro: niente scritte sui cerchi. */
    void setCompact(boolean isCompact) {
        compact = isCompact;
        invalidate();
    }

    void setPicker(Picker newPicker) {
        picker = newPicker;
    }

    private float radius() {
        return Math.min(getWidth(), getHeight()) / 2f - ui.dp(BADGE_DP / 2f + 2);
    }

    private float xOf(Radar.Blip blip) {
        return getWidth() / 2f + (float) (Math.sin(blip.angle) * blip.distance * radius());
    }

    private float yOf(Radar.Blip blip) {
        return getHeight() / 2f - (float) (Math.cos(blip.angle) * blip.distance * radius());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float centerX = getWidth() / 2f;
        float centerY = getHeight() / 2f;
        stroke.setColor(Ui.NIGHT_LINE);
        stroke.setStrokeWidth(ui.dp(1));
        for (int ring = 1; ring <= 4; ring++) {
            canvas.drawCircle(centerX, centerY, radius() * ring / 4f, stroke);
        }
        fill.setColor(Ui.NIGHT_TEXT);
        canvas.drawCircle(centerX, centerY, ui.dp(5), fill);
        for (Radar.Blip blip : blips) {
            int ink = Ui.glowOf(blip.tone);
            float half = ui.dp(BADGE_DP / 2f);
            fill.setColor(Ui.NIGHT);
            canvas.drawCircle(xOf(blip), yOf(blip), half, fill);
            stroke.setColor(ink);
            stroke.setStrokeWidth(ui.dp(1.5f));
            if (blip.key.equals(selected)) {
                stroke.setStrokeWidth(ui.dp(3));
            }
            canvas.drawCircle(xOf(blip), yOf(blip), half, stroke);
            Drawable icon = getContext().getDrawable(Ui.drawableOf(blip.symbol));
            if (icon != null) {
                int side = ui.dp(10);
                icon.setTint(ink);
                icon.setBounds(Math.round(xOf(blip)) - side, Math.round(yOf(blip)) - side,
                    Math.round(xOf(blip)) + side, Math.round(yOf(blip)) + side);
                icon.draw(canvas);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() != MotionEvent.ACTION_UP) {
            return true;
        }
        performClick();
        Radar.Blip nearest = null;
        double best = ui.dp(30);
        for (Radar.Blip blip : blips) {
            double gap = Math.hypot(event.getX() - xOf(blip), event.getY() - yOf(blip));
            if (gap < best) {
                best = gap;
                nearest = blip;
            }
        }
        if (nearest != null && picker != null) {
            picker.onPick(nearest);
        }
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
