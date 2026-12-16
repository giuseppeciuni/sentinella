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
 * Schermata principale: la barra laterale, la barra in alto e la pagina corrente. Tiene il ciclo
 * di vita, la pila delle pagine, i permessi e i servizi comuni; ogni sezione disegna le sue
 * pagine nella sua classe. Le pagine sono fatte dal codice, senza file di layout: a ogni
 * cambiamento la pagina corrente viene ridisegnata per intero. Ogni pagina ha due aspetti,
 * semplice e tecnico.
 */
public class MainActivity extends Activity {

    // Le sezioni: in fondo alla pila c'è sempre una di queste
    static final String PAGE_HOME = "home";
    static final String PAGE_WIFI = "wifi";
    static final String PAGE_BLUETOOTH = "bluetooth";
    static final String PAGE_TRACKERS = "trackers";
    static final String PAGE_LOOK = "look";
    static final String PAGE_GUIDE = "guide";
    // Le pagine che si aprono da una sezione
    static final String PAGE_DETAIL = "detail";
    static final String PAGE_NAME = "name";
    static final String PAGE_LOCATE = "locate";
    static final String PAGE_ROOM = "room";
    static final String PAGE_GUARD = "guard";
    static final String PAGE_CHAPTER = "chapter";
    static final String PAGE_SETTINGS = "settings";
    /** Pagina da riaprire: la chiede una notifica (solo PAGE_WIFI) o un ritorno (PAGE_ROOM). */
    static final String EXTRA_PAGE = "page";

    private static final String KEY_ASKED_LOCATION = "asked_location";
    static final String KEY_TECHNICAL = "technical";
    private static final int REQUEST_LOCATION = 1;
    private static final int REQUEST_BACKGROUND = 2;
    private static final int REQUEST_LISTEN = 3;
    private static final int REQUEST_LENS = 4;
    private static final int WIDE_DP = 600;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<String> pages = new ArrayList<String>();
    private Ui ui;
    private DevicePages devicePages;
    private RoomPages roomPages;
    private HomePages homePages;
    private WifiPages wifiPages;
    private BluetoothPages bluetoothPages;
    private TrackerPages trackerPages;
    private LookPages lookPages;
    private GuidePages guidePages;
    private SettingsPages settingsPages;
    private LocatePages locatePages;
    private Signals signals;
    private Rows rows;
    private Overview overview = new Overview();
    private SideBar side;
    private LinearLayout shell;
    private LinearLayout bar;
    private ScrollView scroll;
    private LinearLayout root;
    private ProgressBar progressBar;
    private TextView progressText;
    private int progressPercent = 0;
    private String progressMessage = "";
    private int pendingMode = Inspector.MODE_FULL;
    private boolean technical = false;
    private boolean started = false;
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
            if (!PAGE_NAME.equals(page) && !PAGE_LOCATE.equals(page)) {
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
        roomPages = new RoomPages(this, ui);
        signals = new Signals(this);
        rows = new Rows(this, ui);
        homePages = new HomePages(this, ui);
        wifiPages = new WifiPages(this, ui, devicePages);
        bluetoothPages = new BluetoothPages(this, ui);
        trackerPages = new TrackerPages(this, ui);
        lookPages = new LookPages(this, ui);
        guidePages = new GuidePages(this, ui);
        settingsPages = new SettingsPages(this, ui);
        locatePages = new LocatePages(this, ui);
        beeper = new Beeper(this);
        buildShell();
        pages.add(PAGE_HOME);
        if (savedInstanceState == null) {
            addRequested(getIntent());
        } else if (PAGE_ROOM.equals(savedInstanceState.getString(EXTRA_PAGE))) {
            pages.set(0, PAGE_LOOK);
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
        if (intent != null && PAGE_WIFI.equals(intent.getStringExtra(EXTRA_PAGE))) {
            pages.set(0, PAGE_WIFI);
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
        locatePages.stopListening();
        signals.stop();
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
        if (side.isOpen()) {
            side.setOpen(false);
        } else if (PAGE_ROOM.equals(currentPage()) && roomPages.onBack()) {
            render();
        } else if (pages.size() > 1) {
            pages.remove(pages.size() - 1);
            render();
        } else if (section() != Section.CHECK) {
            goTo(Section.CHECK);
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
            locatePages.stopListening();
            signals.stop();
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
        shell = ui.line();
        side = new SideBar(this, ui);
        shell.addView(side.narrow(), new LinearLayout.LayoutParams(ui.dp(SideBar.NARROW_DP),
            MATCH));
        LinearLayout page = ui.column();
        bar = ui.line();
        bar.setPadding(ui.dp(14), ui.dp(6), ui.dp(6), ui.dp(2));
        page.addView(bar, ui.below(0));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root = ui.column();
        scroll.addView(root, new ViewGroup.LayoutParams(MATCH, WRAP));
        page.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1.0f));
        shell.addView(page, new LinearLayout.LayoutParams(0, MATCH, 1.0f));
        frame.addView(shell, new FrameLayout.LayoutParams(MATCH, MATCH));
        side.addOver(frame);
        setContentView(frame);
        applyMargins();
    }

    /** Sugli schermi larghi il contenuto resta in una colonna leggibile. */
    private void applyMargins() {
        int width = getResources().getConfiguration().screenWidthDp - SideBar.NARROW_DP;
        int margin = Math.max(14, (width - 680) / 2);
        root.setPadding(ui.dp(margin), ui.dp(4), ui.dp(margin), ui.dp(32));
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
        } else if (!side.hasRoom()) {
            bar.addView(ui.iconButton(R.drawable.ic_menu, getString(R.string.menu_open), ink,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        side.setOpen(true);
                    }
                }));
        }
        bar.addView(ui.lines(ui.label(titleOf(currentPage()), 24, ink, true), 1), ui.rest(2));
        int shade = Ui.SOFT;
        if (technical) {
            shade = Ui.BRAND;
        }
        if (night) {
            shade = Ui.NIGHT_SOFT;
        }
        bar.addView(ui.iconButton(R.drawable.ic_technical, getString(R.string.mode_technical),
            shade, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    setTechnical(!technical);
                }
            }));
        if (!PAGE_GUIDE.equals(currentPage()) && !PAGE_CHAPTER.equals(currentPage())) {
            bar.addView(ui.iconButton(R.drawable.ic_help, getString(R.string.bar_help), shade,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        openGuide(helpOf(currentPage()));
                    }
                }));
        }
    }

    /** Il capitolo della guida che spiega la pagina. */
    private Guide.Topic helpOf(String page) {
        if (PAGE_LOCATE.equals(page)) {
            return Guide.Topic.RADAR;
        }
        if (PAGE_GUARD.equals(page) || PAGE_SETTINGS.equals(page)) {
            return Guide.Topic.WATCH;
        }
        return Guide.of(section());
    }

    private String titleOf(String page) {
        if (PAGE_DETAIL.equals(page)) {
            return getString(R.string.page_detail);
        }
        if (PAGE_NAME.equals(page)) {
            return getString(R.string.name_title);
        }
        if (PAGE_LOCATE.equals(page)) {
            return getString(R.string.locate_action);
        }
        if (PAGE_ROOM.equals(page)) {
            return getString(R.string.room_title);
        }
        if (PAGE_GUARD.equals(page)) {
            return getString(R.string.menu_guard);
        }
        if (PAGE_SETTINGS.equals(page)) {
            return getString(R.string.menu_settings);
        }
        if (PAGE_CHAPTER.equals(page)) {
            return guidePages.chapterTitle();
        }
        return nameOf(section());
    }

    LinearLayout modeSwitch(boolean night) {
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

    /** Cambia sezione: la pila riparte da lì. */
    void goTo(Section section) {
        pages.clear();
        pages.add(pageOf(section));
        render();
        scroll.scrollTo(0, 0);
    }

    /** La sezione in cui ci si trova, anche dentro una sua pagina. */
    Section section() {
        for (Section section : Section.values()) {
            if (pageOf(section).equals(pages.get(0))) {
                return section;
            }
        }
        return Section.CHECK;
    }

    private static String pageOf(Section section) {
        switch (section) {
            case WIFI:
                return PAGE_WIFI;
            case BLUETOOTH:
                return PAGE_BLUETOOTH;
            case TRACKERS:
                return PAGE_TRACKERS;
            case ROOM:
                return PAGE_LOOK;
            case GUIDE:
                return PAGE_GUIDE;
            default:
                return PAGE_HOME;
        }
    }

    String nameOf(Section section) {
        switch (section) {
            case WIFI:
                return "Wi-Fi";
            case BLUETOOTH:
                return "Bluetooth";
            case TRACKERS:
                return getString(R.string.menu_trackers);
            case ROOM:
                return getString(R.string.side_room);
            case GUIDE:
                return getString(R.string.menu_guide);
            default:
                return getString(R.string.menu_check);
        }
    }

    /** L'ascolto dal vivo, comune a tutte le pagine. */
    Signals signals() {
        return signals;
    }

    /** Le righe degli elenchi, uguali in ogni sezione. */
    Rows rows() {
        return rows;
    }

    /** Che cosa c'è da guardare: si rifà a ogni render. */
    Overview overview() {
        return overview;
    }

    Beeper beeper() {
        return beeper;
    }

    void openDetail(String key) {
        devicePages.setDetail(key);
        open(PAGE_DETAIL);
    }

    /** «Localizza» una cosa trovata: segue il suo segnale, o la cerca per esclusione. */
    void openLocate(Verdict.Finding finding) {
        LocatePages.Target target = new LocatePages.Target();
        target.name = finding.name;
        target.symbol = finding.symbol;
        target.signal = finding.signal;
        target.device = finding.device;
        if (finding.device != null && target.signal.isEmpty()) {
            SameDevice.Match match = SameDevice.find(finding.device, signals.networks(),
                signals.devices());
            if (match != null) {
                target.signal = match.signal;
                target.guess = !match.sure;
            }
        }
        openLocate(target);
    }

    /** «Localizza» un punto del radar. */
    void openLocate(Radar.Blip blip) {
        if (blip.finding != null) {
            openLocate(blip.finding);
            return;
        }
        LocatePages.Target target = new LocatePages.Target();
        target.name = blip.label;
        target.symbol = blip.symbol;
        target.signal = blip.key;
        openLocate(target);
    }

    private void openLocate(LocatePages.Target target) {
        locatePages.setTarget(target);
        open(PAGE_LOCATE);
    }

    /** Apre un capitolo della guida. */
    void openGuide(Guide.Topic topic) {
        guidePages.setTopic(topic);
        open(PAGE_CHAPTER);
    }

    /** Apre nella guida che cosa fare con una cosa trovata. */
    void openSteps(Verdict.Finding finding) {
        guidePages.setFound(finding);
        open(PAGE_CHAPTER);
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
        boolean night = PAGE_LOCATE.equals(page);
        overview = Overview.of(this, ui.lang);
        paint(night);
        renderBar(night);
        side.render(!night);
        root.removeAllViews();
        progressBar = null;
        progressText = null;
        signals.setListener(null);
        // Prima l'ascolto, poi la pagina: chi si disegna deve già poter chiedere i segnali
        listen(page);
        if (PAGE_WIFI.equals(page)) {
            signals.setListener(wifiPages);
            wifiPages.render();
        } else if (PAGE_BLUETOOTH.equals(page)) {
            signals.setListener(bluetoothPages);
            bluetoothPages.render();
        } else if (PAGE_TRACKERS.equals(page)) {
            signals.setListener(trackerPages);
            trackerPages.render();
        } else if (PAGE_LOOK.equals(page)) {
            signals.setListener(lookPages);
            lookPages.render();
        } else if (PAGE_LOCATE.equals(page)) {
            signals.setListener(locatePages);
            locatePages.render();
        } else if (PAGE_GUIDE.equals(page)) {
            guidePages.renderIndex();
        } else if (PAGE_CHAPTER.equals(page)) {
            guidePages.renderChapter();
        } else if (PAGE_DETAIL.equals(page)) {
            devicePages.renderDetail();
        } else if (PAGE_NAME.equals(page)) {
            devicePages.renderName();
        } else if (PAGE_ROOM.equals(page)) {
            roomPages.render();
        } else if (PAGE_GUARD.equals(page)) {
            settingsPages.renderGuard();
        } else if (PAGE_SETTINGS.equals(page)) {
            settingsPages.renderSettings();
        } else {
            homePages.render();
        }
        if (started && PAGE_LOCATE.equals(page)) {
            locatePages.startListening();
        } else {
            locatePages.stopListening();
        }
    }

    /** Si ascolta solo dove i segnali si vedono: la ricerca Bluetooth consuma batteria. */
    private void listen(String page) {
        boolean live = PAGE_WIFI.equals(page) || PAGE_BLUETOOTH.equals(page)
            || PAGE_TRACKERS.equals(page) || PAGE_LOOK.equals(page) || PAGE_LOCATE.equals(page);
        if (started && live) {
            signals.start();
        } else {
            signals.stop();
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

    // ---------------------------------------------------------------- pezzi comuni

    void addHeroTitle(LinearLayout hero, int icon, int ink, int back, String title,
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

    LinearLayout.LayoutParams heroButton(int topDp) {
        LinearLayout.LayoutParams params = ui.below(topDp);
        params.leftMargin = ui.dp(20);
        params.rightMargin = ui.dp(20);
        return params;
    }

    LinearLayout.LayoutParams sized(int heightDp, int topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, ui.dp(heightDp));
        params.topMargin = ui.dp(topDp);
        return params;
    }

    void addProgressBar(LinearLayout box, int ink, int sideDp) {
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

    /** Pulsanti per sistemare ciò che impedisce un controllo completo. */
    void addFixes(Inspector.Outcome outcome) {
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

    Intent appSettings(String action) {
        Intent intent = new Intent(action);
        intent.setData(Uri.fromParts("package", getPackageName(), null));
        return intent;
    }

    void addFix(String text, String action, final Intent intent) {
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

    void launch(Intent intent) {
        try {
            startActivity(intent);
        } catch (RuntimeException error) {
            toast(getString(R.string.fix_open_phone_settings));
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

    void setGuard(boolean enabled) {
        GuardService.setEnabled(this, enabled);
        render();
    }

    void askBackground() {
        if (Build.VERSION.SDK_INT >= 29) {
            requestPermissions(new String[] {Manifest.permission.ACCESS_BACKGROUND_LOCATION},
                REQUEST_BACKGROUND);
            if (Build.VERSION.SDK_INT >= 30) {
                // Sulle versioni recenti la scelta si fa nelle impostazioni dell'app
                toast(getString(R.string.guard_background_hint));
            }
        }
    }

    /** Cambia lingua e ridisegna tutto: i testi già scritti vengono riscritti in quella nuova. */
    void setLanguage(String code) {
        if (code.equals(Locales.saved(this))) {
            return;
        }
        Locales.setLanguage(this, code);
        GuardService.onLanguageChanged(this);
        recreate();
    }

    void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
