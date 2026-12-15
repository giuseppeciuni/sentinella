package com.ciunix.sentinella;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Motore di scansione della rete locale: trova i dispositivi collegati e li classifica.
 * Nessuna classe Android: tutto si collauda su un PC.
 * Legge solo ciò che i dispositivi dichiarano da soli (risposte di scoperta, messaggi di
 * benvenuto, titoli delle pagine): non prova mai password e non accede a nessun apparecchio.
 */
public class NetworkScanner {

    /** Riceve l'avanzamento. Può essere chiamato da thread diversi. */
    public interface Listener {
        void onProgress(int percent, String message);
    }

    /** Fonte degli indirizzi MAC dei vicini. Sostituibile nei collaudi. */
    interface NeighbourSource {
        Map<String, String> read();
    }

    /** Che cosa sembra essere un dispositivo. */
    public enum Kind { CAMERA, MICROPHONE, SMART, ROUTER, REMOTE, ORDINARY, UNKNOWN }

    /** Quanto deve preoccupare. */
    public enum Level { ALERT, WARN, NONE }

    public static final int CAMERA_LIKELY = 60;
    public static final int CAMERA_POSSIBLE = 25;
    private static final int WEAK_CAP = 20;

    /** Dispositivo trovato in rete, con gli indizi raccolti. */
    public static class Device {
        public final String ip;
        public String mac = "";
        public String vendor = "";
        public boolean gateway = false;
        private String name = "";
        private int namePriority = 0;
        private final TreeSet<Integer> openPorts = new TreeSet<Integer>();
        private final Map<String, Integer> cameraStrong = new LinkedHashMap<String, Integer>();
        private final Map<String, Integer> cameraWeak = new LinkedHashMap<String, Integer>();
        private final Set<String> microphone = new LinkedHashSet<String>();
        private final Set<String> smart = new LinkedHashSet<String>();
        private final Set<String> remote = new LinkedHashSet<String>();
        private final Set<String> ordinary = new LinkedHashSet<String>();
        private final Set<String> notes = new LinkedHashSet<String>();
        private final Set<String> locations = new LinkedHashSet<String>();
        private final Set<Integer> rtspConfirmed = new TreeSet<Integer>();

        Device(String ip) {
            this.ip = ip;
        }

        /** Indizio di telecamera. Lo stesso indizio conta una volta sola. */
        synchronized void addCamera(String text, int points) {
            Integer previous = cameraStrong.get(text);
            if (previous == null || previous < points) {
                cameraStrong.put(text, points);
            }
        }

        /** Indizio debole: tutti insieme non bastano a far scattare un avviso. */
        synchronized void addCameraWeak(String text, int points) {
            cameraWeak.put(text, points);
        }

        synchronized void addMicrophone(String text) {
            microphone.add(text);
        }

        synchronized void addSmart(String text) {
            smart.add(text);
        }

        synchronized void addRemote(String text) {
            remote.add(text);
        }

        synchronized void addOrdinary(String text) {
            ordinary.add(text);
        }

        synchronized void addNote(String text) {
            notes.add(text);
        }

        synchronized void addPort(int port) {
            openPorts.add(port);
        }

        synchronized boolean hasPort(int port) {
            return openPorts.contains(port);
        }

        synchronized void addLocation(String url) {
            if (locations.size() < 3) {
                locations.add(url);
            }
        }

        synchronized List<String> getLocations() {
            return new ArrayList<String>(locations);
        }

        synchronized void confirmRtsp(int port) {
            rtspConfirmed.add(port);
        }

        synchronized boolean isRtspConfirmed(int port) {
            return rtspConfirmed.contains(port);
        }

        /** Assegna il nome, se quello nuovo viene da una fonte migliore. */
        synchronized void offerName(String candidate, int priority) {
            String clean = clean(candidate, 60);
            if (!clean.isEmpty() && priority > namePriority) {
                name = clean;
                namePriority = priority;
            }
        }

        public synchronized String getName() {
            return name;
        }

        public synchronized List<Integer> getOpenPorts() {
            return new ArrayList<Integer>(openPorts);
        }

        /** Punteggio "telecamera" da 0 a 100. */
        public synchronized int getCameraScore() {
            int total = 0;
            for (Integer points : cameraStrong.values()) {
                total = total + points;
            }
            int weak = 0;
            for (Integer points : cameraWeak.values()) {
                weak = weak + points;
            }
            total = total + Math.min(weak, WEAK_CAP);
            return Math.min(total, 100);
        }

        public synchronized Kind getKind() {
            if (getCameraScore() >= CAMERA_POSSIBLE) {
                return Kind.CAMERA;
            }
            if (!microphone.isEmpty()) {
                return Kind.MICROPHONE;
            }
            if (!smart.isEmpty()) {
                return Kind.SMART;
            }
            if (gateway) {
                return Kind.ROUTER;
            }
            if (!remote.isEmpty()) {
                return Kind.REMOTE;
            }
            if (!ordinary.isEmpty()) {
                return Kind.ORDINARY;
            }
            return Kind.UNKNOWN;
        }

        public synchronized Level getLevel() {
            Kind kind = getKind();
            if (kind == Kind.CAMERA) {
                if (getCameraScore() >= CAMERA_LIKELY) {
                    return Level.ALERT;
                }
                return Level.WARN;
            }
            if (kind == Kind.MICROPHONE || kind == Kind.SMART || kind == Kind.REMOTE) {
                return Level.WARN;
            }
            return Level.NONE;
        }

        /** Descrizione breve, in parole semplici. */
        public synchronized String getTitle() {
            Kind kind = getKind();
            if (kind == Kind.CAMERA) {
                if (getCameraScore() >= CAMERA_LIKELY) {
                    return "Probabile telecamera";
                }
                return "Possibile telecamera, da verificare";
            }
            if (kind == Kind.MICROPHONE) {
                return "Apparecchio che può avere un microfono";
            }
            if (kind == Kind.SMART) {
                return "Dispositivo smart di tipo non chiaro";
            }
            if (kind == Kind.ROUTER) {
                return "Router della rete";
            }
            if (kind == Kind.REMOTE) {
                return "Apparecchio comandabile a distanza";
            }
            if (kind == Kind.ORDINARY) {
                return ordinary.iterator().next();
            }
            return "Dispositivo non identificato";
        }

        /** Tutti gli indizi, dai più importanti ai meno importanti. */
        public synchronized List<String> getEvidence() {
            List<String> all = new ArrayList<String>();
            all.addAll(cameraStrong.keySet());
            all.addAll(cameraWeak.keySet());
            all.addAll(microphone);
            all.addAll(smart);
            all.addAll(remote);
            all.addAll(ordinary);
            all.addAll(notes);
            return all;
        }
    }

    /** Esito completo della scansione. */
    public static class Result {
        public final List<Device> devices = new ArrayList<Device>();
        public String localIp = "";
        public String gatewayIp = "";
        public String gatewayMac = "";
        public int scannedHosts = 0;
        /** Vero se la rete è troppo grande e ne è stata controllata solo una parte. */
        public boolean partial = false;
        public boolean cancelled = false;
        /** Vero se è stato possibile leggere gli indirizzi MAC dei vicini. */
        public boolean macAvailable = false;
        /** Indirizzi che usano lo stesso MAC del router: possibile intercettazione. */
        public final List<String> gatewayMacSharedBy = new ArrayList<String>();

        /** Vero se non risponde nessuno oltre al router: la rete isola i dispositivi. */
        public boolean isIsolationLikely() {
            for (Device device : devices) {
                if (!device.gateway) {
                    return false;
                }
            }
            return true;
        }
    }

    private static final int[] TCP_PORTS = {
        22, 23, 80, 81, 88, 443, 554, 1400, 3389, 5000, 5900, 6668, 8000, 8009, 8080,
        8081, 8443, 8554, 8899, 9000, 10554, 34567, 37777
    };
    private static final int[] RTSP_PORTS = {554, 8554, 10554};
    private static final int[] HTTP_PORTS = {80, 81, 88, 5000, 8000, 8080, 8081, 8899};
    private static final int[] HTTPS_PORTS = {443, 8443};
    private static final int[] BANNER_PORTS = {22, 23, 5900};

    private static final int PPPP_PORT = 32108;
    private static final int ONVIF_PORT = 3702;
    private static final int SSDP_PORT = 1900;
    private static final int MDNS_PORT = 5353;
    private static final String SSDP_GROUP = "239.255.255.250";
    private static final String MDNS_GROUP = "224.0.0.251";

    private static final int THREADS = 96;
    private static final int MAX_HOSTS = 1022;
    private static final int MAX_BYTES = 16384;

    // Priorità delle fonti del nome: vince la più affidabile
    private static final int NAME_TITLE = 1;
    private static final int NAME_HOST = 2;
    private static final int NAME_MDNS = 3;
    private static final int NAME_UPNP = 4;

    // "camera" da sola non compare mai: in italiano indica anche una stanza d'albergo
    private static final String[] CAMERA_WORDS = {
        "hikvision", "app-webs", "dnvrs-webs", "dahua", "reolink", "foscam", "ezviz",
        "vivotek", "amcrest", "axis communications", "mobotix", "geovision", "uniview",
        "ip camera", "ipcamera", "ip-camera", "ip_camera", "ipcam", "ip cam", "netcam",
        "network camera", "netwave", "webcamxp", "wificam", "wifi camera", "mjpg-streamer",
        "mjpeg-streamer", "esp32-cam", "esp32 cam", "esp32cam", "xmeye", "netsurveillance",
        "networkvideotransmitter", "lookcam", "v380", "tapo_c", "yi-hack",
        "video doorbell", "videocitofono"
    };

    // Altoparlanti, assistenti vocali, TV e baby monitor: possono avere un microfono
    private static final String[] MICROPHONE_WORDS = {
        "sonos", "amazon echo", "echo dot", "echo show", "alexa", "google home",
        "google nest", "nest mini", "nest audio", "nest hub", "homepod", "baby monitor",
        "babymonitor", "chromecast", "smart tv", "smarttv", "fire tv", "mediarenderer"
    };

    // Apparecchi domotici di cui non si può dire il tipo dall'esterno
    private static final String[] SMART_WORDS = {
        "tuya", "smartlife", "tasmota", "shelly", "esp8266", "esp32", "espressif"
    };

    // Servizi mDNS chiesti uno per volta: alcuni apparecchi economici ignorano le domande multiple
    private static final String[] MDNS_SERVICES = {
        "_rtsp._tcp", "_axis-video._tcp", "_googlecast._tcp", "_sonos._tcp",
        "_amzn-wplay._tcp", "_airplay._tcp", "_raop._tcp", "_hap._tcp", "_ipp._tcp",
        "_printer._tcp", "_services._dns-sd._udp"
    };

    private volatile boolean cancelled = false;
    private volatile ExecutorService activePool = null;
    private NeighbourSource neighbourSource = new SystemNeighbours();

    /** Ferma la scansione al più presto. */
    public void cancel() {
        cancelled = true;
        ExecutorService pool = activePool;
        if (pool != null) {
            pool.shutdownNow();
        }
    }

    public boolean isCancelled() {
        return cancelled;
    }

    /** Solo per i collaudi: sostituisce la lettura della tabella dei vicini. */
    void setNeighbourSource(NeighbourSource source) {
        neighbourSource = source;
    }

    /** Scansiona la sottorete a cui appartiene l'indirizzo locale. */
    public Result scan(InetAddress local, int prefixLength, String gatewayIp, Listener listener) {
        Listener progress = listener;
        if (progress == null) {
            progress = new Listener() {
                @Override
                public void onProgress(int percent, String message) {
                    // Nessuno ascolta l'avanzamento
                }
            };
        }
        Result result = new Result();
        result.localIp = local.getHostAddress();
        if (gatewayIp != null) {
            result.gatewayIp = gatewayIp;
        }
        List<String> hosts = listHosts(local, prefixLength, result.gatewayIp, result);
        result.scannedHosts = hosts.size();
        Set<String> hostSet = new HashSet<String>(hosts);
        Map<String, Device> found = new HashMap<String, Device>();
        Map<String, String> macs = new HashMap<String, String>();

        DatagramSocket socket = openUdp(local);
        Thread receiver = startReceiver(socket, hostSet, found);
        try {
            progress.onProgress(2, "Cerco i dispositivi accesi");
            sendGroupProbes(socket);
            findLiveHosts(hosts, found, progress);

            // Con la tabella dei vicini si vedono anche i dispositivi che non rispondono
            macs.putAll(neighbourSource.read());
            addNeighbours(hosts, macs, found);

            progress.onProgress(25, "Ascolto chi si annuncia in rete");
            sendGroupProbes(socket);
            sendDirectProbes(socket, hosts, found);

            progress.onProgress(40, "Controllo i servizi attivi");
            scanPorts(hosts, found, progress);

            progress.onProgress(80, "Cerco di capire che cosa sono");
            fingerprint(found);
        } finally {
            stopReceiver(socket, receiver);
        }

        macs.putAll(neighbourSource.read());
        addNeighbours(hosts, macs, found);
        result.macAvailable = !macs.isEmpty();
        String gatewayMac = macs.get(result.gatewayIp);
        if (gatewayMac != null) {
            result.gatewayMac = gatewayMac;
        }
        result.gatewayMacSharedBy.addAll(sharedGatewayMac(macs, result.gatewayIp, hostSet));

        List<Device> devices;
        synchronized (found) {
            devices = new ArrayList<Device>(found.values());
        }
        for (Device device : devices) {
            device.gateway = device.ip.equals(result.gatewayIp);
            String mac = macs.get(device.ip);
            if (mac != null) {
                applyMac(device, mac);
            }
            applyPortHints(device);
            result.devices.add(device);
        }
        sortDevices(result.devices);
        result.cancelled = cancelled;
        progress.onProgress(100, "Controllo terminato");
        return result;
    }

    // ---------------------------------------------------------------- indirizzi

    /** Elenca gli indirizzi da controllare, escluso il telefono. */
    static List<String> listHosts(InetAddress local, int prefixLength, String gatewayIp,
                                  Result result) {
        List<String> hosts = new ArrayList<String>();
        byte[] raw = local.getAddress();
        if (raw.length != 4) {
            return hosts;
        }
        int address = toInt(raw);
        int prefix = prefixLength;
        // Reti molto grandi: mi limito al blocco /24 del telefono e lo dichiaro
        if (prefix < 22) {
            prefix = 24;
            result.partial = true;
        }
        if (prefix >= 31) {
            return hosts;
        }
        int mask = -1 << (32 - prefix);
        int network = address & mask;
        int broadcast = network | ~mask;
        int current = network + 1;
        while (current != broadcast && hosts.size() < MAX_HOSTS) {
            if (current != address) {
                hosts.add(toText(current));
            }
            current = current + 1;
        }
        // Il router va controllato anche se sta fuori dal blocco ridotto
        boolean gatewayKnown = gatewayIp != null && gatewayIp.matches("[0-9.]{7,15}");
        if (gatewayKnown && !hosts.contains(gatewayIp) && !gatewayIp.equals(toText(address))) {
            hosts.add(gatewayIp);
        }
        return hosts;
    }

    private static int toInt(byte[] bytes) {
        int value = 0;
        for (byte part : bytes) {
            value = (value << 8) | (part & 0xFF);
        }
        return value;
    }

    private static String toText(int value) {
        return ((value >>> 24) & 0xFF) + "." + ((value >>> 16) & 0xFF) + "."
            + ((value >>> 8) & 0xFF) + "." + (value & 0xFF);
    }

    private static Device deviceFor(Map<String, Device> found, String ip) {
        synchronized (found) {
            Device device = found.get(ip);
            if (device == null) {
                device = new Device(ip);
                found.put(ip, device);
            }
            return device;
        }
    }

    private static boolean isFound(Map<String, Device> found, String ip) {
        synchronized (found) {
            return found.containsKey(ip);
        }
    }

    private static List<Device> snapshot(Map<String, Device> found) {
        synchronized (found) {
            return new ArrayList<Device>(found.values());
        }
    }

    private static void addNeighbours(List<String> hosts, Map<String, String> macs,
                                      Map<String, Device> found) {
        for (String ip : hosts) {
            if (macs.containsKey(ip)) {
                deviceFor(found, ip);
            }
        }
    }

    // ---------------------------------------------------------------- presenza

    private enum PortState { OPEN, REFUSED, SILENT }

    private void findLiveHosts(List<String> hosts, final Map<String, Device> found,
                               final Listener listener) {
        final int total = Math.max(hosts.size(), 1);
        final AtomicInteger done = new AtomicInteger();
        List<Runnable> jobs = new ArrayList<Runnable>();
        for (final String ip : hosts) {
            jobs.add(new Runnable() {
                @Override
                public void run() {
                    if (isAlive(ip)) {
                        deviceFor(found, ip);
                    }
                    int count = done.incrementAndGet();
                    if (count % 8 == 0) {
                        listener.onProgress(2 + count * 22 / total, "Cerco i dispositivi accesi");
                    }
                }
            });
        }
        runAll(jobs);
    }

    private static boolean isAlive(String ip) {
        try {
            if (InetAddress.getByName(ip).isReachable(700)) {
                return true;
            }
        } catch (IOException ignored) {
            // Il ping può essere bloccato: provo comunque con TCP
        }
        // Anche un rifiuto esplicito dimostra che il dispositivo esiste
        if (connect(ip, 80, 500) != PortState.SILENT) {
            return true;
        }
        return connect(ip, 554, 500) != PortState.SILENT;
    }

    private static PortState connect(String ip, int port, int timeout) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(ip, port), timeout);
            return PortState.OPEN;
        } catch (IOException error) {
            String message = String.valueOf(error.getMessage()).toLowerCase(Locale.ROOT);
            if (message.contains("refused")) {
                return PortState.REFUSED;
            }
            return PortState.SILENT;
        } catch (RuntimeException error) {
            return PortState.SILENT;
        }
    }

    private void scanPorts(List<String> hosts, final Map<String, Device> found,
                           final Listener listener) {
        List<Runnable> jobs = new ArrayList<Runnable>();
        final AtomicInteger done = new AtomicInteger();
        final AtomicInteger total = new AtomicInteger(1);
        for (final String ip : hosts) {
            boolean alive = isFound(found, ip);
            // Nelle reti piccole controllo anche chi non ha dato segni di vita
            if (!alive && hosts.size() > 254) {
                continue;
            }
            int wait = 400;
            if (alive) {
                wait = 1000;
            }
            final int timeout = wait;
            for (final int port : TCP_PORTS) {
                jobs.add(new Runnable() {
                    @Override
                    public void run() {
                        PortState state = connect(ip, port, timeout);
                        if (state == PortState.OPEN) {
                            deviceFor(found, ip).addPort(port);
                        } else if (state == PortState.REFUSED) {
                            deviceFor(found, ip);
                        }
                        int count = done.incrementAndGet();
                        if (count % 50 == 0) {
                            listener.onProgress(40 + (int) (count * 39L / total.get()),
                                "Controllo i servizi attivi");
                        }
                    }
                });
            }
        }
        total.set(Math.max(jobs.size(), 1));
        // Mescolo per non concentrare troppe connessioni sullo stesso dispositivo
        Collections.shuffle(jobs);
        runAll(jobs);
    }

    /** Esegue i lavori in parallelo e torna quando sono finiti o la scansione è annullata. */
    private void runAll(List<Runnable> jobs) {
        if (cancelled || jobs.isEmpty()) {
            return;
        }
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(THREADS, jobs.size()));
        activePool = pool;
        for (final Runnable job : jobs) {
            pool.execute(new Runnable() {
                @Override
                public void run() {
                    if (cancelled) {
                        return;
                    }
                    try {
                        job.run();
                    } catch (RuntimeException ignored) {
                        // Una risposta malformata non deve fermare la scansione
                    }
                }
            });
        }
        pool.shutdown();
        try {
            long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(5);
            boolean finished = false;
            while (!finished && System.nanoTime() < deadline) {
                if (cancelled) {
                    pool.shutdownNow();
                    pool.awaitTermination(3, TimeUnit.SECONDS);
                    break;
                }
                finished = pool.awaitTermination(200, TimeUnit.MILLISECONDS);
            }
            if (!finished) {
                pool.shutdownNow();
            }
        } catch (InterruptedException error) {
            cancelled = true;
            pool.shutdownNow();
            Thread.currentThread().interrupt();
        }
        activePool = null;
    }

    // ---------------------------------------------------------------- scoperta UDP

    private static DatagramSocket openUdp(InetAddress local) {
        try {
            DatagramSocket socket = new DatagramSocket(new InetSocketAddress(local, 0));
            socket.setBroadcast(true);
            socket.setSoTimeout(250);
            return socket;
        } catch (IOException error) {
            // Senza UDP restano validi i controlli TCP
            return null;
        }
    }

    private Thread startReceiver(final DatagramSocket socket, final Set<String> hostSet,
                                 final Map<String, Device> found) {
        if (socket == null) {
            return null;
        }
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                receiveLoop(socket, hostSet, found);
            }
        }, "sentinella-udp");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private void receiveLoop(DatagramSocket socket, Set<String> hostSet,
                             Map<String, Device> found) {
        byte[] buffer = new byte[8192];
        while (!socket.isClosed()) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                String ip = packet.getAddress().getHostAddress();
                // Accetto risposte solo dagli indirizzi della rete controllata
                if (hostSet.contains(ip)) {
                    byte[] data = new byte[packet.getLength()];
                    System.arraycopy(packet.getData(), packet.getOffset(), data, 0, data.length);
                    readUdpReply(deviceFor(found, ip), data);
                }
            } catch (SocketTimeoutException timeout) {
                // Nessun pacchetto: riprovo finché il socket resta aperto
            } catch (IOException error) {
                // Errore di un singolo destinatario oppure socket chiuso
            } catch (RuntimeException error) {
                // Pacchetto malformato: lo scarto
            }
        }
    }

    private void stopReceiver(DatagramSocket socket, Thread receiver) {
        if (socket == null) {
            return;
        }
        // Lascio un attimo per le ultime risposte, poi chiudo
        if (!cancelled) {
            pause(600);
        }
        socket.close();
        try {
            receiver.join(1000);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        }
    }

    private static void pause(int milliseconds) {
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        }
    }

    /** Richieste a tutta la rete: multicast e broadcast. Alcuni router le bloccano. */
    private void sendGroupProbes(DatagramSocket socket) {
        if (socket == null || cancelled) {
            return;
        }
        send(socket, buildOnvifProbe(), SSDP_GROUP, ONVIF_PORT);
        send(socket, buildSsdpProbe(), SSDP_GROUP, SSDP_PORT);
        for (String service : MDNS_SERVICES) {
            send(socket, buildMdnsQuery(service), MDNS_GROUP, MDNS_PORT);
        }
        send(socket, buildPpppProbe(), "255.255.255.255", PPPP_PORT);
    }

    /** Le stesse richieste, ripetute a ogni indirizzo: funzionano anche senza multicast. */
    private void sendDirectProbes(DatagramSocket socket, List<String> hosts,
                                  Map<String, Device> found) {
        if (socket == null) {
            return;
        }
        byte[] pppp = buildPpppProbe();
        byte[] onvif = buildOnvifProbe();
        byte[] ssdp = buildSsdpProbe();
        int sent = 0;
        // Due giri per le mini telecamere P2P: UDP può perdere pacchetti
        for (int round = 0; round < 2; round++) {
            for (String ip : hosts) {
                if (cancelled) {
                    return;
                }
                send(socket, pppp, ip, PPPP_PORT);
                if (round == 0 && isFound(found, ip)) {
                    send(socket, onvif, ip, ONVIF_PORT);
                    send(socket, ssdp, ip, SSDP_PORT);
                    for (String service : MDNS_SERVICES) {
                        send(socket, buildMdnsQuery(service), ip, MDNS_PORT);
                    }
                }
                sent = sent + 1;
                // Piccola pausa per non intasare il Wi-Fi
                if (sent % 16 == 0) {
                    pause(4);
                }
            }
            if (!cancelled) {
                pause(700);
            }
        }
    }

    private static void send(DatagramSocket socket, byte[] data, String ip, int port) {
        try {
            socket.send(new DatagramPacket(data, data.length, InetAddress.getByName(ip), port));
        } catch (IOException ignored) {
            // Destinazione non raggiungibile: proseguo con le altre
        } catch (RuntimeException ignored) {
            // Indirizzo non valido per questo socket
        }
    }

    static byte[] buildPpppProbe() {
        return new byte[] {(byte) 0xF1, 0x30, 0x00, 0x00};
    }

    static byte[] buildOnvifProbe() {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            + "<e:Envelope xmlns:e=\"http://www.w3.org/2003/05/soap-envelope\""
            + " xmlns:w=\"http://schemas.xmlsoap.org/ws/2004/08/addressing\""
            + " xmlns:d=\"http://schemas.xmlsoap.org/ws/2005/04/discovery\""
            + " xmlns:dn=\"http://www.onvif.org/ver10/network/wsdl\">"
            + "<e:Header><w:MessageID>uuid:" + UUID.randomUUID() + "</w:MessageID>"
            + "<w:To e:mustUnderstand=\"true\">urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To>"
            + "<w:Action e:mustUnderstand=\"true\">"
            + "http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action></e:Header>"
            + "<e:Body><d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe></e:Body>"
            + "</e:Envelope>";
        return xml.getBytes(StandardCharsets.UTF_8);
    }

    static byte[] buildSsdpProbe() {
        String text = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n"
            + "MAN: \"ssdp:discover\"\r\nMX: 1\r\nST: ssdp:all\r\n\r\n";
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    /** Domanda mDNS di tipo PTR per un servizio, con richiesta di risposta diretta. */
    static byte[] buildMdnsQuery(String service) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] header = {0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0};
        out.write(header, 0, header.length);
        for (String label : (service + ".local").split("\\.")) {
            byte[] bytes = label.getBytes(StandardCharsets.US_ASCII);
            out.write(bytes.length);
            out.write(bytes, 0, bytes.length);
        }
        byte[] tail = {0, 0, 12, (byte) 0x80, 1};
        out.write(tail, 0, tail.length);
        return out.toByteArray();
    }

    /** Interpreta una risposta UDP qualunque e aggiunge gli indizi al dispositivo. */
    static void readUdpReply(Device device, byte[] data) {
        int length = data.length;
        // Risposte PPPP note: 0x41 e 0x42
        if (length >= 4 && (data[0] & 0xFF) == 0xF1) {
            int type = data[1] & 0xFF;
            if (type == 0x41 || type == 0x42) {
                device.addCamera("Risponde al protocollo delle mini telecamere P2P (PPPP)", 85);
            }
            return;
        }
        String text = new String(data, StandardCharsets.ISO_8859_1);
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("probematch")) {
            readOnvifReply(device, text, lower);
            return;
        }
        if (lower.startsWith("http/1.") || lower.startsWith("notify ")) {
            readSsdpReply(device, text, lower);
            return;
        }
        if (length > 12 && (data[2] & 0x80) != 0) {
            readMdnsReply(device, data, lower);
        }
    }

    private static void readOnvifReply(Device device, String text, String lower) {
        if (lower.contains("networkvideotransmitter") || lower.contains("onvif")) {
            device.addCamera("Si dichiara telecamera o videoregistratore di rete (ONVIF)", 90);
        } else {
            device.addNote("Risponde alla scoperta WS-Discovery");
        }
        // Il nome dichiarato sta tra gli "scopes": onvif://www.onvif.org/name/Modello
        int at = lower.indexOf("onvif.org/name/");
        if (at >= 0) {
            int from = at + "onvif.org/name/".length();
            int to = from;
            while (to < text.length() && " <\r\n\t".indexOf(text.charAt(to)) < 0) {
                to = to + 1;
            }
            device.offerName(text.substring(from, to).replace("%20", " "), NAME_MDNS);
        }
    }

    private static void readSsdpReply(Device device, String text, String lower) {
        matchWords(device, lower, "annuncio di rete (SSDP)", 60);
        if (lower.contains("internetgatewaydevice")) {
            device.addNote("Si annuncia come router o modem (UPnP)");
        }
        for (String line : text.split("\r\n")) {
            if (line.toLowerCase(Locale.ROOT).startsWith("location:")) {
                device.addLocation(line.substring(9).trim());
            }
        }
    }

    /** Legge i nomi contenuti in una risposta mDNS e li traduce in indizi. */
    static void readMdnsReply(Device device, byte[] data, String lower) {
        List<String> names = parseDnsNames(data);
        if (names.isEmpty()) {
            return;
        }
        Set<String> services = new TreeSet<String>();
        for (String name : names) {
            String lowerName = name.toLowerCase(Locale.ROOT);
            // Il nome dell'elenco dei servizi non è un servizio dell'apparecchio
            if (lowerName.startsWith("_services._dns-sd")) {
                continue;
            }
            int at = lowerName.indexOf("._tcp");
            if (at < 0) {
                at = lowerName.indexOf("._udp");
            }
            if (at < 0) {
                continue;
            }
            int start = lowerName.lastIndexOf("._", at - 1);
            String service;
            if (start < 0) {
                service = lowerName.substring(0, at + 5);
            } else {
                service = lowerName.substring(start + 1, at + 5);
                // Quello che precede il servizio è il nome scelto per l'apparecchio
                String instance = name.substring(0, start);
                if (!instance.startsWith("_")) {
                    device.offerName(instance, NAME_MDNS);
                }
            }
            services.add(service);
        }
        for (String service : services) {
            applyMdnsService(device, service, lower);
        }
        StringBuilder joined = new StringBuilder();
        for (String name : names) {
            joined.append(name.toLowerCase(Locale.ROOT)).append(' ');
        }
        matchWords(device, joined.toString(), "nome annunciato in rete (mDNS)", 60);
    }

    private static void applyMdnsService(Device device, String service, String lowerPacket) {
        if (service.equals("_rtsp._tcp")) {
            device.addCamera("Annuncia un flusso video (servizio _rtsp)", 55);
        } else if (service.equals("_axis-video._tcp")) {
            device.addCamera("Si annuncia come telecamera Axis", 90);
        } else if (service.equals("_googlecast._tcp")) {
            device.addMicrophone("Altoparlante, TV o Chromecast (Google Cast)");
        } else if (service.equals("_sonos._tcp")) {
            device.addMicrophone("Altoparlante Sonos");
        } else if (service.equals("_amzn-wplay._tcp")) {
            device.addMicrophone("Dispositivo Amazon (Echo o Fire TV)");
        } else if (service.equals("_airplay._tcp") || service.equals("_raop._tcp")) {
            // Il modello dichiarato distingue un computer da un altoparlante o da una TV
            if (lowerPacket.contains("model=mac") || lowerPacket.contains("model=imac")) {
                device.addOrdinary("Computer Apple");
            } else if (lowerPacket.contains("model=audioaccessory")) {
                device.addMicrophone("Altoparlante Apple HomePod");
            } else {
                device.addMicrophone("Apparecchio AirPlay (Apple TV, TV o altoparlante)");
            }
        } else if (service.equals("_hap._tcp")) {
            device.addSmart("Accessorio per la casa smart (HomeKit)");
        } else if (service.equals("_ipp._tcp") || service.equals("_printer._tcp")) {
            device.addOrdinary("Stampante");
        } else {
            device.addNote("Servizio annunciato: " + clean(service, 40));
        }
    }

    /** Estrae tutti i nomi (proprietari e destinazioni PTR/SRV) da un messaggio DNS. */
    static List<String> parseDnsNames(byte[] data) {
        List<String> names = new ArrayList<String>();
        try {
            int questions = readShort(data, 4);
            int records = readShort(data, 6) + readShort(data, 8) + readShort(data, 10);
            int[] position = {12};
            for (int index = 0; index < questions; index++) {
                readDnsName(data, position);
                position[0] = position[0] + 4;
            }
            for (int index = 0; index < records && index < 64; index++) {
                String owner = readDnsName(data, position);
                int type = readShort(data, position[0]);
                int size = readShort(data, position[0] + 8);
                int start = position[0] + 10;
                if (start + size > data.length) {
                    break;
                }
                addName(names, owner);
                if (type == 12) {
                    int[] inner = {start};
                    addName(names, readDnsName(data, inner));
                } else if (type == 33 && size > 6) {
                    int[] inner = {start + 6};
                    addName(names, readDnsName(data, inner));
                }
                position[0] = start + size;
            }
        } catch (RuntimeException malformed) {
            // Messaggio troncato o non valido: tengo i nomi letti fin qui
        }
        return names;
    }

    private static void addName(List<String> names, String name) {
        if (!name.isEmpty() && !names.contains(name)) {
            names.add(name);
        }
    }

    private static int readShort(byte[] data, int index) {
        return ((data[index] & 0xFF) << 8) | (data[index + 1] & 0xFF);
    }

    /** Legge un nome DNS, seguendo i puntatori di compressione senza cadere in cicli. */
    private static String readDnsName(byte[] data, int[] position) {
        StringBuilder name = new StringBuilder();
        int index = position[0];
        int jumps = 0;
        boolean jumped = false;
        while (true) {
            int length = data[index] & 0xFF;
            if (length == 0) {
                index = index + 1;
                break;
            }
            if ((length & 0xC0) == 0xC0) {
                int target = ((length & 0x3F) << 8) | (data[index + 1] & 0xFF);
                if (!jumped) {
                    position[0] = index + 2;
                    jumped = true;
                }
                jumps = jumps + 1;
                if (jumps > 16) {
                    throw new IllegalArgumentException("Troppi puntatori");
                }
                index = target;
                continue;
            }
            if (name.length() > 0) {
                name.append('.');
            }
            name.append(new String(data, index + 1, length, StandardCharsets.UTF_8));
            index = index + 1 + length;
            if (name.length() > 255) {
                throw new IllegalArgumentException("Nome troppo lungo");
            }
        }
        if (!jumped) {
            position[0] = index;
        }
        return name.toString();
    }

    // ---------------------------------------------------------------- servizi

    private void fingerprint(Map<String, Device> found) {
        List<Runnable> jobs = new ArrayList<Runnable>();
        for (final Device device : snapshot(found)) {
            jobs.add(new Runnable() {
                @Override
                public void run() {
                    resolveName(device);
                }
            });
            for (final String location : device.getLocations()) {
                jobs.add(new Runnable() {
                    @Override
                    public void run() {
                        probeUpnp(device, location);
                    }
                });
            }
            for (final int port : RTSP_PORTS) {
                if (device.hasPort(port)) {
                    jobs.add(new Runnable() {
                        @Override
                        public void run() {
                            probeRtsp(device, port);
                        }
                    });
                }
            }
            for (final int port : HTTP_PORTS) {
                if (device.hasPort(port)) {
                    jobs.add(new Runnable() {
                        @Override
                        public void run() {
                            probeHttp(device, port, false);
                        }
                    });
                }
            }
            for (final int port : HTTPS_PORTS) {
                if (device.hasPort(port)) {
                    jobs.add(new Runnable() {
                        @Override
                        public void run() {
                            probeHttp(device, port, true);
                        }
                    });
                }
            }
            for (final int port : BANNER_PORTS) {
                if (device.hasPort(port)) {
                    jobs.add(new Runnable() {
                        @Override
                        public void run() {
                            probeBanner(device, port);
                        }
                    });
                }
            }
        }
        runAll(jobs);
    }

    private static void resolveName(Device device) {
        try {
            String name = InetAddress.getByName(device.ip).getCanonicalHostName();
            if (!name.equals(device.ip) && !name.startsWith("localhost")) {
                device.offerName(name, NAME_HOST);
                matchWords(device, name.toLowerCase(Locale.ROOT), "nome di rete", 60);
            }
        } catch (IOException ignored) {
            // Nessun nome disponibile
        }
    }

    /** Legge la scheda UPnP, ma solo se sta sul dispositivo che l'ha annunciata. */
    private static void probeUpnp(Device device, String location) {
        try {
            URI uri = URI.create(location);
            if (!device.ip.equals(uri.getHost()) || !"http".equalsIgnoreCase(uri.getScheme())) {
                return;
            }
            int port = uri.getPort();
            if (port == -1) {
                port = 80;
            }
            String path = uri.getRawPath();
            if (path == null || path.isEmpty()) {
                path = "/";
            }
            if (uri.getRawQuery() != null) {
                path = path + "?" + uri.getRawQuery();
            }
            String reply;
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(device.ip, port), 1500);
                reply = talk(socket, httpRequest(device.ip, path));
            }
            readUpnpDescription(device, reply);
        } catch (IOException ignored) {
            // Scheda non leggibile: restano gli altri indizi
        } catch (IllegalArgumentException ignored) {
            // Indirizzo della scheda scritto male
        }
    }

    static void readUpnpDescription(Device device, String reply) {
        String friendlyName = between(reply, "<friendlyName>", "</friendlyName>");
        device.offerName(friendlyName, NAME_UPNP);
        String summary = friendlyName + " " + between(reply, "<manufacturer>", "</manufacturer>")
            + " " + between(reply, "<modelName>", "</modelName>")
            + " " + between(reply, "<modelDescription>", "</modelDescription>")
            + " " + between(reply, "<deviceType>", "</deviceType>");
        String lower = summary.toLowerCase(Locale.ROOT);
        matchWords(device, lower, "scheda del dispositivo (UPnP)", 60);
        if (lower.contains("internetgatewaydevice")) {
            device.addNote("Si annuncia come router o modem (UPnP)");
        }
        String model = clean(between(reply, "<manufacturer>", "</manufacturer>") + " "
            + between(reply, "<modelName>", "</modelName>"), 60);
        if (!model.isEmpty()) {
            device.addNote("Modello dichiarato: " + model);
        }
    }

    private static void probeRtsp(Device device, int port) {
        String request = "OPTIONS rtsp://" + device.ip + ":" + port + "/ RTSP/1.0\r\n"
            + "CSeq: 1\r\nUser-Agent: Sentinella\r\n\r\n";
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(device.ip, port), 1500);
            String reply = talk(socket, request);
            if (reply.startsWith("RTSP/")) {
                device.confirmRtsp(port);
                device.addCamera("Trasmette video in rete (servizio RTSP attivo)", 65);
                matchWords(device, reply.toLowerCase(Locale.ROOT), "servizio video", 60);
            }
        } catch (IOException ignored) {
            // Porta aperta ma muta: resta l'indizio debole della porta
        }
    }

    private static void probeHttp(Device device, int port, boolean secure) {
        try {
            String reply;
            if (secure) {
                reply = talkTls(device, port);
            } else {
                try (Socket socket = new Socket()) {
                    socket.connect(new InetSocketAddress(device.ip, port), 1500);
                    reply = talk(socket, httpRequest(device.ip, "/"));
                }
            }
            readHttpReply(device, reply);
        } catch (Exception ignored) {
            // Servizio non HTTP oppure TLS non compatibile
        }
    }

    /** Intestazioni e titolo contano molto; una parola nel corpo della pagina conta poco. */
    static void readHttpReply(Device device, String reply) {
        if (!reply.startsWith("HTTP/")) {
            return;
        }
        int split = reply.indexOf("\r\n\r\n");
        String headers = reply;
        String body = "";
        if (split >= 0) {
            headers = reply.substring(0, split);
            body = reply.substring(split + 4);
        }
        String title = between(body, "<title>", "</title>");
        device.offerName(title, NAME_TITLE);
        String strong = (headers + " " + title).toLowerCase(Locale.ROOT);
        matchWords(device, strong, "intestazione o titolo della pagina web", 60);
        matchWords(device, body.toLowerCase(Locale.ROOT), "testo della pagina web", 30);
        String server = clean(headerValue(headers, "server"), 50);
        if (!server.isEmpty()) {
            device.addNote("Server web: " + server);
        }
    }

    private static String headerValue(String headers, String name) {
        for (String line : headers.split("\r\n")) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase(name)) {
                return line.substring(colon + 1).trim();
            }
        }
        return "";
    }

    /** Legge passivamente il messaggio di benvenuto: non invia nulla e non tenta accessi. */
    private static void probeBanner(Device device, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(device.ip, port), 1500);
            String banner = talk(socket, null);
            readBanner(device, port, banner);
        } catch (IOException ignored) {
            // Nessun messaggio: resta l'indizio della porta
        }
    }

    static void readBanner(Device device, int port, String banner) {
        String lower = banner.toLowerCase(Locale.ROOT);
        if (port == 5900 && banner.startsWith("RFB ")) {
            device.addRemote("Permette di vedere e comandare lo schermo a distanza (VNC)");
            return;
        }
        if (port == 22 && banner.startsWith("SSH-")) {
            device.addNote("Servizio SSH: " + clean(banner, 40));
            return;
        }
        if (port == 23) {
            matchWords(device, lower, "messaggio di benvenuto Telnet", 60);
        }
    }

    private static String httpRequest(String ip, String path) {
        return "GET " + path + " HTTP/1.1\r\nHost: " + ip + "\r\n"
            + "User-Agent: Sentinella\r\nAccept: */*\r\nConnection: close\r\n\r\n";
    }

    /**
     * Le telecamere usano certificati autofirmati, quindi qui non vengono verificati.
     * È accettabile perché leggo solo la pagina iniziale e non invio dati riservati.
     */
    private static String talkTls(Device device, int port) throws Exception {
        TrustManager[] acceptAll = {
            new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String type) {
                    // Nessuna verifica: vedi commento del metodo
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String type) {
                    // Nessuna verifica: vedi commento del metodo
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }
        };
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, acceptAll, new SecureRandom());
        try (SSLSocket socket = (SSLSocket) context.getSocketFactory().createSocket()) {
            socket.connect(new InetSocketAddress(device.ip, port), 1500);
            socket.setSoTimeout(3000);
            socket.startHandshake();
            // Il certificato riporta spesso il nome del produttore
            Certificate[] chain = socket.getSession().getPeerCertificates();
            if (chain.length > 0 && chain[0] instanceof X509Certificate) {
                String subject = ((X509Certificate) chain[0]).getSubjectX500Principal().getName();
                matchWords(device, subject.toLowerCase(Locale.ROOT), "certificato HTTPS", 60);
            }
            return talk(socket, httpRequest(device.ip, "/"));
        }
    }

    /** Invia una richiesta (se c'è) e legge la risposta, con limiti di tempo e di dimensione. */
    private static String talk(Socket socket, String request) throws IOException {
        socket.setSoTimeout(2000);
        if (request != null) {
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
        }
        InputStream input = socket.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[2048];
        long deadline = System.nanoTime() + 5000000000L;
        while (out.size() < MAX_BYTES && System.nanoTime() < deadline) {
            int count;
            try {
                count = input.read(buffer);
            } catch (SocketTimeoutException timeout) {
                break;
            }
            if (count < 0) {
                break;
            }
            out.write(buffer, 0, count);
            String partial = out.toString("ISO-8859-1");
            // RTSP lascia aperta la connessione: mi fermo a fine intestazioni
            if (partial.startsWith("RTSP/") && partial.contains("\r\n\r\n")) {
                break;
            }
            // Messaggi di benvenuto: basta la prima riga
            if (request == null && partial.indexOf('\n') >= 0) {
                break;
            }
        }
        return out.toString("ISO-8859-1");
    }

    /** Cerca le parole rivelatrici e aggiunge l'indizio corrispondente. */
    static void matchWords(Device device, String lowerText, String source, int cameraPoints) {
        for (String word : CAMERA_WORDS) {
            if (lowerText.contains(word)) {
                device.addCamera("Compare \"" + word + "\" in: " + source, cameraPoints);
                break;
            }
        }
        for (String word : MICROPHONE_WORDS) {
            if (lowerText.contains(word)) {
                device.addMicrophone("Compare \"" + word + "\" in: " + source);
                break;
            }
        }
        for (String word : SMART_WORDS) {
            if (lowerText.contains(word)) {
                device.addSmart("Compare \"" + word + "\" in: " + source);
                break;
            }
        }
    }

    private static String between(String text, String start, String end) {
        String lower = text.toLowerCase(Locale.ROOT);
        int from = lower.indexOf(start.toLowerCase(Locale.ROOT));
        if (from < 0) {
            return "";
        }
        from = from + start.length();
        int to = lower.indexOf(end.toLowerCase(Locale.ROOT), from);
        if (to < 0) {
            return "";
        }
        return text.substring(from, to).trim();
    }

    /** Toglie i caratteri di controllo e accorcia: i testi arrivano da apparecchi sconosciuti. */
    static String clean(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (int index = 0; index < text.length() && out.length() < maxLength; index++) {
            char letter = text.charAt(index);
            if (letter >= ' ' && letter != 127) {
                out.append(letter);
            } else {
                out.append(' ');
            }
        }
        return out.toString().trim();
    }

    // ---------------------------------------------------------------- porte

    /** Una porta aperta, da sola, è un indizio e non una prova. */
    static void applyPortHints(Device device) {
        if (device.hasPort(554) && !device.isRtspConfirmed(554)) {
            device.addCamera("Porta video 554 aperta (flusso non confermato)", 30);
        }
        if (device.hasPort(10554) && !device.isRtspConfirmed(10554)) {
            device.addCamera("Porta video 10554 aperta (flusso non confermato)", 30);
        }
        if (device.hasPort(8554) && !device.isRtspConfirmed(8554)) {
            device.addCameraWeak("Porta 8554 aperta, usata anche per i flussi video", 20);
        }
        if (device.hasPort(37777)) {
            device.addCamera("Porta 37777 aperta, tipica di telecamere e registratori Dahua", 40);
        }
        if (device.hasPort(34567)) {
            device.addCamera("Porta 34567 aperta, tipica di telecamere e registratori XMeye", 40);
        }
        if (device.hasPort(8000)) {
            device.addCameraWeak("Porta 8000 aperta, usata anche da Hikvision", 10);
        }
        if (device.hasPort(9000)) {
            device.addCameraWeak("Porta 9000 aperta, usata anche da Reolink", 10);
        }
        if (device.hasPort(8899)) {
            device.addCameraWeak("Porta 8899 aperta, usata anche da alcune telecamere", 10);
        }
        if (device.hasPort(8009)) {
            device.addMicrophone("Altoparlante, TV o Chromecast (Google Cast, porta 8009)");
        }
        if (device.hasPort(1400)) {
            device.addMicrophone("Porta 1400 aperta, tipica degli altoparlanti Sonos");
        }
        if (device.hasPort(6668)) {
            device.addSmart("Porta 6668 aperta: apparecchio smart Tuya (presa, lampadina, "
                + "sensore o anche telecamera)");
        }
        if (device.hasPort(23)) {
            device.addRemote("Telnet aperto: accesso remoto non cifrato, frequente in "
                + "telecamere e apparecchi economici");
        }
        if (device.hasPort(5900)) {
            device.addRemote("Porta 5900 aperta: controllo dello schermo a distanza (VNC)");
        }
        if (device.hasPort(3389)) {
            device.addRemote("Porta 3389 aperta: desktop remoto di un computer");
        }
        if (device.hasPort(22)) {
            device.addNote("SSH attivo: di solito un computer, un NAS o un router");
        }
    }

    // ---------------------------------------------------------------- MAC

    private static void applyMac(Device device, String mac) {
        device.mac = mac;
        String vendor = RadioRules.cameraVendor(mac);
        if (vendor != null) {
            device.vendor = vendor;
            device.addCamera("Scheda di rete di un produttore di telecamere: " + vendor, 70);
        } else if (RadioRules.isRandomMac(mac)) {
            device.addNote("Indirizzo casuale: di solito è un telefono, un tablet o un computer");
        }
    }

    /**
     * Indirizzi che dichiarano lo stesso MAC del router. Può essere un'intercettazione
     * del traffico (ARP spoofing), ma anche un ripetitore Wi-Fi o un router con più indirizzi.
     */
    static List<String> sharedGatewayMac(Map<String, String> macs, String gatewayIp,
                                         Set<String> hostSet) {
        List<String> shared = new ArrayList<String>();
        String gatewayMac = macs.get(gatewayIp);
        if (gatewayMac == null) {
            return shared;
        }
        for (Map.Entry<String, String> entry : macs.entrySet()) {
            boolean other = !entry.getKey().equals(gatewayIp);
            if (other && hostSet.contains(entry.getKey())
                    && entry.getValue().equalsIgnoreCase(gatewayMac)) {
                shared.add(entry.getKey());
            }
        }
        Collections.sort(shared);
        return shared;
    }

    /** Legge la tabella dei vicini del sistema. Su alcune versioni di Android è vietato. */
    private static class SystemNeighbours implements NeighbourSource {
        @Override
        public Map<String, String> read() {
            Map<String, String> macs = new HashMap<String, String>();
            try {
                Process process = new ProcessBuilder("ip", "neigh", "show")
                    .redirectErrorStream(true).start();
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line = reader.readLine();
                    while (line != null) {
                        parseNeighbour(line, macs);
                        line = reader.readLine();
                    }
                } finally {
                    process.destroy();
                }
            } catch (IOException ignored) {
                // Comando assente o vietato: provo con il file di sistema
            } catch (RuntimeException ignored) {
                // Accesso negato dal sistema
            }
            if (macs.isEmpty()) {
                readArpFile(macs);
            }
            return macs;
        }
    }

    private static void readArpFile(Map<String, String> macs) {
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/net/arp"))) {
            String line = reader.readLine();
            while (line != null) {
                String[] parts = line.trim().split("\\s+");
                if (parts.length >= 4) {
                    addMac(macs, parts[0], parts[3]);
                }
                line = reader.readLine();
            }
        } catch (IOException ignored) {
            // Accesso negato da Android 10 in poi
        } catch (RuntimeException ignored) {
            // Accesso negato dal sistema
        }
    }

    /** Riga di "ip neigh": indirizzo, poi "lladdr" seguito dal MAC. */
    static void parseNeighbour(String line, Map<String, String> macs) {
        String[] parts = line.trim().split("\\s+");
        for (int index = 1; index < parts.length - 1; index++) {
            if (parts[index].equals("lladdr")) {
                addMac(macs, parts[0], parts[index + 1]);
            }
        }
    }

    private static void addMac(Map<String, String> macs, String ip, String mac) {
        if (RadioRules.isMac(mac) && !mac.equals("00:00:00:00:00:00") && ip.indexOf('.') > 0) {
            macs.put(ip, mac.toUpperCase(Locale.ROOT));
        }
    }

    // ---------------------------------------------------------------- ordine

    private static void sortDevices(List<Device> devices) {
        Collections.sort(devices, new Comparator<Device>() {
            @Override
            public int compare(Device first, Device second) {
                int byLevel = first.getLevel().compareTo(second.getLevel());
                if (byLevel != 0) {
                    return byLevel;
                }
                int byScore = Integer.compare(second.getCameraScore(), first.getCameraScore());
                if (byScore != 0) {
                    return byScore;
                }
                return Long.compare(ipNumber(first.ip), ipNumber(second.ip));
            }
        });
    }

    private static long ipNumber(String ip) {
        long value = 0;
        for (String part : ip.split("\\.")) {
            value = value * 256 + Long.parseLong(part);
        }
        return value;
    }
}
