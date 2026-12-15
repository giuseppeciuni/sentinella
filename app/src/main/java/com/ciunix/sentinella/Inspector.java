package com.ciunix.sentinella;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.SystemClock;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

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

    private static final String KEY_TRUSTED = "trusted";
    private static final String KEY_TRACKER_LOG = "tracker_log";
    private static final String UNKNOWN_NETWORK = "Rete Wi-Fi";
    private static final long BLUETOOTH_MS = 10000L;
    private static final long FRESH_WIFI_US = 3L * 60L * 1000000L;
    private static final int APPLE = 0x004C;
    private static final int[] TRACKER_SERVICES = {
        0xFCB2, 0xFEAA, 0xFD5A, 0xFEED, 0xFEEC, 0xFE33, 0xFA25
    };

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
    }

    /** Dati della rete Wi-Fi a cui il telefono è collegato. */
    private static class Connection {
        Network network;
        LinkAddress address;
        String gateway = "";
    }

    private static final Object SCAN_LOCK = new Object();
    private static final Object LOG_LOCK = new Object();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Outcome lastOutcome = null;
    private static volatile Watcher watcher = null;
    private static volatile boolean running = false;
    private static volatile boolean manualPending = false;
    private static volatile boolean cancelRequested = false;
    private static volatile NetworkScanner currentScanner = null;

    public static Outcome getLastOutcome() {
        return lastOutcome;
    }

    /** Vero se un controllo è in corso o sta per partire. */
    public static boolean isRunning() {
        return running || manualPending;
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
            if (manual) {
                manualPending = false;
            }
            cancelRequested = false;
            try {
                outcome = doCheck(app, mode, background);
                return outcome;
            } finally {
                currentScanner = null;
                running = false;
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
        input.trusted = trustedKeys(app);
        outcome.input = input;
        outcome.permissionMissing = !hasLocationPermission(app);
        outcome.locationOff = !isLocationOn(app);
        outcome.bluetoothOff = !isBluetoothOn(app);

        long bluetoothStart = SystemClock.elapsedRealtime();
        BleSession bluetooth = BleSession.start(app, background);
        Connection connection = findConnection(app);
        outcome.wifiConnected = connection != null;
        if (connection != null) {
            input.networkName = networkName(app);
            outcome.networkKey = input.networkName + "|" + connection.gateway;
            input.networkKey = outcome.networkKey;
        }

        if (mode == MODE_FULL) {
            requestWifiScan(app);
            if (connection != null) {
                NetworkScanner.Result scan = scanNetwork(app, connection);
                String keyAfter = currentNetworkKey(app);
                if (outcome.networkKey.equals(keyAfter)) {
                    input.scan = scan;
                    // Il MAC del router distingue due reti con lo stesso nome e gli stessi indirizzi
                    input.networkKey = outcome.networkKey + "|" + scan.gatewayMac;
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

        // Il Bluetooth ha bisogno di qualche secondo per sentire tutti gli annunci
        report(90, "Cerco tracker e dispositivi Bluetooth");
        while (bluetooth != null && !cancelRequested
                && SystemClock.elapsedRealtime() - bluetoothStart < BLUETOOTH_MS) {
            SystemClock.sleep(200);
        }
        if (bluetooth != null) {
            input.bluetooth = bluetooth.stop();
        }
        input.trackerLog = updateTrackerLog(app, input);
        outcome.time = System.currentTimeMillis();
        outcome.verdict = Verdict.build(input);
        lastOutcome = outcome;
        report(100, "Controllo terminato");
        return outcome;
    }

    private static NetworkScanner.Result scanNetwork(Context app, Connection connection) {
        ConnectivityManager manager = connectivity(app);
        NetworkScanner scanner = new NetworkScanner();
        currentScanner = scanner;
        if (cancelRequested) {
            scanner.cancel();
        }
        // Vincolo al Wi-Fi: senza, su una rete senza Internet o con una VPN attiva
        // Android manderebbe il traffico sui dati mobili o nella VPN
        manager.bindProcessToNetwork(connection.network);
        try {
            InetAddress local = connection.address.getAddress();
            return scanner.scan(local, connection.address.getPrefixLength(),
                connection.gateway, new NetworkScanner.Listener() {
                    @Override
                    public void onProgress(int percent, String message) {
                        // Tengo l'ultimo tratto della barra per il Bluetooth
                        report(percent * 88 / 100, message);
                    }
                });
        } finally {
            manager.bindProcessToNetwork(null);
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

    private static void report(final int percent, final String message) {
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

    private static BluetoothAdapter bluetoothAdapter(Context context) {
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

    /** Reti nei paraggi, già analizzate. Null se Android non permette di leggerle. */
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
        WifiInfo info = connectionInfo(context);
        if (info != null && info.getBSSID() != null && findConnection(context) != null) {
            connectedBssid = info.getBSSID();
        }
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
            if (result.capabilities != null) {
                net.capabilities = result.capabilities;
            }
            net.connected = result.BSSID.equalsIgnoreCase(connectedBssid);
            networks.add(net);
        }
        RadioRules.analyzeNetworks(networks);
        return networks;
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

    /** L'utente dichiara di essersi spostato in un altro posto. */
    public static void markMoved(Context context) {
        synchronized (LOG_LOCK) {
            RadioRules.TrackerLog log = loadTrackerLog(context);
            log.markMoved();
            saveTrackerLog(context, log);
        }
    }

    /** Cancella la storia dei tracker visti. */
    public static void clearTrackerLog(Context context) {
        synchronized (LOG_LOCK) {
            saveTrackerLog(context, new RadioRules.TrackerLog());
        }
    }

    // ---------------------------------------------------------------- "è mio"

    public static Set<String> trustedKeys(Context context) {
        // Copia obbligatoria: l'insieme restituito da Android non va modificato
        return new HashSet<String>(
            preferences(context).getStringSet(KEY_TRUSTED, new HashSet<String>()));
    }

    public static void setTrusted(Context context, String key, boolean trusted) {
        Set<String> keys = trustedKeys(context);
        if (trusted) {
            keys.add(key);
        } else {
            keys.remove(key);
        }
        preferences(context).edit().putStringSet(KEY_TRUSTED, keys).apply();
        // Aggiorno subito l'esito in memoria, senza aspettare la scrittura su disco
        Outcome outcome = lastOutcome;
        if (outcome != null && outcome.input != null) {
            outcome.input.trusted = keys;
            outcome.verdict = Verdict.build(outcome.input);
        }
    }

    // ---------------------------------------------------------------- Bluetooth

    /** Una sessione di ascolto degli annunci Bluetooth. */
    private static class BleSession extends ScanCallback {
        private final Map<String, RadioRules.BleDevice> seen =
            new HashMap<String, RadioRules.BleDevice>();
        private BluetoothLeScanner scanner;
        private volatile boolean failed = false;

        /** Avvia l'ascolto. Null se Bluetooth, permesso o posizione non lo consentono. */
        static BleSession start(Context context, boolean background) {
            if (!hasLocationPermission(context) || !isLocationOn(context)) {
                return null;
            }
            try {
                BluetoothAdapter adapter = bluetoothAdapter(context);
                if (adapter == null || !adapter.isEnabled()) {
                    return null;
                }
                BleSession session = new BleSession();
                session.scanner = adapter.getBluetoothLeScanner();
                if (session.scanner == null) {
                    return null;
                }
                int scanMode = ScanSettings.SCAN_MODE_LOW_LATENCY;
                List<ScanFilter> filters = null;
                if (background) {
                    // A schermo spento Android consegna solo gli annunci che passano un filtro
                    scanMode = ScanSettings.SCAN_MODE_BALANCED;
                    filters = trackerFilters();
                }
                ScanSettings settings = new ScanSettings.Builder().setScanMode(scanMode).build();
                session.scanner.startScan(filters, settings, session);
                return session;
            } catch (RuntimeException error) {
                // Permesso negato o Bluetooth spento nel frattempo
                return null;
            }
        }

        private static List<ScanFilter> trackerFilters() {
            List<ScanFilter> filters = new ArrayList<ScanFilter>();
            // Messaggi Apple "Dov'è": primo byte 0x12
            filters.add(new ScanFilter.Builder().setManufacturerData(APPLE,
                new byte[] {0x12}, new byte[] {(byte) 0xFF}).build());
            for (int id : TRACKER_SERVICES) {
                ParcelUuid uuid = fullUuid(id);
                filters.add(new ScanFilter.Builder().setServiceData(uuid, new byte[0]).build());
                filters.add(new ScanFilter.Builder().setServiceUuid(uuid).build());
            }
            return filters;
        }

        /** Ferma l'ascolto e restituisce ciò che è stato sentito. Null se l'ascolto è fallito. */
        List<RadioRules.BleDevice> stop() {
            try {
                scanner.stopScan(this);
            } catch (RuntimeException ignored) {
                // Bluetooth spento nel frattempo
            }
            if (failed) {
                return null;
            }
            synchronized (seen) {
                return new ArrayList<RadioRules.BleDevice>(seen.values());
            }
        }

        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            handle(result);
        }

        @Override
        public void onBatchScanResults(List<ScanResult> results) {
            for (ScanResult result : results) {
                handle(result);
            }
        }

        @Override
        public void onScanFailed(int errorCode) {
            failed = true;
        }

        private void handle(ScanResult result) {
            try {
                ScanRecord record = result.getScanRecord();
                if (record == null || result.getDevice() == null) {
                    return;
                }
                Map<Integer, byte[]> serviceData = new HashMap<Integer, byte[]>();
                Map<ParcelUuid, byte[]> rawData = record.getServiceData();
                if (rawData != null) {
                    for (Map.Entry<ParcelUuid, byte[]> entry : rawData.entrySet()) {
                        int id = shortId(entry.getKey());
                        if (id >= 0 && entry.getValue() != null) {
                            serviceData.put(id, entry.getValue());
                        }
                    }
                }
                Set<Integer> serviceIds = new HashSet<Integer>();
                List<ParcelUuid> uuids = record.getServiceUuids();
                if (uuids != null) {
                    for (ParcelUuid uuid : uuids) {
                        int id = shortId(uuid);
                        if (id >= 0) {
                            serviceIds.add(id);
                        }
                    }
                }
                String address = result.getDevice().getAddress();
                String name = NetworkScanner.clean(record.getDeviceName(), 40);
                RadioRules.BleDevice device = RadioRules.classifyBle(address, name,
                    result.getRssi(), record.getManufacturerSpecificData(APPLE),
                    serviceData, serviceIds);
                synchronized (seen) {
                    RadioRules.BleDevice previous = seen.get(address);
                    if (previous != null) {
                        // Tengo il segnale più forte sentito e il nome, se arriva a parte
                        device.rssi = Math.max(device.rssi, previous.rssi);
                        if (device.name.isEmpty()) {
                            device.name = previous.name;
                            device.nameReason = previous.nameReason;
                        }
                        if (device.tracker == null) {
                            device.tracker = previous.tracker;
                        }
                    }
                    seen.put(address, device);
                }
            } catch (RuntimeException ignored) {
                // Annuncio malformato: lo scarto
            }
        }
    }

    private static ParcelUuid fullUuid(int shortId) {
        return new ParcelUuid(new UUID(((long) shortId << 32) | 0x1000L, 0x800000805F9B34FBL));
    }

    /** Identificativo a 16 bit di un servizio Bluetooth standard, oppure -1. */
    private static int shortId(ParcelUuid parcel) {
        if (parcel == null) {
            return -1;
        }
        UUID uuid = parcel.getUuid();
        long high = uuid.getMostSignificantBits();
        boolean standard = uuid.getLeastSignificantBits() == 0x800000805F9B34FBL
            && (high & 0xFFFF0000FFFFFFFFL) == 0x0000000000001000L;
        if (!standard) {
            return -1;
        }
        return (int) ((high >>> 32) & 0xFFFF);
    }
}
