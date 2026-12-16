package com.ciunix.sentinella;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.text.format.Formatter;
import android.util.Size;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.OrientationEventListener;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/**
 * Cerca un obiettivo con la torcia e la fotocamera, e guarda da vicino ciò che riflette.
 * Trova anche telecamere spente o senza rete, che il controllo della rete non può vedere.
 *
 * Quattro pagine, tutte scure perché si usano al buio: la spiegazione con la scelta della luce,
 * la ricerca, lo sguardo da vicino e che cosa fare se è davvero un obiettivo; nella grafica
 * tecnica altre due, prima e dopo la registrazione di una prova. Regole fisse:
 * - la torcia lampeggia solo se l'utente ha scelto così, dopo l'avviso per chi ha l'epilessia;
 * - un cerchio è un riflesso da controllare, mai «una telecamera», e nessun cerchio non vuol dire
 *   nessuna telecamera: va detto;
 * - le immagini restano sullo schermo. Si salvano solo le foto e le immagini che l'utente sceglie
 *   di salvare, e le prove che registra; lasciano il telefono solo se le condivide.
 */
public class LensActivity extends Activity {

    /** Nel risultato: nomi (non percorsi) delle foto scattate, dentro la cartella ricevuta. */
    static final String RESULT_PHOTOS = "photos";
    /**
     * Nel risultato: vero se l'utente ha chiesto la guida dalla pagina iniziale. La guida la apre
     * MainActivity, che ha avviato questa schermata: nessun Intent da fuori può chiederla.
     */
    static final String RESULT_GUIDE = "guide";
    private static final String EXTRA_FOLDER = "folder";
    private static final String EXTRA_CLOSE_UP = "close_up";
    private static final String KEY_ASKED_CAMERA = "asked_camera";
    private static final String STATE_PAGE = "page";
    private static final String STATE_TRIAL = "trial";
    private static final int REQUEST_CAMERA = 1;
    private static final int REQUEST_SAVE_TRIAL = 2;
    private static final int NOTE_LENGTH = 200;
    /** Sotto l'interruttore dei beep, che sta a 10 dp dall'alto ed è alto 48. */
    private static final int SIDE_TOP_DP = 66;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    /** Sfondo dei comandi sopra l'anteprima: si leggono e l'immagine si intuisce. */
    private static final int VEIL = 0xCC0A2823;
    private static final int[] ZOOMS = {1, 2, 4};
    private static final int PROGRESS_STEPS = 1000;
    private static final long TECHNICAL_MS = 500L;
    private static final long BEEP_GAP_MS = 1000L;
    /** Altezza del beep per un riflesso: a metà, né il più debole né il più forte. */
    private static final double MARK_STRENGTH = 0.5;

    private enum Page { START, SEARCH, CLOSE_UP, STEPS, TRIAL, TRIAL_DONE }

    /** La sceglie solo l'utente: finché non l'ha fatto non si cerca. */
    private enum Light { NOT_CHOSEN, BLINKING, STEADY }

    private Ui ui;
    private LensCamera camera;
    private OrientationEventListener tilt;
    private File folder;
    private boolean technical = false;
    /** Aperta per fare una foto: la spiegazione non serve e Indietro torna da dove si veniva. */
    private boolean forPhoto = false;
    /** Vero solo alla prima apertura per una foto: il permesso si chiede senza aspettare. */
    private boolean askAtStart = false;
    private final ArrayList<String> photos = new ArrayList<String>();

    private Page page = Page.START;
    private Light light = Light.NOT_CHOSEN;
    private boolean visible = false;
    private boolean drawn = false;
    private ProgressBar waiting;

    // Ricerca
    private LensSearch search = null;
    private GlintView glintView = null;
    private ImageView hintIcon;
    private TextView hint;
    private TextView hintDetail;
    private TextView technicalLine;
    private ProgressBar progress;
    private long technicalTime = 0;
    /** Riflessi già segnalati con una vibrazione. */
    private final Set<Integer> felt = new HashSet<Integer>();
    /** Com'è andata l'ultima ricerca: se c'è stata, e se ha segnato qualcosa. */
    private boolean searched = false;
    private boolean marked = false;
    private Beeper beeper;
    /** Ultimo beep per un riflesso nuovo: al più uno al secondo, anche se ne compaiono tanti. */
    private long beepTime = -BEEP_GAP_MS;
    private FrameLayout saveBox;
    private boolean saveReady = false;
    private boolean saving = false;

    // Prova da registrare, solo nella grafica tecnica
    private FrameLayout trialBox;
    /** Le risposte date prima di registrare; null finché non ci sono. */
    private Trial pending = null;
    private LensRecorder recorder = null;
    private File trialFile = null;
    private int trialFrames = 0;
    private int trialSkipped = 0;

    // Sguardo da vicino
    private LensCloseUp closeUp = null;
    private Preview surface = null;
    private FrameLayout zoomBox;
    private FrameLayout torchBox;
    private FrameLayout photoBox;
    /** Pulsanti che lasciano la pagina: fermi finché una foto è in corso. */
    private LinearLayout backToSearch;
    private LinearLayout found;
    private int zoom = ZOOMS[0];
    private boolean torchOn = true;
    private boolean live = false;
    private boolean shooting = false;
    /** Come si tiene il telefono, in gradi in senso orario: serve a raddrizzare le foto. */
    private int phoneDegrees = 0;

    /**
     * folder: dove mettere le foto che l'utente scatta; può non esistere ancora.
     * closeUp: comincia dalla lente d'ingrandimento invece che dalla ricerca.
     */
    static Intent intent(Context context, File folder, boolean closeUp) {
        Intent intent = new Intent(context, LensActivity.class);
        intent.putExtra(EXTRA_FOLDER, folder.getPath());
        intent.putExtra(EXTRA_CLOSE_UP, closeUp);
        return intent;
    }

    /** Testo tradotto per chiave. */
    private String s(int id, Object... args) {
        return getString(id, args);
    }

    // ---------------------------------------------------------------- ciclo di vita

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Locales.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // I tasti laterali regolano i beep, anche quando in quel momento non se ne sente nessuno
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        ui = new Ui(this);
        camera = new LensCamera(this);
        beeper = new Beeper(this);
        folder = new File(getIntent().getStringExtra(EXTRA_FOLDER));
        forPhoto = getIntent().getBooleanExtra(EXTRA_CLOSE_UP, false);
        technical = Inspector.preferences(this).getBoolean(MainActivity.KEY_TECHNICAL, false);
        tilt = new OrientationEventListener(this) {
            @Override
            public void onOrientationChanged(int degrees) {
                // Puntato al soffitto non si sa com'è girato: vale l'ultima volta che si sapeva
                if (degrees != ORIENTATION_UNKNOWN) {
                    phoneDegrees = degrees;
                }
            }
        };
        if (savedInstanceState != null) {
            restore(savedInstanceState);
        } else if (forPhoto) {
            page = Page.CLOSE_UP;
            askAtStart = true;
        }
        getWindow().setStatusBarColor(Ui.NIGHT);
        getWindow().getDecorView().setSystemUiVisibility(0);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        if (!drawn || usesCamera()) {
            // Anche dopo un problema: intanto può essersi risolto da sé, o dalle impostazioni
            show(page);
        }
        if (askAtStart) {
            askAtStart = false;
            askIfNeeded();
        }
    }

    @Override
    protected void onPause() {
        if (isFinishing()) {
            // La torcia non deve restare accesa mentre torna l'altra schermata
            leaveCamera();
        }
        super.onPause();
    }

    @Override
    protected void onStop() {
        visible = false;
        leaveCamera();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        camera.release();
        beeper.release();
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(STATE_PAGE, page.name());
        state.putStringArrayList(RESULT_PHOTOS, photos);
        if (trialFile != null) {
            state.putString(STATE_TRIAL, trialFile.getName());
        }
    }

    /** Dopo un cambio di lingua, o se Android ha chiuso l'app mentre era in secondo piano. */
    private void restore(Bundle state) {
        page = Page.valueOf(state.getString(STATE_PAGE));
        String trial = state.getString(STATE_TRIAL);
        if (trial != null && LensRecorder.isTrial(trial)) {
            trialFile = new File(LensRecorder.folder(this), trial);
        }
        // La torcia non si rimette a lampeggiare da sola: la luce va scelta di nuovo
        boolean lost = page == Page.TRIAL_DONE && (trialFile == null || !trialFile.isFile());
        if (page == Page.SEARCH || page == Page.TRIAL || lost) {
            page = Page.START;
        }
        photos.addAll(state.getStringArrayList(RESULT_PHOTOS));
        giveResult();
    }

    /** Subito dopo ogni foto, così arrivano comunque si chiuda la schermata. */
    private void giveResult() {
        if (!photos.isEmpty()) {
            setResult(RESULT_OK, new Intent().putStringArrayListExtra(RESULT_PHOTOS, photos));
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Di solito la schermata resta dritta, ma su tablet e pieghevoli decide Android
        if (glintView != null) {
            glintView.setTurn(turn());
        } else if (surface != null && surface.turn != turn()) {
            show(page);
        }
    }

    @Override
    public void onBackPressed() {
        if (page == Page.SEARCH) {
            show(Page.START);
        } else if (page == Page.STEPS) {
            show(Page.CLOSE_UP);
        } else if (page == Page.TRIAL || page == Page.TRIAL_DONE) {
            backToSearchListener.onClick(null);
        } else if (page == Page.CLOSE_UP && light != Light.NOT_CHOSEN) {
            show(Page.SEARCH);
        } else if (page == Page.CLOSE_UP && !forPhoto) {
            show(Page.START);
        } else {
            super.onBackPressed();
        }
    }

    // ---------------------------------------------------------------- pagine e fotocamera

    private boolean usesCamera() {
        return page == Page.SEARCH || page == Page.CLOSE_UP;
    }

    /**
     * Passa a una pagina. La fotocamera di prima si chiude sempre; quella nuova si accende solo
     * se la schermata è visibile, altrimenti ci pensa onStart, che ripassa di qui.
     */
    private void show(Page next) {
        leaveCamera();
        page = next;
        drawn = true;
        if (next == Page.START) {
            renderStart();
        } else if (next == Page.STEPS) {
            renderSteps();
        } else if (next == Page.TRIAL) {
            renderTrial();
        } else if (next == Page.TRIAL_DONE) {
            renderTrialDone();
        } else if (!hasPermission()) {
            renderPermission();
        } else if (camera.specs() == null) {
            renderProblem(LensCamera.Problem.NO_CAMERA);
        } else if (next == Page.CLOSE_UP) {
            renderCloseUp();
        } else if (camera.specs().torch) {
            renderSearch();
        } else {
            renderProblem(LensCamera.Problem.NO_TORCH);
        }
    }

    private void leaveCamera() {
        forgetPage();
        camera.stop();
    }

    /** Da qui ciò che arriva dalla pagina di prima, come la sua Surface, non conta più. */
    private void forgetPage() {
        search = null;
        glintView = null;
        closeUp = null;
        surface = null;
        live = false;
        saveBox = null;
        trialBox = null;
        if (recorder != null) {
            // Una prova a metà non serve a nessuno: non deve restare
            recorder.cancel();
            recorder = null;
        }
        dropShot();
        tilt.disable();
        keepScreenOn(false);
    }

    /**
     * La fotocamera si chiude con una foto chiesta e non ancora arrivata: la foto non ci sarà, e
     * chi ha toccato «Foto» deve saperlo invece di crederla nel controllo guidato.
     */
    private void dropShot() {
        if (shooting) {
            shooting = false;
            toast(s(R.string.lens_photo_failed));
        }
    }

    private void keepScreenOn(boolean on) {
        if (on) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    /** Di quanto va girata l'immagine del sensore per essere dritta su questo schermo. */
    private int turn() {
        DisplayManager manager = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        // La rotazione è il numero di quarti di giro
        return camera.specs().turn(
            manager.getDisplay(Display.DEFAULT_DISPLAY).getRotation() * 90);
    }

    /** Ciò che racconta la fotocamera, tradotto per chi guarda. */
    private class Listener implements LensCamera.Watcher {
        @Override
        public void onLive() {
            waiting.setVisibility(View.GONE);
            live = true;
            if (page == Page.SEARCH) {
                searched = true;
                fillTrial();
            } else {
                fillPhoto();
            }
        }

        @Override
        public void onSight(LensCamera.Sight sight) {
            showSight(sight);
        }

        @Override
        public void onPhoto(String name) {
            photos.add(name);
            giveResult();
            endShot(R.string.lens_photo_done);
        }

        @Override
        public void onPhotoFailed(boolean noRoom) {
            if (noRoom) {
                endShot(R.string.lens_photo_no_room);
            } else {
                endShot(R.string.lens_photo_failed);
            }
        }

        @Override
        public void onTorchLost() {
            torchOn = false;
            fillTorch();
            toast(s(R.string.lens_torch_gone));
        }

        @Override
        public void onProblem(LensCamera.Problem problem) {
            renderProblem(problem);
        }

        @Override
        public void onFree() {
            if (visible) {
                show(page);
            }
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    // ---------------------------------------------------------------- permesso

    private boolean hasPermission() {
        return checkSelfPermission(Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED;
    }

    /** Falso se Android non mostrerà più la richiesta: restano le impostazioni dell'app. */
    private boolean canAsk() {
        boolean asked = Inspector.preferences(this).getBoolean(KEY_ASKED_CAMERA, false);
        return !asked || shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
    }

    private void askPermission() {
        SharedPreferences preferences = Inspector.preferences(this);
        preferences.edit().putBoolean(KEY_ASKED_CAMERA, true).apply();
        requestPermissions(new String[] {Manifest.permission.CAMERA}, REQUEST_CAMERA);
    }

    /** Chiede il permesso appena serve. Dietro la richiesta si legge già a che cosa serve. */
    private void askIfNeeded() {
        if (!hasPermission() && canAsk()) {
            askPermission();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CAMERA && usesCamera()) {
            show(page);
        }
    }

    private void launch(Intent intent) {
        try {
            startActivity(intent);
        } catch (RuntimeException error) {
            toast(s(R.string.fix_open_phone_settings));
        }
    }

    // ---------------------------------------------------------------- pagine da leggere

    /** La riga in alto della pagina da leggere, con Indietro: altri pulsanti vanno lì. */
    private LinearLayout readingBar = null;

    /** Pagina che scorre, con Indietro in alto. Restituisce la colonna da riempire. */
    private LinearLayout openReading() {
        int side = Math.max(16, (getResources().getConfiguration().screenWidthDp - 680) / 2);
        LinearLayout content = ui.column();
        content.setPadding(ui.dp(side), ui.dp(4), ui.dp(side), ui.dp(28));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(content, new ViewGroup.LayoutParams(MATCH, WRAP));
        LinearLayout bar = ui.line();
        bar.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), 0);
        bar.addView(backButton());
        readingBar = bar;
        LinearLayout screen = ui.column();
        screen.setBackgroundColor(Ui.NIGHT);
        screen.addView(bar, ui.below(0));
        screen.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1.0f));
        setContentView(screen);
        return content;
    }

    private FrameLayout backButton() {
        return ui.iconButton(R.drawable.ic_back, s(R.string.action_back), Ui.NIGHT_TEXT,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    onBackPressed();
                }
            });
    }

    private void addStep(LinearLayout box, int drawable, String title, String text) {
        LinearLayout line = ui.line();
        line.setGravity(Gravity.TOP);
        line.addView(ui.badge(drawable, Ui.MINT, Ui.NIGHT_RAISED, 46, ""));
        LinearLayout texts = ui.column();
        texts.addView(ui.label(title, 17, Ui.NIGHT_TEXT, true));
        texts.addView(ui.label(text, 15, Ui.NIGHT_SOFT, false), ui.below(2));
        line.addView(texts, ui.rest(12));
        box.addView(line, ui.below(16));
    }

    /** Riquadro appena più chiaro del fondo, per ciò che non deve passare inosservato. */
    private LinearLayout raisedCard() {
        LinearLayout box = ui.column();
        box.setBackground(ui.rounded(Ui.NIGHT_RAISED, 20));
        int pad = ui.dp(14);
        box.setPadding(pad, pad, pad, pad);
        return box;
    }

    /** Un'icona ambra e il testo accanto, scritto chiaro: sono avvisi. */
    private LinearLayout notice(int drawable, String title, String text) {
        LinearLayout line = ui.line();
        line.setGravity(Gravity.TOP);
        line.addView(ui.icon(drawable, Ui.WARN_GLOW, 26));
        LinearLayout texts = ui.column();
        if (!title.isEmpty()) {
            texts.addView(ui.label(title, 17, Ui.NIGHT_TEXT, true));
        }
        texts.addView(ui.label(text, 15, Ui.NIGHT_TEXT, false), ui.below(2));
        line.addView(texts, ui.rest(12));
        return line;
    }

    /**
     * La pagina prima della fotocamera: solo ciò che serve per cominciare bene. Come si cerca,
     * passo per passo, e che cosa può sfuggire stanno nella guida, dietro il «?» in alto.
     */
    private void renderStart() {
        pending = null;
        LinearLayout content = openReading();
        LinearLayout bar = readingBar;
        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1.0f));
        bar.addView(ui.iconButton(R.drawable.ic_help, s(R.string.bar_help), Ui.NIGHT_SOFT,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    openGuide();
                }
            }));
        content.addView(ui.label(s(R.string.lens_title), 27, Ui.NIGHT_TEXT, true));
        if (searched) {
            addOutcome(content);
        }
        content.addView(ui.label(s(R.string.stanza_lens_how), 17, Ui.NIGHT_SOFT, false),
            ui.below(6));
        LinearLayout limit = raisedCard();
        limit.addView(notice(R.drawable.ic_eye_off, "", s(R.string.stanza_lens_none)));
        content.addView(limit, ui.below(16));

        content.addView(ui.label(s(R.string.lens_light), 21, Ui.NIGHT_TEXT, true), ui.below(26));
        content.addView(notice(R.drawable.ic_alert, "", s(R.string.stanza_lens_warning)),
            ui.below(10));
        content.addView(lightButton(Light.BLINKING, R.drawable.ic_blink,
            s(R.string.lens_light_blink), s(R.string.lens_light_blink_text)), ui.below(16));
        content.addView(lightButton(Light.STEADY, R.drawable.ic_torch,
            s(R.string.lens_light_steady), s(R.string.lens_light_steady_text)), ui.below(10));
    }

    /** Torna a MainActivity chiedendo il capitolo della guida; le foto scattate restano. */
    private void openGuide() {
        Intent result = new Intent();
        if (!photos.isEmpty()) {
            result.putStringArrayListExtra(RESULT_PHOTOS, photos);
        }
        result.putExtra(RESULT_GUIDE, true);
        setResult(RESULT_OK, result);
        finish();
    }

    /** Due pulsanti uguali: nessuno dei due è quello consigliato. */
    private LinearLayout lightButton(final Light chosen, int drawable, String title,
                                     String text) {
        LinearLayout box = ui.line();
        GradientDrawable shape = ui.rounded(Ui.NIGHT_RAISED, 20);
        shape.setStroke(ui.dp(1.5f), Ui.MINT);
        box.setBackground(ui.pressable(shape));
        int pad = ui.dp(14);
        box.setPadding(pad, pad, pad, pad);
        box.addView(ui.icon(drawable, Ui.MINT, 30));
        LinearLayout texts = ui.column();
        texts.addView(ui.label(title, 18, Ui.NIGHT_TEXT, true));
        texts.addView(ui.label(text, 15, Ui.NIGHT_SOFT, false), ui.below(2));
        box.addView(texts, ui.rest(14));
        ui.makeButton(box, title + ". " + text, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                light = chosen;
                show(Page.SEARCH);
                askIfNeeded();
            }
        });
        return box;
    }

    /** Com'è andata la ricerca appena fermata. Non aver visto nulla non è un buon esito. */
    private void addOutcome(LinearLayout content) {
        LinearLayout box = raisedCard();
        if (marked) {
            box.addView(notice(R.drawable.ic_lens, "", s(R.string.lens_last_marked)));
        } else {
            box.addView(notice(R.drawable.ic_eye_off, "", s(R.string.lens_last_none)));
        }
        if (light != Light.NOT_CHOSEN) {
            int text = R.string.lens_resume_steady;
            if (light == Light.BLINKING) {
                text = R.string.lens_resume_blink;
            }
            box.addView(ui.button(R.drawable.ic_refresh, s(text), Ui.MINT, Ui.NIGHT,
                openPage(Page.SEARCH)), ui.below(12));
        }
        content.addView(box, ui.below(12));
    }

    private void renderSteps() {
        LinearLayout content = openReading();
        content.addView(ui.label(s(R.string.lens_steps_title), 27, Ui.NIGHT_TEXT, true));
        for (Advice.Step step : Advice.forLens(ui.lang)) {
            addStep(content, Ui.drawableOf(step.sign), step.title, step.text);
        }
        content.addView(ui.button(R.drawable.ic_photo, s(R.string.lens_steps_photo), Ui.MINT,
            Ui.NIGHT, openPage(Page.CLOSE_UP)), ui.below(24));
    }

    private View.OnClickListener openPage(final Page next) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                show(next);
            }
        };
    }

    // ---------------------------------------------------------------- ricerca

    private void renderSearch() {
        felt.clear();
        searched = false;
        marked = false;
        glintView = new GlintView(this, ui);
        glintView.setTurn(turn());
        ui.makeButton(glintView, s(R.string.lens_picture), againListener);
        FrameLayout picture = new FrameLayout(this);
        picture.addView(glintView, new FrameLayout.LayoutParams(MATCH, MATCH));
        addWaiting(picture);
        // In alto a destra, come Indietro nello sguardo da vicino: copre poco dei cerchi
        View sounds = Beeper.toggle(this, ui, Ui.NIGHT_TEXT);
        sounds.setBackground(ui.pressable(ui.circle(VEIL)));
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(ui.dp(48), ui.dp(48),
            Gravity.TOP | Gravity.END);
        corner.setMargins(0, ui.dp(10), ui.dp(10), 0);
        picture.addView(sounds, corner);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(PROGRESS_STEPS);
        progress.setProgressTintList(ColorStateList.valueOf(Ui.MINT));
        // Lo dice già il suggerimento: chi ascolta lo schermo non deve sentire ogni passo
        progress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout line = ui.line();
        hintIcon = ui.icon(R.drawable.ic_lens, Ui.MINT, 30);
        line.addView(hintIcon);
        hint = ui.label("", 22, Ui.NIGHT_TEXT, true);
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        line.addView(hint, ui.rest(12));
        hintDetail = ui.label("", 16, Ui.NIGHT_SOFT, false);
        // Righe fisse: se l'altezza cambiasse a ogni suggerimento, l'immagine salterebbe
        int rows = 2;
        if (ui.isCramped()) {
            rows = 4;
        }
        hintDetail.setMinLines(rows);
        technicalLine = ui.mono("", 12, Ui.NIGHT_SOFT);
        technicalTime = 0;
        LinearLayout texts = ui.column();
        LinearLayout.LayoutParams thin = new LinearLayout.LayoutParams(MATCH, ui.dp(6));
        texts.addView(progress, thin);
        texts.addView(line, ui.below(6));
        texts.addView(hintDetail, ui.below(4));
        if (technical) {
            technicalLine.setMinLines(rows);
            texts.addView(technicalLine, ui.below(6));
        }

        LinearLayout buttons = ui.column();
        addPair(buttons,
            ui.button(R.drawable.ic_refresh, s(R.string.lens_again), Ui.NIGHT_RAISED,
                Ui.NIGHT_TEXT, againListener),
            ui.button(0, s(R.string.lens_look), Ui.NIGHT_RAISED, Ui.NIGHT_TEXT,
                openPage(Page.CLOSE_UP)));
        saveBox = new FrameLayout(this);
        saveReady = false;
        if (technical) {
            trialBox = new FrameLayout(this);
        }
        if (ui.isCramped()) {
            addSideButtons(picture);
        } else if (technical) {
            addPair(buttons, saveBox, trialBox);
        } else {
            buttons.addView(saveBox, ui.below(10));
        }
        fillSave();
        fillTrial();
        if (pending != null && ui.isCramped()) {
            toast(s(R.string.lens_trial_ready));
        }
        LinearLayout stop = ui.button(R.drawable.ic_close, s(R.string.lens_stop), Ui.MINT,
            Ui.NIGHT, openPage(Page.START));
        stop.setMinimumHeight(ui.dp(64));
        buttons.addView(stop, ui.below(10));
        openStage(picture, texts, buttons);
        showSight(new LensCamera.Sight());
        if (visible) {
            keepScreenOn(true);
            search = camera.search(glintView, light == Light.BLINKING, new Listener());
        }
    }

    private final View.OnClickListener againListener = new View.OnClickListener() {
        @Override
        public void onClick(View view) {
            if (search != null) {
                search.again();
            }
        }
    };

    /** Immagine in alto, testi che all'occorrenza scorrono, pulsanti sempre in vista. */
    private void openStage(View picture, LinearLayout texts, LinearLayout buttons) {
        ScrollView scroll = new ScrollView(this);
        scroll.addView(texts, new ViewGroup.LayoutParams(MATCH, WRAP));
        LinearLayout rest = ui.column();
        rest.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(12));
        rest.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1.0f));
        rest.addView(buttons, ui.below(10));
        setContentView(new Stage(this, picture, rest));
    }

    /** Due pulsanti affiancati e alti uguali, o uno sotto l'altro se il posto manca. */
    private void addPair(LinearLayout box, View first, View second) {
        int gap = 0;
        if (box.getChildCount() > 0) {
            gap = 10;
        }
        if (ui.isCramped()) {
            box.addView(first, ui.below(gap));
            box.addView(second, ui.below(10));
            return;
        }
        LinearLayout line = ui.line();
        line.addView(first, new LinearLayout.LayoutParams(0, MATCH, 1.0f));
        LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(0, MATCH, 1.0f);
        beside.leftMargin = ui.dp(10);
        line.addView(second, beside);
        box.addView(line, ui.below(gap));
    }

    private void addWaiting(FrameLayout picture) {
        waiting = new ProgressBar(this, null, android.R.attr.progressBarStyleLarge);
        waiting.setIndeterminateTintList(ColorStateList.valueOf(Ui.MINT));
        picture.addView(waiting, new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER));
    }

    /** Il suggerimento del momento. Si riscrive solo ciò che cambia. */
    private void showSight(LensCamera.Sight sight) {
        boolean still = false;
        boolean twice = false;
        boolean sliding = false;
        boolean fresh = false;
        for (Glints.Mark mark : sight.marks) {
            if (mark.sliding) {
                sliding = true;
            } else {
                still = true;
                twice = twice || mark.views >= 2;
                fresh = felt.add(mark.id) || fresh;
            }
        }
        if (fresh) {
            marked = true;
            if (glintView != null) {
                glintView.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            }
            long now = SystemClock.elapsedRealtime();
            if (now - beepTime >= BEEP_GAP_MS) {
                beepTime = now;
                beeper.tick(MARK_STRENGTH);
            }
        }
        String detail = s(detailOf(sight.hint, twice));
        if (sight.more && sight.hint == Glints.Hint.CHECK) {
            detail = detail + " " + s(R.string.lens_check_more);
        } else if (sliding && sight.hint == Glints.Hint.CHECK && still) {
            detail = detail + " " + s(R.string.lens_check_sliding);
        } else if (sliding && (sight.hint == Glints.Hint.CHECK
                || sight.hint == Glints.Hint.HOLD || sight.hint == Glints.Hint.MOVE)) {
            detail = s(R.string.lens_check_sliding);
        }
        if (sight.blank) {
            writeHint(R.drawable.ic_eye_off, Ui.WARN_GLOW, s(R.string.lens_blank),
                s(R.string.lens_blank_text));
        } else if (sight.hint == Glints.Hint.CHECK) {
            writeHint(iconOf(sight.hint), Ui.WARN_GLOW, s(titleOf(sight.hint)), detail);
        } else {
            writeHint(iconOf(sight.hint), Ui.MINT, s(titleOf(sight.hint)), detail);
        }
        int visibility = View.INVISIBLE;
        if (sight.hint == Glints.Hint.CHECKING) {
            visibility = View.VISIBLE;
            progress.setProgress((int) Math.round(sight.progress * PROGRESS_STEPS));
        }
        progress.setVisibility(visibility);
        if (saveReady != isSaveReady()) {
            fillSave();
        }
        long now = SystemClock.elapsedRealtime();
        if (technical && sight.width > 0 && now - technicalTime >= TECHNICAL_MS) {
            technicalTime = now;
            technicalLine.setText(technicalText(sight));
        }
    }

    private void writeHint(int drawable, int ink, String title, String detail) {
        if (!title.contentEquals(hint.getText())) {
            hint.setText(title);
            hintIcon.setImageResource(drawable);
            hintIcon.setImageTintList(ColorStateList.valueOf(ink));
        }
        if (!detail.contentEquals(hintDetail.getText())) {
            hintDetail.setText(detail);
        }
    }

    private static int titleOf(Glints.Hint hint) {
        switch (hint) {
            case HOLD:
                return R.string.lens_hold;
            case CHECKING:
                return R.string.lens_checking;
            case MOVE:
                return R.string.lens_move;
            case CHECK:
                return R.string.lens_check;
            case CROWDED:
                return R.string.lens_crowded;
            case TOO_BRIGHT:
                return R.string.lens_bright;
            case TOO_DARK:
                return R.string.lens_dark;
            case TOO_CLOSE:
                return R.string.lens_close;
            default:
                return R.string.lens_starting;
        }
    }

    /** twice: un riflesso è rimasto al suo posto visto da due punti diversi. */
    private int detailOf(Glints.Hint hint, boolean twice) {
        switch (hint) {
            case HOLD:
                return R.string.lens_hold_text;
            case CHECKING:
                if (light == Light.BLINKING) {
                    return R.string.lens_checking_blink;
                }
                return R.string.lens_checking_steady;
            case MOVE:
                return R.string.lens_move_text;
            case CHECK:
                if (twice) {
                    return R.string.lens_check_twice;
                }
                return R.string.lens_check_text;
            case CROWDED:
                return R.string.lens_crowded_text;
            case TOO_BRIGHT:
                return R.string.lens_bright_text;
            case TOO_DARK:
                return R.string.lens_dark_text;
            case TOO_CLOSE:
                return R.string.lens_close_text;
            default:
                return R.string.lens_starting_text;
        }
    }

    private static int iconOf(Glints.Hint hint) {
        switch (hint) {
            case HOLD:
                return R.drawable.ic_phone;
            case CHECKING:
                return R.drawable.ic_search;
            case MOVE:
                return R.drawable.ic_sideways;
            case TOO_BRIGHT:
            case TOO_DARK:
            case TOO_CLOSE:
                return R.drawable.ic_torch;
            default:
                return R.drawable.ic_lens;
        }
    }

    private String technicalText(LensCamera.Sight sight) {
        String text = s(R.string.lens_tech, sight.width, sight.height, sight.rate,
            Math.round(sight.lit), Math.round(sight.dark), sight.speed);
        if (sight.focus > 0) {
            text = text + " " + s(R.string.lens_tech_focus, sight.focus);
        }
        return text;
    }

    /**
     * Su uno schermo stretto i pulsanti sotto coprirebbero il suggerimento: «Salva immagine» e
     * «Registra una prova» diventano icone sopra l'immagine, sotto l'interruttore dei beep.
     */
    private void addSideButtons(FrameLayout picture) {
        LinearLayout column = ui.column();
        column.addView(saveBox, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        int bottom = SIDE_TOP_DP + 48;
        if (trialBox != null) {
            LinearLayout.LayoutParams below = new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48));
            below.topMargin = ui.dp(10);
            column.addView(trialBox, below);
            bottom = bottom + 58;
        }
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(WRAP, WRAP,
            Gravity.TOP | Gravity.END);
        corner.setMargins(0, ui.dp(SIDE_TOP_DP), ui.dp(10), 0);
        picture.addView(column, corner);
        glintView.keepEndFree(bottom + 8);
    }

    /** Pulsante rotondo sopra l'immagine, come quello dei beep. */
    private FrameLayout sideButton(int drawable, String name, int back, int ink,
                                   View.OnClickListener listener) {
        FrameLayout button = ui.iconButton(drawable, name, ink, listener);
        button.setBackground(ui.pressable(ui.circle(back)));
        return button;
    }

    // ---------------------------------------------------------------- salvare l'immagine

    private boolean isSaveReady() {
        return glintView != null && glintView.hasPicture() && !saving;
    }

    /** «Salva immagine»: per tutti, appena c'è un'immagine, una alla volta. */
    private void fillSave() {
        if (saveBox == null) {
            return;
        }
        saveReady = isSaveReady();
        saveBox.removeAllViews();
        int text = R.string.lens_save_picture;
        if (saving) {
            text = R.string.lens_save_busy;
        }
        int ink = Ui.NIGHT_SOFT;
        if (saveReady) {
            ink = Ui.NIGHT_TEXT;
        }
        View.OnClickListener listener = new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                savePicture();
            }
        };
        View button;
        if (ui.isCramped()) {
            // Mentre salva l'icona diventa un orologio verde: il nome lo dice a chi ascolta
            int drawable = R.drawable.ic_save;
            if (saving) {
                drawable = R.drawable.ic_clock;
                ink = Ui.MINT;
            }
            button = sideButton(drawable, s(text), VEIL, ink, listener);
            button.setAlpha(1f);
            if (!saveReady && !saving) {
                button.setAlpha(0.5f);
            }
        } else {
            button = ui.button(R.drawable.ic_save, s(text), Ui.NIGHT_RAISED, ink, listener);
        }
        button.setEnabled(saveReady);
        saveBox.addView(button, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    /** Si salva ciò che è sullo schermo adesso; la ricerca intanto continua. */
    private void savePicture() {
        if (!isSaveReady()) {
            return;
        }
        GlintView.Snapshot snapshot = glintView.snapshot();
        if (snapshot == null) {
            toast(s(R.string.lens_save_failed));
            return;
        }
        saving = true;
        fillSave();
        LensPicture.save(snapshot, folder, getResources().getConfiguration().getLocales().get(0),
            new LensPicture.Watcher() {
                @Override
                public void onSaved(String name) {
                    saving = false;
                    if (isFinishing() || isDestroyed()) {
                        // Il controllo guidato non lo saprebbe mai: un'immagine dimenticata no
                        new File(folder, name).delete();
                        return;
                    }
                    photos.add(name);
                    giveResult();
                    fillSave();
                    toast(s(R.string.lens_save_done));
                }

                @Override
                public void onFailed(boolean noRoom) {
                    saving = false;
                    fillSave();
                    if (noRoom) {
                        toast(s(R.string.lens_save_no_room));
                    } else {
                        toast(s(R.string.lens_save_failed));
                    }
                }
            });
    }

    // ---------------------------------------------------------------- prova da registrare

    /** Prima le domande, poi «Inizia», poi la registrazione: il pulsante dice a che punto è. */
    private void fillTrial() {
        if (trialBox == null) {
            return;
        }
        trialBox.removeAllViews();
        int text = R.string.lens_trial;
        int back = Ui.NIGHT_RAISED;
        int ink = Ui.NIGHT_TEXT;
        boolean ready = true;
        if (recorder != null) {
            text = R.string.lens_trial_busy;
            ink = Ui.NIGHT_SOFT;
            ready = false;
        } else if (pending != null) {
            text = R.string.lens_trial_start;
            back = Ui.MINT;
            ink = Ui.NIGHT;
            ready = live;
        }
        View.OnClickListener listener = new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (pending == null) {
                    show(Page.TRIAL);
                } else {
                    record();
                }
            }
        };
        View button;
        if (ui.isCramped()) {
            // Pronta: pieno verde; in corso: icona ambra. Il nome lo dice a chi ascolta
            if (back == Ui.NIGHT_RAISED) {
                back = VEIL;
            }
            if (recorder != null) {
                ink = Ui.WARN_GLOW;
            }
            button = sideButton(R.drawable.ic_recorder, s(text), back, ink, listener);
        } else {
            button = ui.button(R.drawable.ic_recorder, s(text), back, ink, listener);
        }
        button.setEnabled(ready);
        trialBox.addView(button, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    private void record() {
        if (search == null || !live || recorder != null) {
            return;
        }
        pending.blinking = light == Light.BLINKING;
        recorder = new LensRecorder(this, camera.specs(), pending, new LensRecorder.Watcher() {
            @Override
            public void onRecorded(File trial, int frames, int skipped) {
                recorder = null;
                pending = null;
                trialFile = trial;
                trialFrames = frames;
                trialSkipped = skipped;
                show(Page.TRIAL_DONE);
            }

            @Override
            public void onRecordFailed() {
                recorder = null;
                if (search != null) {
                    search.record(null);
                }
                fillTrial();
                toast(s(R.string.lens_trial_failed));
            }
        });
        search.record(recorder);
        fillTrial();
        if (ui.isCramped()) {
            toast(s(R.string.lens_trial_busy));
        }
    }

    /** Che cosa registro e perché, e le due domande. La fotocamera intanto è spenta. */
    private void renderTrial() {
        final Trial trial = new Trial();
        LinearLayout content = openReading();
        content.addView(ui.label(s(R.string.lens_trial_title), 27, Ui.NIGHT_TEXT, true));
        content.addView(ui.label(s(R.string.lens_trial_text), 16, Ui.NIGHT_SOFT, false),
            ui.below(8));
        content.addView(ui.label(s(R.string.lens_trial_question), 17, Ui.NIGHT_TEXT, true),
            ui.below(22));
        final Trial.Answer[] answers = {Trial.Answer.YES, Trial.Answer.NO, Trial.Answer.UNKNOWN};
        trial.answer = Trial.Answer.UNKNOWN;
        String[] names = {s(R.string.lens_trial_yes), s(R.string.lens_trial_no),
            s(R.string.lens_trial_unknown)};
        content.addView(ui.segments(null, names, 2, true, new Ui.Choice() {
            @Override
            public void onChosen(int index) {
                trial.answer = answers[index];
            }
        }), ui.below(10));
        content.addView(ui.label(s(R.string.lens_trial_note), 17, Ui.NIGHT_TEXT, true),
            ui.below(22));
        final EditText note = new EditText(this);
        note.setHint(s(R.string.lens_trial_note_hint));
        note.setInputType(InputType.TYPE_CLASS_TEXT);
        // La tastiera non deve imparare ciò che si scrive qui
        note.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        note.setFilters(new InputFilter[] {new InputFilter.LengthFilter(NOTE_LENGTH)});
        note.setTextColor(Ui.NIGHT_TEXT);
        note.setHintTextColor(Ui.NIGHT_SOFT);
        note.setBackgroundTintList(ColorStateList.valueOf(Ui.MINT));
        content.addView(note, ui.below(4));
        content.addView(ui.label(s(R.string.lens_trial_how), 15, Ui.NIGHT_SOFT, false),
            ui.below(16));
        content.addView(ui.button(0, s(R.string.action_continue), Ui.MINT, Ui.NIGHT,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    trial.note = note.getText().toString();
                    pending = trial;
                    backToSearchListener.onClick(view);
                }
            }), ui.below(24));
    }

    /** La prova è pronta: resta qui finché l'utente non la condivide, la salva o la scarta. */
    private void renderTrialDone() {
        LinearLayout content = openReading();
        content.addView(ui.label(s(R.string.lens_trial_done), 27, Ui.NIGHT_TEXT, true));
        if (trialFrames > 0) {
            content.addView(ui.label(s(R.string.lens_trial_done_text, trialFrames, trialSkipped,
                Formatter.formatShortFileSize(this, trialFile.length())), 16, Ui.NIGHT_TEXT,
                false), ui.below(8));
        }
        LinearLayout where = raisedCard();
        where.addView(notice(R.drawable.ic_eye, "", s(R.string.lens_trial_where)));
        content.addView(where, ui.below(16));
        content.addView(ui.button(R.drawable.ic_share, s(R.string.lens_trial_share), Ui.MINT,
            Ui.NIGHT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    shareTrial();
                }
            }), ui.below(24));
        content.addView(ui.button(R.drawable.ic_save, s(R.string.lens_trial_save),
            Ui.NIGHT_RAISED, Ui.NIGHT_TEXT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    chooseWhere();
                }
            }), ui.below(10));
        content.addView(ui.button(R.drawable.ic_trash, s(R.string.lens_trial_discard),
            Ui.NIGHT_RAISED, Ui.NIGHT_TEXT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    trialFile.delete();
                    trialFile = null;
                    toast(s(R.string.lens_trial_discarded));
                    backToSearchListener.onClick(view);
                }
            }), ui.below(10));
        content.addView(ui.button(0, s(R.string.lens_back_to_search), Ui.NIGHT_RAISED,
            Ui.NIGHT_TEXT, backToSearchListener), ui.below(10));
    }

    /** Il permesso di lettura vale solo per questo file e solo per l'app scelta. */
    private void shareTrial() {
        Uri uri = ReportProvider.trial(trialFile);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType(ReportProvider.TRIAL_TYPE);
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.putExtra(Intent.EXTRA_SUBJECT, s(R.string.lens_trial_subject));
        intent.setClipData(ClipData.newRawUri("", uri));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(intent, null));
        } catch (RuntimeException error) {
            toast(s(R.string.room_no_app));
        }
    }

    /** Dove salvarla lo sceglie l'utente, nella schermata dei documenti di Android. */
    private void chooseWhere() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(ReportProvider.TRIAL_TYPE);
        intent.putExtra(Intent.EXTRA_TITLE, trialFile.getName());
        try {
            startActivityForResult(intent, REQUEST_SAVE_TRIAL);
        } catch (RuntimeException error) {
            toast(s(R.string.room_no_app));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SAVE_TRIAL && resultCode == RESULT_OK && data != null
                && data.getData() != null && trialFile != null) {
            copy(trialFile, data.getData());
        }
    }

    /** Copia su un thread a parte: decine di MB su una scheda lenta richiedono tempo. */
    private void copy(final File from, final Uri to) {
        final Context app = getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final String done = s(R.string.lens_trial_saved);
        final String failed = s(R.string.lens_trial_not_saved);
        new Thread("sentinella-copia") {
            @Override
            public void run() {
                String result = done;
                try (InputStream in = new FileInputStream(from);
                     OutputStream out = app.getContentResolver().openOutputStream(to)) {
                    if (out == null) {
                        throw new IOException("Destinazione non disponibile");
                    }
                    byte[] buffer = new byte[64 * 1024];
                    int read = in.read(buffer);
                    while (read > 0) {
                        out.write(buffer, 0, read);
                        read = in.read(buffer);
                    }
                } catch (IOException | RuntimeException error) {
                    result = failed;
                }
                final String text = result;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(app, text, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }.start();
    }

    // ---------------------------------------------------------------- sguardo da vicino

    private void renderCloseUp() {
        LensSpecs specs = camera.specs();
        surface = new Preview(this, specs.preview, turn());
        surface.getHolder().addCallback(surfaceListener);
        surface.getHolder().setFixedSize(specs.preview.getWidth(), specs.preview.getHeight());
        FrameLayout picture = new FrameLayout(this);
        picture.addView(surface, new FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER));
        addWaiting(picture);
        addOverlays(picture);

        LinearLayout texts = ui.column();
        int[] tells = {R.string.lens_tell_lens, R.string.lens_tell_screw,
            R.string.lens_tell_light, R.string.lens_tell_surface};
        for (int index = 0; index < tells.length; index++) {
            TextView tell = ui.label("", 15, Ui.NIGHT_TEXT, false);
            // getText e non getString: la prima parola è in grassetto
            tell.setText(getText(tells[index]));
            int gap = 6;
            if (index == 0) {
                gap = 0;
            }
            texts.addView(tell, ui.below(gap));
        }

        photoBox = new FrameLayout(this);
        backToSearch = ui.button(0, s(R.string.lens_back_to_search), Ui.NIGHT_RAISED,
            Ui.NIGHT_TEXT, backToSearchListener);
        found = ui.button(0, s(R.string.lens_found), Ui.NIGHT_RAISED, Ui.WARN_GLOW,
            openPage(Page.STEPS));
        fillPhoto();
        LinearLayout buttons = ui.column();
        addPair(buttons, photoBox, backToSearch);
        buttons.addView(found, ui.below(10));
        openStage(picture, texts, buttons);
        if (visible) {
            keepScreenOn(true);
            tilt.enable();
        }
    }

    /** Indietro, ingrandimento e torcia stanno sopra l'anteprima, così resta più grande. */
    private void addOverlays(FrameLayout picture) {
        FrameLayout back = backButton();
        back.setBackground(ui.pressable(ui.circle(VEIL)));
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(ui.dp(48), ui.dp(48),
            Gravity.TOP | Gravity.START);
        corner.setMargins(ui.dp(10), ui.dp(10), 0, 0);
        picture.addView(back, corner);

        zoomBox = new FrameLayout(this);
        torchBox = new FrameLayout(this);
        LinearLayout controls = ui.line();
        controls.setPadding(ui.dp(10), 0, ui.dp(10), ui.dp(10));
        controls.addView(zoomBox, ui.beside(0));
        // Alto zero: con WRAP una View vuota prenderebbe tutta l'altezza dell'immagine
        controls.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 1.0f));
        controls.addView(torchBox, ui.beside(0));
        picture.addView(controls, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM));
        fillZoom();
        fillTorch();
    }

    /** Gli ingrandimenti che questa fotocamera sa fare; con uno solo non c'è da scegliere. */
    private void fillZoom() {
        zoomBox.removeAllViews();
        final ArrayList<Integer> choices = new ArrayList<Integer>();
        ArrayList<String> names = new ArrayList<String>();
        for (int value : ZOOMS) {
            if (value <= camera.specs().maxZoom) {
                choices.add(value);
                names.add(value + "×");
            }
        }
        if (choices.size() < 2) {
            return;
        }
        LinearLayout segments = ui.segments(null, names.toArray(new String[0]),
            Math.max(0, choices.indexOf(zoom)), true, new Ui.Choice() {
                @Override
                public void onChosen(int index) {
                    zoom = choices.get(index);
                    fillZoom();
                    if (closeUp != null) {
                        closeUp.setZoom(zoom);
                    }
                }
            });
        zoomBox.addView(segments, new FrameLayout.LayoutParams(ui.dp(60 * choices.size()), WRAP));
    }

    private void fillTorch() {
        torchBox.removeAllViews();
        if (!camera.specs().torch) {
            return;
        }
        int back = VEIL;
        int ink = Ui.NIGHT_TEXT;
        int name = R.string.lens_torch_on;
        if (torchOn) {
            back = Ui.MINT;
            ink = Ui.NIGHT;
            name = R.string.lens_torch_off;
        }
        LinearLayout chip = ui.chipButton(R.drawable.ic_torch, s(R.string.lens_torch), back, ink,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    torchOn = !torchOn;
                    fillTorch();
                    if (closeUp != null) {
                        closeUp.setTorch(torchOn);
                    }
                }
            });
        chip.setContentDescription(s(name));
        torchBox.addView(chip, new FrameLayout.LayoutParams(WRAP, WRAP));
    }

    /** Si può toccare solo quando c'è un'immagine da fotografare, e una volta per foto. */
    private void fillPhoto() {
        photoBox.removeAllViews();
        int text = R.string.lens_photo;
        if (shooting) {
            text = R.string.lens_photo_busy;
        }
        int back = Ui.NIGHT_RAISED;
        int ink = Ui.NIGHT_SOFT;
        boolean ready = live && !shooting;
        if (ready) {
            back = Ui.MINT;
            ink = Ui.NIGHT;
        }
        LinearLayout button = ui.button(R.drawable.ic_photo, s(text), back, ink,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    takePhoto();
                }
            });
        button.setEnabled(ready);
        photoBox.addView(button, new FrameLayout.LayoutParams(MATCH, MATCH));
        // Cambiare pagina chiuderebbe la fotocamera, e la foto in arrivo andrebbe persa
        for (View leave : new View[] {backToSearch, found}) {
            leave.setEnabled(!shooting);
            leave.setAlpha(1f);
            if (shooting) {
                leave.setAlpha(0.4f);
            }
        }
    }

    private void takePhoto() {
        if (closeUp != null && live && !shooting) {
            shooting = true;
            fillPhoto();
            closeUp.takePhoto(phoneDegrees);
        }
    }

    private void endShot(int text) {
        shooting = false;
        fillPhoto();
        toast(s(text));
    }

    /** Senza una luce scelta non si cerca: prima si passa dalla spiegazione e dall'avviso. */
    private final View.OnClickListener backToSearchListener = new View.OnClickListener() {
        @Override
        public void onClick(View view) {
            if (light == Light.NOT_CHOSEN) {
                show(Page.START);
            } else {
                show(Page.SEARCH);
            }
        }
    };

    private final SurfaceHolder.Callback surfaceListener = new SurfaceHolder.Callback() {
        private boolean isCurrent(SurfaceHolder holder) {
            return surface != null && holder == surface.getHolder();
        }

        @Override
        public void surfaceCreated(SurfaceHolder holder) {
            // Può avere ancora una misura provvisoria: si aspetta surfaceChanged
        }

        @Override
        public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            Size wanted = camera.specs().preview;
            boolean ready = width == wanted.getWidth() && height == wanted.getHeight();
            if (isCurrent(holder) && ready && visible && closeUp == null) {
                closeUp = camera.closeUp(holder.getSurface(), folder, zoom, torchOn,
                    new Listener());
            }
        }

        @Override
        public void surfaceDestroyed(SurfaceHolder holder) {
            if (isCurrent(holder)) {
                // Al ritorno da qui la Surface non esiste più: stop() aspetta che sia libera
                camera.stop();
                closeUp = null;
                live = false;
                dropShot();
                fillPhoto();
            }
        }
    };

    // ---------------------------------------------------------------- che cosa non va

    /** Pagina con una spiegazione sola e, sotto, la via d'uscita. */
    private void renderPanel(int drawable, int title, int text, int action,
                             View.OnClickListener listener) {
        LinearLayout content = openReading();
        content.setGravity(Gravity.CENTER);
        content.addView(ui.badge(drawable, Ui.NIGHT_SOFT, Ui.NIGHT_RAISED, 88, ""));
        TextView heading = ui.label(s(title), 22, Ui.NIGHT_TEXT, true);
        heading.setGravity(Gravity.CENTER);
        heading.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(heading, ui.below(18));
        TextView body = ui.label(s(text), 17, Ui.NIGHT_SOFT, false);
        body.setGravity(Gravity.CENTER);
        content.addView(body, ui.below(8));
        content.addView(ui.button(0, s(action), Ui.MINT, Ui.NIGHT, listener), ui.below(24));
    }

    private void renderPermission() {
        if (canAsk()) {
            renderPanel(R.drawable.ic_photo, R.string.lens_permission,
                R.string.lens_permission_text, R.string.action_allow,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        askPermission();
                    }
                });
            return;
        }
        Intent settings = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        settings.setData(Uri.fromParts("package", getPackageName(), null));
        renderPanel(R.drawable.ic_photo, R.string.lens_permission, R.string.lens_permission_text,
            R.string.fix_open_app_settings, openSettings(settings));
    }

    private View.OnClickListener openSettings(final Intent intent) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                // Al ritorno onStart ci riprova da solo
                launch(intent);
            }
        };
    }

    /** La fotocamera è già chiusa. Se l'ha presa un'altra app, resta in attesa che la lasci. */
    private void renderProblem(LensCamera.Problem problem) {
        forgetPage();
        View.OnClickListener retry = openPage(page);
        View.OnClickListener close = new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                finish();
            }
        };
        switch (problem) {
            case NO_CAMERA:
                renderPanel(R.drawable.ic_photo, R.string.lens_no_camera,
                    R.string.lens_no_camera_text, R.string.action_close, close);
                break;
            case NO_TORCH:
                renderPanel(R.drawable.ic_torch, R.string.lens_no_torch,
                    R.string.lens_no_torch_text, R.string.lens_look, openPage(Page.CLOSE_UP));
                break;
            case BUSY:
                renderPanel(R.drawable.ic_photo, R.string.lens_busy, R.string.lens_busy_text,
                    R.string.action_retry, retry);
                break;
            case DISABLED:
                renderDisabled(retry);
                break;
            case TORCH_LOST:
                renderPanel(R.drawable.ic_torch, R.string.lens_torch_lost,
                    R.string.lens_torch_lost_text, R.string.action_retry, retry);
                break;
            default:
                renderPanel(R.drawable.ic_photo, R.string.lens_broken, R.string.lens_broken_text,
                    R.string.action_retry, retry);
                break;
        }
    }

    /** L'interruttore della privacy, da Android 12, si toglie nelle impostazioni. */
    private void renderDisabled(View.OnClickListener retry) {
        if (Build.VERSION.SDK_INT >= 31) {
            renderPanel(R.drawable.ic_block, R.string.lens_blocked, R.string.lens_blocked_text,
                R.string.lens_privacy_settings,
                openSettings(new Intent(Settings.ACTION_PRIVACY_SETTINGS)));
        } else {
            renderPanel(R.drawable.ic_block, R.string.lens_blocked, R.string.lens_blocked_text,
                R.string.action_retry, retry);
        }
    }

    // ---------------------------------------------------------------- piccoli aiuti

    /**
     * L'immagine sopra, il resto sotto. L'immagine prende il posto che avanza, fino a riempire la
     * larghezza in 3:4, ma almeno due quinti dello schermo: se il posto manca, i testi scorrono.
     */
    private static class Stage extends LinearLayout {
        private final View picture;
        private final View rest;

        Stage(Context context, View picture, View rest) {
            super(context);
            this.picture = picture;
            this.rest = rest;
            setOrientation(VERTICAL);
            setBackgroundColor(Ui.NIGHT);
            addView(picture, new LayoutParams(MATCH, 0));
            addView(rest, new LayoutParams(MATCH, 0, 1.0f));
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int height = MeasureSpec.getSize(heightSpec);
            rest.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int room = Math.max(height * 2 / 5, height - rest.getMeasuredHeight());
            picture.getLayoutParams().height = Math.min(room, width * 4 / 3);
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    /** Anteprima con le proporzioni della fotocamera: da solo Android stirerebbe l'immagine. */
    private static class Preview extends SurfaceView {
        final int turn;
        private final int across;
        private final int down;

        Preview(Context context, Size size, int turn) {
            super(context);
            this.turn = turn;
            if (turn == 90 || turn == 270) {
                across = size.getHeight();
                down = size.getWidth();
            } else {
                across = size.getWidth();
                down = size.getHeight();
            }
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int height = MeasureSpec.getSize(heightSpec);
            if (width * down > height * across) {
                width = height * across / down;
            } else {
                height = width * down / across;
            }
            setMeasuredDimension(width, height);
        }
    }
}
