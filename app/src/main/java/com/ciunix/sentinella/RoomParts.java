package com.ciunix.sentinella;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pezzi che il giro dei punti e il resoconto disegnano allo stesso modo: pannello in cima, riga
 * di un punto, ciò che ha trovato il telefono, miniature delle foto.
 */
class RoomParts {

    private static final int THUMB_DP = 116;
    private static final int THUMB_PX = 320;
    /** Legge le miniature una alla volta: aprire una foto intera fermerebbe lo schermo. */
    private static final ExecutorService READER = Executors.newSingleThreadExecutor();

    /** Riceve la foto che l'utente vuole togliere. */
    interface Remover {
        void onRemove(RoomCheck.Photo photo);
    }

    private final MainActivity host;
    private final Ui ui;
    private final RoomStore store;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, Bitmap> thumbs = new HashMap<String, Bitmap>();

    RoomParts(MainActivity host, Ui ui, RoomStore store) {
        this.host = host;
        this.ui = ui;
        this.store = store;
    }

    static int iconOf(RoomCheck.Stop stop) {
        switch (stop) {
            case NETWORK:
                return R.drawable.ic_wifi;
            case CEILING:
                return R.drawable.ic_ceiling;
            case SOCKETS:
                return R.drawable.ic_plug;
            case BED:
                return R.drawable.ic_bed;
            case OBJECTS:
                return R.drawable.ic_clock;
            case BATHROOM:
                return R.drawable.ic_shower;
            case DARK:
                return R.drawable.ic_torch;
            case DOOR:
                return R.drawable.ic_door;
            case CABLES:
                return R.drawable.ic_router;
            default:
                return R.drawable.ic_tag;
        }
    }

    String placeOf(RoomCheck check) {
        if (check.place.isEmpty()) {
            return host.getString(R.string.room_no_place);
        }
        return check.place;
    }

    /** Pannello scuro in cima alla pagina. */
    LinearLayout addHero(int icon, int ink, int back, String title, String text) {
        LinearLayout hero = ui.night();
        hero.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20));
        LinearLayout line = ui.line();
        line.addView(ui.badge(icon, ink, back, 56, ""));
        line.addView(ui.label(title, 22, Ui.NIGHT_TEXT, true), ui.rest(14));
        hero.addView(line);
        hero.addView(ui.label(text, 15, Ui.NIGHT_SOFT, false), ui.below(12));
        host.root().addView(hero, ui.below(10));
        return hero;
    }

    /** Un punto con la sua risposta, in una riga. */
    LinearLayout row(RoomCheck.Point point, String state) {
        int ink = Ui.NEUTRAL;
        String mark = "";
        if (point.answer == RoomCheck.Answer.SOMETHING) {
            ink = Ui.WARN;
            mark = "!";
        } else if (point.answer == RoomCheck.Answer.PARTIAL) {
            mark = "?";
        } else if (point.answer == RoomCheck.Answer.FINE) {
            ink = Ui.BRAND;
            mark = Ui.CHECK;
        }
        LinearLayout row = ui.line();
        row.setMinimumHeight(ui.dp(56));
        row.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
        row.addView(ui.badge(iconOf(point.stop), ink, Ui.tintOf(ink), 42, mark));
        LinearLayout texts = ui.column();
        texts.addView(ui.label(point.stop.title(ui.lang), 16, Ui.TEXT, true));
        texts.addView(ui.label(state, 14, Ui.SOFT, false));
        row.addView(texts, ui.rest(12));
        return row;
    }

    /** open: vero se toccando una voce si apre la sua scheda, che dice che cosa fare. */
    void addFindings(LinearLayout box, RoomCheck check, RoomCheck.Point point, boolean open) {
        if (point.findings == null) {
            return;
        }
        String text = point.findings.headline(ui.lang);
        if (point.stop != RoomCheck.Stop.NETWORK) {
            text = check.trackerLine(point.findings, ui.lang);
        }
        TextView headline = ui.label(text, 17, Ui.TEXT, true);
        headline.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        box.addView(headline, ui.below(14));
        for (RoomCheck.Suspect suspect : point.findings.active()) {
            addSuspect(box, suspect, open);
        }
        if (open && !point.findings.active().isEmpty()) {
            box.addView(ui.label(host.getString(R.string.room_tap_suspect), 15, Ui.SOFT, false),
                ui.below(8));
        }
        if (point.answer == RoomCheck.Answer.PARTIAL) {
            for (String gap : point.findings.gaps) {
                box.addView(ui.label(gap, 15, Ui.SOFT, false), ui.below(8));
            }
        }
    }

    private void addSuspect(LinearLayout box, final RoomCheck.Suspect suspect, boolean open) {
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(suspect.name, 16, Ui.TEXT, true), 2));
        texts.addView(ui.label(suspect.about, 14, Ui.SOFT, false));
        if (host.isTechnical()) {
            StringBuilder clues = new StringBuilder();
            for (String clue : suspect.clues) {
                clues.append(clue).append('\n');
            }
            texts.addView(ui.mono(clues.toString().trim(), 12, Ui.SOFT), ui.below(4));
        }
        LinearLayout row = ui.actionRow(ui.badge(Ui.drawableOf(suspect.symbol), Ui.WARN,
            Ui.WARN_TINT, 44, ""), texts, null, Ui.PAGE);
        if (open) {
            ui.makeButton(row, suspect.name + ", " + suspect.about, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openDetail(suspect.key);
                }
            });
        }
        box.addView(row, ui.below(8));
    }

    /** Le foto di un punto, una accanto all'altra; remover null se non si possono togliere. */
    void addThumbs(LinearLayout box, RoomCheck check, RoomCheck.Point point,
                   final Remover remover) {
        List<RoomCheck.Photo> photos = point.photos;
        if (photos.isEmpty()) {
            return;
        }
        LinearLayout line = ui.line();
        for (int index = 0; index < photos.size(); index++) {
            final RoomCheck.Photo photo = photos.get(index);
            ImageView picture = new ImageView(host);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            picture.setBackground(ui.rounded(Ui.LINE, 14));
            picture.setClipToOutline(true);
            picture.setContentDescription(host.getString(R.string.room_photo_name, index + 1));
            load(picture, store.photo(check, photo.name));
            LinearLayout cell = ui.column();
            cell.addView(picture,
                new LinearLayout.LayoutParams(ui.dp(THUMB_DP), ui.dp(THUMB_DP)));
            if (remover != null) {
                LinearLayout trash = ui.chipButton(R.drawable.ic_trash, "", Ui.NEUTRAL_TINT,
                    Ui.NEUTRAL, new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            remover.onRemove(photo);
                        }
                    });
                trash.setContentDescription(
                    host.getString(R.string.room_photo_delete, index + 1));
                cell.addView(trash, ui.below(6));
            }
            int gap = 10;
            if (index == 0) {
                gap = 0;
            }
            line.addView(cell, ui.beside(gap));
        }
        HorizontalScrollView slider = new HorizontalScrollView(host);
        slider.setHorizontalScrollBarEnabled(false);
        slider.addView(line);
        box.addView(slider, ui.below(12));
    }

    private void load(final ImageView view, final File file) {
        Bitmap known = thumbs.get(file.getPath());
        if (known != null) {
            view.setImageBitmap(known);
            return;
        }
        READER.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap small = Report.upright(file, THUMB_PX);
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (small != null) {
                            thumbs.put(file.getPath(), small);
                            view.setImageBitmap(small);
                        }
                    }
                });
            }
        });
    }

    /** Le miniature già lette servono solo finché si resta sullo stesso controllo. */
    void forgetThumbs() {
        thumbs.clear();
    }
}
