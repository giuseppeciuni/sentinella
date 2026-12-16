package com.ciunix.sentinella;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Mostra dentro l'app il video di UNA telecamera che l'utente ha dichiarato propria.
 * Regola etica, non negoziabile:
 * - Si mostra solo una telecamera tua, segnata con «Lo conosco», di cui hai scritto a mano
 *   indirizzo e, se servono, nome utente e password.
 * - Non si prova mai una password, non si indovina e non si aggira l'autenticazione: si usa
 *   esattamente ciò che hai scritto, una volta. Se la telecamera rifiuta ci si ferma, e si
 *   riprova solo quando lo chiedi tu.
 * - Le credenziali vanno solo a quella telecamera, dentro la rete locale. Restano sul telefono,
 *   con la password cifrata, e si cancellano con «Dimentica questa telecamera».
 * Un'immagine ferma non viene mai spacciata per una diretta: lo stato è sempre scritto sopra.
 * Il video lo ricevono e lo mostrano Rtsp e CameraPlayer; l'indirizzo lo può trovare Onvif.
 */
public class CameraActivity extends Activity {

    private static final String EXTRA_KEY = "key";
    private static final String EXTRA_NAME = "name";
    private static final String EXTRA_IP = "ip";
    private static final String EXTRA_VENDOR = "vendor";
    private static final String EXTRA_PORT = "port";
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final String SCHEME = "rtsp://";
    /** Sfondo dei comandi sopra il video: si legge il testo e si intuisce l'immagine. */
    private static final int VEIL = 0xCC0A2823;
    private static final int BAR_DP = 56;
    /** A schermo intero i comandi spariscono dopo questo tempo. */
    private static final long CONTROLS_MS = 4000L;
    private static final long SUMMARY_MS = 1000L;

    private Ui ui;
    private final Handler main = new Handler(Looper.getMainLooper());
    private String deviceKey = "";
    private String name = "";
    private String ip = "";
    private String vendor = "";
    private int port = Rtsp.Address.USUAL_PORT;
    private boolean technical = false;

    // Impostazione
    private EditText urlField;
    private EditText userField;
    private EditText passField;
    private FrameLayout passEye;
    private LinearLayout onvifBox;
    private boolean passShown = false;
    /** Cambia a ogni ricerca e quando si lascia la pagina: le risposte vecchie non contano. */
    private int onvifSearch = 0;
    private boolean onvifBusy = false;

    // Video
    private boolean watching = false;
    private boolean visible = false;
    private boolean surfaceReady = false;
    private boolean paused = false;
    /** Vero dopo un errore: si riprova solo se lo chiede l'utente. */
    private boolean failed = false;
    /** Ultimo errore, null se il video andava: serve a chi torna dalle modifiche senza salvare. */
    private Rtsp.Problem lastProblem = null;
    private String lastDetail = "";
    /** Vero se lo schermo intero l'ha chiesto l'utente, e non la posizione del telefono. */
    private boolean fullAsked = false;
    private boolean soundAvailable = false;
    private boolean soundOn = false;
    private boolean live = false;
    private CameraPlayer player = null;
    private FrameLayout stage;
    private VideoSurface surface;
    private LinearLayout topBar;
    private LinearLayout bottomBar;
    private LinearLayout buttons;
    private LinearLayout stateBox;
    private ProgressBar waiting;
    private View panel = null;
    private TextView summary;

    /** Apre il video di una telecamera propria; deviceKey è la chiave del censimento. */
    static void open(Context context, String deviceKey, String name,
                     NetworkScanner.Device device) {
        Intent intent = new Intent(context, CameraActivity.class);
        intent.putExtra(EXTRA_KEY, deviceKey);
        intent.putExtra(EXTRA_NAME, name);
        intent.putExtra(EXTRA_IP, device.ip);
        intent.putExtra(EXTRA_VENDOR, device.vendor);
        intent.putExtra(EXTRA_PORT, device.getVideoPort());
        // Due tocchi veloci non la devono aprire due volte
        intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        context.startActivity(intent);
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
        ui = new Ui(this);
        deviceKey = orEmpty(getIntent().getStringExtra(EXTRA_KEY));
        name = orEmpty(getIntent().getStringExtra(EXTRA_NAME));
        ip = orEmpty(getIntent().getStringExtra(EXTRA_IP));
        vendor = orEmpty(getIntent().getStringExtra(EXTRA_VENDOR));
        port = getIntent().getIntExtra(EXTRA_PORT, port);
        technical = Inspector.preferences(this).getBoolean(MainActivity.KEY_TECHNICAL, false);
        setTitle(name);
        // I tasti del volume regolano l'audio del video anche prima che si senta
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        // La regola vale qui, non solo dove si disegna il pulsante
        Census.Known known = Inspector.census(this).knownFor(deviceKey);
        if (known == null || !known.symbol.isCamera()) {
            finish();
            return;
        }
        Streams.Config config = Streams.get(this, deviceKey);
        if (config != null && config.login != null && config.movedTo(ip) != config) {
            // La telecamera ha cambiato indirizzo: le credenziali la seguono
            config = config.movedTo(ip);
            Streams.save(this, deviceKey, config);
        }
        if (config == null || config.login == null) {
            showSetup();
        } else {
            showVideo();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        startIfReady();
    }

    @Override
    protected void onStop() {
        // Una telecamera può trasmettere anche l'audio: in secondo piano deve tacere
        visible = false;
        stopPlayer();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        onvifSearch = onvifSearch + 1;
        stopPlayer();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (watching) {
            fillButtons();
            applyFullScreen();
        }
    }

    @Override
    public void onBackPressed() {
        if (watching && fullAsked) {
            setFullScreen(false);
        } else if (!watching && canWatch()) {
            // Arrivo dal video: Indietro annulla le modifiche e ci torna. Se la telecamera
            // aveva rifiutato le credenziali non le si ripetono: si torna alla spiegazione
            showVideo();
            if (lastProblem != null) {
                showProblem(lastProblem, lastDetail);
            }
        } else {
            super.onBackPressed();
        }
    }

    /** Vero se per questa telecamera c'è già tutto ciò che serve a guardarla. */
    private boolean canWatch() {
        Streams.Config config = Streams.get(this, deviceKey);
        return config != null && config.login != null;
    }

    private LinearLayout buildBar(String title, int ink, View action) {
        LinearLayout bar = ui.line();
        bar.setMinimumHeight(ui.dp(BAR_DP));
        bar.setPadding(ui.dp(4), ui.dp(4), ui.dp(8), ui.dp(4));
        bar.addView(ui.iconButton(R.drawable.ic_back, s(R.string.action_back), ink,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    onBackPressed();
                }
            }));
        bar.addView(ui.lines(ui.label(title, 17, ink, true), 1), ui.rest(4));
        if (action != null) {
            bar.addView(action);
        }
        return bar;
    }

    private void paintSystemBars(int color, int flags) {
        getWindow().setStatusBarColor(color);
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    private void keepScreenOn(boolean on) {
        if (on) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    // ---------------------------------------------------------------- impostazione

    private void showSetup() {
        leaveVideo();
        Streams.Config saved = Streams.get(this, deviceKey);
        String url = SCHEME;
        Login login = Login.NONE;
        String path = Rtsp.usualPath(vendor);
        if (saved != null) {
            url = saved.url;
            path = "";
            if (saved.login != null) {
                login = saved.login;
            }
        } else if (!ip.isEmpty()) {
            url = new Rtsp.Address(ip, port, "/", Login.NONE).text();
            if (!path.isEmpty()) {
                url = new Rtsp.Address(ip, port, path, Login.NONE).text();
            }
        }
        urlField = field(s(R.string.cam_hint_url), InputType.TYPE_TEXT_VARIATION_URI, url);
        userField = field(s(R.string.cam_hint_user), InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            login.user);
        passField = field(s(R.string.cam_hint_password), InputType.TYPE_TEXT_VARIATION_PASSWORD,
            login.password);

        LinearLayout notice = ui.line();
        notice.setBackground(ui.rounded(Ui.BRAND_TINT, 16));
        notice.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        notice.addView(ui.icon(R.drawable.ic_info, Ui.BRAND, 22));
        notice.addView(ui.label(s(R.string.cam_notice_setup), 14, Ui.TEXT, false), ui.rest(12));

        LinearLayout content = ui.column();
        content.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(24));
        // Ciò che si scrive qui resta sul telefono: niente gestore di password in rete
        content.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        content.addView(notice, ui.below(4));
        content.addView(fieldBlock(s(R.string.cam_label_url), urlField), ui.below(16));
        if (!path.isEmpty()) {
            content.addView(ui.label(s(R.string.cam_text_usual_path, vendor), 14, Ui.SOFT, false),
                ui.below(6));
        }
        content.addView(fieldBlock(s(R.string.cam_label_user), userField), ui.below(12));
        content.addView(fieldBlock(s(R.string.cam_label_password), passwordRow()), ui.below(12));
        passField.setContentDescription(s(R.string.cam_label_password));
        if (saved != null && saved.login == null) {
            passField.setError(s(R.string.cam_text_password_lost));
        }
        onvifBox = ui.column();
        content.addView(onvifBox, ui.below(16));
        tellOnvif("");
        content.addView(ui.primary(R.drawable.ic_camera, s(R.string.cam_label_save),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    saveAndWatch();
                }
            }), ui.below(10));
        if (saved != null) {
            addSavedActions(content);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(content, new FrameLayout.LayoutParams(MATCH, WRAP));
        LinearLayout screen = ui.column();
        screen.setBackgroundColor(Ui.PAGE);
        screen.addView(buildBar(s(R.string.cam_title_setup), Ui.TEXT, null), ui.below(0));
        screen.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1.0f));
        setContentView(screen);
    }

    /** Ciò che ha senso solo se la telecamera è già stata salvata. */
    private void addSavedActions(LinearLayout content) {
        if (canWatch()) {
            content.addView(ui.secondary(R.drawable.ic_external, s(R.string.cam_label_external),
                externalListener), ui.below(24));
        }
        content.addView(ui.button(R.drawable.ic_trash, s(R.string.cam_label_forget),
            Ui.ALERT_TINT, Ui.ALERT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    confirmForget();
                }
            }), ui.below(10));
    }

    private LinearLayout fieldBlock(String label, View field) {
        field.setContentDescription(label);
        LinearLayout box = ui.column();
        box.addView(ui.label(label, 14, Ui.SOFT, true));
        box.addView(field, ui.below(6));
        return box;
    }

    private EditText field(String hint, int variation, String value) {
        EditText view = new EditText(this);
        view.setHint(hint);
        view.setInputType(InputType.TYPE_CLASS_TEXT | variation);
        // La tastiera non deve imparare ciò che si scrive qui
        view.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        view.setTextColor(Ui.TEXT);
        view.setHintTextColor(Ui.SOFT);
        GradientDrawable box = ui.rounded(Ui.CARD, 14);
        box.setStroke(ui.dp(1), Ui.LINE);
        view.setBackground(box);
        view.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        view.setText(value);
        return view;
    }

    /** Le password delle telecamere sono lunghe e strane: si devono poter rileggere. */
    private LinearLayout passwordRow() {
        LinearLayout row = ui.line();
        row.addView(passField, ui.rest(0));
        passEye = new FrameLayout(this);
        row.addView(passEye, ui.beside(4));
        showPassword(false);
        return row;
    }

    private void showPassword(boolean shown) {
        passShown = shown;
        int type = InputType.TYPE_TEXT_VARIATION_PASSWORD;
        int drawable = R.drawable.ic_eye;
        String label = s(R.string.cam_label_show_password);
        if (shown) {
            type = InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
            drawable = R.drawable.ic_eye_off;
            label = s(R.string.cam_label_hide_password);
        }
        passField.setInputType(InputType.TYPE_CLASS_TEXT | type);
        passField.setSelection(text(passField).length());
        passEye.removeAllViews();
        passEye.addView(ui.iconButton(drawable, label, Ui.BRAND, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showPassword(!passShown);
            }
        }), new FrameLayout.LayoutParams(ui.dp(48), ui.dp(48)));
    }

    private void saveAndWatch() {
        String typed = text(urlField).trim();
        if (!typed.contains("://")) {
            typed = SCHEME + typed;
        }
        Rtsp.Address address = Rtsp.Address.parse(typed);
        if (address == null) {
            urlField.setError(s(R.string.cam_error_url));
            urlField.requestFocus();
            return;
        }
        // La password può contenere spazi: non la taglio
        Login login = new Login(text(userField).trim(), text(passField));
        if (!address.login.isEmpty()) {
            // Indirizzo incollato con le credenziali dentro: le tengo a parte, cifrate
            login = address.login;
        }
        Streams.save(this, deviceKey, new Streams.Config(address.text(), login, ip));
        lastProblem = null;
        InputMethodManager keyboard =
            (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        keyboard.hideSoftInputFromWindow(urlField.getWindowToken(), 0);
        showVideo();
    }

    private void confirmForget() {
        new AlertDialog.Builder(this)
            .setTitle(s(R.string.cam_title_forget))
            .setMessage(s(R.string.cam_text_forget))
            .setPositiveButton(s(R.string.cam_label_forget),
                new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface box, int which) {
                        Streams.forget(CameraActivity.this, deviceKey);
                        toast(s(R.string.cam_text_forgotten));
                        finish();
                    }
                })
            .setNegativeButton(s(R.string.action_cancel), null)
            .show();
    }

    // ---------------------------------------------------------------- ONVIF (aiuto facoltativo)

    /** Pulsante della ricerca e, sotto, come è andata. */
    private void tellOnvif(String text) {
        onvifBox.removeAllViews();
        String label = s(R.string.cam_label_onvif);
        if (onvifBusy) {
            label = s(R.string.cam_text_onvif_searching);
        }
        onvifBox.addView(ui.secondary(R.drawable.ic_search, label, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                searchAddress();
            }
        }), ui.below(0));
        if (!text.isEmpty()) {
            TextView answer = ui.label(text, 15, Ui.TEXT, false);
            answer.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            onvifBox.addView(answer, ui.below(8));
        }
    }

    private void searchAddress() {
        if (onvifBusy) {
            return;
        }
        final Link link = Inspector.wifiLink(this);
        if (link == null || ip.isEmpty()) {
            tellOnvif(s(R.string.cam_title_no_wifi));
            return;
        }
        final Login login = new Login(text(userField).trim(), text(passField));
        onvifSearch = onvifSearch + 1;
        final int number = onvifSearch;
        onvifBusy = true;
        tellOnvif("");
        new Thread(new Runnable() {
            @Override
            public void run() {
                List<Onvif.Stream> found = null;
                Onvif.Problem problem = Onvif.Problem.SILENT;
                try {
                    found = Onvif.find(link, ip, login);
                } catch (Onvif.Failure failure) {
                    problem = failure.problem;
                } catch (RuntimeException ignored) {
                    // Risposta imprevedibile di un apparecchio: vale come nessuna risposta
                }
                final List<Onvif.Stream> streams = found;
                final Onvif.Problem reason = problem;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (number != onvifSearch) {
                            return;
                        }
                        onvifBusy = false;
                        if (streams == null) {
                            tellOnvif(explain(reason));
                        } else {
                            offer(streams);
                        }
                    }
                });
            }
        }, "sentinella-onvif").start();
    }

    private String explain(Onvif.Problem problem) {
        switch (problem) {
            case PASSWORD_NEEDED:
                return s(R.string.cam_text_onvif_password_needed);
            case PASSWORD_WRONG:
                return s(R.string.cam_text_onvif_password_wrong);
            case NO_STREAM:
                return s(R.string.cam_text_onvif_no_stream);
            default:
                return s(R.string.cam_text_onvif_silent);
        }
    }

    /** Con un flusso solo lo scrivo nel campo; con più d'uno sceglie l'utente. */
    private void offer(final List<Onvif.Stream> streams) {
        tellOnvif("");
        if (streams.size() == 1) {
            accept(streams.get(0));
            return;
        }
        String[] names = new String[streams.size()];
        for (int index = 0; index < names.length; index++) {
            Onvif.Stream stream = streams.get(index);
            StringBuilder text = new StringBuilder();
            if (stream.width > 0) {
                text.append(stream.width).append('×').append(stream.height).append(" · ");
            }
            if (!stream.codec.isEmpty()) {
                text.append(stream.codec).append(" · ");
            }
            names[index] = text.append(stream.name).toString();
        }
        new AlertDialog.Builder(this)
            .setTitle(s(R.string.cam_title_onvif_choose))
            .setItems(names, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface box, int which) {
                    accept(streams.get(which));
                }
            })
            .setNegativeButton(s(R.string.action_cancel), null)
            .show();
    }

    private void accept(Onvif.Stream stream) {
        urlField.setText(stream.url);
        tellOnvif(s(R.string.cam_text_onvif_found));
    }

    // ---------------------------------------------------------------- video

    private void showVideo() {
        onvifSearch = onvifSearch + 1;
        onvifBusy = false;
        stopPlayer();
        watching = true;
        surfaceReady = false;
        paused = false;
        failed = false;
        soundAvailable = false;
        soundOn = false;
        panel = null;

        stage = new FrameLayout(this);
        stage.setBackgroundColor(Ui.NIGHT);
        surface = new VideoSurface(this);
        surface.getHolder().addCallback(surfaceListener);
        // Un tocco sul video mostra o nasconde i comandi
        ui.makeButton(surface, s(R.string.cam_label_controls), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showControls(topBar.getVisibility() != View.VISIBLE);
            }
        });
        stage.addView(surface, new FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER));
        waiting = new ProgressBar(this, null, android.R.attr.progressBarStyleLarge);
        waiting.setIndeterminateTintList(ColorStateList.valueOf(Ui.MINT));
        stage.addView(waiting, new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER));

        stateBox = ui.line();
        stateBox.setBackground(ui.rounded(VEIL, 16));
        stateBox.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
        stateBox.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams high = new FrameLayout.LayoutParams(WRAP, WRAP,
            Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        high.topMargin = ui.dp(BAR_DP + 12);
        stage.addView(stateBox, high);

        topBar = buildBar(name, Ui.NIGHT_TEXT, ui.iconButton(R.drawable.ic_edit,
            s(R.string.cam_label_edit), Ui.MINT, editListener));
        topBar.setBackgroundColor(VEIL);
        stage.addView(topBar, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP));
        bottomBar = ui.column();
        bottomBar.setBackgroundColor(VEIL);
        bottomBar.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(12));
        summary = ui.mono("", 13, Ui.NIGHT_SOFT);
        summary.setGravity(Gravity.CENTER);
        summary.setVisibility(View.GONE);
        bottomBar.addView(summary, ui.below(0));
        buttons = ui.line();
        buttons.setGravity(Gravity.CENTER);
        bottomBar.addView(buttons, ui.below(6));
        stage.addView(bottomBar, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM));

        fillButtons();
        tellState(s(R.string.cam_text_connecting), Ui.NIGHT_SOFT);
        setContentView(stage);
        applyFullScreen();
    }

    /** Lascia il video e rimette a posto ciò che valeva solo lì. */
    private void leaveVideo() {
        watching = false;
        fullAsked = false;
        stopPlayer();
        main.removeCallbacksAndMessages(null);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        paintSystemBars(Ui.PAGE, View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    }

    private final SurfaceHolder.Callback surfaceListener = new SurfaceHolder.Callback() {
        @Override
        public void surfaceCreated(SurfaceHolder holder) {
            if (holder == surface.getHolder()) {
                surfaceReady = true;
                startIfReady();
            }
        }

        @Override
        public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            // Il decodificatore si adatta da sé
        }

        @Override
        public void surfaceDestroyed(SurfaceHolder holder) {
            if (holder == surface.getHolder()) {
                surfaceReady = false;
                // Al ritorno da qui la superficie non esiste più: nessuno la deve toccare
                stopPlayer();
            }
        }
    };

    /** Parte appena c'è tutto. Dopo una pausa o un errore aspetta che lo chieda l'utente. */
    private void startIfReady() {
        if (!watching || !visible || !surfaceReady || player != null || paused || failed) {
            return;
        }
        Streams.Config config = Streams.get(this, deviceKey);
        if (config == null || config.login == null) {
            showSetup();
            return;
        }
        Rtsp.Address address = Rtsp.Address.parse(config.url);
        if (address == null) {
            showProblem(Rtsp.Problem.BAD_ADDRESS, "");
            return;
        }
        player = new CameraPlayer(this, address, config.login, new Listener());
        player.start(surface.getHolder().getSurface());
        player.setMuted(!soundOn);
        if (technical) {
            main.postDelayed(summaryJob, SUMMARY_MS);
        }
    }

    private void stopPlayer() {
        live = false;
        keepScreenOn(false);
        main.removeCallbacks(summaryJob);
        if (player != null) {
            CameraPlayer old = player;
            player = null;
            old.stop();
        }
    }

    /** Ciò che racconta il lettore, tradotto per chi guarda. */
    private class Listener implements CameraPlayer.Watcher {
        @Override
        public void onConnecting(boolean again) {
            live = false;
            waiting.setVisibility(View.VISIBLE);
            if (again) {
                tellState(s(R.string.cam_text_reconnecting), Ui.WARN_GLOW);
            } else {
                tellState(s(R.string.cam_text_connecting), Ui.NIGHT_SOFT);
            }
        }

        @Override
        public void onLive() {
            live = true;
            waiting.setVisibility(View.GONE);
            keepScreenOn(true);
            tellState(s(R.string.cam_text_live), Ui.MINT);
            hideControlsSoon();
        }

        @Override
        public void onFrozen() {
            live = false;
            tellState(s(R.string.cam_text_frozen), Ui.WARN_GLOW);
            showControls(true);
        }

        @Override
        public void onSize(int width, int height) {
            surface.setVideoSize(width, height);
        }

        @Override
        public void onAudio(boolean available) {
            soundAvailable = available;
            fillButtons();
        }

        @Override
        public void onMuted() {
            soundOn = false;
            fillButtons();
        }

        @Override
        public void onFailed(Rtsp.Problem problem, String detail) {
            showProblem(problem, detail);
        }
    }

    private void tellState(String text, int ink) {
        stateBox.removeAllViews();
        View dot = new View(this);
        dot.setBackground(ui.circle(ink));
        stateBox.addView(dot, new LinearLayout.LayoutParams(ui.dp(9), ui.dp(9)));
        stateBox.addView(ui.label(text, 14, Ui.NIGHT_TEXT, true), ui.beside(8));
        stateBox.setVisibility(View.VISIBLE);
    }

    private final Runnable summaryJob = new Runnable() {
        @Override
        public void run() {
            if (player != null) {
                String text = player.summary();
                summary.setText(text);
                int visibility = View.VISIBLE;
                if (text.isEmpty()) {
                    visibility = View.GONE;
                }
                summary.setVisibility(visibility);
                main.postDelayed(this, SUMMARY_MS);
            }
        }
    };

    // ---------------------------------------------------------------- comandi

    private void fillButtons() {
        buttons.removeAllViews();
        if (paused) {
            addButton(R.drawable.ic_play, R.string.cam_label_resume, R.string.cam_label_resume,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        resume();
                    }
                });
        } else {
            addButton(R.drawable.ic_pause, R.string.cam_label_pause, R.string.cam_label_pause,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        pause();
                    }
                });
        }
        if (soundAvailable && !paused) {
            int drawable = R.drawable.ic_volume_off;
            int name = R.string.cam_label_sound_on;
            if (soundOn) {
                drawable = R.drawable.ic_volume;
                name = R.string.cam_label_sound_off;
            }
            addButton(drawable, R.string.cam_label_sound, name, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    soundOn = !soundOn;
                    fillButtons();
                    if (player != null) {
                        player.setMuted(!soundOn);
                    }
                }
            });
        }
        int drawable = R.drawable.ic_fullscreen;
        int name = R.string.cam_label_full;
        if (isFullScreen()) {
            drawable = R.drawable.ic_fullscreen_exit;
            name = R.string.cam_label_full_exit;
        }
        addButton(drawable, 0, name, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                setFullScreen(!isFullScreen());
            }
        });
    }

    /** text 0: solo l'icona, il nome lo sente chi ascolta lo schermo. */
    private void addButton(int drawable, int text, int name, View.OnClickListener listener) {
        String shown = "";
        if (text != 0 && !ui.isCramped()) {
            shown = s(text);
        }
        LinearLayout button = ui.chipButton(drawable, shown, Ui.NIGHT_RAISED, Ui.NIGHT_TEXT,
            listener);
        button.setContentDescription(s(name));
        int gap = 10;
        if (buttons.getChildCount() == 0) {
            gap = 0;
        }
        buttons.addView(button, ui.beside(gap));
    }

    private void pause() {
        paused = true;
        stopPlayer();
        waiting.setVisibility(View.GONE);
        summary.setVisibility(View.GONE);
        tellState(s(R.string.cam_text_paused), Ui.WARN_GLOW);
        fillButtons();
        showControls(true);
    }

    private void resume() {
        paused = false;
        failed = false;
        lastProblem = null;
        hidePanel();
        fillButtons();
        tellState(s(R.string.cam_text_connecting), Ui.NIGHT_SOFT);
        startIfReady();
    }

    private void showControls(boolean shown) {
        main.removeCallbacks(hideJob);
        int visibility = View.GONE;
        if (shown) {
            visibility = View.VISIBLE;
        }
        topBar.setVisibility(visibility);
        bottomBar.setVisibility(visibility);
        if (shown) {
            hideControlsSoon();
        }
    }

    /** Solo a schermo intero, solo se il video va, e mai a chi usa lo schermo a voce. */
    private void hideControlsSoon() {
        main.removeCallbacks(hideJob);
        AccessibilityManager access =
            (AccessibilityManager) getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (isFullScreen() && live && !access.isTouchExplorationEnabled()) {
            main.postDelayed(hideJob, CONTROLS_MS);
        }
    }

    private final Runnable hideJob = new Runnable() {
        @Override
        public void run() {
            if (watching && live && isFullScreen()) {
                showControls(false);
            }
        }
    };

    /** Con il telefono di traverso il video occupa tutto lo schermo. */
    private boolean isFullScreen() {
        return getResources().getConfiguration().orientation
            == Configuration.ORIENTATION_LANDSCAPE;
    }

    private void setFullScreen(boolean full) {
        fullAsked = full;
        if (full) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);
        }
    }

    private void applyFullScreen() {
        int flags = 0;
        if (isFullScreen()) {
            flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        }
        paintSystemBars(Ui.NIGHT, flags);
        showControls(true);
    }

    // ---------------------------------------------------------------- problemi

    /** Spiega che cosa non va e che cosa si può fare. Da qui si riparte solo con un tocco. */
    private void showProblem(Rtsp.Problem problem, String detail) {
        failed = true;
        lastProblem = problem;
        lastDetail = detail;
        stopPlayer();
        waiting.setVisibility(View.GONE);
        stateBox.setVisibility(View.GONE);
        summary.setVisibility(View.GONE);
        hidePanel();

        LinearLayout box = ui.column();
        box.setGravity(Gravity.CENTER);
        // In alto resta la barra con Indietro e Modifica
        box.setPadding(ui.dp(24), ui.dp(BAR_DP + 16), ui.dp(24), ui.dp(24));
        box.addView(ui.badge(R.drawable.ic_camera, Ui.NIGHT_SOFT, Ui.NIGHT_RAISED, 88, ""));
        int[] texts = textsOf(problem);
        TextView heading = ui.label(s(texts[0]), 22, Ui.NIGHT_TEXT, true);
        heading.setGravity(Gravity.CENTER);
        heading.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        box.addView(heading, ui.below(18));
        TextView body = ui.label(s(texts[1], detail), 17, Ui.NIGHT_SOFT, false);
        body.setGravity(Gravity.CENTER);
        box.addView(body, ui.below(8));
        // Il formato non leggibile è già nella spiegazione
        if (technical && !detail.isEmpty() && problem != Rtsp.Problem.UNSUPPORTED) {
            TextView exact = ui.mono(detail, 13, Ui.NIGHT_SOFT);
            exact.setGravity(Gravity.CENTER);
            box.addView(exact, ui.below(8));
        }
        addRemedies(box, problem);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.NIGHT);
        scroll.addView(box, new FrameLayout.LayoutParams(MATCH, WRAP));
        panel = scroll;
        // Sopra il video ma sotto la barra, che deve restare toccabile
        stage.addView(panel, stage.indexOfChild(topBar),
            new FrameLayout.LayoutParams(MATCH, MATCH));
        showControls(true);
        bottomBar.setVisibility(View.GONE);
    }

    /** Per primo il rimedio più probabile. Una password rifiutata si corregge, non si ripete. */
    private void addRemedies(LinearLayout box, Rtsp.Problem problem) {
        boolean passing = problem == Rtsp.Problem.NO_WIFI || problem == Rtsp.Problem.SILENT
            || problem == Rtsp.Problem.BUSY || problem == Rtsp.Problem.LOST;
        boolean login = problem == Rtsp.Problem.PASSWORD_NEEDED
            || problem == Rtsp.Problem.PASSWORD_WRONG;
        View edit = ui.button(R.drawable.ic_edit, s(R.string.cam_label_edit), Ui.NIGHT_RAISED,
            Ui.NIGHT_TEXT, editListener);
        if (problem == Rtsp.Problem.UNSUPPORTED) {
            box.addView(ui.button(R.drawable.ic_external, s(R.string.cam_label_external), Ui.MINT,
                Ui.NIGHT, externalListener), ui.below(24));
            box.addView(edit, ui.below(10));
        } else if (passing) {
            box.addView(ui.button(R.drawable.ic_refresh, s(R.string.action_retry), Ui.MINT,
                Ui.NIGHT, retryListener), ui.below(24));
            box.addView(edit, ui.below(10));
        } else {
            box.addView(ui.button(R.drawable.ic_edit, s(R.string.cam_label_edit), Ui.MINT,
                Ui.NIGHT, editListener), ui.below(24));
            if (!login) {
                box.addView(ui.button(R.drawable.ic_refresh, s(R.string.action_retry),
                    Ui.NIGHT_RAISED, Ui.NIGHT_TEXT, retryListener), ui.below(10));
            }
        }
    }

    private void hidePanel() {
        if (panel != null) {
            stage.removeView(panel);
            panel = null;
        }
    }

    /** Titolo e spiegazione di un problema. */
    private static int[] textsOf(Rtsp.Problem problem) {
        switch (problem) {
            case NO_WIFI:
                return new int[] {R.string.cam_title_no_wifi, R.string.cam_text_no_wifi};
            case BAD_ADDRESS:
                return new int[] {R.string.cam_title_bad_address, R.string.cam_text_bad_address};
            case NOT_LOCAL:
                return new int[] {R.string.cam_title_not_local, R.string.cam_text_not_local};
            case SILENT:
                return new int[] {R.string.cam_title_silent, R.string.cam_text_silent};
            case REFUSED:
                return new int[] {R.string.cam_title_refused, R.string.cam_text_refused};
            case NOT_RTSP:
                return new int[] {R.string.cam_title_not_rtsp, R.string.cam_text_not_rtsp};
            case PASSWORD_NEEDED:
                return new int[] {R.string.cam_title_password_needed,
                    R.string.cam_text_password_needed};
            case PASSWORD_WRONG:
                return new int[] {R.string.cam_title_password_wrong,
                    R.string.cam_text_password_wrong};
            case FORBIDDEN:
                return new int[] {R.string.cam_title_forbidden, R.string.cam_text_forbidden};
            case WRONG_PATH:
                return new int[] {R.string.cam_title_wrong_path, R.string.cam_text_wrong_path};
            case BUSY:
                return new int[] {R.string.cam_title_busy, R.string.cam_text_busy};
            case UNSUPPORTED:
                return new int[] {R.string.cam_title_unsupported, R.string.cam_text_unsupported};
            case LOST:
                return new int[] {R.string.cam_title_lost, R.string.cam_text_lost};
            default:
                return new int[] {R.string.cam_title_no_video, R.string.cam_text_no_video};
        }
    }

    private final View.OnClickListener editListener = new View.OnClickListener() {
        @Override
        public void onClick(View view) {
            showSetup();
        }
    };

    private final View.OnClickListener retryListener = new View.OnClickListener() {
        @Override
        public void onClick(View view) {
            resume();
            showControls(true);
        }
    };

    // ---------------------------------------------------------------- altro lettore

    private final View.OnClickListener externalListener = new View.OnClickListener() {
        @Override
        public void onClick(View view) {
            askExternal();
        }
    };

    /** Un altro lettore ha bisogno delle credenziali: prima di dargliele lo dico. */
    private void askExternal() {
        final Streams.Config config = Streams.get(this, deviceKey);
        if (config == null || config.login == null) {
            return;
        }
        if (config.login.isEmpty()) {
            openExternal(config);
            return;
        }
        new AlertDialog.Builder(this)
            .setTitle(s(R.string.cam_title_external))
            .setMessage(s(R.string.cam_text_external))
            .setPositiveButton(s(R.string.cam_label_external_open),
                new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface box, int which) {
                        openExternal(config);
                    }
                })
            .setNegativeButton(s(R.string.action_cancel), null)
            .show();
    }

    private void openExternal(Streams.Config config) {
        Rtsp.Address address = Rtsp.Address.parse(config.url);
        if (address == null) {
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                Uri.parse(address.textWith(config.login))));
        } catch (RuntimeException error) {
            toast(s(R.string.cam_text_no_external));
        }
    }

    // ---------------------------------------------------------------- piccoli aiuti

    /** Superficie che tiene le proporzioni del video invece di stirarlo su tutto lo schermo. */
    private static class VideoSurface extends SurfaceView {
        private int videoWidth = 0;
        private int videoHeight = 0;

        VideoSurface(Context context) {
            super(context);
        }

        void setVideoSize(int width, int height) {
            videoWidth = width;
            videoHeight = height;
            requestLayout();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int height = MeasureSpec.getSize(heightMeasureSpec);
            if (videoWidth > 0 && videoHeight > 0) {
                if ((long) width * videoHeight > (long) height * videoWidth) {
                    width = (int) ((long) height * videoWidth / videoHeight);
                } else {
                    height = (int) ((long) width * videoHeight / videoWidth);
                }
            }
            setMeasuredDimension(width, height);
        }
    }

    private static String text(EditText field) {
        return String.valueOf(field.getText());
    }

    private static String orEmpty(String value) {
        if (value == null) {
            return "";
        }
        return value;
    }
}
