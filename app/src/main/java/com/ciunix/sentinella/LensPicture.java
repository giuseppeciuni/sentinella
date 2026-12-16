package com.ciunix.sentinella;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * «Salva immagine» della ricerca: ciò che era sullo schermo quando l'utente ha toccato, come foto
 * del controllo guidato. Il fotogramma intero, dritto e nei suoi grigi veri, con i cerchi
 * numerati; sotto, ogni punto segnato ingrandito con il suo numero, e la data con l'ora.
 * Si prepara su un thread a parte: la ricerca intanto continua.
 */
class LensPicture {

    /** Sul thread grafico. */
    interface Watcher {
        void onSaved(String name);

        void onFailed(boolean noRoom);
    }

    private static final int QUALITY = 92;
    /** Lo schermo mostra la scena larga circa 360 dp: i segni hanno le stesse proporzioni. */
    private static final float UNITS = 360f;
    private static final int COLUMNS = 3;
    private static final float ZOOM = 4;

    private LensPicture() {
    }

    /** Prepara e salva in folder; snapshot non serve più a chi chiama. */
    static void save(final GlintView.Snapshot snapshot, final File folder, final Locale locale,
                     final Watcher watcher) {
        final Handler main = new Handler(Looper.getMainLooper());
        final long time = System.currentTimeMillis();
        new Thread("sentinella-immagine") {
            @Override
            public void run() {
                String name = null;
                boolean noRoom = false;
                try {
                    byte[] jpeg = jpeg(snapshot, locale, time);
                    if (jpeg != null) {
                        name = LensCloseUp.save(jpeg, 0, folder);
                    }
                } catch (IOException error) {
                    noRoom = true;
                } catch (OutOfMemoryError error) {
                    // Un telefono con poca memoria: meglio una foto in meno che l'app chiusa
                    name = null;
                } finally {
                    snapshot.greys.recycle();
                }
                final String saved = name;
                final boolean full = noRoom;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (saved == null) {
                            watcher.onFailed(full);
                        } else {
                            watcher.onSaved(saved);
                        }
                    }
                });
            }
        }.start();
    }

    /** null se il disegno non riesce. */
    private static byte[] jpeg(GlintView.Snapshot snapshot, Locale locale, long time) {
        Bitmap sheet = draw(snapshot, locale, time);
        if (sheet == null) {
            return null;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        boolean ok = sheet.compress(Bitmap.CompressFormat.JPEG, QUALITY, out);
        sheet.recycle();
        if (!ok) {
            return null;
        }
        return out.toByteArray();
    }

    /** Il foglio intero. Senza trasparenza e a 16 bit: metà memoria, e per un JPEG basta. */
    static Bitmap draw(GlintView.Snapshot snapshot, Locale locale, long time) {
        Bitmap greys = snapshot.greys;
        int turn = snapshot.turn;
        int width = greys.getWidth();
        int height = greys.getHeight();
        if (turn == 90 || turn == 270) {
            width = greys.getHeight();
            height = greys.getWidth();
        }
        List<Glints.Mark> marks = snapshot.marks;
        float unit = width / UNITS;
        float gap = 8 * unit;
        float tile = (width - gap * (COLUMNS + 1)) / COLUMNS;
        int rows = (marks.size() + COLUMNS - 1) / COLUMNS;
        float text = 14 * unit;
        int total = Math.round(height + rows * (tile + gap) + gap + text * 2);
        Bitmap sheet = Bitmap.createBitmap(width, total, Bitmap.Config.RGB_565);
        Canvas canvas = new Canvas(sheet);
        canvas.drawColor(Color.BLACK);

        float[] first = GlintView.place(0, 0, turn, greys.getWidth(), greys.getHeight(), width,
            height);
        float[] across = GlintView.place(1, 0, turn, greys.getWidth(), greys.getHeight(), width,
            height);
        float[] down = GlintView.place(0, 1, turn, greys.getWidth(), greys.getHeight(), width,
            height);
        Matrix matrix = new Matrix();
        matrix.setPolyToPoly(new float[] {0, 0, greys.getWidth(), 0, 0, greys.getHeight()}, 0,
            new float[] {first[0], first[1], across[0], across[1], down[0], down[1]}, 0, 3);
        // I grigi fanno da trasparenza sul nero: con il bianco tornano quelli veri
        Paint picture = new Paint(Paint.FILTER_BITMAP_FLAG);
        picture.setColor(Color.WHITE);
        canvas.drawBitmap(greys, matrix, picture);

        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        Paint number = new Paint(Paint.ANTI_ALIAS_FLAG);
        number.setTextSize(text);
        number.setTypeface(Typeface.DEFAULT_BOLD);
        float length = Math.abs(across[0] - first[0]) + Math.abs(across[1] - first[1]);
        float[][] centers = new float[marks.size()][];
        for (int index = 0; index < marks.size(); index++) {
            Glints.Mark mark = marks.get(index);
            float[] center = GlintView.place(mark.x, mark.y, turn, greys.getWidth(),
                greys.getHeight(), width, height);
            centers[index] = center;
            float wide = Math.max(22 * unit, (float) mark.size * length / 2 + 14 * unit);
            circle(canvas, ring, center[0], center[1], wide, colorOf(mark), 3 * unit);
            label(canvas, number, String.valueOf(index + 1), center[0] + wide * 0.75f,
                center[1] - wide * 0.75f, colorOf(mark));
        }

        // Ogni punto ingrandito, preso dallo stesso fotogramma
        for (int index = 0; index < marks.size(); index++) {
            float x = gap + (index % COLUMNS) * (tile + gap);
            float y = height + gap + (index / COLUMNS) * (tile + gap);
            RectF box = new RectF(x, y, x + tile, y + tile);
            Matrix close = new Matrix(matrix);
            close.postScale(ZOOM, ZOOM, centers[index][0], centers[index][1]);
            close.postTranslate(box.centerX() - centers[index][0],
                box.centerY() - centers[index][1]);
            canvas.save();
            canvas.clipRect(box);
            canvas.drawBitmap(greys, close, picture);
            canvas.restore();
            int color = colorOf(marks.get(index));
            ring.setColor(color);
            ring.setStrokeWidth(2 * unit);
            canvas.drawRect(box, ring);
            label(canvas, number, String.valueOf(index + 1), x + 6 * unit, y + 6 * unit + text,
                color);
        }

        String when = DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.MEDIUM, locale)
            .format(new Date(time));
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setTextSize(text);
        line.setColor(Color.WHITE);
        canvas.drawText(when, gap, total - text * 0.6f, line);
        return sheet;
    }

    private static int colorOf(Glints.Mark mark) {
        if (mark.sliding) {
            return Ui.QUIET_GLOW;
        }
        return Ui.WARN_GLOW;
    }

    /** Con un bordo scuro sotto, come sullo schermo: si stacca anche da una parete chiara. */
    private static void circle(Canvas canvas, Paint ring, float x, float y, float radius,
                               int color, float thickness) {
        ring.setColor(Ui.NIGHT);
        ring.setStrokeWidth(thickness * 2);
        canvas.drawCircle(x, y, radius, ring);
        ring.setColor(color);
        ring.setStrokeWidth(thickness);
        canvas.drawCircle(x, y, radius, ring);
    }

    private static void label(Canvas canvas, Paint paint, String text, float x, float y,
                              int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(paint.getTextSize() / 5);
        paint.setColor(Ui.NIGHT);
        canvas.drawText(text, x, y, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawText(text, x, y, paint);
    }
}
