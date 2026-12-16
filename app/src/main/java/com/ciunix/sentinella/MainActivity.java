package com.ciunix.sentinella;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Schermata principale: barra in alto, menu laterale, pagina iniziale, controllo continuo e
 * guida. Le pagine dei dispositivi stanno in DevicePages, quelle dei segnali in SignalPages.
 * Le pagine sono disegnate dal codice, senza file di layout: a ogni cambiamento la pagina
 * corrente viene ridisegnata per intero. Ogni pagina ha due aspetti, semplice e tecnico.
 */
public class MainActivity extends Activity {

    static final String PAGE_HOME = "home";
    static final String PAGE_DEVICES = "devices";
    static final String PAGE_DETAIL = "detail";
    static final String PAGE_NAME = "name";
    static final String PAGE_WAVES = "waves";
    static final String PAGE_FIND = "find";
    static final String PAGE_ROOM = "room";
    static final String PAGE_TRACKERS = "trackers";
    static final String PAGE_GUARD = "guard";
    static final String PAGE_GUIDE = "guide";
    static final String PAGE_SETTINGS = "settings";
    /** Pagina da riaprire: la chiede una notifica (solo PAGE_DEVICES) o un ritorno (PAGE_ROOM). */
    static final String EXTRA_PAGE = "page";

    /** Non è una pagina: nel menu apre la ricerca ottica, che è una schermata a parte. */
    private static final String PAGE_LENS = "lens";
    private static final String KEY_ASKED_LOCATION = "asked_location";
    static final String KEY_TECHNICAL = "technical";
    private static final int REQUEST_LOCATION = 1;
    private static final int REQUEST_BACKGROUND = 2;
    private static final int REQUEST_LISTEN = 3;
    private static final int REQUEST_LENS = 4;
    private static final int DRAWER_DP = 312;
    private static final int WIDE_DP = 600;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<String> pages = new ArrayList<String>();
    private Ui ui;
    private DevicePages devicePages;
    private SignalPages signalPages;
    private RoomPages roomPages;
    private LinearLayout shell;
    private LinearLayout bar;
    private ScrollView scroll;
    private LinearLayout root;
    private View scrim;
    private ScrollView drawer;
    private ProgressBar progressBar;
    private TextView progressText;
    private int progressPercent = 0;
    private String progressMessage = "";
    private int pendingMode = Inspector.MODE_FULL;
    private int guideTab = 0;
    private boolean technical = false;
    private boolean started = false;
    private boolean drawerOpen = false;
    private Beeper beeper;
    /** Vero dal tocco su un controllo alla sua fine: i giri del controllo continuo non suonano. */
    private boolean awaitingCheck = false;

    private final Inspector.Watcher watcher = new Inspector.Watcher() {
        @Override
        public void onProgress(int percent, String message) {
            progressPercent = percent;
            progressMessage = message;
            if (progressBar != null && progressText != null) {
                progressBar.setProgress(percent);
                progressText.setText(message);
            }
        }

        @Override
        public void onFinished(Inspector.Outcome outcome) {
            progressPercent = 0;
            progressMessage = "";
            if (outcome == null) {
                toast(getString(R.string.home_check_failed));
            }
            // Se c'è ancora un controllo in corso, questo era un giro automatico finito prima
            if (awaitingCheck && !Inspector.isRunning()) {
                awaitingCheck = false;
                // Solo se c'è qualcosa: il silenzio non deve sembrare un «tutto a posto»
                if (outcome != null && outcome.verdict.activeCount() > 0) {
                    beeper.found();
                }
            }
            // Non ridisegno dove l'utente sta scrivendo o seguendo un segnale
            String page = currentPage();
            if (!PAGE_NAME.equals(page) && !PAGE_WAVES.equals(page) && !PAGE_FIND.equals(page)) {
                render();
            }
        }
    };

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
        // Dopo un cambio di lingua l'ultimo esito va riscritto in quella nuova
        Inspector.relocalize(this);
        technical = Inspector.preferences(this).getBoolean(KEY_TECHNICAL, false);
        devicePages = new DevicePages(this, ui);
        signalPages = new SignalPages(this, ui);
        roomPages = new RoomPages(this, ui);
        beeper = new Beeper(this);
        buildShell();
        pages.add(PAGE_HOME);
        if (savedInstanceState == null) {
            addRequested(getIntent());
        } else if (PAGE_ROOM.equals(savedInstanceState.getString(EXTRA_PAGE))) {
            pages.add(PAGE_ROOM);
        }
        // Da Android 13 la creazione dei canali fa comparire la richiesta per le notifiche
        GuardService.createChannels(this);
        GuardService.startIfEnabled(this);
    }

    /**
     * Mentre è aperta la fotocamera Android può chiudere questa schermata per fare posto: chi
     * torna da lì ritrova il controllo guidato, e non la pagina iniziale.
     */
    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(EXTRA_PAGE, currentPage());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Arrivo da una notifica: torno alla pagina iniziale, o a quella che chiede
        pages.clear();
        pages.add(PAGE_HOME);
        addRequested(intent);
        if (started) {
            render();
            scroll.scrollTo(0, 0);
        }
    }

    /** L'intent può arrivare da qualunque app: si apre solo una pagina che non fa nulla da sé. */
    private void addRequested(Intent intent) {
        if (intent != null && PAGE_DEVICES.equals(intent.getStringExtra(EXTRA_PAGE))) {
            pages.add(PAGE_DEVICES);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        // Un controllo finito mentre l'app era nascosta non suona più tardi
        awaitingCheck = awaitingCheck && Inspector.isRunning();
        Inspector.setWatcher(watcher);
        render();
    }

    @Override
    protected void onStop() {
        started = false;
        Inspector.setWatcher(null);
        signalPages.stopListening();
        handler.removeCallbacksAndMessages(null);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        beeper.release();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyMargins();
        if (started && !PAGE_NAME.equals(currentPage())) {
            render();
        }
    }

    @Override
    public void onBackPressed() {
        if (drawerOpen) {
            setDrawer(false);
        } else if (PAGE_ROOM.equals(currentPage()) && roomPages.onBack()) {
            render();
        } else if (pages.size() > 1) {
            pages.remove(pages.size() - 1);
            render();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_LOCATION) {
            // Con o senza permesso il controllo parte: senza, dichiara ciò che non ha visto
            beginCheck(pendingMode);
        } else {
            // Se ora il permesso c'è, l'ascolto dei segnali va fatto ripartire da capo
            signalPages.stopListening();
            render();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_LENS) {
            List<String> photos = null;
            if (data != null) {
                photos = data.getStringArrayListExtra(LensActivity.RESULT_PHOTOS);
            }
            if (photos != null && !photos.isEmpty()) {
                roomPages.addPhotos(photos);
            }
        } else {
            roomPages.onResult(requestCode, resultCode, data);
        }
    }

    // ---------------------------------------------------------------- guscio

    private void buildShell() {
        FrameLayout frame = new FrameLayout(this);
        shell = ui.column();
        bar = ui.line();
        bar.setPadding(ui.dp(6), ui.dp(8), ui.dp(16), ui.dp(4));
        shell.addView(bar, ui.below(0));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root = ui.column();
        scroll.addView(root, new ViewGroup.LayoutParams(MATCH, WRAP));
        shell.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1.0f));
        frame.addView(shell, new FrameLayout.LayoutParams(MATCH, MATCH));

        scrim = new View(this);
        scrim.setBackgroundColor(0x99061815);
        scrim.setVisibility(View.GONE);
        ui.makeButton(scrim, getString(R.string.menu_close), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                setDrawer(false);
            }
        });
        frame.addView(scrim, new FrameLayout.LayoutParams(MATCH, MATCH));

        drawer = new ScrollView(this);
        drawer.setFillViewport(true);
        drawer.setBackgroundColor(Ui.CARD);
        drawer.setVisibility(View.GONE);
        // Chi tocca il menu non deve toccare ciò che c'è sotto
        drawer.setClickable(true);
        frame.addView(drawer, new FrameLayout.LayoutParams(ui.dp(DRAWER_DP), MATCH));
        setContentView(frame);
        applyMargins();
    }

    /** Sugli schermi larghi il contenuto resta in una colonna leggibile. */
    private void applyMargins() {
        int width = getResources().getConfiguration().screenWidthDp;
        int side = Math.max(16, (width - 680) / 2);
        root.setPadding(ui.dp(side), ui.dp(4), ui.dp(side), ui.dp(32));
    }

    private void renderBar(boolean night) {
        bar.removeAllViews();
        int ink = Ui.TEXT;
        if (night) {
            ink = Ui.NIGHT_TEXT;
        }
        if (pages.size() > 1) {
            bar.addView(ui.iconButton(R.drawable.ic_back, getString(R.string.action_back), ink,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        onBackPressed();
                    }
                }));
        } else {
            bar.addView(ui.iconButton(R.drawable.ic_menu, getString(R.string.menu_open), ink,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        setDrawer(true);
                    }
                }));
        }
        LinearLayout.LayoutParams params = ui.rest(20);
        bar.addView(modeSwitch(night), params);
    }

    private LinearLayout modeSwitch(boolean night) {
        int selected = 0;
        if (technical) {
            selected = 1;
        }
        return ui.segments(new int[] {R.drawable.ic_simple, R.drawable.ic_technical},
            new String[] {getString(R.string.mode_simple), getString(R.string.mode_technical)},
            selected, night, new Ui.Choice() {
                @Override
                public void onChosen(int index) {
                    setTechnical(index == 1);
                }
            });
    }

    private void setTechnical(boolean value) {
        if (technical != value) {
            technical = value;
            Inspector.preferences(this).edit().putBoolean(KEY_TECHNICAL, value).apply();
            render();
        }
    }

    /** Colora lo sfondo e la barra di stato: scuri solo dove si segue un segnale. */
    private void paint(boolean night) {
        int color = Ui.PAGE;
        int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (night) {
            color = Ui.NIGHT;
            flags = 0;
        }
        // Chi cammina seguendo un segnale guarda lo schermo senza toccarlo: non deve spegnersi
        if (night) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        shell.setBackgroundColor(color);
        getWindow().setStatusBarColor(color);
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    // ---------------------------------------------------------------- menu laterale

    private void setDrawer(boolean open) {
        if (drawerOpen == open) {
            return;
        }
        drawerOpen = open;
        float hidden = -ui.dp(DRAWER_DP);
        if (open) {
            renderDrawer();
            drawer.setVisibility(View.VISIBLE);
            drawer.setTranslationX(hidden);
            drawer.animate().translationX(0).setDuration(200).withEndAction(null).start();
            scrim.setVisibility(View.VISIBLE);
            scrim.setAlpha(0);
            scrim.animate().alpha(1).setDuration(200).withEndAction(null).start();
        } else {
            scrim.animate().alpha(0).setDuration(160).start();
            drawer.animate().translationX(hidden).setDuration(160).withEndAction(new Runnable() {
                @Override
                public void run() {
                    if (!drawerOpen) {
                        drawer.setVisibility(View.GONE);
                        scrim.setVisibility(View.GONE);
                    }
                }
            }).start();
        }
    }

    private void renderDrawer() {
        drawer.removeAllViews();
        LinearLayout list = ui.column();
        list.setPadding(ui.dp(12), ui.dp(24), ui.dp(12), ui.dp(16));
        LinearLayout head = ui.line();
        head.setPadding(ui.dp(8), 0, ui.dp(8), ui.dp(16));
        head.addView(ui.badge(R.drawable.ic_shield, Ui.WHITE, Ui.BRAND, 48, ""));
        LinearLayout names = ui.column();
        names.addView(ui.label(getString(R.string.app_name), 21, Ui.TEXT, true));
        Census.Net net = Inspector.shownNet(this);
        if (net != null) {
            names.addView(ui.lines(ui.label(net.name, 14, Ui.SOFT, false), 1));
        }
        head.addView(names, ui.rest(12));
        list.addView(head);
        String devices = "";
        if (net != null) {
            devices = String.valueOf(devicePages.countOnline(net));
        }
        String guard = getString(R.string.guard_off_short);
        if (GuardService.isEnabled(this)) {
            guard = getString(R.string.guard_on_short);
        }
        addDrawerItem(list, R.drawable.ic_scan, getString(R.string.menu_check), "", PAGE_HOME);
        addDrawerItem(list, R.drawable.ic_devices, getString(R.string.menu_devices), devices,
            PAGE_DEVICES);
        addDrawerItem(list, R.drawable.ic_waves, getString(R.string.menu_waves), "", PAGE_WAVES);
        addDrawerItem(list, R.drawable.ic_search, getString(R.string.menu_find), "", PAGE_FIND);
        addDrawerItem(list, R.drawable.ic_lens, getString(R.string.menu_lens), "", PAGE_LENS);
        addDrawerItem(list, R.drawable.ic_checklist, getString(R.string.menu_room), "",
            PAGE_ROOM);
        addDrawerItem(list, R.drawable.ic_tag, getString(R.string.menu_trackers), "",
            PAGE_TRACKERS);
        addDrawerItem(list, R.drawable.ic_guard, getString(R.string.menu_guard), guard,
            PAGE_GUARD);
        addDrawerItem(list, R.drawable.ic_guide, getString(R.string.menu_guide), "", PAGE_GUIDE);
        addDrawerItem(list, R.drawable.ic_gear, getString(R.string.menu_settings), "",
            PAGE_SETTINGS);
        list.addView(new View(this), new LinearLayout.LayoutParams(MATCH, 0, 1.0f));
        list.addView(modeSwitch(false), ui.below(16));
        drawer.addView(list, new ViewGroup.LayoutParams(MATCH, WRAP));
    }

    private void addDrawerItem(LinearLayout list, int icon, String name, String note,
                               final String page) {
        boolean current = page.equals(currentPage());
        int ink = Ui.TEXT;
        int back = Ui.CARD;
        if (current) {
            ink = Ui.BRAND;
            back = Ui.BRAND_TINT;
        }
        LinearLayout item = ui.line();
        item.setMinimumHeight(ui.dp(54));
        item.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6));
        item.setBackground(ui.pressable(ui.rounded(back, 16)));
        item.addView(ui.icon(icon, ink, 25));
        item.addView(ui.label(name, 17, ink, current), ui.rest(16));
        if (!note.isEmpty()) {
            item.addView(ui.label(note, 14, Ui.SOFT, false));
        }
        ui.makeButton(item, name, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                goTo(page);
            }
        });
        list.addView(item, ui.below(2));
    }

    // ---------------------------------------------------------------- navigazione

    String currentPage() {
        return pages.get(pages.size() - 1);
    }

    boolean isTechnical() {
        return technical;
    }

    LinearLayout root() {
        return root;
    }

    /** Colonne della griglia: di più sugli schermi larghi. */
    int columns(int narrow, int wide) {
        if (getResources().getConfiguration().screenWidthDp >= WIDE_DP) {
            return wide;
        }
        if (ui.isCramped()) {
            return Math.min(2, narrow);
        }
        return narrow;
    }

    void open(String page) {
        pages.add(page);
        render();
        scroll.scrollTo(0, 0);
    }

    /** Dal menu: la pagina scelta sta subito sopra quella iniziale. */
    private void goTo(String page) {
        setDrawer(false);
        if (PAGE_LENS.equals(page)) {
            openLens(false);
            return;
        }
        pages.clear();
        pages.add(PAGE_HOME);
        if (PAGE_FIND.equals(page)) {
            signalPages.chooseTarget();
        }
        if (PAGE_HOME.equals(page)) {
            render();
            scroll.scrollTo(0, 0);
        } else {
            open(page);
        }
    }

    void openDetail(String key) {
        devicePages.setDetail(key);
        open(PAGE_DETAIL);
    }

    /** Apre la ricerca a piedi di un segnale ("wifi:..." o "ble:..."). */
    void openFinder(String signal, String name, Symbol symbol) {
        signalPages.setTarget(signal, name, symbol);
        open(PAGE_FIND);
    }

    /**
     * Apre la ricerca ottica degli obiettivi; closeUp la apre già sulla lente d'ingrandimento,
     * per guardare da vicino e fotografare. Le foto finiscono nel controllo guidato.
     */
    void openLens(boolean closeUp) {
        startActivityForResult(LensActivity.intent(this, roomPages.photoFolder(), closeUp),
            REQUEST_LENS);
    }

    void render() {
        String page = currentPage();
        boolean night = PAGE_FIND.equals(page);
        paint(night);
        renderBar(night);
        if (drawerOpen) {
            renderDrawer();
        }
        root.removeAllViews();
        progressBar = null;
        progressText = null;
        if (PAGE_DEVICES.equals(page)) {
            devicePages.renderDevices();
        } else if (PAGE_DETAIL.equals(page)) {
            devicePages.renderDetail();
        } else if (PAGE_NAME.equals(page)) {
            devicePages.renderName();
        } else if (PAGE_WAVES.equals(page)) {
            signalPages.renderWaves();
        } else if (PAGE_FIND.equals(page)) {
            signalPages.renderFinder();
        } else if (PAGE_ROOM.equals(page)) {
            roomPages.render();
        } else if (PAGE_TRACKERS.equals(page)) {
            signalPages.renderTrackers();
        } else if (PAGE_GUARD.equals(page)) {
            renderGuard();
        } else if (PAGE_GUIDE.equals(page)) {
            renderGuide();
        } else if (PAGE_SETTINGS.equals(page)) {
            renderSettings();
        } else {
            renderHome();
        }
        if (started && (PAGE_WAVES.equals(page) || PAGE_FIND.equals(page))) {
            signalPages.startListening();
        } else {
            signalPages.stopListening();
        }
    }

    // ---------------------------------------------------------------- avvio dei controlli

    void startCheck(int mode) {
        pendingMode = mode;
        if (Inspector.hasLocationPermission(this)) {
            beginCheck(mode);
            return;
        }
        boolean asked = Inspector.preferences(this).getBoolean(KEY_ASKED_LOCATION, false);
        if (asked && !shouldShowRequestPermissionRationale(
                Manifest.permission.ACCESS_FINE_LOCATION)) {
            // Android non mostrerà più la richiesta: procedo con ciò che è permesso
            beginCheck(mode);
            return;
        }
        new AlertDialog.Builder(this)
            .setTitle(getString(R.string.perm_title))
            .setMessage(getString(R.string.perm_location_why))
            .setPositiveButton(getString(R.string.action_continue),
            new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    askLocation();
                }
            })
            .setNegativeButton(getString(R.string.action_not_now),
            new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    beginCheck(pendingMode);
                }
            })
            .show();
    }

    private void askLocation() {
        Inspector.preferences(this).edit().putBoolean(KEY_ASKED_LOCATION, true).apply();
        requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION},
            REQUEST_LOCATION);
    }

    private void beginCheck(int mode) {
        if (Inspector.startCheck(this, mode)) {
            awaitingCheck = true;
        } else {
            toast(getString(R.string.home_already_running));
        }
        render();
    }

    // ---------------------------------------------------------------- pagina iniziale

    private void renderHome() {
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        addHero(outcome);
        if (outcome != null) {
            addFixes(outcome);
        }
        if (technical) {
            addTechnicalHome(outcome);
        } else {
            devicePages.addHomeGrid(outcome);
        }
        if (outcome != null) {
            addGaps(outcome.verdict);
        }
        addTiles();
        root.addView(ui.label(getString(R.string.home_stays_local), 14,
            Ui.SOFT, false), ui.below(20));
    }

    /** Pannello scuro in cima: l'esito, le onde di ciò che c'è intorno, il pulsante. */
    private void addHero(Inspector.Outcome outcome) {
        LinearLayout hero = ui.night();
        hero.setPadding(0, ui.dp(20), 0, ui.dp(18));
        if (Inspector.isRunning()) {
            fillRunning(hero);
        } else if (outcome == null) {
            fillInvitation(hero);
        } else {
            fillOutcome(hero, outcome);
        }
        root.addView(hero, ui.below(4));
    }

    private void addHeroTitle(LinearLayout hero, int icon, int ink, int back, String title,
                              String text) {
        LinearLayout line = ui.line();
        line.setPadding(ui.dp(20), 0, ui.dp(20), 0);
        line.addView(ui.badge(icon, ink, back, 56, ""));
        line.addView(ui.label(title, 22, Ui.NIGHT_TEXT, true), ui.rest(14));
        hero.addView(line);
        if (!text.isEmpty()) {
            TextView detail = ui.label(text, 15, Ui.NIGHT_SOFT, false);
            detail.setPadding(ui.dp(20), 0, ui.dp(20), 0);
            hero.addView(detail, ui.below(10));
        }
    }

    private LinearLayout.LayoutParams heroButton(int topDp) {
        LinearLayout.LayoutParams params = ui.below(topDp);
        params.leftMargin = ui.dp(20);
        params.rightMargin = ui.dp(20);
        return params;
    }

    private void fillRunning(LinearLayout hero) {
        addHeroTitle(hero, R.drawable.ic_scan, Ui.MINT, Ui.NIGHT_RAISED,
            getString(R.string.home_checking),
            getString(R.string.home_checking_text));
        WaveView waves = new WaveView(this, ui);
        waves.setBusy(true);
        hero.addView(waves, sized(130, 12));
        addProgressBar(hero, Ui.NIGHT_TEXT, 20);
        hero.addView(ui.button(R.drawable.ic_close, getString(R.string.action_stop),
            Ui.NIGHT_RAISED, Ui.NIGHT_TEXT,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Inspector.cancel();
                }
            }), heroButton(14));
    }

    private LinearLayout.LayoutParams sized(int heightDp, int topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, ui.dp(heightDp));
        params.topMargin = ui.dp(topDp);
        return params;
    }

    private void addProgressBar(LinearLayout box, int ink, int sideDp) {
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(progressPercent);
        int color = Ui.BRAND;
        if (ink == Ui.NIGHT_TEXT) {
            color = Ui.MINT;
        }
        progressBar.setProgressTintList(ColorStateList.valueOf(color));
        LinearLayout.LayoutParams params = sized(20, 10);
        params.leftMargin = ui.dp(sideDp);
        params.rightMargin = ui.dp(sideDp);
        box.addView(progressBar, params);
        progressText = ui.label(progressMessage, 15, ink, false);
        progressText.setPadding(ui.dp(sideDp), 0, ui.dp(sideDp), 0);
        box.addView(progressText, ui.below(2));
    }

    /** Avanzamento da mostrare nelle altre pagine. */
    void addProgress() {
        LinearLayout box = ui.card();
        box.addView(ui.label(getString(R.string.home_checking), 17, Ui.TEXT, true));
        addProgressBar(box, Ui.SOFT, 0);
        box.addView(ui.button(R.drawable.ic_close, getString(R.string.action_stop), Ui.ALERT_TINT,
            Ui.ALERT,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Inspector.cancel();
                }
            }), ui.below(12));
        root.addView(box, ui.below(12));
    }

    /** Prima del primo controllo: un solo grande pulsante tondo. */
    private void fillInvitation(LinearLayout hero) {
        TextView title = ui.label(getString(R.string.home_invite_title), 25, Ui.NIGHT_TEXT, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(ui.dp(20), ui.dp(6), ui.dp(20), 0);
        hero.addView(title, ui.below(0));
        TextView text = ui.label(getString(R.string.home_invite_text), 16, Ui.NIGHT_SOFT, false);
        text.setGravity(Gravity.CENTER);
        text.setPadding(ui.dp(24), 0, ui.dp(24), 0);
        hero.addView(text, ui.below(8));
        LinearLayout disc = ui.column();
        disc.setGravity(Gravity.CENTER);
        disc.setBackground(ui.pressable(ui.circle(Ui.MINT)));
        disc.addView(ui.icon(R.drawable.ic_scan, Ui.NIGHT, 72));
        TextView label = ui.label(getString(R.string.home_check), 19, Ui.NIGHT, true);
        label.setGravity(Gravity.CENTER);
        disc.addView(label, ui.below(4));
        ui.makeButton(disc, getString(R.string.home_check_room), checkListener());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ui.dp(172), ui.dp(172));
        params.topMargin = ui.dp(22);
        params.bottomMargin = ui.dp(14);
        params.gravity = Gravity.CENTER_HORIZONTAL;
        hero.addView(disc, params);
    }

    private View.OnClickListener checkListener() {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                startCheck(Inspector.MODE_FULL);
            }
        };
    }

    private void fillOutcome(LinearLayout hero, Inspector.Outcome outcome) {
        Verdict verdict = outcome.verdict;
        int icon = R.drawable.ic_shield;
        int ink = Ui.MINT;
        int back = Ui.NIGHT_RAISED;
        if (verdict.level == Verdict.Level.ALERT) {
            icon = R.drawable.ic_alert;
            ink = Ui.ALERT_GLOW;
            back = 0xFF4A1A17;
        } else if (verdict.level == Verdict.Level.WARN) {
            icon = R.drawable.ic_search;
            ink = Ui.WARN_GLOW;
            back = 0xFF46310F;
        } else if (verdict.level == Verdict.Level.INCOMPLETE) {
            icon = R.drawable.ic_eye_off;
        }
        String text = verdict.brief;
        if (technical) {
            text = verdict.summary;
        }
        long now = System.currentTimeMillis();
        text = text + "\n" + getString(R.string.home_checked_at,
            Times.moment(outcome.time, now, ZoneId.systemDefault(), ui.lang));
        addHeroTitle(hero, icon, ink, back, verdict.headline, text);
        List<Waves.Wave> waves = skyline(outcome);
        if (!waves.isEmpty()) {
            WaveView view = new WaveView(this, ui);
            view.showSide(waves, true);
            view.setBackground(ui.pressable(ui.rounded(0x00FFFFFF, 0)));
            view.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View clicked) {
                    open(PAGE_WAVES);
                }
            });
            hero.addView(view, sized(170, 8));
            LinearLayout caption = ui.line();
            caption.setPadding(ui.dp(20), 0, ui.dp(20), 0);
            caption.addView(ui.icon(R.drawable.ic_waves, Ui.NIGHT_SOFT, 20));
            caption.addView(ui.label(getString(R.string.home_wave_caption), 14, Ui.NIGHT_SOFT,
                false), ui.rest(8));
            hero.addView(caption, ui.below(10));
        }
        hero.addView(ui.button(R.drawable.ic_scan, getString(R.string.home_check_again), Ui.MINT,
            Ui.NIGHT,
            checkListener()), heroButton(14));
    }

    /** Le onde più importanti dell'ultimo controllo: prima le sospette, poi le più vicine. */
    private List<Waves.Wave> skyline(Inspector.Outcome outcome) {
        List<Waves.Wave> waves = new ArrayList<Waves.Wave>();
        if (outcome.input.networks != null) {
            for (RadioRules.WifiNet net : outcome.input.networks) {
                waves.add(Waves.of(net, ui.lang));
            }
        }
        if (outcome.input.bluetooth != null) {
            for (RadioRules.BleDevice device : outcome.input.bluetooth) {
                waves.add(Waves.of(device, ui.lang));
            }
        }
        Waves.sort(waves);
        return new ArrayList<Waves.Wave>(waves.subList(0, Math.min(6, waves.size())));
    }

    /** Pulsanti per sistemare ciò che impedisce un controllo completo. */
    private void addFixes(Inspector.Outcome outcome) {
        if (outcome.permissionMissing && !Inspector.hasLocationPermission(this)) {
            addFix(getString(R.string.fix_no_permission), getString(R.string.fix_open_app_settings),
                appSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS));
        }
        if (outcome.locationOff && !Inspector.isLocationOn(this)) {
            addFix(getString(R.string.fix_location_off), getString(R.string.fix_turn_on_location),
                new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        }
        if (outcome.bluetoothOff && !Inspector.isBluetoothOn(this)) {
            addFix(getString(R.string.fix_bluetooth_off),
                getString(R.string.fix_turn_on_bluetooth),
                new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        }
        if (!outcome.wifiConnected) {
            addFix(getString(R.string.fix_no_wifi),
                getString(R.string.fix_choose_wifi), new Intent(Settings.ACTION_WIFI_SETTINGS));
        }
    }

    /** Ciò che manca per ascoltare i segnali dal vivo, con il pulsante per rimediare. */
    void addListeningFixes() {
        if (!Inspector.hasLocationPermission(this)) {
            addFix(getString(R.string.fix_listen_permission), getString(R.string.action_allow),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        askToListen();
                    }
                });
        } else if (!Inspector.isLocationOn(this)) {
            addFix(getString(R.string.fix_listen_location_off),
                getString(R.string.fix_turn_on_location),
                new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        }
        if (!Inspector.isBluetoothOn(this)) {
            addFix(getString(R.string.fix_listen_bluetooth_off),
                getString(R.string.fix_turn_on_bluetooth),
                new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        }
    }

    private void askToListen() {
        boolean asked = Inspector.preferences(this).getBoolean(KEY_ASKED_LOCATION, false);
        if (asked && !shouldShowRequestPermissionRationale(
                Manifest.permission.ACCESS_FINE_LOCATION)) {
            // Android non mostrerà più la richiesta: resta solo la pagina delle impostazioni
            launch(appSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS));
            return;
        }
        Inspector.preferences(this).edit().putBoolean(KEY_ASKED_LOCATION, true).apply();
        requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION},
            REQUEST_LISTEN);
    }

    private Intent appSettings(String action) {
        Intent intent = new Intent(action);
        intent.setData(Uri.fromParts("package", getPackageName(), null));
        return intent;
    }

    private void addFix(String text, String action, final Intent intent) {
        addFix(text, action, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                launch(intent);
            }
        });
    }

    private void addFix(String text, String action, View.OnClickListener listener) {
        LinearLayout box = ui.card();
        LinearLayout line = ui.line();
        line.addView(ui.badge(R.drawable.ic_info, Ui.WARN, Ui.WARN_TINT, 44, ""));
        line.addView(ui.label(text, 16, Ui.TEXT, false), ui.rest(12));
        box.addView(line);
        box.addView(ui.secondary(0, action, listener), ui.below(12));
        root.addView(box, ui.below(12));
    }

    private void launch(Intent intent) {
        try {
            startActivity(intent);
        } catch (RuntimeException error) {
            toast(getString(R.string.fix_open_phone_settings));
        }
    }

    private void addTechnicalHome(Inspector.Outcome outcome) {
        if (outcome == null) {
            return;
        }
        if (outcome.input.scan != null) {
            NetworkScanner.Result scan = outcome.input.scan;
            addHeading(getString(R.string.home_network));
            LinearLayout box = ui.card();
            addFact(box, getString(R.string.home_fact_name), outcome.input.networkName);
            addFact(box, "Router", scan.gatewayIp + "\n" + scan.gatewayMac);
            addFact(box, getString(R.string.home_fact_this_phone), scan.localIp);
            addFact(box, getString(R.string.home_fact_checked), String.valueOf(scan.scannedHosts));
            addFact(box, getString(R.string.home_fact_devices),
                String.valueOf(outcome.verdict.deviceCount));
            addFact(box, getString(R.string.home_fact_wifi),
                String.valueOf(outcome.verdict.networkCount));
            addFact(box, "Bluetooth", String.valueOf(outcome.verdict.bluetoothCount));
            root.addView(box, ui.below(8));
        }
        boolean first = true;
        for (Verdict.Finding finding : outcome.verdict.findings) {
            if (finding.isActive()) {
                if (first) {
                    addHeading(getString(R.string.home_to_look_at));
                    first = false;
                }
                devicePages.addRow(finding, null, null);
            }
        }
    }

    /** Riga di una tabella: nome a sinistra, valore a destra. */
    void addFact(LinearLayout box, String name, String value) {
        LinearLayout line = ui.line();
        line.setGravity(Gravity.TOP);
        line.addView(ui.label(name, 15, Ui.SOFT, false), ui.rest(0));
        TextView text = ui.mono(value.trim(), 14, Ui.TEXT);
        text.setGravity(Gravity.END);
        text.setTextIsSelectable(true);
        line.addView(text, ui.rest(12));
        box.addView(line, ui.below(6));
    }

    void addHeading(String text) {
        root.addView(ui.label(text, 16, Ui.SOFT, true), ui.below(22));
    }

    private void addGaps(Verdict verdict) {
        if (verdict.gaps.isEmpty()) {
            return;
        }
        LinearLayout box = ui.card();
        LinearLayout line = ui.line();
        line.addView(ui.badge(R.drawable.ic_eye_off, Ui.NEUTRAL, Ui.NEUTRAL_TINT, 44, ""));
        line.addView(ui.label(getString(R.string.home_gaps), 16, Ui.TEXT, true),
            ui.rest(12));
        box.addView(line);
        for (String gap : verdict.gaps) {
            box.addView(ui.label(gap, 15, Ui.SOFT, false), ui.below(10));
        }
        root.addView(box, ui.below(16));
    }

    private void addTiles() {
        String guard = getString(R.string.guard_off);
        if (GuardService.isEnabled(this)) {
            guard = getString(R.string.guard_on);
        }
        LinearLayout[] tiles = {
            tile(R.drawable.ic_lens, getString(R.string.menu_lens),
                getString(R.string.home_tile_lens), PAGE_LENS),
            tile(R.drawable.ic_checklist, getString(R.string.menu_room),
                getString(R.string.home_tile_room), PAGE_ROOM),
            tile(R.drawable.ic_search, getString(R.string.menu_find),
                getString(R.string.home_tile_find),
                PAGE_FIND),
            tile(R.drawable.ic_tag, getString(R.string.menu_trackers),
                getString(R.string.home_tile_trackers), PAGE_TRACKERS),
            tile(R.drawable.ic_guard, getString(R.string.menu_guard), guard, PAGE_GUARD),
            tile(R.drawable.ic_guide, getString(R.string.menu_guide),
                getString(R.string.home_tile_guide), PAGE_GUIDE)
        };
        addHeading(getString(R.string.home_tools));
        addGrid(tiles, columns(2, 3));
    }

    /** Dispone riquadri in righe di pari altezza. */
    void addGrid(LinearLayout[] tiles, int perRow) {
        for (int start = 0; start < tiles.length; start = start + perRow) {
            LinearLayout line = ui.line();
            for (int index = 0; index < perRow; index++) {
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, MATCH, 1.0f);
                if (index > 0) {
                    params.leftMargin = ui.dp(10);
                }
                if (start + index < tiles.length) {
                    line.addView(tiles[start + index], params);
                } else {
                    line.addView(new View(this), params);
                }
            }
            root.addView(line, ui.below(10));
        }
    }

    private LinearLayout tile(int icon, String title, String text, final String page) {
        LinearLayout box = ui.card();
        box.setBackground(ui.pressable(ui.rounded(Ui.CARD, 22)));
        box.addView(ui.badge(icon, Ui.BRAND, Ui.BRAND_TINT, 48, ""));
        box.addView(ui.label(title, 17, Ui.TEXT, true), ui.below(12));
        box.addView(ui.label(text, 14, Ui.SOFT, false), ui.below(2));
        ui.makeButton(box, title + ". " + text, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (PAGE_LENS.equals(page)) {
                    openLens(false);
                    return;
                }
                if (PAGE_FIND.equals(page)) {
                    signalPages.chooseTarget();
                }
                open(page);
            }
        });
        return box;
    }

    void addTitle(String title, String text) {
        root.addView(ui.label(title, 27, Ui.TEXT, true), ui.below(4));
        if (!text.isEmpty()) {
            root.addView(ui.label(text, 16, Ui.SOFT, false), ui.below(4));
        }
    }

    // ---------------------------------------------------------------- passi da fare

    /** Elenco di passi con il loro disegno. */
    void addSteps(LinearLayout box, List<Advice.Step> steps, int ink) {
        for (int index = 0; index < steps.size(); index++) {
            Advice.Step step = steps.get(index);
            LinearLayout line = ui.line();
            line.setGravity(Gravity.TOP);
            line.addView(ui.badge(Ui.drawableOf(step.sign), ink, Ui.tintOf(ink), 46, ""));
            LinearLayout texts = ui.column();
            texts.addView(ui.label(step.title, 17, Ui.TEXT, true));
            texts.addView(ui.label(step.text, 15, Ui.SOFT, false), ui.below(2));
            line.addView(texts, ui.rest(12));
            int gap = 16;
            if (index == 0) {
                gap = 0;
            }
            box.addView(line, ui.below(gap));
        }
    }

    // ---------------------------------------------------------------- controllo continuo

    private void renderGuard() {
        addTitle(getString(R.string.menu_guard), "");
        final boolean enabled = GuardService.isEnabled(this);
        LinearLayout hero = ui.night();
        hero.setPadding(0, ui.dp(20), 0, ui.dp(18));
        String state = getString(R.string.guard_off);
        String action = getString(R.string.guard_activate);
        int ink = Ui.NIGHT_SOFT;
        if (enabled) {
            state = getString(R.string.guard_on);
            action = getString(R.string.guard_deactivate);
            ink = Ui.MINT;
        }
        addHeroTitle(hero, R.drawable.ic_guard, ink, Ui.NIGHT_RAISED, state,
            getString(R.string.guard_explain));
        hero.addView(ui.button(R.drawable.ic_power, action, Ui.MINT, Ui.NIGHT,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    setGuard(!enabled);
                }
            }), heroButton(16));
        root.addView(hero, ui.below(10));
        root.addView(ui.label(getString(R.string.guard_fills_history), 16, Ui.TEXT, false),
            ui.below(14));

        addHeading(getString(R.string.guard_when_heading));
        int selected = 0;
        if (GuardService.isTellingNew(this)) {
            selected = 1;
        }
        root.addView(ui.segments(new int[] {R.drawable.ic_shield, R.drawable.ic_devices},
            new String[] {getString(R.string.guard_when_suspicious),
                getString(R.string.guard_when_new)},
            selected, false,
            new Ui.Choice() {
                @Override
                public void onChosen(int index) {
                    GuardService.setTellingNew(MainActivity.this, index == 1);
                    render();
                }
            }), ui.below(8));
        root.addView(ui.label(getString(R.string.guard_when_explain), 15, Ui.SOFT, false),
            ui.below(8));
        if (!enabled) {
            // La scelta si può fare anche a controllo spento, ma va detto che da sola non basta
            root.addView(ui.label(getString(R.string.guard_when_needs_on), 15, Ui.TEXT, true),
                ui.below(6));
        }

        NotificationManager manager =
            (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (!manager.areNotificationsEnabled()) {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            addFix(getString(R.string.guard_notifications_off),
                getString(R.string.guard_turn_on_notifications), intent);
        }
        if (!Inspector.hasLocationPermission(this)) {
            addFix(getString(R.string.guard_no_permission),
                getString(R.string.fix_open_app_settings),
                appSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS));
        } else if (!Inspector.hasBackgroundPermission(this)) {
            addBackgroundRequest();
        }
        root.addView(ui.label(getString(R.string.guard_fixed_notification), 15, Ui.SOFT,
            false), ui.below(16));
        root.addView(ui.label(getString(R.string.guard_usual_rule), 15, Ui.SOFT, false),
            ui.below(8));
    }

    void setGuard(boolean enabled) {
        GuardService.setEnabled(this, enabled);
        render();
    }

    private void addBackgroundRequest() {
        LinearLayout box = ui.card();
        box.addView(ui.label(getString(R.string.guard_background_why), 16, Ui.TEXT, false));
        box.addView(ui.secondary(0, getString(R.string.guard_allow_always),
            new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                askBackground();
            }
        }), ui.below(12));
        root.addView(box, ui.below(12));
    }

    private void askBackground() {
        if (Build.VERSION.SDK_INT >= 29) {
            requestPermissions(new String[] {Manifest.permission.ACCESS_BACKGROUND_LOCATION},
                REQUEST_BACKGROUND);
            if (Build.VERSION.SDK_INT >= 30) {
                // Sulle versioni recenti la scelta si fa nelle impostazioni dell'app
                toast(getString(R.string.guard_background_hint));
            }
        }
    }

    // ---------------------------------------------------------------- guida

    private void renderGuide() {
        addTitle(getString(R.string.menu_guide), "");
        root.addView(ui.segments(new int[] {R.drawable.ic_torch, R.drawable.ic_eye_off},
            new String[] {getString(R.string.guide_tab_look), getString(R.string.guide_tab_limits)},
            guideTab, false,
            new Ui.Choice() {
                @Override
                public void onChosen(int index) {
                    guideTab = index;
                    render();
                }
            }), ui.below(10));
        LinearLayout box = ui.card();
        if (guideTab == 0) {
            root.addView(ui.label(getString(R.string.guide_look_intro), 16, Ui.SOFT, false),
                ui.below(12));
            root.addView(ui.primary(R.drawable.ic_lens, getString(R.string.menu_lens),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        openLens(false);
                    }
                }), ui.below(12));
            root.addView(ui.secondary(R.drawable.ic_checklist, getString(R.string.menu_room),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        open(PAGE_ROOM);
                    }
                }), ui.below(8));
            addSteps(box, Advice.lookAround(ui.lang), Ui.BRAND);
        } else {
            root.addView(ui.label(getString(R.string.guide_limits_intro), 16, Ui.SOFT, false),
                ui.below(12));
            addSteps(box, Advice.blindSpots(ui.lang), Ui.NEUTRAL);
        }
        root.addView(box, ui.below(12));
    }

    // ---------------------------------------------------------------- impostazioni

    private void renderSettings() {
        addTitle(getString(R.string.menu_settings), "");
        addHeading(getString(R.string.settings_language));
        final String[] codes = new String[Locales.CHOICES.length];
        String[] names = new String[Locales.CHOICES.length];
        int selected = 0;
        String saved = Locales.saved(this);
        for (int index = 0; index < Locales.CHOICES.length; index++) {
            codes[index] = Locales.CHOICES[index][0];
            names[index] = Locales.CHOICES[index][1];
            if (codes[index].isEmpty()) {
                names[index] = getString(R.string.settings_language_system);
            }
            if (codes[index].equals(saved)) {
                selected = index;
            }
        }
        root.addView(ui.segments(null, names, selected, false, new Ui.Choice() {
            @Override
            public void onChosen(int index) {
                setLanguage(codes[index]);
            }
        }), ui.below(8));
        root.addView(ui.label(getString(R.string.settings_language_note), 15, Ui.SOFT, false),
            ui.below(10));
        addHeading(getString(R.string.settings_display));
        root.addView(modeSwitch(false), ui.below(8));
        root.addView(ui.label(getString(R.string.settings_display_note), 15, Ui.SOFT, false),
            ui.below(10));
        addSoundSettings();
    }

    private void addSoundSettings() {
        addHeading(getString(R.string.settings_sounds));
        int selected = 1;
        if (Beeper.isOn(this)) {
            selected = 0;
        }
        root.addView(ui.segments(new int[] {R.drawable.ic_volume, R.drawable.ic_volume_off},
            new String[] {getString(R.string.settings_sounds_on),
                getString(R.string.settings_sounds_off)},
            selected, false,
            new Ui.Choice() {
                @Override
                public void onChosen(int index) {
                    Beeper.setOn(MainActivity.this, index == 0);
                    if (index == 0 && Beeper.isPhoneSilent(MainActivity.this)) {
                        toast(getString(R.string.sounds_phone_silent));
                    } else {
                        // Chi li accende sente subito come suonano; spenti, questo tace da sé
                        beeper.found();
                    }
                    render();
                }
            }), ui.below(8));
        root.addView(ui.label(getString(R.string.settings_sounds_note), 15, Ui.SOFT, false),
            ui.below(10));
        root.addView(ui.label(getString(R.string.settings_sounds_notifications), 15, Ui.SOFT,
            false), ui.below(10));
        final Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        root.addView(ui.secondary(0, getString(R.string.settings_open_notifications),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    launch(intent);
                }
            }), ui.below(10));
    }

    /** Cambia lingua e ridisegna tutto: i testi già scritti vengono riscritti in quella nuova. */
    private void setLanguage(String code) {
        if (code.equals(Locales.saved(this))) {
            return;
        }
        Locales.setLanguage(this, code);
        GuardService.onLanguageChanged(this);
        recreate();
    }

    /** Apre la guida sulla ricerca a vista. */
    void openLookAround() {
        guideTab = 0;
        open(PAGE_GUIDE);
    }

    void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
