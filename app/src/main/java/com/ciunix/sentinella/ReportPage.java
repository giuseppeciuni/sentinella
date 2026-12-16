package com.ciunix.sentinella;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Il resoconto di un controllo chiuso: si rilegge, si manda a qualcuno, si salva, si elimina.
 * Fa parte della pagina del controllo guidato, che decide quando mostrarlo.
 */
class ReportPage {

    /** Fino a 9 i codici sono di MainActivity. */
    private static final int REQUEST_SAVE = 10;
    /** Il controllo di cui l'utente sta scegliendo dove salvare il PDF. */
    private static final String KEY_SAVING = "room_saving";
    private static final int WARN_DEEP = 0xFF46310F;

    private final MainActivity host;
    private final Ui ui;
    private final RoomStore store;
    private final RoomParts parts;
    /** Che cosa mostrare dopo aver eliminato il controllo: decide chi ha aperto il resoconto. */
    private final Runnable deleted;
    /** Il controllo mostrato, oppure null se si vede altro. */
    private RoomCheck check = null;
    /** PDF in preparazione, oppure null, e a quale foto è arrivato. */
    private Report report = null;
    private int progressPhoto = 0;
    private int progressTotal = 0;
    private ProgressBar progressBar = null;
    private TextView progressText = null;
    /** PDF già pronto, oppure null. Il controllo non cambia più, quindi vale finché c'è. */
    private File ready = null;

    ReportPage(MainActivity host, Ui ui, RoomStore store, RoomParts parts, Runnable deleted) {
        this.host = host;
        this.ui = ui;
        this.store = store;
        this.parts = parts;
        this.deleted = deleted;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    boolean isOpen() {
        return check != null;
    }

    void open(RoomCheck chosen) {
        close();
        check = chosen;
    }

    void close() {
        if (report != null) {
            report.stop();
            report = null;
        }
        check = null;
        ready = null;
        parts.forgetThumbs();
    }

    // ---------------------------------------------------------------- pagina

    void render() {
        int icon = R.drawable.ic_checklist;
        int ink = Ui.MINT;
        int back = Ui.NIGHT_RAISED;
        if (!check.with(RoomCheck.Answer.SOMETHING).isEmpty()) {
            icon = R.drawable.ic_alert;
            ink = Ui.WARN_GLOW;
            back = WARN_DEEP;
        }
        LinearLayout hero = parts.addHero(icon, ink, back, check.summary(ui.lang),
            parts.placeOf(check) + "\n" + check.date(ui.lang) + "\n\n"
            + RoomCheck.closing(ui.lang));
        progressBar = null;
        if (report != null) {
            addProgress(hero);
        } else {
            addPdfButtons(hero);
        }
        addGroup(s(R.string.room_to_clear), check.with(RoomCheck.Answer.SOMETHING));
        List<RoomCheck.Point> missing = check.with(RoomCheck.Answer.SKIPPED);
        missing.addAll(check.with(RoomCheck.Answer.NONE));
        addGroup(s(R.string.room_unchecked), missing);
        List<RoomCheck.Point> others = check.with(RoomCheck.Answer.PARTIAL);
        others.addAll(check.with(RoomCheck.Answer.FINE));
        addGroup(s(R.string.room_checked), others);
        if (!check.photos().isEmpty()) {
            host.root().addView(ui.secondary(R.drawable.ic_photo, s(R.string.room_share_photos),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        sharePhotos();
                    }
                }), ui.below(20));
            host.root().addView(ui.label(s(R.string.room_share_photos_text), 14, Ui.SOFT, false),
                ui.below(6));
        }
        host.root().addView(ui.button(R.drawable.ic_trash, s(R.string.room_delete),
            Ui.ALERT_TINT, Ui.ALERT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    confirmDelete(check);
                }
            }), ui.below(16));
    }

    private void addPdfButtons(LinearLayout hero) {
        hero.addView(ui.button(R.drawable.ic_share, s(R.string.room_share), Ui.MINT, Ui.NIGHT,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    sharePdf();
                }
            }), ui.below(16));
        hero.addView(ui.button(R.drawable.ic_save, s(R.string.room_save), Ui.NIGHT_RAISED,
            Ui.NIGHT_TEXT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    chooseWhere();
                }
            }), ui.below(8));
    }

    private void addGroup(String title, List<RoomCheck.Point> points) {
        if (points.isEmpty()) {
            return;
        }
        host.addHeading(title);
        LinearLayout box = ui.card();
        for (RoomCheck.Point point : points) {
            LinearLayout row = parts.row(point, point.answer.label(ui.lang));
            // Qui la riga non si tocca: sta a filo con note e foto
            row.setPadding(0, 0, 0, 0);
            int gap = 14;
            if (box.getChildCount() == 0) {
                gap = 0;
            }
            box.addView(row, ui.below(gap));
            parts.addFindings(box, check, point, false);
            if (!point.note.trim().isEmpty()) {
                box.addView(ui.label(point.note.trim(), 16, Ui.TEXT, false), ui.below(6));
            }
            parts.addThumbs(box, check, point, null);
        }
        host.root().addView(box, ui.below(8));
    }

    /** Vale anche per i controlli dell'elenco, senza aprirli. */
    void confirmDelete(final RoomCheck chosen) {
        new AlertDialog.Builder(host)
            .setTitle(s(R.string.room_delete_title))
            .setMessage(s(R.string.room_delete_text))
            .setPositiveButton(s(R.string.room_delete), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    close();
                    store.delete(chosen);
                    deleted.run();
                }
            })
            .setNegativeButton(s(R.string.action_cancel), null)
            .show();
    }

    // ---------------------------------------------------------------- preparazione del PDF

    private void addProgress(LinearLayout hero) {
        progressBar = new ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setProgressTintList(ColorStateList.valueOf(Ui.MINT));
        hero.addView(progressBar, ui.below(16));
        progressText = ui.label("", 15, Ui.NIGHT_TEXT, false);
        progressText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        hero.addView(progressText, ui.below(2));
        showProgress();
        hero.addView(ui.button(R.drawable.ic_close, s(R.string.action_stop), Ui.NIGHT_RAISED,
            Ui.NIGHT_TEXT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    report.stop();
                    report = null;
                    host.render();
                }
            }), ui.below(12));
    }

    private void showProgress() {
        if (progressBar == null) {
            return;
        }
        progressBar.setMax(progressTotal + 1);
        progressBar.setProgress(progressPhoto);
        String text = s(R.string.room_preparing);
        if (progressPhoto > 0) {
            text = s(R.string.room_preparing_photo, progressPhoto, progressTotal);
        }
        progressText.setText(text);
    }

    /** Prepara il PDF e poi lo mette in target oppure, se è null, apre la condivisione. */
    private void prepare(final Uri target) {
        if (report != null) {
            report.stop();
        }
        progressPhoto = 0;
        progressTotal = 0;
        report = new Report(host, check, target, new Report.Watcher() {
            @Override
            public void onProgress(int photo, int total) {
                progressPhoto = photo;
                progressTotal = total;
                showProgress();
            }

            @Override
            public void onReady(File pdf) {
                report = null;
                ready = pdf;
                if (target != null) {
                    host.toast(s(R.string.room_saved));
                }
                if (isInSight()) {
                    host.render();
                    if (target == null) {
                        sharePdf();
                    }
                }
            }

            @Override
            public void onFailed() {
                report = null;
                host.toast(s(R.string.room_not_prepared));
                if (isInSight()) {
                    host.render();
                }
            }
        });
        report.start();
    }

    /** Falso se intanto l'utente è altrove: nulla deve aprirsi sopra ciò che sta facendo. */
    private boolean isInSight() {
        return MainActivity.PAGE_ROOM.equals(host.currentPage()) && host.root().isShown();
    }

    // ---------------------------------------------------------------- condividere e salvare

    private void sharePdf() {
        if (ready == null || !ready.isFile()) {
            prepare(null);
            host.render();
            return;
        }
        List<Uri> files = new ArrayList<Uri>();
        files.add(ReportProvider.report(check));
        share(files, ReportProvider.PDF_TYPE);
    }

    private void sharePhotos() {
        List<Uri> files = new ArrayList<Uri>();
        List<RoomCheck.Photo> photos = check.photos();
        for (int index = 0; index < photos.size(); index++) {
            // Lo stesso numero che la foto ha nel resoconto
            String name = check.fileName() + ui.lang.pick("-foto-", "-photo-") + (index + 1);
            files.add(ReportProvider.photo(check, photos.get(index).name, name + ".jpg"));
        }
        share(files, ReportProvider.PHOTO_TYPE);
    }

    /** Il permesso di lettura vale solo per questi file e solo per l'app che l'utente sceglie. */
    private void share(List<Uri> files, String type) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        ClipData clip = ClipData.newRawUri("", files.get(0));
        if (files.size() == 1) {
            intent.putExtra(Intent.EXTRA_STREAM, files.get(0));
        } else {
            intent.setAction(Intent.ACTION_SEND_MULTIPLE);
            intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<Uri>(files));
            for (Uri file : files.subList(1, files.size())) {
                clip.addItem(new ClipData.Item(file));
            }
        }
        intent.setType(type);
        intent.putExtra(Intent.EXTRA_SUBJECT, check.reportTitle(ui.lang));
        intent.setClipData(clip);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            host.startActivity(Intent.createChooser(intent, null));
        } catch (RuntimeException error) {
            host.toast(s(R.string.room_no_app));
        }
    }

    /** Dove salvarlo lo sceglie l'utente, nella schermata dei documenti di Android. */
    private void chooseWhere() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(ReportProvider.PDF_TYPE);
        intent.putExtra(Intent.EXTRA_TITLE, check.fileName() + RoomStore.PDF);
        // Al ritorno questa schermata può essere un'altra: quale controllo fosse va scritto
        Inspector.preferences(host).edit().putLong(KEY_SAVING, check.started).apply();
        try {
            host.startActivityForResult(intent, REQUEST_SAVE);
        } catch (RuntimeException error) {
            host.toast(s(R.string.room_no_app));
        }
    }

    /** L'utente ha scelto dove salvare: vero se c'è un resoconto da mostrare mentre si prepara. */
    boolean onResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_SAVE || resultCode != Activity.RESULT_OK || data == null
                || data.getData() == null) {
            return false;
        }
        long started = Inspector.preferences(host).getLong(KEY_SAVING, 0);
        if (check == null || check.started != started) {
            RoomCheck chosen = store.read(started);
            if (chosen == null) {
                return false;
            }
            open(chosen);
        }
        prepare(data.getData());
        return true;
    }
}
