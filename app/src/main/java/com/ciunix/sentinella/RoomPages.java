package com.ciunix.sentinella;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Controllo guidato della stanza: un punto alla volta, con foto, note e alla fine un resoconto
 * in PDF da tenere o da mandare (vedi ReportPage).
 * Ogni cambiamento va subito su file e da lì si riparte: mentre la fotocamera è aperta Android
 * può chiudere questa schermata e poi crearne un'altra.
 */
class RoomPages {

    /** Il posto scritto prima di cominciare, quando un controllo ancora non c'è. */
    private static final String KEY_PLACE = "room_place";
    private static final long SAVE_DELAY_MS = 400L;
    private static final int MAX_PLACE = 80;
    private static final int MAX_NOTE = 2000;

    /** Riceve ciò che l'utente scrive, a ogni lettera. */
    private interface Typed {
        void onTyped(String text);
    }

    private final MainActivity host;
    private final Ui ui;
    private final RoomStore store;
    private final RoomParts parts;
    private final ReportPage reportPage;
    private final Handler handler = new Handler(Looper.getMainLooper());

    /** Il controllo in corso, oppure null; si legge dal file la prima volta che serve. */
    private RoomCheck current = null;
    private boolean loaded = false;
    /** Da dove si è passati, per il tasto Indietro; null è il fondo del giro. */
    private final List<RoomCheck.Stop> visited = new ArrayList<RoomCheck.Stop>();
    /** Vero solo mentre è un punto del giro ad aprire la fotocamera, e non il menu. */
    private boolean lensFromStop = false;
    /** Vero se il resoconto aperto è stato chiesto dalla sezione Stanza: Indietro torna lì. */
    private boolean fromLook = false;
    /**
     * Il resoconto che la sezione Stanza chiede di aprire, 0 se nessuno. La sezione non vede
     * questa pagina: lo lascia qui e la apre, e il primo render lo prende.
     */
    private long asked = 0;
    /** Il campo di testo della parte che si vede, e se l'utente ci sta scrivendo. */
    private EditText field = null;
    private boolean typing = false;

    private final Runnable saveJob = new Runnable() {
        @Override
        public void run() {
            save();
        }
    };

    RoomPages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
        store = new RoomStore(host);
        parts = new RoomParts(host, ui, store);
        reportPage = new ReportPage(host, ui, store, parts, new Runnable() {
            @Override
            public void run() {
                if (fromLook) {
                    fromLook = false;
                    host.goTo(Section.ROOM);
                } else {
                    host.render();
                }
            }
        });
    }

    /** Il resoconto di un controllo chiuso da aprire alla prossima apertura di questa pagina. */
    void showReport(long started) {
        asked = started;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    // ---------------------------------------------------------------- dalla schermata principale

    /** Ridisegna la pagina; può succedere in ogni momento, anche mentre l'utente scrive. */
    void render() {
        int cursor = -1;
        if (typing && field != null) {
            cursor = field.getSelectionEnd();
        }
        field = null;
        if (asked != 0) {
            RoomCheck chosen = store.read(asked);
            asked = 0;
            if (chosen != null && chosen.finished != 0) {
                reportPage.open(chosen);
                fromLook = true;
            }
        }
        if (reportPage.isOpen()) {
            reportPage.render();
            return;
        }
        gather();
        if (current == null) {
            renderStart();
        } else if (current.at == null) {
            renderEnd();
        } else {
            renderStop(current.point(current.at));
        }
        if (cursor >= 0) {
            field.requestFocus();
            field.setSelection(Math.min(cursor, field.length()));
        }
    }

    /** Il tasto Indietro: vero se è bastato tornare a una parte precedente di questa pagina. */
    boolean onBack() {
        if (reportPage.isOpen()) {
            reportPage.close();
            if (fromLook) {
                // Il resoconto era stato aperto dalla sezione: si torna lì, non all'inizio
                fromLook = false;
                return false;
            }
        } else if (current() != null && !visited.isEmpty()) {
            leaveField();
            current.at = visited.remove(visited.size() - 1);
            save();
        } else {
            return false;
        }
        scrollToTop();
        return true;
    }

    /** Cartella in cui la ricerca ottica mette le foto scattate. */
    File photoFolder() {
        boolean asked = lensFromStop;
        lensFromStop = false;
        if (current() == null) {
            return store.loose();
        }
        // Va scritto adesso: al ritorno questa schermata può essere un'altra
        current.photosFor = null;
        if (asked) {
            current.photosFor = current.at;
        }
        save();
        return store.folder(current);
    }

    /** Il punto a cui andrebbe un'etichetta NFC letta adesso; null se nessun controllo è aperto. */
    RoomCheck.Stop readingStop() {
        RoomCheck check = current();
        if (check == null || check.finished != 0) {
            return null;
        }
        if (check.at == null) {
            return RoomCheck.Stop.BELONGINGS;
        }
        return check.at;
    }

    /**
     * Da «Leggi con l'NFC», per un tocco della persona. Passa di qui perché il controllo aperto
     * sta in memoria: salvato da un'altra parte, il prossimo salvataggio lo cancellerebbe.
     */
    boolean addReading(long time, String id, NfcTag tag) {
        RoomCheck.Stop stop = readingStop();
        if (stop == null || !current.addReading(stop, time, id, tag)) {
            return false;
        }
        return save();
    }

    /** Foto appena scattate nella ricerca ottica: nomi dei file dentro photoFolder(). */
    void addPhotos(List<String> names) {
        reportPage.close();
        fromLook = false;
        keep(names);
        show();
    }

    /** Risposta a una schermata aperta da qui con host.startActivityForResult. */
    void onResult(int requestCode, int resultCode, Intent data) {
        if (reportPage.onResult(requestCode, resultCode, data)) {
            show();
        }
    }

    private void show() {
        if (MainActivity.PAGE_ROOM.equals(host.currentPage())) {
            host.render();
        } else {
            host.open(MainActivity.PAGE_ROOM);
        }
    }

    // ---------------------------------------------------------------- ciò che arriva da fuori

    private RoomCheck current() {
        if (!loaded) {
            loaded = true;
            current = store.current();
        }
        return current;
    }

    /** Raccoglie ciò che è successo mentre la pagina non c'era: foto, esiti, cose riconosciute. */
    private void gather() {
        if (current() == null) {
            keep(RoomStore.photosIn(store.loose()));
            return;
        }
        // Se l'app viene chiusa mentre la fotocamera è aperta, le foto ci sono ma nessuno lo dice
        keep(RoomStore.photosIn(store.folder(current)));
        String before = current.serialize();
        takeOutcome();
        current.setAccepted(Inspector.trustedKeys(host));
        if (!before.equals(current.serialize())) {
            save();
        }
    }

    /**
     * Aggiunge le foto che mancano al punto che le ha chieste. Se la fotocamera l'ha aperta
     * un'altra pagina vanno al punto del buio, quello in cui si cercano i riflessi; e se non c'è
     * un controllo in corso ne comincia uno, perché chi fotografa ha visto qualcosa.
     */
    private void keep(List<String> names) {
        if (names.isEmpty()) {
            return;
        }
        RoomCheck check = current();
        if (check == null) {
            check = create();
        }
        RoomCheck.Stop stop = check.photosFor;
        if (stop == null) {
            stop = RoomCheck.Stop.DARK;
        }
        boolean added = false;
        for (String name : names) {
            File photo = store.claim(check, name);
            if (photo != null && check.addPhoto(stop, name, photo.lastModified())) {
                added = true;
            }
        }
        if (!added) {
            return;
        }
        if (check.photosFor == null) {
            if (current != null && current.at != stop) {
                visited.add(current.at);
            }
            check.at = stop;
            check.setAnswer(stop, RoomCheck.Answer.SOMETHING, System.currentTimeMillis());
            host.toast(s(R.string.room_photos_kept, stop.title(ui.lang)));
        }
        current = check;
        save();
    }

    /** L'esito di un controllo chiesto da qui, appena è finito. */
    private void takeOutcome() {
        if (Inspector.isRunning()) {
            return;
        }
        RoomCheck.Stop asked = current.waiting;
        current.waiting = null;
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome == null) {
            return;
        }
        if (asked != null && outcome.time >= current.waitingSince) {
            current.take(asked, outcome.verdict, outcome.input, outcome.time);
            if (current.at != asked) {
                host.toast(asked.title(ui.lang) + ". "
                    + current.point(asked).findings.headline(ui.lang));
            }
            return;
        }
        // Vale anche un controllo completo avviato da un'altra pagina durante il giro, ma non la
        // ricerca dei soli tracker: quella la rete non la guarda
        long running = System.currentTimeMillis() - current.started;
        if (current.point(RoomCheck.Stop.NETWORK).findings == null
                && outcome.time >= current.started
                && Inspector.hadFullCheck(outcome.networkKey, running)) {
            current.take(RoomCheck.Stop.NETWORK, outcome.verdict, outcome.input, outcome.time);
        }
    }

    // ---------------------------------------------------------------- salvataggio e passaggi

    /** Falso se la memoria è piena: l'utente viene avvisato. */
    private boolean save() {
        handler.removeCallbacks(saveJob);
        if (current == null || store.save(current)) {
            return true;
        }
        host.toast(s(R.string.room_not_saved));
        return false;
    }

    /** Mentre si scrive salvo alla prima pausa: a ogni lettera la tastiera andrebbe a scatti. */
    private void saveSoon() {
        handler.removeCallbacks(saveJob);
        handler.postDelayed(saveJob, SAVE_DELAY_MS);
    }

    private RoomCheck create() {
        RoomCheck check = new RoomCheck(System.currentTimeMillis(), ZoneId.systemDefault());
        SharedPreferences preferences = Inspector.preferences(host);
        check.place = preferences.getString(KEY_PLACE, "").trim();
        preferences.edit().remove(KEY_PLACE).apply();
        return check;
    }

    /** Passa a un altro punto; null è il fondo del giro. */
    private void go(RoomCheck.Stop stop) {
        visited.add(current.at);
        current.at = stop;
        save();
        refresh();
    }

    /** Ridisegna quando si passa a un'altra parte: dall'alto, e senza la tastiera. */
    private void refresh() {
        leaveField();
        host.render();
        scrollToTop();
    }

    private void scrollToTop() {
        ((View) host.root().getParent()).scrollTo(0, 0);
    }

    // ---------------------------------------------------------------- inizio

    private void renderStart() {
        parts.addHero(R.drawable.ic_checklist, Ui.MINT, Ui.NIGHT_RAISED,
            s(R.string.room_intro_title), s(R.string.stanza_start_text));
        // Sta prima del pulsante: chi ha paura di qualcuno deve leggerlo prima di cominciare
        LinearLayout caution = ui.card();
        LinearLayout line = ui.line();
        line.setGravity(Gravity.TOP);
        line.addView(ui.badge(R.drawable.ic_info, Ui.WARN, Ui.WARN_TINT, 44, ""));
        line.addView(ui.label(s(R.string.room_caution), 15, Ui.TEXT, false), ui.rest(12));
        caution.addView(line);
        host.root().addView(caution, ui.below(12));

        final SharedPreferences preferences = Inspector.preferences(host);
        LinearLayout box = ui.card();
        addPlace(box, preferences.getString(KEY_PLACE, ""), new Typed() {
            @Override
            public void onTyped(String text) {
                preferences.edit().putString(KEY_PLACE, text).apply();
            }
        });
        box.addView(ui.primary(0, s(R.string.room_start), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                visited.clear();
                current = create();
                save();
                refresh();
            }
        }), ui.below(14));
        host.root().addView(box, ui.below(12));
    }

    // ---------------------------------------------------------------- giro

    private void renderStop(final RoomCheck.Point point) {
        RoomCheck.Stop stop = point.stop;
        addMarks(s(R.string.room_step, stop.ordinal() + 1, RoomCheck.Stop.values().length));
        LinearLayout box = ui.card();
        addStopHead(box, stop);
        if (stop == RoomCheck.Stop.DARK) {
            box.addView(ui.primary(R.drawable.ic_lens, s(R.string.menu_lens), lens(false)),
                ui.below(14));
        } else if (stop == RoomCheck.Stop.NETWORK) {
            addSearch(box, point, R.drawable.ic_scan, s(R.string.room_check_network),
                Inspector.MODE_FULL);
        } else if (stop == RoomCheck.Stop.BELONGINGS) {
            addSearch(box, point, R.drawable.ic_tag, s(R.string.tracker_search_now),
                Inspector.MODE_TRACKERS);
            addReadings(box, point);
        }
        if (stop != RoomCheck.Stop.NETWORK) {
            parts.addThumbs(box, current, point, new RoomParts.Remover() {
                @Override
                public void onRemove(RoomCheck.Photo photo) {
                    confirmRemove(point, photo);
                }
            });
            box.addView(ui.secondary(R.drawable.ic_photo, s(R.string.room_photo), lens(true)),
                ui.below(10));
        }
        addField(box, s(R.string.room_note), s(R.string.room_note_hint), point.note,
            InputType.TYPE_TEXT_FLAG_MULTI_LINE, MAX_NOTE, new Typed() {
                @Override
                public void onTyped(String text) {
                    point.note = text;
                    saveSoon();
                }
            });
        host.root().addView(box, ui.below(12));
        addAnswers(point);
        addStops();
        host.root().addView(ui.secondary(0, s(R.string.room_to_end), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                go(null);
            }
        }), ui.below(16));
    }

    /** A che punto è il giro: una tacca per ogni punto, del colore della risposta. */
    private void addMarks(String title) {
        LinearLayout hero = ui.night();
        hero.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(18));
        hero.addView(ui.label(title, 22, Ui.NIGHT_TEXT, true));
        if (!current.place.isEmpty()) {
            hero.addView(ui.lines(ui.label(current.place, 15, Ui.NIGHT_SOFT, false), 1));
        }
        LinearLayout marks = ui.line();
        // Chi ascolta lo schermo trova le stesse cose, a parole, nell'elenco dei punti
        marks.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        for (RoomCheck.Stop stop : RoomCheck.Stop.values()) {
            RoomCheck.Answer answer = current.point(stop).answer;
            int color = glowOf(answer);
            int height = 6;
            if (stop == current.at) {
                height = 12;
                if (answer == RoomCheck.Answer.NONE) {
                    color = Ui.NIGHT_TEXT;
                }
            }
            View mark = new View(host);
            mark.setBackground(ui.rounded(color, 6));
            LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(0, ui.dp(height), 1.0f);
            if (stop.ordinal() > 0) {
                params.leftMargin = ui.dp(5);
            }
            marks.addView(mark, params);
        }
        hero.addView(marks, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ui.dp(28)));
        host.root().addView(hero, ui.below(10));
    }

    private static int glowOf(RoomCheck.Answer answer) {
        switch (answer) {
            case FINE:
                return Ui.MINT;
            case SOMETHING:
                return Ui.WARN_GLOW;
            case PARTIAL:
                return Ui.QUIET_GLOW;
            case SKIPPED:
                return Ui.NIGHT_AXIS;
            default:
                return Ui.NIGHT_LINE;
        }
    }

    private void addStopHead(LinearLayout box, RoomCheck.Stop stop) {
        View badge = ui.badge(RoomParts.iconOf(stop), Ui.BRAND, Ui.BRAND_TINT, 60, "");
        TextView title = ui.label(stop.title(ui.lang), 22, Ui.TEXT, true);
        if (ui.isCramped()) {
            box.addView(badge);
            box.addView(title, ui.below(10));
        } else {
            LinearLayout line = ui.line();
            line.addView(badge);
            line.addView(title, ui.rest(14));
            box.addView(line);
        }
        box.addView(ui.label(stop.text(ui.lang), 17, Ui.TEXT, false), ui.below(12));
    }

    private View.OnClickListener lens(final boolean closeUp) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                lensFromStop = true;
                host.openLens(closeUp);
            }
        };
    }

    /** Ciò che a questo punto può cercare il telefono, e che cosa ha trovato. */
    /** Un tracker trovato fra le proprie cose si legge con l'NFC, se il telefono lo ha. */
    private void addReadings(LinearLayout box, RoomCheck.Point point) {
        for (RoomCheck.Reading reading : point.readings) {
            String text = s(R.string.room_nfc_reading, Times.clock(reading.time, current.zone()));
            if (reading.isApple()) {
                text = text + " · " + s(R.string.room_nfc_apple);
            }
            box.addView(ui.label(text, 14, Ui.TEXT, false), ui.below(8));
        }
        if (NfcPages.isOn(host) == null) {
            return;
        }
        box.addView(ui.secondary(R.drawable.ic_tag, s(R.string.nfc_title),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openNfc();
                }
            }), ui.below(10));
    }

    private void addSearch(LinearLayout box, final RoomCheck.Point point, int icon, String text,
                           final int mode) {
        parts.addFindings(box, current, point, true);
        if (Inspector.isRunning()) {
            return;
        }
        View.OnClickListener listener = new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                current.waiting = point.stop;
                current.waitingSince = System.currentTimeMillis();
                save();
                host.startCheck(mode);
            }
        };
        if (point.findings == null) {
            box.addView(ui.primary(icon, text, listener), ui.below(14));
        } else {
            box.addView(ui.secondary(R.drawable.ic_refresh, s(R.string.home_check_again),
                listener), ui.below(14));
        }
    }

    private void confirmRemove(final RoomCheck.Point point, final RoomCheck.Photo photo) {
        new AlertDialog.Builder(host)
            .setTitle(s(R.string.room_photo_delete_title))
            .setMessage(s(R.string.room_photo_delete_text))
            .setPositiveButton(s(R.string.room_delete), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    point.photos.remove(photo);
                    store.photo(current, photo.name).delete();
                    save();
                    host.render();
                }
            })
            .setNegativeButton(s(R.string.action_cancel), null)
            .show();
    }

    // ---------------------------------------------------------------- risposte

    private void addAnswers(RoomCheck.Point point) {
        boolean searching = Inspector.isRunning() && (point.stop == RoomCheck.Stop.NETWORK
            || point.stop == RoomCheck.Stop.BELONGINGS);
        if (searching) {
            host.addProgress();
        }
        if (point.stop != RoomCheck.Stop.NETWORK) {
            if (point.answer == RoomCheck.Answer.SOMETHING) {
                addWhatToDo(point);
                return;
            }
            addAnswer(point, RoomCheck.Answer.FINE, RoomCheck.Answer.FINE.label(ui.lang),
                Ui.BRAND, Ui.WHITE);
            addAnswer(point, RoomCheck.Answer.SOMETHING,
                RoomCheck.Answer.SOMETHING.label(ui.lang), Ui.WARN_TINT, Ui.WARN);
            addSkip(point);
        } else if (point.findings != null) {
            addNext(point.stop, s(R.string.action_continue));
        } else if (!searching) {
            addSkip(point);
        } else if (current.next(point.stop) != point.stop) {
            // Il controllo va avanti da solo e la risposta arriva anche da un altro punto
            addNext(point.stop, s(R.string.room_meanwhile));
        }
    }

    private void addSkip(RoomCheck.Point point) {
        addAnswer(point, RoomCheck.Answer.SKIPPED, s(R.string.room_skip), Ui.NEUTRAL_TINT,
            Ui.NEUTRAL);
    }

    private void addAnswer(final RoomCheck.Point point, final RoomCheck.Answer answer,
                           String text, int back, int ink) {
        int icon = 0;
        if (point.answer == answer) {
            icon = R.drawable.ic_check;
        }
        LinearLayout button = ui.button(icon, text, back, ink, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                current.setAnswer(point.stop, answer, System.currentTimeMillis());
                if (answer == RoomCheck.Answer.SOMETHING) {
                    // Al posto dei pulsanti compare che cosa fare: prima quello, poi si va avanti
                    leaveField();
                    save();
                    host.render();
                } else {
                    go(current.next(point.stop));
                }
            }
        });
        button.setSelected(point.answer == answer);
        host.root().addView(button, ui.below(10));
    }

    private void addNext(final RoomCheck.Stop stop, String text) {
        host.root().addView(ui.primary(0, text, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                go(current.next(stop));
            }
        }), ui.below(12));
    }

    private void addWhatToDo(final RoomCheck.Point point) {
        host.addHeading(s(R.string.dev_what_to_do));
        LinearLayout box = ui.card();
        host.addSteps(box, RoomCheck.whatToDo(point.stop, ui.lang), Ui.WARN);
        host.root().addView(box, ui.below(8));
        addNext(point.stop, s(R.string.action_continue));
        host.root().addView(ui.secondary(0, s(R.string.room_change), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                current.setAnswer(point.stop, RoomCheck.Answer.NONE, 0);
                save();
                host.render();
            }
        }), ui.below(8));
    }

    /** Tutti i punti con la loro risposta: un tocco porta lì, anche per correggerla. */
    private void addStops() {
        host.addHeading(s(R.string.room_all_stops));
        LinearLayout box = ui.card();
        box.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
        for (final RoomCheck.Stop stop : RoomCheck.Stop.values()) {
            RoomCheck.Point point = current.point(stop);
            String state = point.answer.label(ui.lang);
            if (point.answer == RoomCheck.Answer.NONE) {
                state = s(R.string.home_to_look_at);
            }
            int back = Ui.CARD;
            if (stop == current.at) {
                back = Ui.BRAND_TINT;
            }
            LinearLayout row = parts.row(point, state);
            row.setBackground(ui.pressable(ui.rounded(back, 16)));
            ui.makeButton(row, stop.title(ui.lang) + ", " + state, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    if (stop != current.at) {
                        go(stop);
                    }
                }
            });
            box.addView(row, ui.below(2));
        }
        host.root().addView(box, ui.below(8));
    }

    // ---------------------------------------------------------------- fondo del giro

    private void renderEnd() {
        String title = s(R.string.room_end_early);
        if (current.with(RoomCheck.Answer.NONE).isEmpty()) {
            title = s(R.string.room_end_complete);
        }
        addMarks(title);
        LinearLayout box = ui.card();
        box.addView(ui.label(current.summary(ui.lang), 19, Ui.TEXT, true));
        box.addView(ui.label(s(R.string.room_end_text), 16, Ui.SOFT, false), ui.below(8));
        addPlace(box, current.place, new Typed() {
            @Override
            public void onTyped(String text) {
                current.place = text;
                saveSoon();
            }
        });
        box.addView(ui.primary(R.drawable.ic_check, s(R.string.room_close),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    current.place = current.place.trim();
                    current.finished = System.currentTimeMillis();
                    if (!save()) {
                        // Sul telefono risulterebbe ancora aperto: meglio restare qui
                        current.finished = 0;
                        return;
                    }
                    reportPage.open(current);
                    fromLook = false;
                    current = null;
                    visited.clear();
                    refresh();
                }
            }), ui.below(14));
        host.root().addView(box, ui.below(12));
        addStops();
    }

    // ---------------------------------------------------------------- campo di testo

    private void addPlace(LinearLayout box, String text, Typed typed) {
        addField(box, s(R.string.room_place), s(R.string.room_place_hint), text, 0, MAX_PLACE,
            typed);
    }

    /** Campo di testo con il suo nome. In ogni parte della pagina ce n'è uno solo. */
    private void addField(LinearLayout box, String label, String hint, String text, int lines,
                          int max, final Typed typed) {
        EditText view = new EditText(host);
        view.setId(View.generateViewId());
        view.setHint(hint);
        view.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            | lines);
        // La tastiera non deve imparare ciò che si scrive qui
        view.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        view.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        view.setFilters(new InputFilter[] {new InputFilter.LengthFilter(max)});
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        view.setTextColor(Ui.TEXT);
        view.setHintTextColor(Ui.SOFT);
        GradientDrawable frame = ui.rounded(Ui.CARD, 14);
        frame.setStroke(ui.dp(1), Ui.LINE);
        view.setBackground(frame);
        view.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        view.setText(text);
        view.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence old, int start, int count, int after) {
                // Conta solo il testo nuovo
            }

            @Override
            public void onTextChanged(CharSequence now, int start, int before, int count) {
                // Come sopra
            }

            @Override
            public void afterTextChanged(Editable now) {
                typed.onTyped(now.toString());
            }
        });
        view.setOnFocusChangeListener(focusListener);
        TextView name = ui.label(label, 14, Ui.SOFT, true);
        name.setLabelFor(view.getId());
        int gap = 16;
        if (box.getChildCount() == 0) {
            gap = 0;
        }
        box.addView(name, ui.below(gap));
        box.addView(view, ui.below(6));
        field = view;
    }

    private final View.OnFocusChangeListener focusListener = new View.OnFocusChangeListener() {
        @Override
        public void onFocusChange(View view, boolean focused) {
            if (focused) {
                typing = true;
                return;
            }
            // Ogni ridisegno toglie il campo e lo rimette: se l'utente sta ancora scrivendo si
            // capisce solo quando la pagina nuova è pronta
            handler.post(new Runnable() {
                @Override
                public void run() {
                    typing = field != null && field.hasFocus();
                }
            });
        }
    };

    /** L'utente passa ad altro: via anche la tastiera. */
    private void leaveField() {
        if (typing && field != null) {
            InputMethodManager keyboard =
                (InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE);
            keyboard.hideSoftInputFromWindow(field.getWindowToken(), 0);
        }
        typing = false;
    }
}
