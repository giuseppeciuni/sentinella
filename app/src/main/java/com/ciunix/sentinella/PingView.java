package com.ciunix.sentinella;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * L'ultimo minuto di ping: una barra per risposta, più alta se ha tardato di più; un cerchietto
 * vuoto dove nessuno ha risposto. La più recente sta a destra.
 */
class PingView extends View {

    /** Sotto questo tempo le barre non riempiono l'altezza: pochi millisecondi sono pochi. */
    private static final double FULL_MS = 60.0;

    private final Ui ui;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<Double> times = new ArrayList<Double>();

    PingView(Context context, Ui ui) {
        super(context);
        this.ui = ui;
        // Gli stessi numeri sono scritti sotto: il disegno non dice altro a chi ascolta
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void show(List<Double> newTimes) {
        times = newTimes;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float step = (float) getWidth() / Ping.KEPT;
        float bottom = getHeight() - ui.dp(1);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.NIGHT_AXIS);
        canvas.drawRect(0, bottom, getWidth(), getHeight(), paint);
        double most = FULL_MS;
        for (double ms : times) {
            most = Math.max(most, ms);
        }
        float gap = Math.max(1, step / 4);
        int first = Ping.KEPT - times.size();
        for (int index = 0; index < times.size(); index++) {
            double ms = times.get(index);
            float left = (first + index) * step;
            if (ms < 0) {
                drawMissing(canvas, left + step / 2, bottom);
                continue;
            }
            // In scala logaritmica: fra 3 e 30 ms c'è la differenza che conta
            double part = Math.log1p(ms) / Math.log1p(most);
            float height = Math.max(ui.dp(4), (float) (part * (bottom - ui.dp(4))));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Ui.MINT);
            float round = Math.min(ui.dp(2), (step - gap) / 2);
            canvas.drawRoundRect(left, bottom - height, left + step - gap, bottom, round, round,
                paint);
        }
    }

    /** Un'altra forma, non solo un altro colore: chi non distingue il rosso lo vede lo stesso. */
    private void drawMissing(Canvas canvas, float x, float bottom) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(ui.dp(1.5f));
        paint.setColor(Ui.ALERT_GLOW);
        canvas.drawCircle(x, bottom - ui.dp(6), ui.dp(2.5f), paint);
    }
}
