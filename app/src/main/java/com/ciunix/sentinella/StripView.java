package com.ciunix.sentinella;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Una giornata di un dispositivo, da mezzanotte a mezzanotte: barra piena quando era in rete,
 * chiara quando mancava, solo un filo quando non stavo controllando.
 */
class StripView extends View {

    private final Ui ui;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Census.Stretch> stretches = new ArrayList<Census.Stretch>();
    private final long from;
    private final long to;

    StripView(Context context, Ui ui, List<Census.Stretch> stretches, long from, long to) {
        super(context);
        this.ui = ui;
        this.stretches.addAll(stretches);
        this.from = from;
        this.to = to;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float middle = getHeight() / 2f;
        paint.setColor(Ui.LINE);
        canvas.drawRect(0, middle - ui.dp(1), getWidth(), middle + ui.dp(1), paint);
        for (Census.Stretch stretch : stretches) {
            if (stretch.presence == Census.Presence.ABSENT) {
                paint.setColor(Ui.NEUTRAL_TINT);
                drawBar(canvas, stretch, 0);
            }
        }
        for (Census.Stretch stretch : stretches) {
            if (stretch.presence == Census.Presence.PRESENT) {
                paint.setColor(Ui.BRAND);
                // Un controllo isolato dura un istante: resta comunque visibile
                drawBar(canvas, stretch, ui.dp(3));
            }
        }
    }

    private void drawBar(Canvas canvas, Census.Stretch stretch, float least) {
        float start = positionOf(stretch.from);
        float end = Math.max(positionOf(stretch.to), start + least);
        float radius = Math.min(ui.dp(4), (end - start) / 2);
        canvas.drawRoundRect(start, 0, end, getHeight(), radius, radius, paint);
    }

    private float positionOf(long time) {
        return (float) (time - from) / (to - from) * getWidth();
    }
}
