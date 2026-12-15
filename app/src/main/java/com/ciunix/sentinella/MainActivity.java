package com.ciunix.sentinella;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Unica schermata dell'app. Le pagine sono disegnate dal codice, senza file di layout:
 * a ogni cambiamento la pagina corrente viene ridisegnata per intero.
 */
public class MainActivity extends Activity {

    private static final String PAGE_HOME = "home";
    private static final String PAGE_DETAIL = "detail";
    private static final String PAGE_DEVICES = "devices";
    private static final String PAGE_WIFI = "wifi";
    private static final String PAGE_TRACKERS = "trackers";
    private static final String PAGE_GUIDE = "guide";
    private static final String PAGE_LIMITS = "limits";
    private static final String PAGE_GUARD = "guard";

    private static final String KEY_ASKED_LOCATION = "asked_location";
    private static final int REQUEST_LOCATION = 1;
    private static final int REQUEST_BACKGROUND = 2;

    private static final int COLOR_PAGE = 0xFFEAF1EF;
    private static final int COLOR_CARD = 0xFFFFFFFF;
    private static final int COLOR_TEXT = 0xFF14201D;
    private static final int COLOR_SOFT = 0xFF465651;
    private static final int COLOR_BRAND = 0xFF0F5C50;
    private static final int COLOR_ALERT = 0xFFB3261E;
    private static final int COLOR_WARN = 0xFF8F5200;
    private static final int COLOR_NEUTRAL = 0xFF44525E;
    private static final int COLOR_WHITE = 0xFFFFFFFF;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<String> pages = new ArrayList<String>();
    private ScrollView scroll;
    private LinearLayout root;
    private ProgressBar progressBar;
    private TextView progressText;
    private String detailKey = "";
    private boolean detailsOpen = false;
    private int pendingMode = Inspector.MODE_FULL;
    private boolean started = false;

    private final Inspector.Watcher watcher = new Inspector.Watcher() {
        @Override
        public void onProgress(int percent, String message) {
            if (progressBar != null && progressText != null) {
                progressBar.setProgress(percent);
                progressText.setText(message);
            }
        }

        @Override
        public void onFinished(Inspector.Outcome outcome) {
            if (outcome == null) {
                toast("Il controllo non è riuscito. Riprova.");
            }
            render();
        }
    };

    private final Runnable refreshWifi = new Runnable() {
        @Override
        public void run() {
            if (started && PAGE_WIFI.equals(currentPage())) {
                render();
            }
        }
    };

    // ---------------------------------------------------------------- ciclo di vita

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(COLOR_PAGE);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int side = dp(16);
        root.setPadding(side, dp(12), side, dp(32));
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        pages.add(PAGE_HOME);
        // Da Android 13 la creazione dei canali fa comparire la richiesta per le notifiche
        GuardService.createChannels(this);
        GuardService.startIfEnabled(this);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Arrivo da una notifica: torno alla pagina principale
        pages.clear();
        pages.add(PAGE_HOME);
        if (started) {
            render();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        Inspector.setWatcher(watcher);
        render();
    }

    @Override
    protected void onStop() {
        started = false;
        Inspector.setWatcher(null);
        handler.removeCallbacks(refreshWifi);
        super.onStop();
    }

    @Override
    public void onBackPressed() {
        if (pages.size() > 1) {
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
            render();
        }
    }

    // ---------------------------------------------------------------- navigazione

    private String currentPage() {
        return pages.get(pages.size() - 1);
    }

    private void open(String page) {
        pages.add(page);
        render();
        scroll.scrollTo(0, 0);
    }

    private void openDetail(String key) {
        detailKey = key;
        detailsOpen = false;
        open(PAGE_DETAIL);
    }

    private void render() {
        root.removeAllViews();
        progressBar = null;
        progressText = null;
        String page = currentPage();
        if (PAGE_DETAIL.equals(page)) {
            renderDetail();
        } else if (PAGE_DEVICES.equals(page)) {
            renderDevices();
        } else if (PAGE_WIFI.equals(page)) {
            renderWifi();
        } else if (PAGE_TRACKERS.equals(page)) {
            renderTrackers();
        } else if (PAGE_GUIDE.equals(page)) {
            renderList("Controllo a vista", "Gli apparecchi spenti o che registrano su scheda "
                + "non si vedono in rete: si trovano solo guardando. Bastano cinque minuti.",
                Verdict.GUIDE, true);
        } else if (PAGE_LIMITS.equals(page)) {
            renderList("Che cosa non posso vedere", "Sentinella non può dire che un posto è "
                + "sicuro. Può solo dire che cosa ha trovato. Ecco i suoi limiti.",
                Verdict.LIMITS, false);
        } else if (PAGE_GUARD.equals(page)) {
            renderGuard();
        } else {
            renderHome();
        }
    }

    // ---------------------------------------------------------------- avvio dei controlli

    private void startCheck(int mode) {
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
            .setTitle("Serve un permesso")
            .setMessage("Per leggere le reti Wi-Fi nei paraggi e cercare i tracker Bluetooth, "
                + "Android richiede il permesso «Posizione». Sentinella non registra e non "
                + "invia a nessuno dove ti trovi: tutto resta sul telefono.")
            .setPositiveButton("Continua", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    askLocation();
                }
            })
            .setNegativeButton("Non ora", new DialogInterface.OnClickListener() {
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
        if (!Inspector.startCheck(this, mode)) {
            toast("C'è già un controllo in corso");
        }
        render();
    }

    // ---------------------------------------------------------------- pagina principale

    private void renderHome() {
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        root.addView(label("Sentinella", 18, COLOR_BRAND, true), spaced(0));

        if (outcome == null) {
            root.addView(verdictCard(COLOR_BRAND, "Controlla questo posto",
                "Cerco telecamere, microfoni, tracker e altri apparecchi che possono "
                + "violare la tua riservatezza, sulla rete Wi-Fi e nei paraggi.", ""), spaced(8));
        } else {
            Verdict verdict = outcome.verdict;
            String when = "Controllo delle " + new SimpleDateFormat("HH:mm", Locale.ITALY)
                .format(new Date(outcome.time));
            if (outcome.wifiConnected) {
                when = when + " · rete " + outcome.input.networkName;
            }
            root.addView(verdictCard(levelColor(verdict.level), verdict.headline,
                verdict.summary, when), spaced(8));
        }

        if (Inspector.isRunning()) {
            addProgress();
        } else {
            String text = "Controlla adesso";
            if (outcome != null) {
                text = "Controlla di nuovo";
            }
            root.addView(button(text, COLOR_BRAND, COLOR_WHITE, 64, 20,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        startCheck(Inspector.MODE_FULL);
                    }
                }), spaced(12));
        }

        if (outcome != null) {
            addFixes(outcome);
            addActiveFindings(outcome.verdict);
            addGaps(outcome.verdict);
        }

        root.addView(label("Altro", 16, COLOR_SOFT, true), spaced(20));
        String devices = "Dispositivi in rete";
        String networks = "Reti Wi-Fi nei paraggi";
        String trackers = "Tracker e Bluetooth";
        if (outcome != null) {
            if (outcome.input.scan != null) {
                devices = devices + " (" + outcome.verdict.deviceCount + ")";
            }
            if (outcome.input.networks != null) {
                networks = networks + " (" + outcome.verdict.networkCount + ")";
            }
            if (outcome.input.bluetooth != null) {
                trackers = trackers + " (" + outcome.verdict.bluetoothCount + ")";
            }
        }
        addMenu(devices, "Tutto ciò che è collegato, anche se non identificato", PAGE_DEVICES);
        addMenu(networks, "Nome, segnale e protezione; le sospette in cima", PAGE_WIFI);
        addMenu(trackers, "AirTag, SmartTag, Tile e simili; ti stanno seguendo?", PAGE_TRACKERS);
        addMenu("Controllo a vista della stanza", "Come cercare ciò che in rete non si vede",
            PAGE_GUIDE);
        String guard = "Protezione automatica: spenta";
        if (GuardService.isEnabled(this)) {
            guard = "Protezione automatica: attiva";
        }
        addMenu(guard, "Controlla da sola ogni rete a cui ti colleghi", PAGE_GUARD);
        addMenu("Che cosa non posso vedere", "I limiti, detti chiaramente", PAGE_LIMITS);
        root.addView(label("Tutto resta sul telefono: nessun dato viene inviato fuori dalla "
            + "rete locale.", 14, COLOR_SOFT, false), spaced(16));
    }

    private void addProgress() {
        LinearLayout box = card();
        progressText = label("Sto controllando…", 17, COLOR_TEXT, true);
        box.addView(progressText);
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgressTintList(ColorStateList.valueOf(COLOR_BRAND));
        box.addView(progressBar, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(24)));
        box.addView(label("Può volerci circa un minuto. Puoi lasciare aperta l'app.",
            15, COLOR_SOFT, false));
        box.addView(button("Interrompi", COLOR_CARD, COLOR_ALERT, 48, 16,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Inspector.cancel();
                }
            }), spaced(8));
        root.addView(box, spaced(12));
    }

    /** Pulsanti per sistemare ciò che impedisce un controllo completo. */
    private void addFixes(Inspector.Outcome outcome) {
        if (outcome.permissionMissing && !Inspector.hasLocationPermission(this)) {
            addFix("Senza il permesso «Posizione» non posso leggere le reti Wi-Fi nei paraggi "
                + "né cercare i tracker.", "Apri le impostazioni dell'app",
                appSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS));
        }
        if (outcome.locationOff && !Inspector.isLocationOn(this)) {
            addFix("La posizione del telefono è spenta: Android non mi lascia vedere reti "
                + "Wi-Fi e tracker.", "Accendi la posizione",
                new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        }
        if (outcome.bluetoothOff && !Inspector.isBluetoothOn(this)) {
            addFix("Il Bluetooth è spento: non posso cercare i tracker.",
                "Accendi il Bluetooth", new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        }
        if (!outcome.wifiConnected) {
            addFix("Non sei collegato a un Wi-Fi: non posso vedere i dispositivi in rete.",
                "Scegli una rete Wi-Fi", new Intent(Settings.ACTION_WIFI_SETTINGS));
        }
    }

    private Intent appSettings(String action) {
        Intent intent = new Intent(action);
        intent.setData(Uri.fromParts("package", getPackageName(), null));
        return intent;
    }

    private void addFix(String text, String action, final Intent intent) {
        LinearLayout box = card();
        box.addView(label(text, 16, COLOR_TEXT, false));
        box.addView(button(action, COLOR_CARD, COLOR_BRAND, 48, 16,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    launch(intent);
                }
            }), spaced(8));
        root.addView(box, spaced(12));
    }

    private void launch(Intent intent) {
        try {
            startActivity(intent);
        } catch (RuntimeException error) {
            toast("Apri le impostazioni del telefono");
        }
    }

    private void addActiveFindings(Verdict verdict) {
        boolean first = true;
        for (Verdict.Finding finding : verdict.findings) {
            if (!finding.isActive()) {
                continue;
            }
            if (first) {
                root.addView(label("Da guardare", 16, COLOR_SOFT, true), spaced(20));
                first = false;
            }
            addFindingRow(finding);
        }
    }

    private void addGaps(Verdict verdict) {
        if (verdict.gaps.isEmpty()) {
            return;
        }
        LinearLayout box = card();
        box.addView(label("Che cosa non ho potuto controllare", 16, COLOR_TEXT, true));
        for (String gap : verdict.gaps) {
            box.addView(label("• " + gap, 15, COLOR_SOFT, false), spaced(6));
        }
        root.addView(box, spaced(16));
    }

    private void addMenu(String title, String subtitle, final String page) {
        root.addView(row(COLOR_BRAND, title, subtitle, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                open(page);
            }
        }), spaced(8));
    }

    private void addFindingRow(final Verdict.Finding finding) {
        int color = COLOR_NEUTRAL;
        if (finding.isActive()) {
            color = levelColor(finding.level);
        }
        root.addView(row(color, finding.title, finding.subtitle, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                openDetail(finding.key);
            }
        }), spaced(8));
    }

    // ---------------------------------------------------------------- dettaglio

    private Verdict.Finding findFinding(String key) {
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome == null) {
            return null;
        }
        for (Verdict.Finding finding : outcome.verdict.findings) {
            if (finding.key.equals(key)) {
                return finding;
            }
        }
        return null;
    }

    private void renderDetail() {
        addBack();
        final Verdict.Finding finding = findFinding(detailKey);
        if (finding == null) {
            root.addView(label("Questa voce non c'è più nell'ultimo controllo.", 17,
                COLOR_TEXT, false), spaced(16));
            return;
        }
        boolean flagged = finding.level == Verdict.Level.ALERT
            || finding.level == Verdict.Level.WARN;
        String badge = "In elenco";
        int color = COLOR_NEUTRAL;
        if (finding.trusted) {
            badge = "Segnato come tuo";
        } else if (finding.level == Verdict.Level.ALERT) {
            badge = "Sospetto";
            color = COLOR_ALERT;
        } else if (finding.level == Verdict.Level.WARN) {
            badge = "Da verificare";
            color = COLOR_WARN;
        } else if (!finding.identified) {
            badge = "Non identificato";
        }
        root.addView(verdictCard(color, finding.title, finding.subtitle, badge), spaced(8));

        if (!finding.what.isEmpty()) {
            LinearLayout box = card();
            box.addView(label("Che cos'è", 16, COLOR_SOFT, true));
            box.addView(label(finding.what, 17, COLOR_TEXT, false), spaced(4));
            root.addView(box, spaced(12));
        }
        if (!finding.advice.isEmpty()) {
            LinearLayout box = card();
            box.addView(label("Che cosa fare", 16, COLOR_SOFT, true));
            box.addView(label(finding.advice, 17, COLOR_TEXT, false), spaced(4));
            root.addView(box, spaced(12));
        }
        if (flagged) {
            addTrustButton(finding);
            root.addView(button("Apri la guida al controllo a vista", COLOR_CARD, COLOR_BRAND,
                52, 16, new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        open(PAGE_GUIDE);
                    }
                }), spaced(8));
        }

        if (detailsOpen) {
            LinearLayout box = card();
            box.addView(label("Dettagli tecnici", 16, COLOR_SOFT, true));
            for (String detail : finding.details) {
                TextView line = label("• " + detail, 15, COLOR_TEXT, false);
                line.setTextIsSelectable(true);
                box.addView(line, spaced(6));
            }
            root.addView(box, spaced(12));
        } else if (!finding.details.isEmpty()) {
            root.addView(button("Mostra i dettagli tecnici", COLOR_PAGE, COLOR_SOFT, 48, 16,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        detailsOpen = true;
                        render();
                    }
                }), spaced(8));
        }
    }

    private void addTrustButton(final Verdict.Finding finding) {
        boolean ownable = finding.source == Verdict.Source.DEVICE
            || finding.source == Verdict.Source.BLUETOOTH || finding.key.startsWith("wifi:");
        String text = "È normale, non segnalarlo più";
        if (ownable) {
            text = "È mio, non segnalarlo più";
        }
        if (finding.trusted) {
            text = "Ho cambiato idea: torna a segnalarlo";
        }
        final boolean newValue = !finding.trusted;
        root.addView(button(text, COLOR_BRAND, COLOR_WHITE, 56, 17,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Inspector.setTrusted(MainActivity.this, finding.key, newValue);
                    if (newValue) {
                        toast("Fatto: non verrà più segnalato");
                    } else {
                        toast("Fatto: tornerà a essere segnalato");
                    }
                    render();
                }
            }), spaced(16));
        if (finding.source == Verdict.Source.BLUETOOTH && !finding.trusted) {
            root.addView(label("I tracker cambiano indirizzo: dopo un giorno circa potrei "
                + "non riconoscerlo più come tuo.", 14, COLOR_SOFT, false), spaced(4));
        }
    }

    // ---------------------------------------------------------------- dispositivi

    private void renderDevices() {
        addBack();
        root.addView(label("Dispositivi in rete", 24, COLOR_TEXT, true), spaced(8));
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome == null || outcome.input.scan == null) {
            root.addView(label("Collegati a un Wi-Fi e tocca «Controlla adesso» nella pagina "
                + "principale: qui comparirà tutto ciò che è collegato alla rete.", 17,
                COLOR_TEXT, false), spaced(12));
            return;
        }
        root.addView(label("Rete " + outcome.input.networkName + ". Tocca una voce per capire "
            + "che cos'è.", 16, COLOR_SOFT, false), spaced(4));
        addDeviceGroup(outcome.verdict, "Da guardare", 0);
        addDeviceGroup(outcome.verdict, "Non identificati", 1);
        addDeviceGroup(outcome.verdict, "Riconosciuti", 2);
        addDeviceGroup(outcome.verdict, "Segnati come tuoi", 3);
        addGaps(outcome.verdict);
    }

    /** Gruppi: 0 da guardare, 1 non identificati, 2 riconosciuti, 3 segnati come propri. */
    private static int deviceGroup(Verdict.Finding finding) {
        if (finding.isActive()) {
            return 0;
        }
        if (finding.trusted && finding.level != Verdict.Level.CLEAR) {
            return 3;
        }
        if (!finding.identified) {
            return 1;
        }
        return 2;
    }

    private void addDeviceGroup(Verdict verdict, String title, int group) {
        List<Verdict.Finding> items = new ArrayList<Verdict.Finding>();
        for (Verdict.Finding finding : verdict.findings) {
            boolean network = finding.source == Verdict.Source.DEVICE
                || finding.source == Verdict.Source.NETWORK;
            if (network && deviceGroup(finding) == group) {
                items.add(finding);
            }
        }
        if (items.isEmpty()) {
            return;
        }
        root.addView(label(title + " (" + items.size() + ")", 16, COLOR_SOFT, true), spaced(20));
        if (group == 1) {
            root.addView(label("Non hanno dichiarato che cosa sono. Di solito sono telefoni e "
                + "computer, ma non identificato non vuol dire innocuo.", 15, COLOR_SOFT, false),
                spaced(4));
        }
        for (Verdict.Finding finding : items) {
            addFindingRow(finding);
        }
    }

    // ---------------------------------------------------------------- Wi-Fi

    private void renderWifi() {
        addBack();
        root.addView(label("Reti Wi-Fi nei paraggi", 24, COLOR_TEXT, true), spaced(8));
        List<RadioRules.WifiNet> networks = Inspector.readNetworks(this);
        if (networks == null) {
            root.addView(label("Android non mi lascia leggere le reti: servono il permesso "
                + "«Posizione» e la posizione del telefono accesa.", 17, COLOR_TEXT, false),
                spaced(12));
            root.addView(button("Consenti e controlla", COLOR_BRAND, COLOR_WHITE, 56, 17,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        // Torno alla pagina principale, dove si vede l'avanzamento
                        pages.clear();
                        pages.add(PAGE_HOME);
                        startCheck(Inspector.MODE_FULL);
                    }
                }), spaced(12));
            return;
        }
        root.addView(button("Aggiorna l'elenco", COLOR_BRAND, COLOR_WHITE, 52, 17,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Inspector.requestWifiScan(MainActivity.this);
                    toast("Aggiorno tra qualche secondo");
                    handler.removeCallbacks(refreshWifi);
                    handler.postDelayed(refreshWifi, 5000);
                }
            }), spaced(12));
        root.addView(label("Le reti sospette sono in cima. Una telecamera nascosta può creare "
            + "una rete propria: più il segnale è forte, più è vicina.", 15, COLOR_SOFT, false),
            spaced(8));
        if (networks.isEmpty()) {
            root.addView(label("Nessuna rete visibile in questo momento.", 17, COLOR_TEXT,
                false), spaced(12));
        }
        for (RadioRules.WifiNet net : networks) {
            addNetwork(net);
        }
    }

    private void addNetwork(RadioRules.WifiNet net) {
        LinearLayout box = card();
        String name = Verdict.wifiName(net);
        if (net.connected) {
            name = name + " · collegata";
        }
        box.addView(label(name, 18, COLOR_TEXT, true));
        if (net.cameraReason != null) {
            box.addView(label("Sospetta: sembra creata da una telecamera. " + net.cameraReason
                + ".", 16, COLOR_ALERT, true), spaced(4));
        }
        if (net.twinReason != null) {
            box.addView(label("Sospetta: " + net.twinReason + ".", 16, COLOR_ALERT, true),
                spaced(4));
        }
        box.addView(label("Segnale: " + RadioRules.nearness(net.rssi) + " (" + net.rssi
            + " dBm)", 15, COLOR_SOFT, false), spaced(4));
        box.addView(label("Protezione: " + RadioRules.security(net.capabilities), 15,
            COLOR_SOFT, false));
        box.addView(label("Banda " + RadioRules.band(net.frequency) + ", canale "
            + RadioRules.channel(net.frequency) + " · " + net.bssid, 15, COLOR_SOFT, false));
        root.addView(box, spaced(8));
    }

    // ---------------------------------------------------------------- tracker

    private void renderTrackers() {
        addBack();
        root.addView(label("Tracker e Bluetooth", 24, COLOR_TEXT, true), spaced(8));
        if (Inspector.isRunning()) {
            addProgress();
        } else {
            root.addView(button("Cerca tracker adesso", COLOR_BRAND, COLOR_WHITE, 56, 18,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        startCheck(Inspector.MODE_TRACKERS);
                    }
                }), spaced(12));
        }
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome != null && outcome.input.bluetooth != null) {
            addTrackerList(outcome);
        } else if (outcome != null) {
            root.addView(label("Nell'ultimo controllo non ho potuto usare il Bluetooth: "
                + "servono Bluetooth acceso, posizione accesa e permesso «Posizione».", 16,
                COLOR_TEXT, false), spaced(12));
        } else {
            root.addView(label("Cerco AirTag, SmartTag, Tile, Chipolo, Pebblebee e gli altri "
                + "tracker che si annunciano via Bluetooth, entro qualche metro da te.", 16,
                COLOR_TEXT, false), spaced(12));
        }

        LinearLayout box = card();
        box.addView(label("Capire se un tracker ti segue", 17, COLOR_TEXT, true));
        box.addView(label("Fai una ricerca qui. Poi spostati davvero (un altro edificio, "
            + "qualche centinaio di metri) e ripetila dopo almeno dieci minuti. Se ritrovo lo "
            + "stesso tracker nei due posti, ti avviso.", 16, COLOR_TEXT, false), spaced(4));
        box.addView(label("Riconosco i posti dalle reti Wi-Fi visibili. Se intorno non ce ne "
            + "sono, per esempio in auto, dimmelo tu quando ti sei spostato.", 16, COLOR_TEXT,
            false), spaced(6));
        box.addView(button("Sono in un altro posto", COLOR_CARD, COLOR_BRAND, 52, 16,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Inspector.markMoved(MainActivity.this);
                    toast("Segnato. Ora tocca «Cerca tracker adesso»");
                }
            }), spaced(8));
        box.addView(label("Limite: i tracker cambiano indirizzo, circa ogni 15 minuti se il "
            + "proprietario è vicino e circa ogni 24 ore se è lontano. Posso quindi "
            + "riconoscere nel tempo solo quelli lontani dal proprietario, che sono anche "
            + "quelli usati per seguire qualcuno. Con la protezione automatica attiva la "
            + "ricerca si ripete da sola.", 15, COLOR_SOFT, false), spaced(8));
        root.addView(box, spaced(20));
    }

    private void addTrackerList(Inspector.Outcome outcome) {
        int shown = 0;
        int others = 0;
        for (Verdict.Finding finding : outcome.verdict.findings) {
            if (finding.source == Verdict.Source.BLUETOOTH) {
                if (shown == 0) {
                    root.addView(label("Trovati nell'ultima ricerca", 16, COLOR_SOFT, true),
                        spaced(20));
                }
                addFindingRow(finding);
                shown = shown + 1;
            }
        }
        for (RadioRules.BleDevice device : outcome.input.bluetooth) {
            if (device.tracker == null && device.nameReason == null) {
                others = others + 1;
            }
        }
        if (shown == 0) {
            root.addView(label("Nessun tracker trovato nell'ultima ricerca. Un tracker può "
                + "restare in silenzio per qualche istante: ripeti la ricerca se hai un dubbio.",
                16, COLOR_TEXT, false), spaced(16));
        }
        root.addView(label("Altri dispositivi Bluetooth nei paraggi: " + others
            + " (cuffie, orologi, telefoni, televisori e simili).", 15, COLOR_SOFT, false),
            spaced(12));
    }

    // ---------------------------------------------------------------- protezione automatica

    private void renderGuard() {
        addBack();
        root.addView(label("Protezione automatica", 24, COLOR_TEXT, true), spaced(8));
        final boolean enabled = GuardService.isEnabled(this);
        String state = "Spenta";
        int color = COLOR_NEUTRAL;
        if (enabled) {
            state = "Attiva";
            color = COLOR_BRAND;
        }
        root.addView(verdictCard(color, state, "Quando il telefono si collega a un Wi-Fi, "
            + "Sentinella controlla la rete da sola e ti avvisa con una notifica se trova "
            + "qualcosa. Ogni quarto d'ora circa cerca anche i tracker.", ""), spaced(8));
        String action = "Attiva la protezione";
        if (enabled) {
            action = "Spegni la protezione";
        }
        root.addView(button(action, COLOR_BRAND, COLOR_WHITE, 60, 18,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    GuardService.setEnabled(MainActivity.this, !enabled);
                    render();
                }
            }), spaced(12));

        NotificationManager manager =
            (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (!manager.areNotificationsEnabled()) {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            addFix("Le notifiche di Sentinella sono spente: non potrei avvisarti.",
                "Accendi le notifiche", intent);
        }
        if (!Inspector.hasLocationPermission(this)) {
            addFix("Manca il permesso «Posizione»: senza, non posso leggere il nome delle "
                + "reti né cercare i tracker.", "Apri le impostazioni dell'app",
                appSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS));
        } else if (!Inspector.hasBackgroundPermission(this)) {
            LinearLayout box = card();
            box.addView(label("Per cercare i tracker anche quando l'app è chiusa, Android "
                + "richiede il permesso «Consenti sempre» per la posizione. Sentinella non "
                + "registra dove sei. Senza questo permesso la protezione controlla comunque "
                + "le reti Wi-Fi.", 16, COLOR_TEXT, false));
            box.addView(button("Consenti sempre", COLOR_CARD, COLOR_BRAND, 48, 16,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        askBackground();
                    }
                }), spaced(8));
            root.addView(box, spaced(12));
        }
        root.addView(label("Una notifica fissa resta visibile finché la protezione è attiva: "
            + "è Android a richiederla. Alcuni telefoni chiudono le app per risparmiare "
            + "batteria: se gli avvisi non arrivano, escludi Sentinella dal risparmio "
            + "energetico nelle impostazioni del telefono.", 15, COLOR_SOFT, false), spaced(16));
        root.addView(label("Anche con la protezione attiva vale la regola di sempre: nessun "
            + "avviso non vuol dire posto sicuro.", 15, COLOR_SOFT, false), spaced(8));
    }

    private void askBackground() {
        if (Build.VERSION.SDK_INT >= 29) {
            requestPermissions(new String[] {Manifest.permission.ACCESS_BACKGROUND_LOCATION},
                REQUEST_BACKGROUND);
            if (Build.VERSION.SDK_INT >= 30) {
                // Sulle versioni recenti la scelta si fa nelle impostazioni dell'app
                toast("Se non compare nulla: Impostazioni, Autorizzazioni, Posizione, "
                    + "«Consenti sempre»");
            }
        }
    }

    // ---------------------------------------------------------------- pagine di testo

    private void renderList(String title, String intro, String[] items, boolean numbered) {
        addBack();
        root.addView(label(title, 24, COLOR_TEXT, true), spaced(8));
        root.addView(label(intro, 16, COLOR_SOFT, false), spaced(4));
        for (int index = 0; index < items.length; index++) {
            LinearLayout box = card();
            String prefix = "";
            if (numbered) {
                prefix = (index + 1) + ". ";
            }
            box.addView(label(prefix + items[index], 17, COLOR_TEXT, false));
            root.addView(box, spaced(8));
        }
    }

    // ---------------------------------------------------------------- mattoni grafici

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
            getResources().getDisplayMetrics()));
    }

    private static int levelColor(Verdict.Level level) {
        if (level == Verdict.Level.ALERT) {
            return COLOR_ALERT;
        }
        if (level == Verdict.Level.WARN) {
            return COLOR_WARN;
        }
        if (level == Verdict.Level.CLEAR) {
            return COLOR_BRAND;
        }
        return COLOR_NEUTRAL;
    }

    private LinearLayout.LayoutParams spaced(int topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(topDp);
        return params;
    }

    private TextView label(String text, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(color);
        view.setLineSpacing(dp(2), 1.0f);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return view;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radiusDp));
        return shape;
    }

    private Drawable pressable(GradientDrawable shape) {
        return new RippleDrawable(ColorStateList.valueOf(0x33000000), shape, null);
    }

    private LinearLayout card() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(rounded(COLOR_CARD, 14));
        int pad = dp(16);
        box.setPadding(pad, pad, pad, pad);
        return box;
    }

    /** Riquadro colorato con il messaggio principale, a caratteri grandi. */
    private LinearLayout verdictCard(int color, String headline, String summary, String note) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(rounded(color, 18));
        int pad = dp(20);
        box.setPadding(pad, pad, pad, pad);
        box.addView(label(headline, 26, COLOR_WHITE, true));
        if (!summary.isEmpty()) {
            box.addView(label(summary, 17, COLOR_WHITE, false), spaced(8));
        }
        if (!note.isEmpty()) {
            box.addView(label(note, 14, COLOR_WHITE, false), spaced(10));
        }
        return box;
    }

    private Button button(String text, int background, int textColor, int heightDp, int sizeSp,
                          View.OnClickListener listener) {
        Button view = new Button(this);
        view.setText(text);
        view.setAllCaps(false);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(textColor);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable shape = rounded(background, 14);
        if (background != COLOR_BRAND) {
            shape.setStroke(dp(2), textColor);
        }
        view.setBackground(pressable(shape));
        view.setStateListAnimator(null);
        view.setMinHeight(dp(heightDp));
        view.setMinimumHeight(dp(heightDp));
        view.setPadding(dp(16), dp(8), dp(16), dp(8));
        view.setOnClickListener(listener);
        return view;
    }

    /** Riga toccabile: barra colorata, titolo, sottotitolo e freccia. */
    private LinearLayout row(int color, String title, String subtitle,
                             View.OnClickListener listener) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(pressable(rounded(COLOR_CARD, 14)));
        box.setMinimumHeight(dp(64));
        box.setPadding(dp(12), dp(10), dp(12), dp(10));
        box.setClickable(true);
        box.setFocusable(true);
        box.setOnClickListener(listener);
        box.setContentDescription(title + ". " + subtitle);

        View bar = new View(this);
        bar.setBackground(rounded(color, 3));
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(dp(6), dp(40));
        barParams.rightMargin = dp(12);
        box.addView(bar, barParams);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(label(title, 17, COLOR_TEXT, true));
        if (!subtitle.isEmpty()) {
            texts.addView(label(subtitle, 15, COLOR_SOFT, false));
        }
        box.addView(texts, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView arrow = label("›", 26, COLOR_SOFT, true);
        arrow.setPadding(dp(8), 0, dp(4), 0);
        box.addView(arrow);
        return box;
    }

    private void addBack() {
        Button back = button("‹ Indietro", COLOR_PAGE, COLOR_BRAND, 48, 16,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    onBackPressed();
                }
            });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        root.addView(back, params);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
