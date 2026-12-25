package com.ciunix.sentinella;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.MacAddress;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;
import android.net.wifi.MloLink;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AtomicFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Collega il motore di controllo ad Android: trova la rete Wi-Fi, avvia la scansione,
 * legge le reti nei paraggi e gli annunci Bluetooth, ricorda che cosa l'utente ha
 * segnato come proprio. Tutto resta sul telefono: nessun dato esce dalla rete locale.
 */
public class Inspector {

    public static final String PREFERENCES = "sentinella";
    /** Controllo completo: rete, Wi-Fi e Bluetooth. */
    public static final int MODE_FULL = 0;
    /** Solo i tracker Bluetooth: più rapido. */
    public static final int MODE_TRACKERS = 1;
    /** Chi c'è e chi se n'è andato, in una decina di secondi: identifica solo chi è nuovo. */
    public static final int MODE_QUICK = 2;

    private static final String KEY_TRUSTED = "trusted";
    private static final String KEY_TRACKER_LOG = "tracker_log";
    /** I beacon, nel formato dei tracker ma in una voce loro: le versioni vecchie la ignorano. */
    private static final String KEY_BEACON_LOG = "beacon_log";
    private static final String UNKNOWN_NETWORK = "Rete Wi-Fi";
    /**
     * Quanto vale una ricerca del Bluetooth classico: l'apparecchio non si annuncia e un
     * controllo non lo sente, perciò i controlli di questo tempo lo tengono nell'esito.
     */
    private static final long CLASSIC_MS = 30L * 60L * 1000L;
    private static final int MAX_DNS = 4;
    /** Un cambio di rete arriva nello storico al più tardi dopo questo tempo. */
    private static final long PLACE_MS = 15000L;
    private static final long BLUETOOTH_MS = 10000L;
    /** Nel controllo completo la rete arriva fin qui sulla barra; poi il router, fino a 89. */
    private static final int ROUTER_FROM = 80;
    private static final long FRESH_WIFI_US = 3L * 60L * 1000000L;
    private static final String CENSUS_FILE = "censimento.txt";
    private static final String TIMELINE_FILE = "storico.txt";
    /** Mentre si ascolta lo storico cresce in memoria e va sul file al massimo ogni minuto. */
    private static final long TIMELINE_SAVE_MS = 60000L;
    private static final String KEY_COMEBACK = "comeback";
    /** «Avvisami se ricompare», letto una volta e poi tenuto in memoria. */
    private static Comeback comeback = null;
    private static long comebackSaved = 0;
    /** L'ascolto dal vivo segna le posizioni al massimo una volta al minuto. */
    private static final long TRAIL_LIVE_MS = 60000L;
    private static volatile long trailLiveAt = 0;
    private static final String VENDORS_ASSET = "vendors.txt";
    private static final int MAX_MAKERS = 2000;

    /** Riceve avanzamento ed esito sul thread grafico. */
    public interface Watcher {
        void onProgress(int percent, String message);

        void onFinished(Outcome outcome);
    }

    /** Esito di un controllo, con ciò che serve alla schermata. */
    public static class Outcome {
        public Verdict verdict;
        public Verdict.Input input;
        public long time = 0;
        public boolean wifiConnected = false;
        /** Identifica la rete: nome e router. Vuoto se non c'è Wi-Fi. */
        public String networkKey = "";
        public boolean permissionMissing = false;
        public boolean locationOff = false;
        public boolean bluetoothOff = false;
        /** Vero se la rete è cambiata durante il controllo: i risultati di rete sono scartati. */
        public boolean networkChanged = false;
        /** Dove era il telefono durante il controllo, o null se Android non l'ha detto. */
        public Fix fix = null;
    }

    /** Riceve, sul thread grafico, l'esito della prova su un solo dispositivo. */
    public interface PresenceWatcher {
        void onPresence(NetworkScanner.Presence presence);
    }

    /** Riceve, sul thread grafico, lo sguardo da vicino a un dispositivo. */
    public interface Examiner {
        void onProgress(int percent, String what);

        /** deeper: ciò che si è visto, null se non è stato possibile. */
        void onExamined(NetworkScanner.Device deeper);
    }

    /** Riceve, sul thread grafico, il percorso verso un dispositivo. */
    public interface Tracer {
        void onHop(Trace.Hop hop);

        /** trace: il percorso, null se non è stato possibile. */
        void onTraced(Trace trace);
    }

    /** Riceve, sul thread grafico, l'esito di ogni domanda di una serie di ping. */
    public interface PingWatcher {
        /** ms negativo se nessuno ha risposto. */
        void onAnswer(double ms);

        /** Il telefono non è, o non è più, nella rete dell'apparecchio: la serie è finita. */
        void onLost();
    }

    /** Dati della rete Wi-Fi a cui il telefono è collegato. */
    private static class Connection {
        Network network;
        LinkAddress address;
        String gateway = "";
    }

    private static final Object SCAN_LOCK = new Object();
    private static final Object LOG_LOCK = new Object();
    private static final Object CENSUS_LOCK = new Object();
    private static final Object PROGRESS_LOCK = new Object();
    /** Per aprire lo storico e scriverne il file: chi scrive per ultimo ha letto per ultimo. */
    private static final Object TIMELINE_LOCK = new Object();
    /** Produttori già cercati; null per gli indirizzi che non sono in elenco. */
    private static final Map<String, Vendors.Maker> MAKERS = new HashMap<String, Vendors.Maker>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Outcome lastOutcome = null;
    private static volatile Watcher watcher = null;
    private static volatile Progress progress = Progress.NONE;
    private static volatile boolean running = false;
    private static volatile boolean manualPending = false;
    private static volatile boolean cancelRequested = false;
    private static volatile NetworkScanner currentScanner = null;
    private static volatile Gateway currentGateway = null;
    /** Ultima risposta del router e rete da cui viene: da toccare solo con SCAN_LOCK. */
    private static Gateway.Report lastAnswer = null;
    private static String lastAnswerKey = "";
    /** Censimento vivo, da toccare solo con CENSUS_LOCK, e copia in sola lettura per lo schermo. */
    private static Census census = null;
    private static volatile Census shownCensus = null;
    /** Storico dei dispositivi sentiti: si apre con TIMELINE_LOCK, poi si protegge da sé. */
    private static volatile Timeline timeline = null;
    private static volatile long timelineSaved = 0;
    /** L'ultima ricerca del Bluetooth classico, e quando è finita (ora vera; 0 mai). */
    private static volatile List<RadioRules.BleDevice> classic =
        new ArrayList<RadioRules.BleDevice>();
    private static volatile long classicAt = 0;
    /** La rete del telefono per lo storico, chiesta ad Android al massimo ogni PLACE_MS. */
    private static volatile Timeline.Place place = null;
    private static volatile long placeAt = 0;
    private static volatile String lastFullKey = "";
    private static volatile long lastFullTime = 0;

    public static Outcome getLastOutcome() {
        return lastOutcome;
    }

    /** Vero se un controllo è in corso o sta per partire. */
    public static boolean isRunning() {
        return running || manualPending;
    }

    /** A che punto è un controllo: la percentuale e che cosa sta facendo. */
    static final class Progress {
        static final Progress NONE = new Progress(0, "");
        final int percent;
        final String message;

        Progress(int percent, String message) {
            this.percent = percent;
            this.message = message;
        }
    }

    /**
     * A che punto è il controllo in corso; zero e nessuna parola se non ce n'è. La schermata lo
     * rilegge quando torna davanti: mentre era nascosta non ha sentito nulla, nemmeno la fine.
     */
    static Progress progress() {
        return progress;
    }

    /** La schermata si registra per ricevere gli aggiornamenti; null per smettere. */
    public static void setWatcher(Watcher newWatcher) {
        watcher = newWatcher;
    }

    public static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    // ---------------------------------------------------------------- avvio

    /** Avvia un controllo in un thread a parte. Restituisce false se ce n'è già uno in attesa. */
    public static boolean startCheck(Context context, final int mode) {
        if (manualPending) {
            return false;
        }
        manualPending = true;
        final Context app = context.getApplicationContext();
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    runCheck(app, mode, false, true);
                } catch (RuntimeException error) {
                    // Un errore imprevisto non deve chiudere l'app: la schermata
                    // viene comunque avvisata che il controllo è finito senza esito
                    manualPending = false;
                }
            }
        }, "sentinella-check");
        thread.start();
        return true;
    }

    /** Ferma il controllo in corso. */
    public static void cancel() {
        cancelRequested = true;
        NetworkScanner scanner = currentScanner;
        if (scanner != null) {
            scanner.cancel();
        }
        Gateway gateway = currentGateway;
        if (gateway != null) {
            gateway.cancel();
        }
    }

    /** Esegue il controllo e attende la fine. Va chiamato fuori dal thread grafico. */
    public static Outcome check(Context context, int mode, boolean background) {
        return runCheck(context.getApplicationContext(), mode, background, false);
    }

    private static Outcome runCheck(Context app, int mode, boolean background, boolean manual) {
        // Un controllo per volta: quello automatico e quello manuale si mettono in fila
        synchronized (SCAN_LOCK) {
            Outcome outcome = null;
            running = true;
            progress = Progress.NONE;
            if (manual) {
                manualPending = false;
            }
            cancelRequested = false;
            try {
                outcome = doCheck(app, mode, background);
                return outcome;
            } finally {
                currentScanner = null;
                currentGateway = null;
                running = false;
                progress = Progress.NONE;
                notifyFinished(outcome);
            }
        }
    }

    /** Avvisa la schermata, sul thread grafico, che un controllo è finito (null se fallito). */
    private static void notifyFinished(final Outcome outcome) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                Watcher current = watcher;
                if (current != null) {
                    current.onFinished(outcome);
                }
            }
        });
    }

    private static Outcome doCheck(Context app, int mode, boolean background) {
        Outcome outcome = new Outcome();
        Verdict.Input input = new Verdict.Input();
        Lang lang = Locales.lang(app);
        input.lang = lang;
        outcome.input = input;
        outcome.permissionMissing = !hasLocationPermission(app);
        outcome.locationOff = !isLocationOn(app);
        outcome.bluetoothOff = !isBluetoothOn(app);
        // Chiesta subito: il GPS ci mette secondi, e il controllo dura di più
        Positions.refresh(app);

        long bluetoothStart = SystemClock.elapsedRealtime();
        BleSession bluetooth = BleSession.start(app, background);
        Connection connection = findConnection(app);
        outcome.wifiConnected = connection != null;
        if (connection != null) {
            input.networkName = networkName(app);
            input.named = !input.networkName.equals(UNKNOWN_NETWORK);
            input.dns = dnsOf(app, connection);
            outcome.networkKey = input.networkName + "|" + connection.gateway;
            input.networkKey = outcome.networkKey;
        }

        if (mode != MODE_TRACKERS) {
            requestWifiScan(app);
            if (connection != null) {
                Collection<NetworkScanner.Device> familiar = null;
                if (mode == MODE_QUICK) {
                    familiar = familiarDevices(app, input.networkName, connection.gateway);
                }
                NetworkScanner.Result scan = scanNetwork(app, connection, familiar,
                    mode == MODE_FULL);
                String keyAfter = currentNetworkKey(app);
                if (outcome.networkKey.equals(keyAfter)) {
                    input.scan = scan;
                    // Il MAC del router distingue due reti con lo stesso nome e gli stessi
                    // indirizzi
                    input.networkKey = outcome.networkKey + "|" + scan.gatewayMac;
                    recordCensus(app, input.networkName, connection.gateway, scan, input.dns);
                    if (mode == MODE_FULL && !scan.cancelled) {
                        lastFullKey = outcome.networkKey;
                        lastFullTime = SystemClock.elapsedRealtime();
                        String asking = lang.pick("Chiedo al router quali porte sono aperte",
                            "Asking the router which ports are open");
                        report(ROUTER_FROM, asking);
                        // Il router non dice a che punto è: la barra va avanti con il tempo
                        Ticker ticker = new Ticker(ROUTER_FROM, 89, Gateway.ALL_UNTIL_MS,
                            asking);
                        ticker.start();
                        try {
                            askRouter(app, connection.gateway, outcome.networkKey,
                                input.networkKey, background);
                        } finally {
                            ticker.finish();
                        }
                    }
                } else {
                    // La rete è cambiata a metà controllo: ciò che ho visto non vale più
                    outcome.networkChanged = true;
                }
            }
            input.networks = readNetworks(app);
            input.connectedCapabilities = connectedCapabilities(input.networks);
        } else {
            reusePrevious(outcome, input);
        }
        if (input.scan != null && input.networkKey.equals(lastAnswerKey)) {
            // Nei giri rapidi non richiedo nulla al router: senza la risposta di prima l'avviso
            // comparirebbe e sparirebbe a ogni giro del controllo continuo
            input.gateway = lastAnswer;
        }

        // Il Bluetooth ha bisogno di qualche secondo per sentire tutti gli annunci, e la barra
        // avanza con il tempo. Se prima non c'è stata la rete (solo tracker, o niente Wi-Fi)
        // l'ascolto è tutta la barra: partiva da 90 e restava ferma dieci secondi
        int from = 90;
        if (mode == MODE_TRACKERS || connection == null) {
            from = 0;
        }
        String listening = lang.pick("Cerco tracker e dispositivi Bluetooth",
            "Looking for trackers and Bluetooth devices");
        report(from, listening);
        long waitStart = SystemClock.elapsedRealtime();
        long end = bluetoothStart + BLUETOOTH_MS;
        while (bluetooth != null && !cancelRequested && SystemClock.elapsedRealtime() < end) {
            SystemClock.sleep(200);
            long now = Math.min(SystemClock.elapsedRealtime(), end);
            report(from + (int) ((99 - from) * (now - waitStart) / (end - waitStart)), listening);
        }
        if (bluetooth != null) {
            input.bluetooth = bluetooth.stop();
        }
        if (input.bluetooth != null) {
            input.bluetooth = withClassic(input.bluetooth);
        }
        if (input.bluetooth != null) {
            // Anche il controllo continuo, ad app chiusa, lascia il segno nello storico
            timeline(app).heard(input.bluetooth, currentPlace(app, true),
                System.currentTimeMillis(), SystemClock.elapsedRealtime());
            saveTimeline(app);
        }
        input.trackerLog = updateTrackerLog(app, input);
        input.beaconLog = updateBeaconLog(app, input);
        // Letti adesso: l'utente può aver censito qualcosa durante il controllo
        input.census = census(app);
        input.trusted = trustedKeys(app);
        outcome.time = System.currentTimeMillis();
        outcome.fix = Positions.current(app);
        outcome.verdict = Verdict.build(input);
        // Prima segno dove sono, poi chiedo quanto si sono spostati i tracker: così conta
        // anche la posizione di adesso. Se uno mi segue l'esito si rifà, una volta sola
        try {
            recordTrail(app, Trail.fromCheck(input, outcome.verdict), outcome.fix);
        } catch (RuntimeException e) {
            // Le posizioni non devono mai fermare un controllo: la barra resterebbe a metà
        }
        try {
            noticeComeback(app, Trail.fromCheck(input, outcome.verdict));
        } catch (RuntimeException e) {
            // Un avviso perso non deve fermare il controllo
        }
        input.travels = travelsOf(app, input.bluetooth);
        if (anyFollows(input.travels)) {
            outcome.verdict = Verdict.build(input);
        }
        lastOutcome = outcome;
        report(100, lang.pick("Controllo terminato", "Check finished"));
        return outcome;
    }

    /**
     * familiar: dispositivi già identificati, per il controllo rapido; null se è completo.
     * router: vero se dopo la rete si chiede al router, che si prende un tratto della barra.
     */
    private static NetworkScanner.Result scanNetwork(final Context app, Connection connection,
                                                     Collection<NetworkScanner.Device> familiar,
                                                     boolean router) {
        ConnectivityManager manager = connectivity(app);
        NetworkScanner scanner = new NetworkScanner();
        scanner.setVendorSource(new NetworkScanner.VendorSource() {
            @Override
            public Map<String, Vendors.Maker> find(Collection<String> macs) {
                return makers(app, macs);
            }
        });
        currentScanner = scanner;
        if (cancelRequested) {
            scanner.cancel();
        }
        // Vincolo al Wi-Fi: senza, su una rete senza Internet o con una VPN attiva
        // Android manderebbe il traffico sui dati mobili o nella VPN
        manager.bindProcessToNetwork(connection.network);
        try {
            InetAddress local = connection.address.getAddress();
            int prefix = connection.address.getPrefixLength();
            int part = 88;
            if (router) {
                part = ROUTER_FROM;
            }
            final int share = part;
            NetworkScanner.Listener progress = new NetworkScanner.Listener() {
                @Override
                public void onProgress(int percent, String message) {
                    // Tengo l'ultimo tratto della barra per il Bluetooth
                    report(percent * share / 100, message);
                }
            };
            if (familiar != null) {
                return scanner.refresh(local, prefix, connection.gateway, progress, familiar,
                    Locales.lang(app));
            }
            return scanner.scan(local, prefix, connection.gateway, progress, Locales.lang(app));
        } finally {
            manager.bindProcessToNetwork(null);
        }
    }

    /**
     * Chiede al router quali porte lascia aperte verso Internet e ricorda la risposta per la rete
     * fullKey. Se il controllo viene fermato, o se intanto cambia la rete, resta quella di prima:
     * una risposta a metà farebbe sembrare chiuso ciò che non ho letto. Nel controllo continuo
     * resta anche se il router stavolta tace: un pacchetto perso non deve togliere l'avviso, che
     * al giro dopo tornerebbe come nuovo.
     */
    private static void askRouter(Context app, String routerIp, String key, String fullKey,
                                  boolean background) {
        Link link = wifiLink(app);
        if (link == null || routerIp.isEmpty()) {
            return;
        }
        Gateway gateway = new Gateway(link, routerIp);
        currentGateway = gateway;
        if (cancelRequested) {
            gateway.cancel();
        }
        try {
            Gateway.Report answer = gateway.ask();
            boolean mute = answer.outcome == Gateway.Outcome.SILENT
                || answer.outcome == Gateway.Outcome.REFUSED;
            boolean keep = background && mute && fullKey.equals(lastAnswerKey);
            if (!cancelRequested && !keep && key.equals(currentNetworkKey(app))) {
                lastAnswer = answer;
                lastAnswerKey = fullKey;
            }
        } catch (RuntimeException malformed) {
            // Una risposta scritta apposta per far danni non deve far perdere tutto il controllo
        }
    }

    /** Nel controllo dei soli tracker tengo i risultati di rete, se la rete è la stessa. */
    private static void reusePrevious(Outcome outcome, Verdict.Input input) {
        Outcome previous = lastOutcome;
        if (previous == null || previous.input == null) {
            return;
        }
        if (outcome.wifiConnected && previous.networkKey.equals(outcome.networkKey)) {
            input.scan = previous.input.scan;
            input.networkKey = previous.input.networkKey;
            input.connectedCapabilities = previous.input.connectedCapabilities;
        }
        input.networks = previous.input.networks;
    }

    /**
     * Dice a che punto è il controllo. Solo avanti: i lavori in parallelo e l'orologio della
     * barra parlano in disordine, e una barra che torna indietro sembra ripartire.
     */
    private static void report(final int percent, final String message) {
        synchronized (PROGRESS_LOCK) {
            Progress shown = progress;
            if (!running || percent < shown.percent
                    || percent == shown.percent && message.equals(shown.message)) {
                return;
            }
            progress = new Progress(percent, message);
            // Dentro il lucchetto: la schermata li riceve nell'ordine in cui crescono
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    Watcher current = watcher;
                    if (current != null && isRunning()) {
                        current.onProgress(percent, message);
                    }
                }
            });
        }
    }

    /**
     * Fa avanzare la barra con il tempo mentre aspetto chi non dice a che punto è: ferma per
     * secondi sembra bloccata. Non va oltre to, anche se l'attesa dura di più.
     */
    private static final class Ticker extends Thread {
        private final int from;
        private final int to;
        private final long spanMs;
        private final String message;
        private volatile boolean over = false;

        Ticker(int from, int to, long spanMs, String message) {
            super("sentinella-barra");
            this.from = from;
            this.to = to;
            this.spanMs = spanMs;
            this.message = message;
            setDaemon(true);
        }

        @Override
        public void run() {
            long start = System.nanoTime();
            int shown = from;
            while (!over && shown < to) {
                try {
                    Thread.sleep(200);
                } catch (InterruptedException stop) {
                    return;
                }
                long elapsed = Math.min((System.nanoTime() - start) / 1000000L, spanMs);
                int now = from + (int) ((to - from) * elapsed / spanMs);
                if (now > shown && !over) {
                    shown = now;
                    report(now, message);
                }
            }
        }

        /** Ferma e aspetta l'orologio: la parte dopo non deve vedersi scavalcare. */
        void finish() {
            over = true;
            interrupt();
            try {
                join();
            } catch (InterruptedException stop) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Vero se questa rete è stata controllata per intero da meno del tempo indicato. */
    public static boolean hadFullCheck(String networkKey, long withinMs) {
        return lastFullTime > 0 && networkKey.equals(lastFullKey)
            && SystemClock.elapsedRealtime() - lastFullTime < withinMs;
    }

    /**
     * Controlla se un solo dispositivo risponde ancora. Aspetta la fine di un eventuale
     * controllo in corso, perché due controlli insieme si disturberebbero.
     */
    public static void checkPresence(Context context, final NetworkScanner.Device device,
                                     final PresenceWatcher presenceWatcher) {
        final Context app = context.getApplicationContext();
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                final NetworkScanner.Presence presence = presenceOf(app, device);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        presenceWatcher.onPresence(presence);
                    }
                });
            }
        }, "sentinella-presence");
        thread.start();
    }

    private static NetworkScanner.Presence presenceOf(Context app, NetworkScanner.Device device) {
        synchronized (SCAN_LOCK) {
            try {
                if (!bindToWifi(app)) {
                    return NetworkScanner.Presence.UNSURE;
                }
                return new NetworkScanner().checkPresence(device.ip, device.isTalkative());
            } catch (RuntimeException error) {
                return NetworkScanner.Presence.UNSURE;
            } finally {
                connectivity(app).bindProcessToNetwork(null);
            }
        }
    }

    // ---------------------------------------------------------------- sguardo da vicino

    private static final int PING_EVERY_MS = 1000;
    private static final int PING_TIMEOUT_MS = 900;
    private static volatile NetworkScanner currentExaminer = null;
    private static volatile Trace currentTrace = null;
    /**
     * Cambiano a ogni richiesta e a ogni stop, solo dal thread grafico: chi è partito prima sa
     * di non servire più, anche se lo stop arriva mentre aspettava ancora il suo turno.
     */
    private static volatile int examineRun = 0;
    private static volatile int traceRun = 0;
    private static volatile int pingRun = 0;

    /**
     * Guarda da vicino un solo dispositivo della rete attuale: porte, protocolli, pagine,
     * certificati, nomi. allPorts: tutte le 65535 porte, minuti. Non parte durante un controllo
     * e si ferma da solo se la persona ne avvia uno. Il risultato non cambia il censimento.
     */
    public static void examine(Context context, final NetworkScanner.Device device,
                               final boolean allPorts, final Examiner examiner) {
        final Context app = context.getApplicationContext();
        examineRun = examineRun + 1;
        final int mine = examineRun;
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                NetworkScanner.Device found = null;
                try {
                    found = examineNow(app, device, allPorts, examiner, mine);
                } catch (RuntimeException error) {
                    // Un errore imprevisto non deve chiudere l'app
                    found = null;
                }
                final NetworkScanner.Device deeper = found;
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        examiner.onExamined(deeper);
                    }
                });
            }
        }, "sentinella-examine");
        thread.start();
    }

    /** Ferma lo sguardo da vicino: torna ciò che si è visto fin lì. */
    public static void stopExamining() {
        examineRun = examineRun + 1;
        NetworkScanner scanner = currentExaminer;
        if (scanner != null) {
            scanner.cancel();
        }
    }

    private static NetworkScanner.Device examineNow(final Context app,
                                                    NetworkScanner.Device device,
                                                    boolean allPorts, final Examiner examiner,
                                                    int mine) {
        if (isRunning()) {
            return null;
        }
        synchronized (SCAN_LOCK) {
            Connection connection = findConnection(app);
            if (mine != examineRun || connection == null || !isLocal(connection, device.ip)) {
                return null;
            }
            String key = currentNetworkKey(app);
            final NetworkScanner scanner = new NetworkScanner();
            scanner.setVendorSource(new NetworkScanner.VendorSource() {
                @Override
                public Map<String, Vendors.Maker> find(Collection<String> macs) {
                    return makers(app, macs);
                }
            });
            // Il ping è un processo a parte e non segue bindProcessToNetwork: gli si dà
            // l'indirizzo del telefono nel Wi-Fi, da cui il sistema sceglie la rete
            scanner.setPinger(Trace.system(connection.address.getAddress().getHostAddress()));
            currentExaminer = scanner;
            if (mine != examineRun) {
                // Lo stop è arrivato prima che ci fosse qualcuno da fermare
                scanner.cancel();
            }
            NetworkScanner.Device deeper;
            if (!connectivity(app).bindProcessToNetwork(connection.network)) {
                currentExaminer = null;
                return null;
            }
            try {
                deeper = scanner.examine(device.ip, connection.gateway, allPorts,
                    new NetworkScanner.Listener() {
                        @Override
                        public void onProgress(final int percent, final String message) {
                            // Un controllo chiesto dalla persona vince sullo sguardo da vicino
                            if (isRunning()) {
                                scanner.cancel();
                            }
                            MAIN.post(new Runnable() {
                                @Override
                                public void run() {
                                    examiner.onProgress(percent, message);
                                }
                            });
                        }
                    }, Locales.lang(app));
            } finally {
                connectivity(app).bindProcessToNetwork(null);
                currentExaminer = null;
            }
            if (key == null || !key.equals(currentNetworkKey(app))) {
                return null;
            }
            deeper.key = device.key;
            deeper.absorb(device);
            return deeper;
        }
    }

    /**
     * Percorso dal telefono a un dispositivo della rete locale, passaggio per passaggio. Mai
     * verso Internet: l'indirizzo deve stare nella rete Wi-Fi del telefono.
     */
    public static void trace(Context context, final String ip, final Tracer tracer) {
        final Context app = context.getApplicationContext();
        traceRun = traceRun + 1;
        final int mine = traceRun;
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                Trace found = null;
                try {
                    found = traceNow(app, ip, tracer, mine);
                } catch (RuntimeException error) {
                    found = null;
                }
                final Trace trace = found;
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        tracer.onTraced(trace);
                    }
                });
            }
        }, "sentinella-trace");
        thread.start();
    }

    /** Ferma il percorso in corso. */
    public static void stopTrace() {
        traceRun = traceRun + 1;
        Trace trace = currentTrace;
        if (trace != null) {
            trace.cancel();
        }
    }

    private static Trace traceNow(Context app, String ip, final Tracer tracer, int mine) {
        Connection connection = findConnection(app);
        if (connection == null || !isLocal(connection, ip)) {
            return null;
        }
        final Map<String, String> names = knownNames();
        Trace trace = new Trace(ip);
        currentTrace = trace;
        if (mine != traceRun) {
            trace.cancel();
        }
        try {
            trace.walk(Trace.system(connection.address.getAddress().getHostAddress()),
                new Trace.HopListener() {
                    @Override
                    public void onHop(final Trace.Hop hop) {
                        String name = names.get(hop.ip);
                        if (name != null) {
                            hop.name = name;
                        }
                        MAIN.post(new Runnable() {
                            @Override
                            public void run() {
                                tracer.onHop(hop);
                            }
                        });
                    }
                });
        } finally {
            if (currentTrace == trace) {
                currentTrace = null;
            }
        }
        return trace;
    }

    /**
     * Un ping al secondo a un dispositivo della rete Wi-Fi attuale, finché non si chiama
     * stopPing. Mai fuori dalla rete locale, e finisce da solo se il telefono cambia rete: lo
     * stesso indirizzo altrove è un altro apparecchio.
     */
    public static void ping(Context context, final String ip, final PingWatcher pingWatcher) {
        final Context app = context.getApplicationContext();
        pingRun = pingRun + 1;
        final int mine = pingRun;
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    pingOn(app, ip, pingWatcher, mine);
                } catch (RuntimeException error) {
                    // Un errore imprevisto non deve chiudere l'app
                    lose(pingWatcher, mine);
                }
            }
        }, "sentinella-ping");
        thread.start();
    }

    /** Ferma la serie di ping: la domanda in corso finisce da sola. */
    public static void stopPing() {
        pingRun = pingRun + 1;
    }

    private static void pingOn(Context app, String ip, final PingWatcher pingWatcher,
                               final int mine) {
        String key = currentNetworkKey(app);
        Network network = null;
        Ping.Asker asker = null;
        while (mine == pingRun) {
            long start = SystemClock.elapsedRealtime();
            Connection connection = findConnection(app);
            if (connection == null || !isLocal(connection, ip) || key == null
                    || !key.equals(currentNetworkKey(app))) {
                lose(pingWatcher, mine);
                return;
            }
            if (asker == null || !connection.network.equals(network)) {
                network = connection.network;
                asker = new Echo(network,
                    Trace.system(connection.address.getAddress().getHostAddress()));
            }
            final double ms = asker.ask(ip, PING_TIMEOUT_MS);
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    // Una risposta arrivata dopo lo stop non appartiene alla serie nuova
                    if (mine == pingRun) {
                        pingWatcher.onAnswer(ms);
                    }
                }
            });
            long passed = SystemClock.elapsedRealtime() - start;
            SystemClock.sleep(Math.max(50L, PING_EVERY_MS - passed));
        }
    }

    private static void lose(final PingWatcher pingWatcher, final int mine) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (mine == pingRun) {
                    pingWatcher.onLost();
                }
            }
        });
    }

    /** Nomi dei dispositivi dell'ultimo controllo, per indirizzo. */
    private static Map<String, String> knownNames() {
        Map<String, String> names = new HashMap<String, String>();
        Outcome outcome = lastOutcome;
        if (outcome == null || outcome.input == null || outcome.input.scan == null) {
            return names;
        }
        for (NetworkScanner.Device device : outcome.input.scan.devices) {
            if (!device.getName().isEmpty()) {
                names.put(device.ip, device.getName());
            }
        }
        return names;
    }

    /** Vero se ip è un indirizzo IPv4 scritto per intero nella rete Wi-Fi, diverso dal telefono. */
    private static boolean isLocal(Connection connection, String ip) {
        if (ip == null || !ip.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) {
            return false;
        }
        try {
            InetAddress address = InetAddress.getByName(ip);
            return address instanceof Inet4Address && sharesPrefix(connection.address, address)
                && !address.equals(connection.address.getAddress());
        } catch (IOException error) {
            return false;
        }
    }

    // ---------------------------------------------------------------- censimento

    /** Censimento da leggere: è una copia, quindi non cambia sotto gli occhi di chi la usa. */
    public static Census census(Context context) {
        Census current = shownCensus;
        if (current != null) {
            return current;
        }
        synchronized (CENSUS_LOCK) {
            liveCensus(context);
            return shownCensus;
        }
    }

    /** Censimento vivo. Va chiamato con CENSUS_LOCK già preso. */
    private static Census liveCensus(Context context) {
        if (census == null) {
            String text = "";
            try {
                text = new String(censusFile(context).readFully(), StandardCharsets.UTF_8);
            } catch (IOException ignored) {
                // Prima volta: il file non c'è ancora
            }
            census = Census.parse(text);
            shownCensus = census.copy();
        }
        return census;
    }

    private static AtomicFile censusFile(Context context) {
        File folder = context.getApplicationContext().getFilesDir();
        return new AtomicFile(new File(folder, CENSUS_FILE));
    }

    /** Salva il censimento e aggiorna la copia per lo schermo. Va chiamato con CENSUS_LOCK. */
    private static void saveCensus(Context context) {
        shownCensus = census.copy();
        AtomicFile file = censusFile(context);
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            out.write(census.serialize().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (IOException error) {
            // Memoria piena: resta il file di prima, intero
            if (out != null) {
                file.failWrite(out);
            }
        }
    }

    private static void recordCensus(Context context, String name, String gateway,
                                     NetworkScanner.Result scan, String dns) {
        // Senza il nome e senza il MAC del router non distinguo questa rete da un'altra
        boolean recognisable = !name.equals(UNKNOWN_NETWORK) || !scan.gatewayMac.isEmpty();
        synchronized (CENSUS_LOCK) {
            Census live = liveCensus(context);
            Census.Net net = live.record(name, gateway, scan, recognisable,
                System.currentTimeMillis());
            live.noteDns(net, dns);
            saveCensus(context);
            for (Map.Entry<String, String> change : live.takeRenamed().entrySet()) {
                Streams.rename(context, change.getKey(), change.getValue());
                RemoteStore.rename(context, change.getKey(), change.getValue());
            }
        }
    }

    /** Dispositivi già identificati in questa rete: nel controllo rapido non li interrogo. */
    private static Collection<NetworkScanner.Device> familiarDevices(Context context, String name,
                                                                     String gateway) {
        List<NetworkScanner.Device> devices = new ArrayList<NetworkScanner.Device>();
        Census current = census(context);
        Census.Net net = current.find(name, gateway, "");
        if (net != null) {
            for (Census.Entry entry : current.entries(net)) {
                devices.add(entry.device);
            }
        }
        return devices;
    }

    /**
     * Rete da mostrare nell'elenco: quella a cui si è collegati, oppure l'ultima controllata se
     * non c'è Wi-Fi. Null se quella attuale non è mai stata controllata.
     */
    public static Census.Net shownNet(Context context) {
        Census current = census(context);
        Connection connection = findConnection(context);
        if (connection == null) {
            return current.latest();
        }
        return current.find(networkName(context), connection.gateway, "");
    }

    /** L'utente dice di conoscere un dispositivo, come si chiama e che cos'è. */
    public static void setKnown(Context context, String key, String name, Symbol symbol) {
        synchronized (CENSUS_LOCK) {
            liveCensus(context).setKnown(key, name, symbol);
            saveCensus(context);
        }
        rebuildVerdict(context);
    }

    /**
     * L'utente non riconosce più un dispositivo: torna a essere segnalato se è sospetto. Se era
     * una sua telecamera se ne vanno anche le credenziali, e se aveva un telecomando i pulsanti e
     * i permessi: da qui non si potrebbero più cancellare.
     */
    public static void forget(Context context, String key) {
        synchronized (CENSUS_LOCK) {
            liveCensus(context).forget(key);
            saveCensus(context);
        }
        Streams.forget(context, key);
        RemoteStore.forget(context, key);
        rebuildVerdict(context);
    }

    /**
     * Toglie un dispositivo dall'elenco della rete indicata, con la sua storia. Se non sta anche
     * in un'altra rete se ne vanno il nome e le credenziali: se torna, torna come nuovo.
     */
    public static void remove(Context context, Census.Net net, String key) {
        boolean forgotten = false;
        synchronized (CENSUS_LOCK) {
            Census live = liveCensus(context);
            Census.Net same = live.find(net.name, net.gateway, net.gatewayMac);
            if (same == null) {
                return;
            }
            forgotten = live.remove(same, key);
            saveCensus(context);
        }
        if (forgotten) {
            Streams.forget(context, key);
            RemoteStore.forget(context, key);
        }
        rebuildVerdict(context);
    }

    /** Cancella lo storico della rete indicata; i nomi dati dall'utente restano. */
    public static void clearHistory(Context context, Census.Net net) {
        synchronized (CENSUS_LOCK) {
            Census live = liveCensus(context);
            Census.Net same = live.find(net.name, net.gateway, net.gatewayMac);
            if (same != null) {
                live.clearHistory(same);
                saveCensus(context);
            }
        }
    }

    // ---------------------------------------------------------------- storico dei dispositivi

    /** Lo storico dei dispositivi sentiti, letto dal file la prima volta. */
    public static Timeline timeline(Context context) {
        Timeline current = timeline;
        if (current != null) {
            return current;
        }
        synchronized (TIMELINE_LOCK) {
            if (timeline == null) {
                String text = "";
                try {
                    text = new String(timelineFile(context).readFully(),
                        StandardCharsets.UTF_8);
                } catch (IOException ignored) {
                    // Prima volta: il file non c'è ancora
                }
                timeline = Timeline.parse(text);
            }
            return timeline;
        }
    }

    private static AtomicFile timelineFile(Context context) {
        File folder = context.getApplicationContext().getFilesDir();
        return new AtomicFile(new File(folder, TIMELINE_FILE));
    }

    /**
     * Segna ciò che ha sentito l'ascolto dal vivo; anche un elenco vuoto conta, chiude le visite
     * di chi non si sente più. Arriva sul thread grafico circa una volta al secondo: qui si
     * scrive solo in memoria, il file lo scrive un thread a parte. Null: Bluetooth spento.
     */
    public static void heard(Context context, List<RadioRules.BleDevice> devices) {
        if (devices == null) {
            return;
        }
        long boot = SystemClock.elapsedRealtime();
        timeline(context).heard(devices, currentPlace(context, false), System.currentTimeMillis(),
            boot);
        if (timelineSaved == 0 || boot - timelineSaved >= TIMELINE_SAVE_MS) {
            saveTimelineSoon(context);
        }
        if (trailLiveAt == 0 || boot - trailLiveAt >= TRAIL_LIVE_MS) {
            trailLiveAt = boot;
            Positions.refresh(context);
            recordTrailSoon(context, Trail.fromLive(devices));
        }
        if (!comeback(context).isEmpty()) {
            noticeComeback(context, Trail.fromLive(devices));
        }
    }

    // ---------------------------------------------------------------- «avvisami se ricompare»

    static synchronized Comeback comeback(Context context) {
        if (comeback == null) {
            comeback = Comeback.parse(preferences(context).getString(KEY_COMEBACK, ""));
        }
        return comeback;
    }

    /** La persona sceglie o toglie una cosa; heardNow: se adesso c'è. */
    static void watchComeback(Context context, String key, boolean on, boolean heardNow) {
        Comeback watched = comeback(context);
        if (on) {
            watched.watch(key, System.currentTimeMillis(), heardNow);
        } else {
            watched.unwatch(key);
        }
        preferences(context).edit().putString(KEY_COMEBACK, watched.serialize()).apply();
    }

    /**
     * Chi è ricomparso fra le cose sentite adesso: un avviso per ognuno. Il file si riscrive
     * quando qualcuno torna, se no al massimo una volta al minuto: l'ascolto arriva ogni secondo.
     */
    private static void noticeComeback(Context context, List<Trail.Sighting> things) {
        Comeback watched = comeback(context);
        if (watched.isEmpty()) {
            return;
        }
        List<Trail.Sighting> back = watched.heard(things, System.currentTimeMillis());
        long boot = SystemClock.elapsedRealtime();
        if (!back.isEmpty() || comebackSaved == 0 || boot - comebackSaved >= TIMELINE_SAVE_MS) {
            comebackSaved = boot;
            preferences(context).edit().putString(KEY_COMEBACK, watched.serialize()).apply();
        }
        for (Trail.Sighting thing : back) {
            GuardService.tellComeback(context, thing.key, thing.label);
        }
    }

    // ---------------------------------------------------------------- posizioni

    /**
     * Segna dove era il telefono quando ha sentito queste cose. Senza una posizione recente non
     * segna nulla: una posizione vecchia direbbe un posto sbagliato. Un errore del database non
     * deve fermare il controllo.
     */
    static void recordTrail(Context context, List<Trail.Sighting> sightings, Fix fix) {
        if (fix == null || sightings.isEmpty()) {
            return;
        }
        try {
            TrailDb.get(context).record(sightings, fix, System.currentTimeMillis(), null);
        } catch (RuntimeException e) {
            // Memoria piena o database rovinato: la posizione di questa volta si perde
        }
    }

    /** Quanto si sono spostati i tracker sentiti; vuoto se il database non risponde. */
    private static Map<String, Trail.Travel> travelsOf(Context context,
                                                       List<RadioRules.BleDevice> devices) {
        List<String> keys = new ArrayList<String>();
        if (devices != null) {
            for (RadioRules.BleDevice device : devices) {
                if (device.tracker != null) {
                    keys.add("ble:" + device.address);
                }
            }
        }
        try {
            return TrailDb.get(context).travels(keys);
        } catch (RuntimeException e) {
            // Database rovinato: l'esito resta quello dei luoghi Wi-Fi
            return new HashMap<String, Trail.Travel>();
        }
    }

    private static boolean anyFollows(Map<String, Trail.Travel> travels) {
        for (Trail.Travel travel : travels.values()) {
            if (Trail.follows(travel)) {
                return true;
            }
        }
        return false;
    }

    /** Come recordTrail, su un thread a parte: l'ascolto arriva sul thread grafico. */
    static void recordTrailSoon(Context context, final List<Trail.Sighting> sightings) {
        final Context app = context.getApplicationContext();
        final Fix fix = Positions.current(app);
        if (fix == null || sightings.isEmpty()) {
            return;
        }
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                recordTrail(app, sightings, fix);
            }
        }, "sentinella-posizioni");
        thread.start();
    }

    /**
     * La rete a cui è collegato il telefono, per dividere lo storico; Place.NONE senza Wi-Fi.
     * L'ascolto la chiede una volta al secondo: Android si interroga al massimo ogni PLACE_MS,
     * fresh lo chiede adesso. Il MAC del router lo sa il censimento, se la rete è già controllata.
     */
    static Timeline.Place currentPlace(Context context, boolean fresh) {
        long boot = SystemClock.elapsedRealtime();
        Timeline.Place known = place;
        if (!fresh && known != null && boot - placeAt < PLACE_MS) {
            return known;
        }
        Timeline.Place found = Timeline.Place.NONE;
        Connection connection = findConnection(context);
        if (connection != null) {
            String name = networkName(context);
            String router = "";
            Census.Net net = census(context).find(name, connection.gateway, "");
            if (net != null) {
                router = net.gatewayMac;
            }
            found = new Timeline.Place(name, connection.gateway, router);
        }
        place = found;
        placeAt = boot;
        return found;
    }

    /**
     * Ciò che ha trovato la ricerca del Bluetooth classico: va nello storico e, finché vale,
     * nell'esito, dove un microfono o una videocamera dichiarati diventano da verificare.
     * Sul thread grafico, alla fine della ricerca.
     */
    static void heardClassic(Context context, List<RadioRules.BleDevice> devices) {
        classic = new ArrayList<RadioRules.BleDevice>(devices);
        classicAt = System.currentTimeMillis();
        timeline(context).noted(devices, currentPlace(context, true), classicAt,
            SystemClock.elapsedRealtime());
        saveTimelineSoon(context);
        recordTrailSoon(context, Trail.fromLive(devices));
        Outcome outcome = lastOutcome;
        if (outcome != null && outcome.input != null && outcome.input.bluetooth != null) {
            outcome.input.bluetooth = withClassic(outcome.input.bluetooth);
            rebuildVerdict(context);
        }
    }

    /** L'ultima ricerca del Bluetooth classico, se vale ancora; altrimenti vuota. */
    static List<RadioRules.BleDevice> recentClassic() {
        if (System.currentTimeMillis() - classicAt > CLASSIC_MS) {
            return new ArrayList<RadioRules.BleDevice>();
        }
        return new ArrayList<RadioRules.BleDevice>(classic);
    }

    static long classicAt() {
        return classicAt;
    }

    /** Un elenco nuovo con anche i classici recenti; chi c'è già nell'elenco non si ripete. */
    private static List<RadioRules.BleDevice> withClassic(List<RadioRules.BleDevice> heard) {
        List<RadioRules.BleDevice> all = new ArrayList<RadioRules.BleDevice>(heard);
        Set<String> known = new HashSet<String>();
        for (RadioRules.BleDevice device : heard) {
            known.add(device.address);
        }
        for (RadioRules.BleDevice device : recentClassic()) {
            if (!known.contains(device.address)) {
                all.add(device);
            }
        }
        return all;
    }

    /** I DNS IPv4 che la rete dà al telefono, in ordine: per accorgersi se cambiano (Verdict). */
    private static String dnsOf(Context context, Connection connection) {
        List<String> found = new ArrayList<String>();
        try {
            LinkProperties properties = connectivity(context).getLinkProperties(
                connection.network);
            if (properties != null && properties.getDnsServers() != null) {
                for (InetAddress server : properties.getDnsServers()) {
                    // Gli IPv6 cambiano con il prefisso del gestore: darebbero falsi allarmi
                    if (server instanceof Inet4Address && found.size() < MAX_DNS) {
                        found.add(server.getHostAddress());
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Rete appena caduta: non li so
        }
        Collections.sort(found);
        StringBuilder text = new StringBuilder();
        for (String server : found) {
            if (text.length() > 0) {
                text.append(',');
            }
            text.append(server);
        }
        return text.toString();
    }

    /** Scrive lo storico da un thread a parte: quando l'ascolto si ferma, o una volta al minuto. */
    public static void saveTimelineSoon(Context context) {
        if (timeline == null) {
            return;
        }
        timelineSaved = SystemClock.elapsedRealtime();
        final Context app = context.getApplicationContext();
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                saveTimeline(app);
            }
        }, "sentinella-storico");
        thread.start();
    }

    private static void saveTimeline(Context context) {
        synchronized (TIMELINE_LOCK) {
            Timeline current = timeline;
            if (current == null) {
                return;
            }
            AtomicFile file = timelineFile(context);
            FileOutputStream out = null;
            try {
                out = file.startWrite();
                out.write(current.serialize().getBytes(StandardCharsets.UTF_8));
                file.finishWrite(out);
            } catch (IOException error) {
                // Memoria piena: resta il file di prima, intero
                if (out != null) {
                    file.failWrite(out);
                }
            }
        }
    }

    /**
     * Cancella lo storico di una rete: i Bluetooth sentiti lì e le entrate e uscite del
     * censimento (net, null se non è mai stata controllata). Place.NONE: quelli senza Wi-Fi.
     */
    public static void clearPlace(Context context, Timeline.Place where, Census.Net net) {
        timeline(context).remove(where);
        saveTimeline(context);
        if (net != null) {
            clearHistory(context, net);
        }
    }

    /** Cancella lo storico dei dispositivi sentiti; i movimenti nelle reti restano. */
    public static void clearTimeline(Context context) {
        timeline(context).clear();
        saveTimeline(context);
    }

    /** Produttori dall'elenco dentro l'app. Quelli già cercati restano in memoria. */
    private static Map<String, Vendors.Maker> makers(Context context, Collection<String> macs) {
        Map<String, Vendors.Maker> found = new HashMap<String, Vendors.Maker>();
        synchronized (MAKERS) {
            if (MAKERS.size() > MAX_MAKERS) {
                MAKERS.clear();
            }
            Set<String> missing = new HashSet<String>(macs);
            missing.removeAll(MAKERS.keySet());
            if (!missing.isEmpty()) {
                try (Reader reader = new InputStreamReader(
                        context.getAssets().open(VENDORS_ASSET), StandardCharsets.UTF_8)) {
                    Map<String, Vendors.Maker> fresh = Vendors.find(missing, reader);
                    for (String mac : missing) {
                        MAKERS.put(mac, fresh.get(mac));
                    }
                } catch (IOException ignored) {
                    // Senza elenco restano gli indirizzi: l'app funziona lo stesso
                }
            }
            for (String mac : macs) {
                if (MAKERS.get(mac) != null) {
                    found.put(mac, MAKERS.get(mac));
                }
            }
        }
        return found;
    }

    // ---------------------------------------------------------------- permessi e interruttori

    public static boolean hasLocationPermission(Context context) {
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
    }

    /** Da Android 10 serve un permesso a parte per usare la posizione a schermo spento. */
    public static boolean hasBackgroundPermission(Context context) {
        if (Build.VERSION.SDK_INT < 29) {
            return hasLocationPermission(context);
        }
        return context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean isLocationOn(Context context) {
        LocationManager manager =
            (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (manager == null) {
            return false;
        }
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                return manager.isLocationEnabled();
            }
            return manager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                || manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        } catch (RuntimeException error) {
            return false;
        }
    }

    static BluetoothAdapter bluetoothAdapter(Context context) {
        BluetoothManager manager =
            (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        if (manager == null) {
            return null;
        }
        return manager.getAdapter();
    }

    public static boolean isBluetoothOn(Context context) {
        try {
            BluetoothAdapter adapter = bluetoothAdapter(context);
            return adapter != null && adapter.isEnabled();
        } catch (RuntimeException error) {
            return false;
        }
    }

    // ---------------------------------------------------------------- rete Wi-Fi

    private static ConnectivityManager connectivity(Context context) {
        return (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    private static WifiManager wifi(Context context) {
        return (WifiManager) context.getApplicationContext()
            .getSystemService(Context.WIFI_SERVICE);
    }

    /** Identifica la rete attuale, oppure null se il Wi-Fi non è pronto. */
    public static String currentNetworkKey(Context context) {
        Connection connection = findConnection(context);
        if (connection == null) {
            return null;
        }
        return networkName(context) + "|" + connection.gateway;
    }

    private static Connection findConnection(Context context) {
        ConnectivityManager manager = connectivity(context);
        Network[] all;
        try {
            all = manager.getAllNetworks();
        } catch (RuntimeException error) {
            return null;
        }
        for (Network network : all) {
            NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
            LinkProperties properties = manager.getLinkProperties(network);
            if (capabilities == null || properties == null) {
                continue;
            }
            // Una VPN può dichiarare anche il Wi-Fi: cerco la rete fisica
            if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                continue;
            }
            Connection connection = new Connection();
            connection.network = network;
            for (LinkAddress address : properties.getLinkAddresses()) {
                if (address.getAddress() instanceof Inet4Address) {
                    connection.address = address;
                }
            }
            for (RouteInfo route : properties.getRoutes()) {
                if (route.isDefaultRoute() && route.getGateway() instanceof Inet4Address) {
                    connection.gateway = route.getGateway().getHostAddress();
                }
            }
            if (connection.address != null) {
                return connection;
            }
        }
        return null;
    }

    /**
     * Obbliga il processo a usare il Wi-Fi, anche se è senza Internet: altrimenti Android
     * cercherebbe i dispositivi della rete locale passando dai dati mobili.
     */
    public static boolean bindToWifi(Context context) {
        Connection connection = findConnection(context);
        return connection != null
            && connectivity(context).bindProcessToNetwork(connection.network);
    }

    /**
     * Connessioni legate una per una al Wi-Fi attuale, oppure null se non c'è. A differenza di
     * bindToWifi non tocca il resto dell'app: un controllo che parte o finisce nel frattempo
     * non le sposta su un'altra rete.
     */
    static Link wifiLink(Context context) {
        Connection connection = findConnection(context);
        if (connection == null) {
            return null;
        }
        final Network network = connection.network;
        final LinkAddress own = connection.address;
        return new Link() {
            @Override
            public boolean isNear(InetAddress address) {
                return sharesPrefix(own, address);
            }

            @Override
            public InetAddress everyone() {
                return Wake.broadcast(own.getAddress(), own.getPrefixLength());
            }

            @Override
            public InetAddress resolve(String host) throws IOException {
                return network.getByName(host);
            }

            @Override
            public Socket tcp(InetAddress address, int port, int timeoutMs) throws IOException {
                Socket socket = new Socket();
                try {
                    network.bindSocket(socket);
                    socket.connect(new InetSocketAddress(address, port), timeoutMs);
                } catch (IOException error) {
                    socket.close();
                    throw error;
                }
                return socket;
            }

            @Override
            public DatagramSocket udp() throws IOException {
                DatagramSocket socket = new DatagramSocket();
                try {
                    network.bindSocket(socket);
                } catch (IOException error) {
                    socket.close();
                    throw error;
                }
                return socket;
            }

            @Override
            public HttpURLConnection http(URL url) throws IOException {
                return (HttpURLConnection) network.openConnection(url);
            }
        };
    }

    /** Vero se l'indirizzo comincia con gli stessi bit di quello del telefono nella sua rete. */
    private static boolean sharesPrefix(LinkAddress own, InetAddress other) {
        byte[] first = own.getAddress().getAddress();
        byte[] second = other.getAddress();
        if (first.length != second.length) {
            return false;
        }
        for (int bit = 0; bit < own.getPrefixLength(); bit++) {
            int mask = 0x80 >> (bit & 7);
            if ((first[bit >> 3] & mask) != (second[bit >> 3] & mask)) {
                return false;
            }
        }
        return true;
    }

    private static WifiInfo connectionInfo(Context context) {
        try {
            return wifi(context).getConnectionInfo();
        } catch (RuntimeException error) {
            return null;
        }
    }

    /** Nome della rete. Senza permesso di posizione Android non lo rivela. */
    public static String networkName(Context context) {
        WifiInfo info = connectionInfo(context);
        if (info == null || info.getSSID() == null) {
            return UNKNOWN_NETWORK;
        }
        String name = info.getSSID();
        if (name.contains("unknown ssid") || name.isEmpty()) {
            return UNKNOWN_NETWORK;
        }
        if (name.length() >= 2 && name.startsWith("\"") && name.endsWith("\"")) {
            name = name.substring(1, name.length() - 1);
        }
        return name;
    }

    public static void requestWifiScan(Context context) {
        try {
            // Android limita le richieste: se rifiuta, restano i risultati recenti
            wifi(context).startScan();
        } catch (RuntimeException ignored) {
            // Permesso mancante o Wi-Fi spento
        }
    }

    /**
     * Reti nei paraggi, già analizzate. Null se Android non permette di leggerle.
     * Va chiamato fuori dal thread grafico: la prima volta legge l'elenco dei produttori.
     */
    public static List<RadioRules.WifiNet> readNetworks(Context context) {
        if (!hasLocationPermission(context) || !isLocationOn(context)) {
            return null;
        }
        List<android.net.wifi.ScanResult> results;
        try {
            results = wifi(context).getScanResults();
        } catch (RuntimeException error) {
            return null;
        }
        if (results == null) {
            return null;
        }
        String connectedBssid = "";
        int connectedRssi = 0;
        WifiInfo info = connectionInfo(context);
        if (info != null && info.getBSSID() != null && findConnection(context) != null) {
            connectedBssid = info.getBSSID();
            connectedRssi = info.getRssi();
        }
        long nowMicros = SystemClock.elapsedRealtime() * 1000L;
        Set<String> bssids = new HashSet<String>();
        List<RadioRules.WifiNet> networks = new ArrayList<RadioRules.WifiNet>();
        for (android.net.wifi.ScanResult result : results) {
            if (result.BSSID == null) {
                continue;
            }
            RadioRules.WifiNet net = new RadioRules.WifiNet();
            if (result.SSID != null) {
                net.ssid = NetworkScanner.clean(result.SSID, 40);
            }
            net.bssid = result.BSSID.toUpperCase(Locale.ROOT);
            net.rssi = result.level;
            net.frequency = result.frequency;
            net.center = result.centerFreq0;
            net.width = widthOf(result.channelWidth);
            net.age = (int) Math.max(0, (nowMicros - result.timestamp) / 1000000L);
            if (result.capabilities != null) {
                net.capabilities = NetworkScanner.clean(result.capabilities, 400);
            }
            try {
                readMore(net, result);
            } catch (RuntimeException ignored) {
                // Un dato in più che Android non dà non toglie la rete dall'elenco
            }
            net.connected = result.BSSID.equalsIgnoreCase(connectedBssid);
            // Della rete a cui si è collegati il telefono conosce il segnale in ogni momento
            if (net.connected && connectedRssi < 0 && connectedRssi > -127) {
                net.rssi = connectedRssi;
                net.age = 0;
            }
            networks.add(net);
            bssids.add(net.bssid);
        }
        Set<String> prefixes = new HashSet<String>();
        for (RadioRules.WifiNet net : networks) {
            for (RadioRules.Element element : net.elements) {
                if (element.id == 221 && element.data.length >= 3) {
                    prefixes.add(prefixOf(element.data) + ":00:00:00");
                }
            }
        }
        bssids.addAll(prefixes);
        Map<String, Vendors.Maker> makers = makers(context, bssids);
        for (RadioRules.WifiNet net : networks) {
            net.maker = makers.get(net.bssid);
            for (RadioRules.Element element : net.elements) {
                if (element.id == 221 && element.data.length >= 3) {
                    String prefix = prefixOf(element.data);
                    Vendors.Maker maker = makers.get(prefix + ":00:00:00");
                    if (maker != null) {
                        net.ouiMakers.put(prefix, maker.name);
                    }
                }
            }
        }
        RadioRules.analyzeNetworks(networks);
        return networks;
    }

    /** Elementi che si tengono di una rete, e byte in tutto: un annuncio è ostile. */
    private static final int MAX_ELEMENTS = 64;
    private static final int MAX_ELEMENT_BYTES = 4096;

    /** Ciò che Android dice di una rete oltre all'essenziale, ognuno dietro la sua versione. */
    private static void readMore(RadioRules.WifiNet net, android.net.wifi.ScanResult result) {
        net.center1 = result.centerFreq1;
        net.ranging = result.is80211mcResponder();
        net.passpoint = result.isPasspointNetwork();
        if (result.operatorFriendlyName != null) {
            net.operator = NetworkScanner.clean(result.operatorFriendlyName.toString(), 60);
        }
        if (result.venueName != null) {
            net.venue = NetworkScanner.clean(result.venueName.toString(), 60);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            net.standard = result.getWifiStandard();
            readElements(net, result.getInformationElements());
        }
        if (Build.VERSION.SDK_INT >= 33) {
            MacAddress mld = result.getApMldMacAddress();
            if (mld != null) {
                net.mld = NetworkScanner.clean(mld.toString(), 17).toUpperCase(Locale.ROOT);
                net.linkId = result.getApMloLinkId();
            }
            List<MloLink> links = result.getAffiliatedMloLinks();
            if (links != null) {
                for (MloLink link : links) {
                    if (net.links.size() >= 16) {
                        break;
                    }
                    String mac = "";
                    if (link.getApMacAddress() != null) {
                        mac = NetworkScanner.clean(link.getApMacAddress().toString(), 17)
                            .toUpperCase(Locale.ROOT);
                    }
                    net.links.add(new RadioRules.Affiliate(mac, link.getBand(),
                        link.getChannel(), link.getLinkId()));
                }
            }
        }
    }

    /** Copia gli elementi dell'annuncio, con un limite al numero e ai byte. */
    private static void readElements(RadioRules.WifiNet net,
                                     List<android.net.wifi.ScanResult.InformationElement> all) {
        if (all == null) {
            return;
        }
        int total = 0;
        for (android.net.wifi.ScanResult.InformationElement element : all) {
            if (net.elements.size() >= MAX_ELEMENTS || total >= MAX_ELEMENT_BYTES) {
                break;
            }
            ByteBuffer buffer = element.getBytes();
            byte[] data = new byte[0];
            if (buffer != null) {
                ByteBuffer copy = buffer.duplicate();
                data = new byte[Math.min(copy.remaining(), 255)];
                copy.get(data);
            }
            int ext = -1;
            if (element.getId() == 255) {
                ext = element.getIdExt();
            }
            net.elements.add(new RadioRules.Element(element.getId(), ext, data));
            total = total + data.length;
        }
    }

    /** I tre byte del prefisso di un elemento del fornitore, come "00:50:F2". */
    private static String prefixOf(byte[] data) {
        return String.format(Locale.ROOT, "%02X:%02X:%02X", data[0] & 0xFF, data[1] & 0xFF,
            data[2] & 0xFF);
    }

    /**
     * Produttore dal prefisso dell'indirizzo, per gli apparecchi Bluetooth che Android dice
     * pubblici. Un indirizzo casuale non ha prefisso: il produttore sarebbe inventato.
     */
    static void nameMakers(Context context, List<RadioRules.BleDevice> devices) {
        Set<String> wanted = new HashSet<String>();
        for (RadioRules.BleDevice device : devices) {
            if (device.addressType == 0 && device.ouiMaker.isEmpty()
                    && RadioRules.isMac(device.address)) {
                wanted.add(device.address.toUpperCase(Locale.ROOT));
            }
        }
        if (wanted.isEmpty()) {
            return;
        }
        Map<String, Vendors.Maker> found = makers(context, wanted);
        for (RadioRules.BleDevice device : devices) {
            Vendors.Maker maker = found.get(device.address.toUpperCase(Locale.ROOT));
            if (maker != null) {
                device.ouiMaker = maker.name;
            }
        }
    }

    /**
     * Scheda della rete a cui il telefono è collegato: collegamento, indirizzi e servizi della
     * rete. Vuota se non è collegato al Wi-Fi.
     */
    public static Facts connectionFacts(Context context, Lang lang) {
        Facts facts = new Facts();
        Connection connection = findConnection(context);
        WifiInfo info = connectionInfo(context);
        if (connection == null || info == null) {
            return facts;
        }
        try {
            linkFacts(facts.group(lang.pick("Collegamento", "Link")), context, info, lang);
            ConnectivityManager manager = connectivity(context);
            addressFacts(facts.group(lang.pick("Indirizzi", "Addresses")),
                manager.getLinkProperties(connection.network), lang);
            serviceFacts(facts.group(lang.pick("Rete", "Network")),
                manager.getNetworkCapabilities(connection.network), lang);
        } catch (RuntimeException ignored) {
            // Il Wi-Fi può cadere mentre leggo: resta ciò che ho letto
        }
        return facts;
    }

    private static void linkFacts(Facts.Group group, Context context, WifiInfo info,
                                  Lang lang) {
        String name = networkName(context);
        if (!name.equals(UNKNOWN_NETWORK)) {
            group.add(lang.pick("Nome", "Name"), name);
        }
        if (info.getHiddenSSID()) {
            group.add(lang.pick("Nome nascosto", "Hidden name"), lang.pick("sì", "yes"));
        }
        // Senza il permesso di posizione Android dà questo indirizzo finto
        if (!"02:00:00:00:00:00".equals(info.getBSSID())) {
            group.add("BSSID", info.getBSSID());
        }
        group.add(lang.pick("Segnale", "Signal"), info.getRssi() + " dBm, "
            + RadioRules.nearness(info.getRssi(), lang));
        int frequency = info.getFrequency();
        if (frequency > 0) {
            group.add(lang.pick("Frequenza", "Frequency"), frequency + " MHz, "
                + RadioRules.band(frequency) + lang.pick(", canale ", ", channel ")
                + RadioRules.channel(frequency));
        }
        if (Build.VERSION.SDK_INT >= 30) {
            group.add("Standard",
                WifiFacts.standard(info.getWifiStandard(), lang));
        }
        group.add(lang.pick("Velocità", "Speed"), speed(info.getLinkSpeed()));
        if (Build.VERSION.SDK_INT >= 29) {
            group.add(lang.pick("Velocità in uscita", "Transmit speed"),
                speed(info.getTxLinkSpeedMbps()));
            group.add(lang.pick("Velocità in entrata", "Receive speed"),
                speed(info.getRxLinkSpeedMbps()));
        }
        if (Build.VERSION.SDK_INT >= 30) {
            group.add(lang.pick("Massima in uscita", "Maximum transmit"),
                speed(info.getMaxSupportedTxLinkSpeedMbps()));
            group.add(lang.pick("Massima in entrata", "Maximum receive"),
                speed(info.getMaxSupportedRxLinkSpeedMbps()));
        }
        if (Build.VERSION.SDK_INT >= 31) {
            group.add(lang.pick("Protezione in uso", "Security in use"),
                WifiFacts.securityType(info.getCurrentSecurityType(), lang));
        }
    }

    private static String speed(int mbps) {
        if (mbps <= 0) {
            return null;
        }
        return mbps + " Mbit/s";
    }

    private static void addressFacts(Facts.Group group, LinkProperties properties,
                                     Lang lang) {
        if (properties == null) {
            return;
        }
        group.add(lang.pick("Interfaccia", "Interface"), properties.getInterfaceName());
        for (LinkAddress address : properties.getLinkAddresses()) {
            String kind = "IPv6";
            if (address.getAddress() instanceof Inet4Address) {
                kind = "IPv4";
            }
            group.add(kind, address.getAddress().getHostAddress() + "/"
                + address.getPrefixLength());
        }
        for (RouteInfo route : properties.getRoutes()) {
            if (route.isDefaultRoute() && route.getGateway() != null) {
                group.add("Router (gateway)",
                    route.getGateway().getHostAddress());
            }
        }
        List<InetAddress> servers = properties.getDnsServers();
        if (servers != null) {
            for (InetAddress server : servers) {
                group.add("DNS", server.getHostAddress());
            }
        }
        group.add(lang.pick("Dominio di ricerca", "Search domain"), properties.getDomains());
        if (Build.VERSION.SDK_INT >= 28) {
            String privateDns = lang.pick("spento", "off");
            if (properties.isPrivateDnsActive()) {
                privateDns = lang.pick("attivo", "active");
                if (properties.getPrivateDnsServerName() != null) {
                    privateDns = privateDns + ", " + properties.getPrivateDnsServerName();
                }
            }
            group.add(lang.pick("DNS privato", "Private DNS"), privateDns);
        }
        if (Build.VERSION.SDK_INT >= 30 && properties.getDhcpServerAddress() != null) {
            group.add(lang.pick("Server DHCP", "DHCP server"),
                properties.getDhcpServerAddress().getHostAddress());
        }
        if (Build.VERSION.SDK_INT >= 29 && properties.getMtu() > 0) {
            group.add("MTU", properties.getMtu() + " byte");
        }
    }

    private static void serviceFacts(Facts.Group group, NetworkCapabilities capabilities,
                                     Lang lang) {
        if (capabilities == null) {
            return;
        }
        String internet = lang.pick("non verificato da Android", "not verified by Android");
        if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            internet = lang.pick("verificato da Android", "verified by Android");
        }
        group.add("Internet", internet);
        if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) {
            group.add(lang.pick("Pagina di accesso", "Sign-in page"),
                lang.pick("la rete chiede di accedere da una sua pagina",
                    "the network asks to sign in on a page of its own"));
        }
        String metered = lang.pick("a consumo", "metered");
        if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
            metered = lang.pick("non a consumo", "not metered");
        }
        group.add(lang.pick("Traffico", "Traffic"), metered);
        if (capabilities.getLinkDownstreamBandwidthKbps() > 0) {
            group.add(lang.pick("Banda stimata", "Estimated bandwidth"),
                capabilities.getLinkDownstreamBandwidthKbps() / 1000 + lang.pick(
                    " Mbit/s in entrata, ", " Mbit/s down, ")
                + capabilities.getLinkUpstreamBandwidthKbps() / 1000
                + lang.pick(" in uscita", " up"));
        }
    }

    /** Larghezza del canale in MHz, dal codice usato da Android. */
    private static int widthOf(int code) {
        int[] widths = {20, 40, 80, 160, 80, 320};
        if (code >= 0 && code < widths.length) {
            return widths[code];
        }
        return 20;
    }

    private static String connectedCapabilities(List<RadioRules.WifiNet> networks) {
        if (networks == null) {
            return null;
        }
        for (RadioRules.WifiNet net : networks) {
            if (net.connected) {
                return net.capabilities;
            }
        }
        return null;
    }

    /** Reti viste negli ultimi minuti: servono a riconoscere il luogo. */
    private static List<String> freshBssids(Context context) {
        List<String> fresh = new ArrayList<String>();
        if (!hasLocationPermission(context) || !isLocationOn(context)) {
            return fresh;
        }
        try {
            List<android.net.wifi.ScanResult> results = wifi(context).getScanResults();
            long nowMicros = SystemClock.elapsedRealtime() * 1000L;
            if (results == null) {
                return fresh;
            }
            for (android.net.wifi.ScanResult result : results) {
                boolean recent = nowMicros - result.timestamp < FRESH_WIFI_US;
                // Le più deboli vanno e vengono: non servono a riconoscere un luogo
                if (recent && result.BSSID != null && result.level > -85) {
                    fresh.add(result.BSSID);
                }
            }
        } catch (RuntimeException ignored) {
            // Senza elenco delle reti il luogo resta quello di prima
        }
        return fresh;
    }

    // ---------------------------------------------------------------- registro tracker

    public static RadioRules.TrackerLog loadTrackerLog(Context context) {
        return RadioRules.TrackerLog.parse(preferences(context).getString(KEY_TRACKER_LOG, ""));
    }

    private static void saveTrackerLog(Context context, RadioRules.TrackerLog log) {
        preferences(context).edit().putString(KEY_TRACKER_LOG, log.serialize()).apply();
    }

    private static RadioRules.TrackerLog updateTrackerLog(Context context, Verdict.Input input) {
        synchronized (LOG_LOCK) {
            RadioRules.TrackerLog log = loadTrackerLog(context);
            if (input.bluetooth == null) {
                return log;
            }
            long now = System.currentTimeMillis();
            int place = log.resolvePlace(freshBssids(context));
            for (RadioRules.BleDevice device : input.bluetooth) {
                log.record(device, place, now);
            }
            log.prune(now);
            saveTrackerLog(context, log);
            return log;
        }
    }

    private static RadioRules.TrackerLog loadBeaconLog(Context context) {
        return RadioRules.TrackerLog.parse(preferences(context).getString(KEY_BEACON_LOG, ""));
    }

    private static void saveBeaconLog(Context context, RadioRules.TrackerLog log) {
        preferences(context).edit().putString(KEY_BEACON_LOG, log.serialize()).apply();
    }

    /** Come updateTrackerLog, per i beacon: chi viaggia con la persona va guardato. */
    private static RadioRules.TrackerLog updateBeaconLog(Context context, Verdict.Input input) {
        synchronized (LOG_LOCK) {
            RadioRules.TrackerLog log = loadBeaconLog(context);
            if (input.bluetooth == null) {
                return log;
            }
            long now = System.currentTimeMillis();
            int place = log.resolvePlace(freshBssids(context));
            for (RadioRules.BleDevice device : input.bluetooth) {
                log.recordBeacon(device, place, now);
            }
            log.prune(now);
            saveBeaconLog(context, log);
            return log;
        }
    }

    /** L'utente dichiara di essersi spostato in un altro posto. */
    public static void markMoved(Context context) {
        synchronized (LOG_LOCK) {
            RadioRules.TrackerLog log = loadTrackerLog(context);
            log.markMoved();
            saveTrackerLog(context, log);
            RadioRules.TrackerLog beacons = loadBeaconLog(context);
            beacons.markMoved();
            saveBeaconLog(context, beacons);
        }
    }

    /** Cancella la storia dei tracker visti. */
    public static void clearTrackerLog(Context context) {
        synchronized (LOG_LOCK) {
            saveTrackerLog(context, new RadioRules.TrackerLog());
            saveBeaconLog(context, new RadioRules.TrackerLog());
        }
    }

    // ---------------------------------------------------------------- "è mio"

    /** Tutto ciò che non va segnalato: voci accettate e dispositivi censiti. */
    public static Set<String> trustedKeys(Context context) {
        Set<String> keys = acceptedKeys(context);
        keys.addAll(census(context).knownKeys());
        return keys;
    }

    private static Set<String> acceptedKeys(Context context) {
        // Copia obbligatoria: l'insieme restituito da Android non va modificato
        return new HashSet<String>(
            preferences(context).getStringSet(KEY_TRUSTED, new HashSet<String>()));
    }

    /** Per ciò che non è un dispositivo di rete: reti Wi-Fi, tracker, rischi accettati. */
    public static void setTrusted(Context context, String key, boolean trusted) {
        Set<String> keys = acceptedKeys(context);
        if (trusted) {
            keys.add(key);
        } else {
            keys.remove(key);
        }
        preferences(context).edit().putStringSet(KEY_TRUSTED, keys).apply();
        rebuildVerdict(context);
    }

    /**
     * Riscrive l'ultimo esito nella lingua attuale, senza rifare il controllo: serve quando
     * l'utente cambia lingua. Gli indizi tecnici già raccolti restano nella lingua di allora.
     */
    public static void relocalize(Context context) {
        Outcome outcome = lastOutcome;
        Lang lang = Locales.lang(context);
        if (outcome != null && outcome.input != null && outcome.input.lang != lang) {
            outcome.input.lang = lang;
            outcome.verdict = Verdict.build(outcome.input);
        }
    }

    /** Aggiorna subito l'esito in memoria, senza rifare il controllo. */
    private static void rebuildVerdict(Context context) {
        Outcome outcome = lastOutcome;
        if (outcome != null && outcome.input != null) {
            outcome.input.trusted = trustedKeys(context);
            outcome.input.census = census(context);
            outcome.verdict = Verdict.build(outcome.input);
        }
    }
}
