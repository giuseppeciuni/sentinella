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
import java.util.Arrays;
import java.util.Collection;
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
import java.util.concurrent.RejectedExecutionException;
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

    /**
     * Porta avanti la barra di chi ascolta, e solo avanti: i lavori in parallelo finiscono in
     * disordine, e una barra che torna indietro sembra ripartire. Chi ascolta riceve i numeri
     * uno per volta, nell'ordine in cui crescono.
     */
    private static final class Forward implements Listener {
        private final Listener target;
        private int shown = -1;

        Forward(Listener target) {
            this.target = target;
        }

        @Override
        public synchronized void onProgress(int percent, String message) {
            if (percent <= shown) {
                return;
            }
            shown = percent;
            target.onProgress(percent, message);
        }
    }

    /** Fonte degli indirizzi MAC dei vicini. Sostituibile nei collaudi. */
    interface NeighbourSource {
        Map<String, String> read();
    }

    /** Fonte dei nomi dei produttori, ricavati dagli indirizzi MAC. */
    public interface VendorSource {
        Map<String, Vendors.Maker> find(Collection<String> macs);
    }

    /** Risposta alla domanda "questo dispositivo è ancora qui?". */
    public enum Presence { HERE, GONE, UNSURE }

    /** Pagina web offerta da un dispositivo: di solito è quella di amministrazione. */
    public static class WebPage {
        public final String url;
        /** Vero se è il dispositivo stesso a indicarla come propria pagina di gestione. */
        public final boolean declared;

        WebPage(String url, boolean declared) {
            this.url = url;
            this.declared = declared;
        }
    }

    /** Che cosa sembra essere un dispositivo. */
    public enum Kind { CAMERA, MICROPHONE, SMART, ROUTER, REMOTE, ORDINARY, UNKNOWN }

    /** Quanto deve preoccupare. */
    public enum Level { ALERT, WARN, NONE }

    public static final int CAMERA_LIKELY = 60;
    public static final int CAMERA_POSSIBLE = 25;
    private static final int WEAK_CAP = 20;

    /**
     * Un dato tecnico così come l'apparecchio l'ha dato, con la domanda da cui viene. Non
     * cambia il giudizio, non si salva nel censimento: serve solo alla scheda tecnica.
     */
    public static class Datum {
        public final String topic;
        public final String name;
        public final String value;
        /** Da dove viene: "mDNS", "UPnP", "HTTP :8080"... */
        public final String source;

        Datum(String topic, String name, String value, String source) {
            this.topic = topic;
            this.name = name;
            this.value = value;
            this.source = source;
        }
    }

    // Argomenti dei dati tecnici
    public static final String ANSWER = "answer";
    public static final String PORT = "port";
    public static final String WEB = "web";
    public static final String CERT = "cert";
    public static final String NAME = "name";
    public static final String IDENTITY = "identity";
    public static final String VIDEO = "video";
    public static final String SERVICE = "service";

    /** Dispositivo trovato in rete, con gli indizi raccolti. */
    public static class Device {
        private static final int MAX_NOTES = 20;
        private static final int MAX_PAGES = 6;
        // Limiti della scheda tecnica: un apparecchio ostile non deve farla crescere
        static final int MAX_DATA = 160;
        static final int MAX_DATA_SAME = 24;
        static final int MAX_DATA_CHARS = 16000;
        static final int MAX_VALUE = 160;
        // Se un apparecchio comune dichiara più cose, vince la più specifica
        private static final Symbol[] ORDINARY_ORDER = {
            Symbol.PRINTER, Symbol.CONSOLE, Symbol.STORAGE, Symbol.WATCH, Symbol.HEADPHONES,
            Symbol.PHONE, Symbol.COMPUTER
        };

        public final String ip;
        public String mac = "";
        public String vendor = "";
        /** Che cosa produce di solito quella marca, oppure null se fa un po' di tutto. */
        public Symbol vendorSymbol = null;
        public boolean gateway = false;
        /** Chiave assegnata dal censimento; vuota se il dispositivo non è ancora censito. */
        public String key = "";
        private String name = "";
        private int namePriority = 0;
        private boolean answered = false;
        private boolean talkative = false;
        private Symbol guess = null;
        private final TreeSet<Integer> openPorts = new TreeSet<Integer>();
        private final Map<String, Integer> cameraStrong = new LinkedHashMap<String, Integer>();
        private final Map<String, Integer> cameraWeak = new LinkedHashMap<String, Integer>();
        private final Set<String> microphone = new LinkedHashSet<String>();
        private final Set<String> smart = new LinkedHashSet<String>();
        private final Set<String> remote = new LinkedHashSet<String>();
        private final Map<String, Symbol> ordinary = new LinkedHashMap<String, Symbol>();
        private final Set<String> notes = new LinkedHashSet<String>();
        private final Set<Symbol> hints = new LinkedHashSet<Symbol>();
        private final Map<String, WebPage> pages = new LinkedHashMap<String, WebPage>();
        private final Set<String> locations = new LinkedHashSet<String>();
        private final Set<Integer> rtspConfirmed = new TreeSet<Integer>();
        private final List<Datum> data = new ArrayList<Datum>();
        private int dataChars = 0;
        private final List<Ports.Open> services = new ArrayList<Ports.Open>();
        /** Vero se viene dallo sguardo da vicino e non da un controllo di tutta la rete. */
        public boolean examined = false;
        /** Vero se lo sguardo da vicino si è fermato prima di aver chiesto tutto. */
        public boolean examinedPartly = false;
        /** Porte aperte oltre quelle descritte, nello sguardo da vicino. */
        public int moreOpen = 0;

        /** Lingua in cui scrivere gli indizi: la sceglie chi avvia il controllo. */
        Lang lang = Lang.IT;

        Device(String ip) {
            this.ip = ip;
        }

        /** Sceglie il testo nella lingua del controllo. */
        String t(String italian, String english) {
            return lang.pick(italian, english);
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

        synchronized void addOrdinary(String text, Symbol symbol) {
            ordinary.put(text, symbol);
        }

        /** Aggiunge un dato tecnico, ripulito e dentro i limiti; uguali e vuoti non contano. */
        synchronized void fact(String topic, String name, String value, String source) {
            String cleanValue = clean(value, MAX_VALUE);
            if (cleanValue.isEmpty() || data.size() >= MAX_DATA) {
                return;
            }
            String cleanName = clean(name, 40);
            String cleanSource = clean(source, 40);
            int same = 0;
            for (Datum datum : data) {
                if (datum.topic.equals(topic) && datum.source.equals(cleanSource)) {
                    if (datum.name.equals(cleanName) && datum.value.equals(cleanValue)) {
                        return;
                    }
                    same = same + 1;
                }
            }
            int size = cleanName.length() + cleanValue.length() + cleanSource.length();
            if (same >= MAX_DATA_SAME || dataChars + size > MAX_DATA_CHARS) {
                return;
            }
            dataChars = dataChars + size;
            data.add(new Datum(topic, cleanName, cleanValue, cleanSource));
        }

        /** I dati tecnici raccolti, nell'ordine in cui sono arrivati. */
        public synchronized List<Datum> getData() {
            return new ArrayList<Datum>(data);
        }

        /** Porte descritte dallo sguardo da vicino; vuoto dopo un controllo normale. */
        public synchronized List<Ports.Open> getServices() {
            return new ArrayList<Ports.Open>(services);
        }

        synchronized void setServices(List<Ports.Open> found) {
            services.clear();
            services.addAll(found);
        }

        synchronized void addNote(String text) {
            if (notes.size() < MAX_NOTES) {
                notes.add(text);
            }
        }

        /** Precisa il simbolo, senza cambiare il giudizio sul dispositivo. */
        synchronized void addHint(Symbol symbol) {
            hints.add(symbol);
        }

        /** Ipotesi da mostrare se il dispositivo resta non identificato. */
        synchronized void suggest(Symbol symbol) {
            if (guess == null) {
                guess = symbol;
            }
        }

        synchronized void offerVendor(String candidate, Symbol symbol) {
            if (vendor.isEmpty()) {
                vendor = candidate;
                vendorSymbol = symbol;
            }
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

        /** Segna che ha risposto di persona, e non solo che compare nella tabella dei vicini. */
        synchronized void markAnswered() {
            answered = true;
            talkative = true;
        }

        synchronized boolean hasAnswered() {
            return answered;
        }

        /** Vero se di solito risponde: allora il suo silenzio vuol dire che non c'è più. */
        public synchronized boolean isTalkative() {
            return talkative;
        }

        synchronized void addPage(String url, boolean declared) {
            WebPage previous = pages.get(url);
            boolean better = previous == null || (declared && !previous.declared);
            if (better && (previous != null || pages.size() < MAX_PAGES)) {
                pages.put(url, new WebPage(url, declared));
            }
        }

        /** Pagine web del dispositivo, la più adatta per prima. Vuoto se non ne offre. */
        public synchronized List<WebPage> getPages() {
            List<WebPage> sorted = new ArrayList<WebPage>(pages.values());
            Collections.sort(sorted, new Comparator<WebPage>() {
                @Override
                public int compare(WebPage first, WebPage second) {
                    return Integer.compare(pageRank(first), pageRank(second));
                }
            });
            return sorted;
        }

        /** Indirizzo della pagina di amministrazione, vuoto se il dispositivo non ne ha una. */
        public String getAdminUrl() {
            List<WebPage> sorted = getPages();
            if (sorted.isEmpty()) {
                return "";
            }
            return sorted.get(0).url;
        }

        /** Come offerName, e ricorda nella scheda tecnica da dove viene il nome. */
        void offerName(String candidate, int priority, String source) {
            fact(NAME, source, candidate, source);
            offerName(candidate, priority);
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

        /** Porta aperta da cui di solito esce il video; quella normale se non ne ha nessuna. */
        public synchronized int getVideoPort() {
            for (int port : RTSP_PORTS) {
                if (openPorts.contains(port)) {
                    return port;
                }
            }
            return RTSP_PORTS[0];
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

        /** Simbolo da mostrare: più preciso del tipo, ma sempre coerente con esso. */
        public synchronized Symbol getSymbol() {
            Kind kind = getKind();
            if (kind == Kind.CAMERA) {
                return firstHint(Symbol.CAMERA, Symbol.DOORBELL, Symbol.RECORDER,
                    Symbol.MINI_CAMERA);
            }
            if (kind == Kind.MICROPHONE) {
                return firstHint(Symbol.SPEAKER, Symbol.BABY_MONITOR, Symbol.TV);
            }
            if (kind == Kind.SMART) {
                return firstHint(Symbol.SMART, Symbol.VACUUM);
            }
            if (kind == Kind.ROUTER) {
                return Symbol.ROUTER;
            }
            if (kind == Kind.REMOTE) {
                return Symbol.COMPUTER;
            }
            if (kind == Kind.ORDINARY) {
                for (Symbol symbol : ORDINARY_ORDER) {
                    if (ordinary.containsValue(symbol)) {
                        return symbol;
                    }
                }
            }
            if (guess != null) {
                return guess;
            }
            return Symbol.UNKNOWN;
        }

        private Symbol firstHint(Symbol fallback, Symbol... specific) {
            for (Symbol symbol : specific) {
                if (hints.contains(symbol)) {
                    return symbol;
                }
            }
            return fallback;
        }

        /** Vero se il simbolo è solo un'ipotesi: va mostrato con un "forse". */
        public synchronized boolean isGuess() {
            Kind kind = getKind();
            if (kind == Kind.CAMERA) {
                return getLevel() != Level.ALERT;
            }
            if (kind == Kind.MICROPHONE) {
                return !hints.contains(getSymbol());
            }
            if (kind == Kind.UNKNOWN) {
                return guess != null;
            }
            return kind == Kind.REMOTE;
        }

        /** Descrizione breve, in parole semplici. */
        public String getTitle() {
            return getTitle(Lang.IT);
        }

        /** Descrizione breve nella lingua chiesta, qualunque fosse quella del controllo. */
        public synchronized String getTitle(Lang lang) {
            Kind kind = getKind();
            if (kind == Kind.CAMERA) {
                if (getCameraScore() >= CAMERA_LIKELY) {
                    return lang.pick("Probabile telecamera", "Probable camera");
                }
                return lang.pick("Possibile telecamera, da verificare",
                    "Possible camera, to be checked");
            }
            if (kind == Kind.MICROPHONE) {
                return lang.pick("Apparecchio che può avere un microfono",
                    "Device that may have a microphone");
            }
            if (kind == Kind.SMART) {
                return lang.pick("Dispositivo smart di tipo non chiaro",
                    "Smart device of unclear type");
            }
            if (kind == Kind.ROUTER) {
                return lang.pick("Router della rete", "Network router");
            }
            if (kind == Kind.REMOTE) {
                return lang.pick("Apparecchio comandabile a distanza",
                    "Remotely controllable device");
            }
            if (kind == Kind.ORDINARY) {
                Symbol symbol = getSymbol();
                for (Map.Entry<String, Symbol> entry : ordinary.entrySet()) {
                    if (entry.getValue() == symbol) {
                        return ordinaryTitle(entry.getKey(), symbol, lang);
                    }
                }
            }
            return lang.pick("Dispositivo non identificato", "Unidentified device");
        }

        /** L'indizio è scritto nella lingua del controllo: qui lo si porta in quella chiesta. */
        private static String ordinaryTitle(String text, Symbol symbol, Lang lang) {
            for (String[] pair : ORDINARY_TITLES) {
                if (text.equals(pair[0]) || text.equals(pair[1])) {
                    return lang.pick(pair[0], pair[1]);
                }
            }
            if (text.equals(symbol.label(Lang.IT)) || text.equals(symbol.label(Lang.EN))) {
                return symbol.label(lang);
            }
            return text;
        }

        /** Tutti gli indizi, dai più importanti ai meno importanti. */
        public synchronized List<String> getEvidence() {
            List<String> all = new ArrayList<String>();
            all.addAll(cameraStrong.keySet());
            all.addAll(cameraWeak.keySet());
            all.addAll(microphone);
            all.addAll(smart);
            all.addAll(remote);
            all.addAll(ordinary.keySet());
            all.addAll(notes);
            return all;
        }

        /**
         * Aggiunge ciò che si era capito dello stesso apparecchio in un controllo precedente:
         * una risposta persa per strada non deve farlo sembrare più innocuo di prima.
         */
        synchronized void absorb(Device old) {
            for (String[] row : old.save()) {
                // Le porte e le pagine valgono solo se le ho ricontrollate adesso
                if (!row[0].equals("port") && !row[0].equals("page")) {
                    load(row);
                }
            }
        }

        /** Come absorb, ma comprese porte e pagine: chi è già noto non viene reinterrogato. */
        synchronized void resume(Device old) {
            for (String[] row : old.save()) {
                load(row);
            }
        }

        /** Tutto ciò che si sa del dispositivo, in righe di testo: servono al censimento. */
        synchronized List<String[]> save() {
            List<String[]> rows = new ArrayList<String[]>();
            rows.add(new String[] {"name", String.valueOf(namePriority), name});
            String makes = "";
            if (vendorSymbol != null) {
                makes = vendorSymbol.name();
            }
            rows.add(new String[] {"vendor", vendor, makes});
            if (talkative) {
                rows.add(new String[] {"talkative"});
            }
            if (guess != null) {
                rows.add(new String[] {"guess", guess.name()});
            }
            for (Map.Entry<String, Integer> entry : cameraStrong.entrySet()) {
                rows.add(new String[] {"camera", String.valueOf(entry.getValue()), entry.getKey()});
            }
            for (Map.Entry<String, Integer> entry : cameraWeak.entrySet()) {
                rows.add(new String[] {"weak", String.valueOf(entry.getValue()), entry.getKey()});
            }
            for (String text : microphone) {
                rows.add(new String[] {"microphone", text});
            }
            for (String text : smart) {
                rows.add(new String[] {"smart", text});
            }
            for (String text : remote) {
                rows.add(new String[] {"remote", text});
            }
            for (Map.Entry<String, Symbol> entry : ordinary.entrySet()) {
                rows.add(new String[] {"ordinary", entry.getValue().name(), entry.getKey()});
            }
            for (String text : notes) {
                rows.add(new String[] {"note", text});
            }
            for (Symbol symbol : hints) {
                rows.add(new String[] {"hint", symbol.name()});
            }
            for (Integer port : openPorts) {
                rows.add(new String[] {"port", String.valueOf(port)});
            }
            for (WebPage page : pages.values()) {
                rows.add(new String[] {"page", String.valueOf(page.declared), page.url});
            }
            return rows;
        }

        /** Rilegge una riga di save(). Quelle sconosciute vengono ignorate. */
        synchronized void load(String[] row) {
            String type = row[0];
            if (type.equals("name")) {
                offerName(row[2], Integer.parseInt(row[1]));
            } else if (type.equals("vendor")) {
                Symbol makes = null;
                if (!row[2].isEmpty()) {
                    makes = Symbol.parse(row[2]);
                }
                offerVendor(row[1], makes);
            } else if (type.equals("talkative")) {
                talkative = true;
            } else if (type.equals("guess")) {
                suggest(Symbol.parse(row[1]));
            } else if (type.equals("camera")) {
                addCamera(row[2], Integer.parseInt(row[1]));
            } else if (type.equals("weak")) {
                addCameraWeak(row[2], Integer.parseInt(row[1]));
            } else if (type.equals("microphone")) {
                addMicrophone(row[1]);
            } else if (type.equals("smart")) {
                addSmart(row[1]);
            } else if (type.equals("remote")) {
                addRemote(row[1]);
            } else if (type.equals("ordinary")) {
                addOrdinary(row[2], Symbol.parse(row[1]));
            } else if (type.equals("note")) {
                addNote(row[1]);
            } else if (type.equals("hint")) {
                addHint(Symbol.parse(row[1]));
            } else if (type.equals("port")) {
                addPort(Integer.parseInt(row[1]));
            } else if (type.equals("page")) {
                addPage(row[2], Boolean.parseBoolean(row[1]));
            }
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
        /** Indirizzi controllati: di chi sta fuori non si può dire se manca. */
        public final Set<String> covered = new HashSet<String>();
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
    private static final int NETBIOS_PORT = 137;
    private static final String SSDP_GROUP = "239.255.255.250";
    private static final Set<String> SSDP_HEADERS = new HashSet<String>(Arrays.asList(
        "SERVER", "ST", "NT", "USN", "LOCATION"));
    private static final String[] UPNP_TAGS = {
        "manufacturer", "modelName", "modelNumber", "modelDescription", "serialNumber", "UDN",
        "deviceType", "manufacturerURL", "modelURL", "presentationURL"
    };
    private static final String MDNS_GROUP = "224.0.0.251";

    private static final int THREADS = 96;
    private static final int MAX_HOSTS = 1022;
    private static final int MAX_BYTES = 16384;
    // Tempo che serve al sistema per accorgersi che un vicino è sparito (ARP: 5 s di attesa
    // più tre tentativi): prima di allora la tabella lo dà ancora per presente
    private static final long NEIGHBOUR_SETTLE_MS = 9000L;
    // Ordine di preferenza delle porte per la pagina di amministrazione
    private static final int[] PAGE_PORTS = {80, 443, 8080, 8443, 81, 88, 8081, 8000, 8899, 5000};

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
        "video doorbell", "videocitofono", "ip webcam", "android webcam", "droidcam",
        "motioneye", "zoneminder"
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

    // Titoli che non dicono nulla: non vanno usati come nome del dispositivo
    private static final Set<String> EMPTY_TITLES = new HashSet<String>(Arrays.asList(
        "index", "index html", "login", "log in", "sign in", "home", "homepage", "home page",
        "welcome", "benvenuto", "benvenuti", "web", "web ui", "webui", "web service", "main",
        "document", "untitled", "untitled document", "redirect", "redirecting", "loading",
        "default", "status", "error", "errore", "accesso", "test page"));

    // Categorie HomeKit (campo "ci"): dicono che tipo di accessorio è
    /** Titoli dei dispositivi comuni, in italiano e in inglese. */
    private static final String[][] ORDINARY_TITLES = {
        {"Computer Apple", "Apple computer"},
        {"Stampante", "Printer"},
        {"iPhone o iPad", "iPhone or iPad"},
        {"Computer o archivio di rete", "Computer or network storage"}
    };
    private static final String[] HOMEKIT_KINDS_EN = {
        "", "", "bridge", "fan", "garage door opener", "light bulb", "lock",
        "outlet", "switch", "thermostat", "sensor", "alarm", "door", "window",
        "blind"
    };
    private static final String[] HOMEKIT_KINDS = {
        "", "", "centralina", "ventilatore", "apertura del garage", "lampadina", "serratura",
        "presa", "interruttore", "termostato", "sensore", "allarme", "porta", "finestra",
        "tapparella"
    };
    private static final int HOMEKIT_CAMERA = 17;
    private static final int HOMEKIT_DOORBELL = 18;

    // Servizi mDNS chiesti uno per volta: alcuni apparecchi economici ignorano le domande multiple
    static final String[] MDNS_SERVICES = {
        "_rtsp._tcp", "_axis-video._tcp", "_psia._tcp", "_googlecast._tcp", "_sonos._tcp",
        "_amzn-wplay._tcp", "_airplay._tcp", "_raop._tcp", "_spotify-connect._tcp",
        "_androidtvremote2._tcp", "_hap._tcp", "_matter._tcp", "_miio._udp", "_shelly._tcp",
        "_esphomelib._tcp", "_ipp._tcp", "_printer._tcp", "_apple-mobdev2._tcp",
        "_companion-link._tcp", "_smb._tcp", "_services._dns-sd._udp"
    };

    private volatile boolean cancelled = false;
    private volatile ExecutorService activePool = null;
    private volatile Ports activePorts = null;
    private Trace.Pinger pinger = null;
    private NeighbourSource neighbourSource = new SystemNeighbours();
    private VendorSource vendorSource = null;
    /** Lingua degli indizi e dei messaggi di avanzamento del controllo in corso. */
    private volatile Lang lang = Lang.IT;

    /** Ferma la scansione al più presto. */
    public void cancel() {
        cancelled = true;
        Ports ports = activePorts;
        if (ports != null) {
            ports.cancel();
        }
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

    /** Il ping del sistema, per TTL e tempo nello sguardo da vicino; senza, non si chiedono. */
    public void setPinger(Trace.Pinger source) {
        pinger = source;
    }

    /** Da dove leggere i nomi dei produttori; senza, si vedono solo gli indirizzi MAC. */
    public void setVendorSource(VendorSource source) {
        vendorSource = source;
    }

    /** Scansiona la sottorete a cui appartiene l'indirizzo locale. */
    public Result scan(InetAddress local, int prefixLength, String gatewayIp, Listener listener,
                       Lang lang) {
        this.lang = lang;
        return run(local, prefixLength, gatewayIp, listener, null);
    }

    /**
     * Controllo rapido: dice chi c'è e chi se n'è andato. I dispositivi già noti, passati in
     * familiar, non vengono interrogati di nuovo; quelli mai visti sì.
     */
    public Result refresh(InetAddress local, int prefixLength, String gatewayIp, Listener listener,
                          Collection<Device> familiar, Lang lang) {
        this.lang = lang;
        return run(local, prefixLength, gatewayIp, listener, familiar);
    }

    private Result run(InetAddress local, int prefixLength, String gatewayIp, Listener listener,
                       Collection<Device> familiar) {
        Listener progress = listener;
        if (progress == null) {
            progress = new Listener() {
                @Override
                public void onProgress(int percent, String message) {
                    // Nessuno ascolta l'avanzamento
                }
            };
        }
        progress = new Forward(progress);
        Result result = new Result();
        result.localIp = local.getHostAddress();
        if (gatewayIp != null) {
            result.gatewayIp = gatewayIp;
        }
        List<String> hosts = listHosts(local, prefixLength, result.gatewayIp, result);
        result.scannedHosts = hosts.size();
        result.covered.addAll(hosts);
        Set<String> hostSet = result.covered;
        Map<String, Device> found = new HashMap<String, Device>();
        Map<String, String> macs = new HashMap<String, String>();
        long start = System.nanoTime();

        DatagramSocket socket = openUdp(local);
        Thread receiver = startReceiver(socket, hostSet, found);
        try {
            progress.onProgress(2, lang.pick(
                "Cerco i dispositivi accesi", "Looking for devices that are on"));
            sendGroupProbes(socket);
            findLiveHosts(hosts, found, progress);

            // Con la tabella dei vicini si vedono anche i dispositivi che non rispondono
            macs.putAll(neighbourSource.read());
            addNeighbours(hosts, macs, found);

            progress.onProgress(25, lang.pick("Ascolto chi si annuncia in rete",
                "Listening to who announces itself on the network"));
            sendGroupProbes(socket);
            sendDirectProbes(socket, hosts, found);

            progress.onProgress(40, lang.pick("Controllo i servizi attivi",
                "Checking the active services"));
            List<String> targets = hosts;
            if (familiar != null) {
                macs.putAll(neighbourSource.read());
                targets = resumeFamiliar(found, macs, familiar);
            }
            scanPorts(targets, found, progress);

            String naming = lang.pick("Cerco di capire che cosa sono",
                "Working out what they are");
            progress.onProgress(80, naming);
            fingerprint(targets, found, progress, naming);
            if (!macs.isEmpty()) {
                waitForNeighbours(start, progress, naming);
            }
        } finally {
            stopReceiver(socket, receiver);
        }

        Map<String, String> lastMacs = neighbourSource.read();
        macs.putAll(lastMacs);
        addNeighbours(hosts, lastMacs, found);
        dropGone(found, lastMacs);
        result.macAvailable = !macs.isEmpty();
        String gatewayMac = macs.get(result.gatewayIp);
        if (gatewayMac != null) {
            result.gatewayMac = gatewayMac;
        }
        result.gatewayMacSharedBy.addAll(sharedGatewayMac(macs, result.gatewayIp, hostSet));

        Map<String, Vendors.Maker> makers = new HashMap<String, Vendors.Maker>();
        if (vendorSource != null) {
            makers = vendorSource.find(macs.values());
        }
        for (Device device : snapshot(found)) {
            device.gateway = device.ip.equals(result.gatewayIp);
            String mac = macs.get(device.ip);
            if (mac != null) {
                applyMac(device, mac, makers.get(mac));
            }
            applyPortHints(device);
            result.devices.add(device);
        }
        sortDevices(result.devices);
        result.cancelled = cancelled;
        progress.onProgress(100, lang.pick("Controllo terminato", "Check finished"));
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

    private Device deviceFor(Map<String, Device> found, String ip) {
        synchronized (found) {
            Device device = found.get(ip);
            if (device == null) {
                device = new Device(ip);
                device.lang = lang;
                found.put(ip, device);
            }
            return device;
        }
    }

    /** Come deviceFor, ma per chi ha appena dato un segno di vita. */
    private Device answering(Map<String, Device> found, String ip) {
        Device device = deviceFor(found, ip);
        device.markAnswered();
        return device;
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

    private void addNeighbours(List<String> hosts, Map<String, String> macs,
                               Map<String, Device> found) {
        for (String ip : hosts) {
            if (macs.containsKey(ip)) {
                deviceFor(found, ip);
            }
        }
    }

    /**
     * Riconosce chi era già stato identificato e restituisce gli indirizzi dei soli dispositivi
     * nuovi. Devono tornare sia il MAC sia l'indirizzo: dietro un ripetitore più apparecchi
     * possono avere lo stesso MAC, e nel dubbio è meglio interrogarlo di nuovo.
     */
    private static List<String> resumeFamiliar(Map<String, Device> found, Map<String, String> macs,
                                               Collection<Device> familiar) {
        List<String> strangers = new ArrayList<String>();
        for (Device device : snapshot(found)) {
            Device known = null;
            for (Device old : familiar) {
                String mac = macs.get(device.ip);
                boolean same;
                if (mac != null) {
                    same = mac.equalsIgnoreCase(old.mac) && device.ip.equals(old.ip);
                } else {
                    // Lo stesso indirizzo può essere passato a un altro apparecchio
                    same = device.ip.equals(old.ip) && (macs.isEmpty() || old.mac.isEmpty());
                }
                if (same) {
                    known = old;
                }
            }
            if (known == null) {
                strangers.add(device.ip);
            } else {
                device.resume(known);
            }
        }
        return strangers;
    }

    /**
     * Lascia alla tabella dei vicini il tempo di accorgersi di chi è sparito. Anche l'attesa fa
     * avanzare la barra, da 95 a 99: il 100 lo dice la fine.
     */
    private void waitForNeighbours(long startNanos, Listener progress, String message) {
        long first = (System.nanoTime() - startNanos) / 1000000L;
        long elapsed = first;
        while (!cancelled && elapsed < NEIGHBOUR_SETTLE_MS) {
            pause(200);
            elapsed = (System.nanoTime() - startNanos) / 1000000L;
            long waited = Math.min(elapsed, NEIGHBOUR_SETTLE_MS) - first;
            progress.onProgress(95 + (int) (4 * waited / (NEIGHBOUR_SETTLE_MS - first)), message);
        }
    }

    /**
     * Toglie chi compariva nella tabella dei vicini solo perché c'era poco fa: non ha mai
     * risposto e alla fine il sistema non riesce più a raggiungerlo.
     */
    private static void dropGone(Map<String, Device> found, Map<String, String> lastMacs) {
        if (lastMacs.isEmpty()) {
            return;
        }
        for (Device device : snapshot(found)) {
            if (!device.hasAnswered() && !lastMacs.containsKey(device.ip)) {
                synchronized (found) {
                    found.remove(device.ip);
                }
            }
        }
    }

    // ---------------------------------------------------------------- presenza

    private enum PortState { OPEN, REFUSED, SILENT }

    /**
     * Dice se un solo dispositivo è ancora in rete, in una decina di secondi al massimo.
     * Serve per la prova della spina: stacco una presa e guardo se l'apparecchio sparisce.
     * talkative: vero se l'apparecchio di solito risponde (vedi Device.isTalkative).
     */
    public Presence checkPresence(String ip, boolean talkative) {
        long start = System.nanoTime();
        long elapsed = 0;
        while (!cancelled && elapsed < NEIGHBOUR_SETTLE_MS) {
            if (isAlive(ip)) {
                return Presence.HERE;
            }
            pause(500);
            elapsed = (System.nanoTime() - start) / 1000000L;
        }
        if (cancelled) {
            return Presence.UNSURE;
        }
        if (talkative) {
            return Presence.GONE;
        }
        // Chi ignora ping e connessioni si vede solo nella tabella dei vicini, che però può
        // dare per presente per quasi un minuto anche chi è appena stato staccato
        Map<String, String> macs = neighbourSource.read();
        if (macs.isEmpty() || macs.containsKey(ip)) {
            return Presence.UNSURE;
        }
        return Presence.GONE;
    }

    // ---------------------------------------------------------------- sguardo da vicino

    /**
     * Guarda da vicino un solo apparecchio, perché la persona l'ha chiesto: le stesse domande
     * del controllo, solo a ip, con più porte, le pagine e i certificati di tutte le porte web,
     * mDNS e UPnP per intero. Mai a un altro indirizzo, mai una password. all: tutte le porte.
     * Il risultato è un dispositivo nuovo: non cambia il censimento.
     */
    public Device examine(String ip, String gatewayIp, boolean all, Listener listener,
                          Lang lang) {
        this.lang = lang;
        Listener progress = listener;
        if (progress == null) {
            progress = new Listener() {
                @Override
                public void onProgress(int percent, String message) {
                    // Nessuno ascolta l'avanzamento
                }
            };
        }
        final Listener shown = new Forward(progress);
        Device device = new Device(ip);
        device.lang = lang;
        device.examined = true;
        device.gateway = ip.equals(gatewayIp);
        shown.onProgress(1, lang.pick("Chiedo come si chiama", "Asking its name"));
        String[] how = reach(ip);
        if (how != null) {
            device.markAnswered();
            device.fact(ANSWER, how[0], how[1], "");
        }
        if (pinger != null && !cancelled) {
            String output = pinger.ping(ip, 64);
            int ttl = Trace.replyTtl(output);
            if (ttl > 0) {
                device.markAnswered();
                device.fact(ANSWER, "TTL", String.valueOf(ttl), "ping");
                double ms = Trace.replyTime(output);
                if (ms >= 0) {
                    device.fact(ANSWER, "ping", ms + " ms", "ping");
                }
            }
        }
        resolveName(device);
        Ports ports = new Ports(lang);
        activePorts = ports;
        if (cancelled) {
            ports.cancel();
        }
        List<Ports.Open> found = ports.scan(ip, all, new Ports.Listener() {
            @Override
            public void onProgress(int percent, String what) {
                shown.onProgress(2 + percent * 88 / 100, what);
            }
        });
        activePorts = null;
        for (Ports.Open open : found) {
            device.markAnswered();
            if (open.udp) {
                for (byte[] packet : open.packets) {
                    readUdpReply(device, packet);
                }
                if (!open.reply.isEmpty()) {
                    device.fact(SERVICE, "CoAP", open.reply, "UDP " + open.port);
                }
                continue;
            }
            device.addPort(open.port);
            if (open.protocol.equals("RTSP")) {
                readRtspReply(device, open.port, open.reply);
            } else if (open.reply.startsWith("HTTP/")) {
                readHttpReply(device, open.reply);
                readWebFacts(device, open.port, open.secure, open.reply);
                if (isUsablePage(open.reply)) {
                    device.addPage(pageUrl(ip, open.port, open.secure), false);
                }
            } else if (!open.reply.isEmpty()) {
                readBanner(device, open.port, open.reply);
            }
            for (String[] row : open.certificate) {
                device.fact(CERT, row[0], row[1], "TLS :" + open.port);
            }
            device.fact(CERT, "Protocol", open.tls, "TLS :" + open.port);
        }
        device.setServices(found);
        device.examinedPartly = ports.partial;
        device.moreOpen = ports.moreOpen.get();
        shown.onProgress(92, lang.pick("Leggo la scheda UPnP", "Reading the UPnP description"));
        for (String location : device.getLocations()) {
            if (!cancelled) {
                probeUpnp(device, location);
            }
        }
        Map<String, String> macs = neighbourSource.read();
        String mac = macs.get(ip);
        if (mac != null) {
            Vendors.Maker maker = null;
            if (vendorSource != null) {
                maker = vendorSource.find(Collections.singletonList(mac)).get(mac);
            }
            applyMac(device, mac, maker);
        }
        applyPortHints(device);
        if (cancelled) {
            device.examinedPartly = true;
        }
        shown.onProgress(100, lang.pick("Fatto", "Done"));
        return device;
    }

    private void findLiveHosts(List<String> hosts, final Map<String, Device> found,
                               final Listener listener) {
        final int total = Math.max(hosts.size(), 1);
        final AtomicInteger done = new AtomicInteger();
        List<Runnable> jobs = new ArrayList<Runnable>();
        for (final String ip : hosts) {
            jobs.add(new Runnable() {
                @Override
                public void run() {
                    String[] how = reach(ip);
                    if (how != null) {
                        answering(found, ip).fact(ANSWER, how[0], how[1], "");
                    }
                    int count = done.incrementAndGet();
                    if (count % 8 == 0) {
                        listener.onProgress(2 + count * 22 / total, lang.pick(
                            "Cerco i dispositivi accesi", "Looking for devices that are on"));
                    }
                }
            });
        }
        runAll(jobs);
    }

    private static boolean isAlive(String ip) {
        return reach(ip) != null;
    }

    /** Come ha risposto: {"ping", "3 ms"} oppure {"TCP 80", "RST"}; null se tace. */
    private static String[] reach(String ip) {
        long start = System.nanoTime();
        try {
            if (InetAddress.getByName(ip).isReachable(700)) {
                long ms = (System.nanoTime() - start) / 1000000L;
                return new String[] {"ping", ms + " ms"};
            }
        } catch (IOException ignored) {
            // Il ping può essere bloccato: provo comunque con TCP
        }
        // Anche un rifiuto esplicito dimostra che il dispositivo esiste
        for (int port : new int[] {80, 554}) {
            PortState state = connect(ip, port, 500);
            if (state == PortState.OPEN) {
                return new String[] {"TCP " + port, "SYN-ACK"};
            }
            if (state == PortState.REFUSED) {
                return new String[] {"TCP " + port, "RST"};
            }
        }
        return null;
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
                            answering(found, ip).addPort(port);
                        } else if (state == PortState.REFUSED) {
                            answering(found, ip);
                        }
                        int count = done.incrementAndGet();
                        if (count % 50 == 0) {
                            listener.onProgress(40 + (int) (count * 39L / total.get()),
                                lang.pick("Controllo i servizi attivi",
                                    "Checking the active services"));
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
            Runnable guarded = new Runnable() {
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
            };
            try {
                pool.execute(guarded);
            } catch (RejectedExecutionException stopped) {
                // Annullato mentre distribuivo i lavori: il gruppo è già chiuso
                break;
            }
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
                    readUdpReply(answering(found, ip), data);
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
        byte[] netbios = buildNetbiosProbe();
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
                    send(socket, netbios, ip, NETBIOS_PORT);
                    send(socket, buildDnsQuery(reverseName(ip)), ip, MDNS_PORT);
                    for (String service : MDNS_SERVICES) {
                        send(socket, buildMdnsQuery(service), ip, MDNS_PORT);
                    }
                    pause(3);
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

    /** Domanda NetBIOS "come ti chiami": rispondono Windows, molti NAS e molte stampanti. */
    static byte[] buildNetbiosProbe() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] header = {0x53, 0x4E, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0};
        out.write(header, 0, header.length);
        // Il nome "*" nella codifica NetBIOS: 32 lettere precedute dalla lunghezza
        byte[] name = "CKAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA".getBytes(StandardCharsets.US_ASCII);
        out.write(name.length);
        out.write(name, 0, name.length);
        byte[] tail = {0, 0, 0x21, 0, 1};
        out.write(tail, 0, tail.length);
        return out.toByteArray();
    }

    /** Nome da chiedere per sapere come si chiama chi sta a un certo indirizzo. */
    static String reverseName(String ip) {
        String[] parts = ip.split("\\.");
        StringBuilder name = new StringBuilder();
        for (int index = parts.length - 1; index >= 0; index--) {
            name.append(parts[index]).append('.');
        }
        return name.append("in-addr.arpa").toString();
    }

    /** Domanda mDNS di tipo PTR per un servizio, con richiesta di risposta diretta. */
    static byte[] buildMdnsQuery(String service) {
        return buildDnsQuery(service + ".local");
    }

    static byte[] buildDnsQuery(String name) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] header = {0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0};
        out.write(header, 0, header.length);
        for (String label : name.split("\\.")) {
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
                device.addCamera(device.t("Risponde al protocollo delle mini telecamere P2P (PPPP)",
                "Answers the P2P mini camera protocol (PPPP)"), 85);
                device.addHint(Symbol.MINI_CAMERA);
                device.fact(VIDEO, "PPPP", hex(data, 24), "UDP " + PPPP_PORT);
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
        if (length > 12 && (data[2] & 0x80) != 0 && !readNetbiosReply(device, data)) {
            readMdnsReply(device, data, lower);
        }
    }

    /** Legge il nome dichiarato via NetBIOS. Falso se il messaggio è di un altro tipo. */
    static boolean readNetbiosReply(Device device, byte[] data) {
        // Intestazione (12), nome richiesto (34), tipo, classe, durata e lunghezza (10), numero
        boolean netbios = data.length > 56 && data[12] == 0x20 && data[13] == 'C' && data[14] == 'K'
            && readShort(data, 46) == 0x21;
        if (!netbios) {
            return false;
        }
        int count = data[56] & 0xFF;
        for (int index = 0; index < count; index++) {
            int at = 57 + index * 18;
            if (at + 18 > data.length) {
                break;
            }
            String name = clean(new String(data, at, 15, StandardCharsets.ISO_8859_1), 15);
            boolean group = (data[at + 16] & 0x80) != 0;
            if (group && !name.isEmpty()) {
                device.fact(NAME, "NetBIOS group", name, "NetBIOS");
            }
            if (data[at + 15] == 0 && !group && !name.isEmpty()) {
                device.offerName(name, NAME_HOST, "NetBIOS");
                classifyName(device, name);
                device.suggest(Symbol.COMPUTER);
            }
        }
        return true;
    }

    private static void readOnvifReply(Device device, String text, String lower) {
        device.fact(VIDEO, "Types", tagText(text, "Types"), "ONVIF");
        device.fact(VIDEO, "XAddrs", tagText(text, "XAddrs"), "ONVIF");
        for (String scope : tagText(text, "Scopes").split("\\s+")) {
            device.fact(VIDEO, "Scope", scope.replace("onvif://www.onvif.org/", ""), "ONVIF");
        }
        if (lower.contains("networkvideotransmitter") || lower.contains("onvif")) {
            device.addCamera(device.t("Si dichiara telecamera o videoregistratore di rete (ONVIF)",
                "Declares itself a network camera or video recorder (ONVIF)"), 90);
        } else {
            device.addNote(device.t("Risponde alla scoperta WS-Discovery",
                "Answers WS-Discovery"));
        }
        // Il nome dichiarato sta tra gli "scopes": onvif://www.onvif.org/name/Modello
        int at = lower.indexOf("onvif.org/name/");
        if (at >= 0) {
            int from = at + "onvif.org/name/".length();
            int to = from;
            while (to < text.length() && " <\r\n\t".indexOf(text.charAt(to)) < 0) {
                to = to + 1;
            }
            String name = text.substring(from, to).replace("%20", " ");
            device.offerName(name, NAME_MDNS, "ONVIF");
            classifyName(device, name);
        }
    }

    private static void readSsdpReply(Device device, String text, String lower) {
        matchWords(device, lower, device.t("annuncio di rete (SSDP)",
                "network announcement (SSDP)"), 60);
        if (lower.contains("internetgatewaydevice")) {
            device.addNote(device.t("Si annuncia come router o modem (UPnP)",
                "Announces itself as a router or modem (UPnP)"));
        }
        for (String line : text.split("\r\n")) {
            if (line.toLowerCase(Locale.ROOT).startsWith("location:")) {
                device.addLocation(line.substring(9).trim());
            }
            int colon = line.indexOf(':');
            if (colon > 0) {
                String header = line.substring(0, colon).trim().toUpperCase(Locale.ROOT);
                if (SSDP_HEADERS.contains(header)) {
                    device.fact(SERVICE, header, line.substring(colon + 1), "SSDP");
                }
            }
        }
    }

    /** Legge i nomi contenuti in una risposta mDNS e li traduce in indizi. */
    static void readMdnsReply(Device device, byte[] data, String lower) {
        List<String> names = parseDnsNames(data);
        if (names.isEmpty()) {
            return;
        }
        String host = reverseAnswer(data, device.ip);
        if (!host.isEmpty()) {
            device.offerName(host, NAME_HOST, "mDNS");
            classifyName(device, host);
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
                device.fact(SERVICE, service, name, "mDNS");
                if (!instance.startsWith("_")) {
                    device.offerName(instance, NAME_MDNS, "mDNS");
                    classifyName(device, instance);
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
        matchWords(device, joined.toString(), device.t("nome annunciato in rete (mDNS)",
                "name announced on the network (mDNS)"), 60);
        for (String text : parseDnsTexts(data)) {
            device.fact(SERVICE, "TXT", text, "mDNS");
            readMdnsText(device, text, services);
        }
    }

    /** Campi descrittivi di un annuncio: nome scelto dall'utente, modello, categoria HomeKit. */
    private static void readMdnsText(Device device, String text, Set<String> services) {
        int equals = text.indexOf('=');
        if (equals <= 0) {
            return;
        }
        String field = text.substring(0, equals).toLowerCase(Locale.ROOT);
        String value = clean(text.substring(equals + 1), 60);
        if (value.isEmpty()) {
            return;
        }
        if (field.equals("fn")) {
            device.offerName(value, NAME_UPNP, "mDNS fn");
            classifyName(device, value);
        } else if (field.equals("md") || field.equals("ty") || field.equals("model")) {
            device.addNote(device.t("Modello dichiarato: ", "Declared model: ") + value);
            matchWords(device, value.toLowerCase(Locale.ROOT), device.t(
                "modello annunciato in rete",
                "model announced on the network"), 60);
            classifyName(device, value);
        } else if (field.equals("ci") && services.contains("_hap._tcp")
                && value.matches("[0-9]{1,2}")) {
            readHomeKitKind(device, Integer.parseInt(value));
        }
    }

    private static void readHomeKitKind(Device device, int kind) {
        if (kind == HOMEKIT_CAMERA || kind == HOMEKIT_DOORBELL) {
            device.addCamera(device.t("Si dichiara telecamera o videocitofono (HomeKit)",
                "Declares itself a camera or video doorbell (HomeKit)"), 90);
            if (kind == HOMEKIT_DOORBELL) {
                device.addHint(Symbol.DOORBELL);
            }
        } else if (kind < HOMEKIT_KINDS.length && !HOMEKIT_KINDS[kind].isEmpty()) {
            device.addNote(device.t("Tipo di accessorio dichiarato: " + HOMEKIT_KINDS[kind],
                "Declared accessory type: " + HOMEKIT_KINDS_EN[kind]));
        }
    }

    private static void applyMdnsService(Device device, String service, String lowerPacket) {
        if (service.equals("_rtsp._tcp")) {
            device.addCamera(device.t("Annuncia un flusso video (servizio _rtsp)",
                "Announces a video stream (_rtsp service)"), 55);
        } else if (service.equals("_axis-video._tcp")) {
            device.addCamera(device.t("Si annuncia come telecamera Axis",
                "Announces itself as an Axis camera"), 90);
        } else if (service.equals("_psia._tcp")) {
            device.addCamera(device.t("Annuncia un servizio di videosorveglianza (PSIA)",
                "Announces a video surveillance service (PSIA)"), 80);
        } else if (service.equals("_googlecast._tcp")) {
            device.addMicrophone(device.t("Altoparlante, TV o Chromecast (Google Cast)",
                "Speaker, TV or Chromecast (Google Cast)"));
        } else if (service.equals("_androidtvremote2._tcp")) {
            device.addMicrophone(device.t("TV o decoder Android: può avere un microfono",
                "Android TV or set-top box: it may have a microphone"));
            device.addHint(Symbol.TV);
        } else if (service.equals("_spotify-connect._tcp")) {
            device.addMicrophone(device.t("Altoparlante o TV (Spotify Connect)",
                "Speaker or TV (Spotify Connect)"));
        } else if (service.equals("_sonos._tcp")) {
            device.addMicrophone(device.t("Altoparlante Sonos",
                "Sonos speaker"));
        } else if (service.equals("_amzn-wplay._tcp")) {
            device.addMicrophone(device.t("Dispositivo Amazon (Echo o Fire TV)",
                "Amazon device (Echo or Fire TV)"));
        } else if (service.equals("_airplay._tcp") || service.equals("_raop._tcp")) {
            // Il modello dichiarato distingue un computer da un altoparlante o da una TV
            if (lowerPacket.contains("model=mac") || lowerPacket.contains("model=imac")) {
                device.addOrdinary(device.t("Computer Apple",
                "Apple computer"), Symbol.COMPUTER);
            } else if (lowerPacket.contains("model=audioaccessory")) {
                device.addMicrophone(device.t("Altoparlante Apple HomePod",
                "Apple HomePod speaker"));
                device.addHint(Symbol.SPEAKER);
            } else {
                device.addMicrophone(device.t("Apparecchio AirPlay (Apple TV, TV o altoparlante)",
                "AirPlay device (Apple TV, TV or speaker)"));
            }
        } else if (service.equals("_hap._tcp")) {
            device.addSmart(device.t("Accessorio per la casa smart (HomeKit)",
                "Smart home accessory (HomeKit)"));
        } else if (service.equals("_matter._tcp")) {
            device.addSmart(device.t("Accessorio per la casa smart (Matter)",
                "Smart home accessory (Matter)"));
        } else if (service.equals("_miio._udp")) {
            device.addSmart(device.t("Apparecchio smart Xiaomi",
                "Xiaomi smart device"));
        } else if (service.equals("_shelly._tcp")) {
            device.addSmart(device.t("Apparecchio smart Shelly",
                "Shelly smart device"));
        } else if (service.equals("_esphomelib._tcp")) {
            device.addSmart(device.t("Apparecchio smart ESPHome: può essere anche una telecamera",
                "ESPHome smart device: it may also be a camera"));
        } else if (service.equals("_ipp._tcp") || service.equals("_printer._tcp")) {
            device.addOrdinary(device.t("Stampante",
                "Printer"), Symbol.PRINTER);
        } else if (service.equals("_apple-mobdev2._tcp")) {
            device.addOrdinary(device.t("iPhone o iPad",
                "iPhone or iPad"), Symbol.PHONE);
            device.offerVendor("Apple", null);
        } else if (service.equals("_companion-link._tcp")) {
            device.addNote(device.t("Servizio annunciato dai dispositivi Apple",
                "Service announced by Apple devices"));
            device.offerVendor("Apple", null);
        } else if (service.equals("_smb._tcp")) {
            device.addOrdinary(device.t("Computer o archivio di rete",
                "Computer or network storage"), Symbol.COMPUTER);
        } else {
            device.addNote(device.t("Servizio annunciato: ", "Announced service: ")
                + clean(service, 40));
        }
    }

    /** Una voce di un messaggio DNS: quanto basta per nomi, servizi e descrizioni. */
    private static class DnsRecord {
        String owner = "";
        int type = 0;
        /** Nome a cui punta, per le voci PTR e SRV. */
        String target = "";
        final List<String> texts = new ArrayList<String>();
    }

    /** Legge le voci di un messaggio DNS, fermandosi alla prima rovinata. */
    private static List<DnsRecord> parseDnsRecords(byte[] data) {
        List<DnsRecord> found = new ArrayList<DnsRecord>();
        try {
            int questions = readShort(data, 4);
            int records = readShort(data, 6) + readShort(data, 8) + readShort(data, 10);
            int[] position = {12};
            for (int index = 0; index < questions; index++) {
                readDnsName(data, position);
                position[0] = position[0] + 4;
            }
            for (int index = 0; index < records && index < 64; index++) {
                DnsRecord record = new DnsRecord();
                record.owner = readDnsName(data, position);
                record.type = readShort(data, position[0]);
                int size = readShort(data, position[0] + 8);
                int start = position[0] + 10;
                if (start + size > data.length) {
                    break;
                }
                found.add(record);
                if (record.type == 12) {
                    int[] inner = {start};
                    record.target = readDnsName(data, inner);
                } else if (record.type == 33 && size > 6) {
                    int[] inner = {start + 6};
                    record.target = readDnsName(data, inner);
                } else if (record.type == 16) {
                    int at = start;
                    while (at < start + size) {
                        int length = Math.min(data[at] & 0xFF, start + size - at - 1);
                        record.texts.add(new String(data, at + 1, length, StandardCharsets.UTF_8));
                        at = at + 1 + length;
                    }
                }
                position[0] = start + size;
            }
        } catch (RuntimeException malformed) {
            // Messaggio troncato o non valido: tengo ciò che ho letto fin qui
        }
        return found;
    }

    /** Estrae tutti i nomi (proprietari e destinazioni PTR/SRV) da un messaggio DNS. */
    static List<String> parseDnsNames(byte[] data) {
        List<String> names = new ArrayList<String>();
        for (DnsRecord record : parseDnsRecords(data)) {
            addName(names, record.owner);
            addName(names, record.target);
        }
        return names;
    }

    /** Estrae i campi descrittivi (voci TXT) da un messaggio DNS. */
    static List<String> parseDnsTexts(byte[] data) {
        List<String> texts = new ArrayList<String>();
        for (DnsRecord record : parseDnsRecords(data)) {
            texts.addAll(record.texts);
        }
        return texts;
    }

    /**
     * Nome di chi sta all'indirizzo indicato, se il messaggio risponde proprio a questo.
     * Un Apple TV può rispondere anche per altri: conta solo la voce dell'indirizzo giusto.
     */
    static String reverseAnswer(byte[] data, String ip) {
        String question = reverseName(ip);
        for (DnsRecord record : parseDnsRecords(data)) {
            if (record.type == 12 && record.owner.equalsIgnoreCase(question)) {
                String name = record.target;
                if (name.toLowerCase(Locale.ROOT).endsWith(".local")) {
                    name = name.substring(0, name.length() - 6);
                }
                return name;
            }
        }
        return "";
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

    /**
     * Le domande per riconoscere ogni apparecchio. La barra va da 80 a 94 man mano che
     * finiscono.
     */
    private void fingerprint(List<String> targets, Map<String, Device> found, Listener progress,
                             String message) {
        Set<String> wanted = new HashSet<String>(targets);
        List<Runnable> jobs = new ArrayList<Runnable>();
        for (final Device device : snapshot(found)) {
            if (!wanted.contains(device.ip)) {
                continue;
            }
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
        runAll(counted(jobs, progress, 80, 94, message));
    }

    /**
     * I lavori di jobs, che finendo portano la barra da from verso to: riconoscere gli
     * apparecchi dura secondi, e una barra ferma sembra bloccata.
     */
    private static List<Runnable> counted(List<Runnable> jobs, final Listener progress,
                                          final int from, final int to, final String message) {
        final int total = Math.max(jobs.size(), 1);
        final AtomicInteger done = new AtomicInteger();
        List<Runnable> counted = new ArrayList<Runnable>();
        for (final Runnable job : jobs) {
            counted.add(new Runnable() {
                @Override
                public void run() {
                    try {
                        job.run();
                    } finally {
                        progress.onProgress(from + (to - from) * done.incrementAndGet() / total,
                            message);
                    }
                }
            });
        }
        return counted;
    }

    private static void resolveName(Device device) {
        try {
            String name = InetAddress.getByName(device.ip).getCanonicalHostName();
            if (!name.equals(device.ip) && !name.startsWith("localhost")) {
                device.fact(NAME, "DNS", name, "DNS");
                device.offerName(shortHost(name), NAME_HOST);
                classifyName(device, shortHost(name));
                matchWords(device, name.toLowerCase(Locale.ROOT), device.t("nome di rete",
                "network name"), 60);
            }
        } catch (IOException ignored) {
            // Nessun nome disponibile
        }
    }

    /** Toglie il dominio aggiunto dal router: "telefono-di-anna.homenet.it" è più lungo e basta. */
    static String shortHost(String name) {
        int dot = name.indexOf('.');
        if (dot > 0) {
            return name.substring(0, dot);
        }
        return name;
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
            String page = presentationUrl(device.ip, port, reply);
            if (!page.isEmpty()) {
                device.addPage(page, true);
            }
        } catch (IOException ignored) {
            // Scheda non leggibile: restano gli altri indizi
        } catch (IllegalArgumentException ignored) {
            // Indirizzo della scheda scritto male
        }
    }

    /**
     * Pagina di gestione indicata nella scheda UPnP, vuota se manca o se porta altrove:
     * un apparecchio sospetto non deve poter far aprire un sito qualunque.
     */
    static String presentationUrl(String ip, int port, String reply) {
        String value = between(reply, "<presentationURL>", "</presentationURL>");
        if (value.isEmpty()) {
            return "";
        }
        try {
            URI resolved = URI.create(pageUrl(ip, port, false)).resolve(value);
            String scheme = String.valueOf(resolved.getScheme()).toLowerCase(Locale.ROOT);
            boolean web = scheme.equals("http") || scheme.equals("https");
            if (web && ip.equals(resolved.getHost())) {
                return resolved.toString();
            }
        } catch (IllegalArgumentException ignored) {
            // Indirizzo scritto male
        }
        return "";
    }

    /** Indirizzo della pagina iniziale, senza la porta quando è quella normale. */
    static String pageUrl(String ip, int port, boolean secure) {
        String scheme = "http";
        int usual = 80;
        if (secure) {
            scheme = "https";
            usual = 443;
        }
        if (port == usual) {
            return scheme + "://" + ip + "/";
        }
        return scheme + "://" + ip + ":" + port + "/";
    }

    /** Ordine di preferenza: prima la pagina dichiarata, poi le porte più usate. */
    private static int pageRank(WebPage page) {
        if (page.declared) {
            return -1;
        }
        int port = URI.create(page.url).getPort();
        if (port == -1) {
            port = 80;
            if (page.url.startsWith("https:")) {
                port = 443;
            }
        }
        for (int index = 0; index < PAGE_PORTS.length; index++) {
            if (PAGE_PORTS[index] == port) {
                return index;
            }
        }
        return PAGE_PORTS.length;
    }

    static void readUpnpDescription(Device device, String reply) {
        String friendlyName = between(reply, "<friendlyName>", "</friendlyName>");
        device.offerName(friendlyName, NAME_UPNP, "UPnP");
        for (String tag : UPNP_TAGS) {
            device.fact(IDENTITY, tag, between(reply, "<" + tag + ">", "</" + tag + ">"), "UPnP");
        }
        int at = 0;
        for (int count = 0; count < 32; count++) {
            int from = reply.indexOf("<serviceType>", at);
            int to = reply.indexOf("</serviceType>", from + 1);
            if (from < 0 || to < 0) {
                break;
            }
            device.fact(SERVICE, "serviceType", reply.substring(from + 13, to), "UPnP");
            at = to;
        }
        classifyName(device, friendlyName + " " + between(reply, "<modelName>", "</modelName>"));
        String summary = friendlyName + " " + between(reply, "<manufacturer>", "</manufacturer>")
            + " " + between(reply, "<modelName>", "</modelName>")
            + " " + between(reply, "<modelDescription>", "</modelDescription>")
            + " " + between(reply, "<deviceType>", "</deviceType>");
        String lower = summary.toLowerCase(Locale.ROOT);
        matchWords(device, lower, device.t("scheda del dispositivo (UPnP)",
                "device description (UPnP)"), 60);
        if (lower.contains("internetgatewaydevice")) {
            device.addNote(device.t("Si annuncia come router o modem (UPnP)",
                "Announces itself as a router or modem (UPnP)"));
        }
        String model = clean(between(reply, "<manufacturer>", "</manufacturer>") + " "
            + between(reply, "<modelName>", "</modelName>"), 60);
        if (!model.isEmpty()) {
            device.addNote(device.t("Modello dichiarato: ", "Declared model: ") + model);
        }
    }

    private static void probeRtsp(Device device, int port) {
        String request = "OPTIONS rtsp://" + device.ip + ":" + port + "/ RTSP/1.0\r\n"
            + "CSeq: 1\r\nUser-Agent: Sentinella\r\n\r\n";
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(device.ip, port), 1500);
            readRtspReply(device, port, talk(socket, request));
        } catch (IOException ignored) {
            // Porta aperta ma muta: resta l'indizio debole della porta
        }
    }

    static void readRtspReply(Device device, int port, String reply) {
        if (!reply.startsWith("RTSP/")) {
            return;
        }
        device.confirmRtsp(port);
        device.addCamera(device.t("Trasmette video in rete (servizio RTSP attivo)",
            "Streams video on the network (RTSP service active)"), 65);
        matchWords(device, reply.toLowerCase(Locale.ROOT), device.t("servizio video",
            "video service"), 60);
        String source = "RTSP :" + port;
        device.fact(VIDEO, "Status", firstLine(reply), source);
        device.fact(VIDEO, "Server", headerValue(reply, "server"), source);
        device.fact(VIDEO, "Public", headerValue(reply, "public"), source);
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
            readWebFacts(device, port, secure, reply);
            if (isUsablePage(reply)) {
                device.addPage(pageUrl(device.ip, port, secure), false);
            }
        } catch (Exception ignored) {
            // Servizio non HTTP oppure TLS non compatibile
        }
    }

    /** Vero se dietro c'è davvero una pagina: un errore 404 non è una pagina da mostrare. */
    static boolean isUsablePage(String reply) {
        String[] parts = reply.split("\\s+", 3);
        if (parts.length < 2 || !parts[0].startsWith("HTTP/") || !parts[1].matches("[0-9]{3}")) {
            return false;
        }
        int status = Integer.parseInt(parts[1]);
        // 401: la pagina c'è, ma chiede una password
        return (status >= 200 && status < 400) || status == 401;
    }

    /** Vero se il titolo non dice nulla sull'apparecchio ("Login", "404 Not Found"...). */
    static boolean isEmptyTitle(String title) {
        String plain = title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
        return plain.isEmpty() || EMPTY_TITLES.contains(plain) || plain.matches("[0-9]{3}( .*)?");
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
        if (!isEmptyTitle(title)) {
            device.offerName(title, NAME_TITLE, "HTML title");
            classifyName(device, title);
        }
        String strong = (headers + " " + title).toLowerCase(Locale.ROOT);
        matchWords(device, strong, device.t("intestazione o titolo della pagina web",
                "web page header or title"), 60);
        matchWords(device, body.toLowerCase(Locale.ROOT), device.t("testo della pagina web",
                "web page text"), 30);
        String server = clean(headerValue(headers, "server"), 50);
        if (!server.isEmpty()) {
            device.addNote(device.t("Server web: ", "Web server: ") + server);
        }
    }

    /** Stato, titolo e intestazioni che dicono chi c'è dietro; il redirect solo come testo. */
    static void readWebFacts(Device device, int port, boolean secure, String reply) {
        if (!reply.startsWith("HTTP/")) {
            return;
        }
        String source = "HTTP :" + port;
        if (secure) {
            source = "HTTPS :" + port;
        }
        device.fact(WEB, "Status", firstLine(reply), source);
        int split = reply.indexOf("\r\n\r\n");
        String headers = reply;
        if (split >= 0) {
            headers = reply.substring(0, split);
            device.fact(WEB, "Title", between(reply.substring(split), "<title>", "</title>"),
                source);
        }
        for (String name : WEB_HEADERS) {
            device.fact(WEB, name, headerValue(headers, name), source);
        }
    }

    private static final String[] WEB_HEADERS = {
        "Server", "Location", "WWW-Authenticate", "X-Powered-By"
    };

    private static String firstLine(String reply) {
        int end = reply.indexOf('\r');
        if (end < 0) {
            end = reply.indexOf('\n');
        }
        if (end < 0) {
            return reply;
        }
        return reply.substring(0, end);
    }

    /** Testo di un elemento XML con qualunque prefisso: "Types" trova anche <d:Types>. */
    static String tagText(String xml, String name) {
        int at = xml.indexOf(name + ">");
        while (at > 0 && xml.charAt(at - 1) != '<' && xml.charAt(at - 1) != ':') {
            at = xml.indexOf(name + ">", at + 1);
        }
        if (at <= 0 || xml.charAt(at - 1) == '/') {
            return "";
        }
        int from = at + name.length() + 1;
        int to = xml.indexOf('<', from);
        if (to < 0) {
            return "";
        }
        return xml.substring(from, to).trim();
    }

    static String hex(byte[] data, int max) {
        StringBuilder out = new StringBuilder();
        for (int index = 0; index < data.length && index < max; index++) {
            out.append(String.format(Locale.ROOT, "%02X", data[index] & 0xFF));
        }
        return out.toString();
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
        device.fact(PORT, String.valueOf(port), clean(banner, 120), "banner");
        String lower = banner.toLowerCase(Locale.ROOT);
        if (port == 5900 && banner.startsWith("RFB ")) {
            device.addRemote(device.t("Permette di vedere e comandare lo schermo a distanza (VNC)",
                "Lets the screen be seen and controlled remotely (VNC)"));
            return;
        }
        if (port == 22 && banner.startsWith("SSH-")) {
            device.addNote(device.t("Servizio SSH: ", "SSH service: ") + clean(banner, 40));
            return;
        }
        if (port == 23) {
            matchWords(device, lower, device.t("messaggio di benvenuto Telnet",
                "Telnet welcome message"), 60);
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
            String source = "TLS :" + port;
            device.fact(CERT, "Protocol", socket.getSession().getProtocol() + " · "
                + socket.getSession().getCipherSuite(), source);
            if (chain.length > 0 && chain[0] instanceof X509Certificate) {
                for (String[] row : Ports.describe((X509Certificate) chain[0])) {
                    device.fact(CERT, row[0], row[1], source);
                }
                String subject = ((X509Certificate) chain[0]).getSubjectX500Principal().getName();
                matchWords(device, subject.toLowerCase(Locale.ROOT), device.t("certificato HTTPS",
                "HTTPS certificate"), 60);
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
                device.addCamera(appears(device, word, source), cameraPoints);
                device.addHint(cameraSymbol(word, lowerText));
                break;
            }
        }
        for (String word : MICROPHONE_WORDS) {
            if (lowerText.contains(word)) {
                device.addMicrophone(appears(device, word, source));
                device.addHint(microphoneSymbol(word));
                break;
            }
        }
        for (String word : SMART_WORDS) {
            if (lowerText.contains(word)) {
                device.addSmart(appears(device, word, source));
                break;
            }
        }
    }

    private static String appears(Device device, String word, String source) {
        return device.t("Compare \"" + word + "\" in: " + source,
            "\"" + word + "\" appears in: " + source);
    }

    private static Symbol cameraSymbol(String word, String lowerText) {
        if (word.equals("video doorbell") || word.equals("videocitofono")) {
            return Symbol.DOORBELL;
        }
        // "dnvrs-webs" è solo il nome di un server web, usato anche dalle telecamere singole
        String text = lowerText.replace("dnvrs", "");
        if (text.contains("dvr") || text.contains("nvr") || word.equals("netsurveillance")
                || word.equals("motioneye") || word.equals("zoneminder")) {
            return Symbol.RECORDER;
        }
        if (word.equals("lookcam") || word.equals("v380") || word.startsWith("esp32")) {
            return Symbol.MINI_CAMERA;
        }
        return Symbol.CAMERA;
    }

    private static Symbol microphoneSymbol(String word) {
        if (word.startsWith("baby")) {
            return Symbol.BABY_MONITOR;
        }
        if (word.equals("chromecast") || word.contains("tv") || word.equals("mediarenderer")) {
            return Symbol.TV;
        }
        return Symbol.SPEAKER;
    }

    /** Aggiunge gli indizi che si ricavano dal nome con cui l'apparecchio si presenta. */
    static void classifyName(Device device, String name) {
        for (Symbol symbol : Names.guess(name)) {
            if (symbol == Symbol.TV) {
                device.addMicrophone(device.t(
                    "Si presenta come TV o decoder: può avere un microfono",
                "Presents itself as a TV or set-top box: it may have a microphone"));
                device.addHint(symbol);
            } else if (symbol == Symbol.SPEAKER) {
                device.addMicrophone(device.t(
                    "Si presenta come altoparlante: può avere un microfono",
                "Presents itself as a speaker: it may have a microphone"));
                device.addHint(symbol);
            } else if (symbol == Symbol.VACUUM) {
                device.addSmart(device.t(
                    "Si presenta come robot aspirapolvere: può avere una telecamera",
                "Presents itself as a robot vacuum: it may have a camera"));
                device.addHint(symbol);
            } else if (symbol == Symbol.SMART) {
                device.addSmart(device.t("Si presenta come apparecchio smart o mini computer",
                "Presents itself as a smart device or mini computer"));
            } else {
                device.addOrdinary(symbol.label(device.lang), symbol);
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
            device.addCamera(device.t("Porta video 554 aperta (flusso non confermato)",
                "Video port 554 open (stream not confirmed)"), 30);
        }
        if (device.hasPort(10554) && !device.isRtspConfirmed(10554)) {
            device.addCamera(device.t("Porta video 10554 aperta (flusso non confermato)",
                "Video port 10554 open (stream not confirmed)"), 30);
        }
        if (device.hasPort(8554) && !device.isRtspConfirmed(8554)) {
            device.addCameraWeak(device.t("Porta 8554 aperta, usata anche per i flussi video",
                "Port 8554 open, also used for video streams"), 20);
        }
        if (device.hasPort(37777)) {
            device.addCamera(device.t(
                "Porta 37777 aperta, tipica di telecamere e registratori Dahua",
                "Port 37777 open, typical of Dahua cameras and recorders"), 40);
        }
        if (device.hasPort(34567)) {
            device.addCamera(device.t(
                "Porta 34567 aperta, tipica di telecamere e registratori XMeye",
                "Port 34567 open, typical of XMeye cameras and recorders"), 40);
        }
        if (device.hasPort(8000)) {
            device.addCameraWeak(device.t("Porta 8000 aperta, usata anche da Hikvision",
                "Port 8000 open, also used by Hikvision"), 10);
        }
        if (device.hasPort(9000)) {
            device.addCameraWeak(device.t("Porta 9000 aperta, usata anche da Reolink",
                "Port 9000 open, also used by Reolink"), 10);
        }
        if (device.hasPort(8899)) {
            device.addCameraWeak(device.t("Porta 8899 aperta, usata anche da alcune telecamere",
                "Port 8899 open, also used by some cameras"), 10);
        }
        if (device.hasPort(8009)) {
            device.addMicrophone(device.t("Altoparlante, TV o Chromecast (Google Cast, porta 8009)",
                "Speaker, TV or Chromecast (Google Cast, port 8009)"));
        }
        if (device.hasPort(1400)) {
            device.addMicrophone(device.t("Porta 1400 aperta, tipica degli altoparlanti Sonos",
                "Port 1400 open, typical of Sonos speakers"));
        }
        if (device.hasPort(6668)) {
            device.addSmart(device.t("Porta 6668 aperta: apparecchio smart Tuya (presa, "
                + "lampadina, sensore o anche telecamera)",
                "Port 6668 open: Tuya smart device (plug, light bulb, sensor or even a "
                + "camera)"));
        }
        if (device.hasPort(23)) {
            device.addRemote(device.t("Telnet aperto: accesso remoto non cifrato, frequente in "
                + "telecamere e apparecchi economici",
                "Telnet open: unencrypted remote access, common in cameras and cheap "
                + "devices"));
        }
        if (device.hasPort(5900)) {
            device.addRemote(device.t("Porta 5900 aperta: controllo dello schermo a distanza (VNC)",
                "Port 5900 open: remote screen control (VNC)"));
        }
        if (device.hasPort(3389)) {
            device.addRemote(device.t("Porta 3389 aperta: desktop remoto di un computer",
                "Port 3389 open: a computer's remote desktop"));
        }
        if (device.hasPort(22)) {
            device.addNote(device.t("SSH attivo: di solito un computer, un NAS o un router",
                "SSH active: usually a computer, a NAS or a router"));
            device.suggest(Symbol.COMPUTER);
        }
    }

    // ---------------------------------------------------------------- MAC

    static void applyMac(Device device, String mac, Vendors.Maker maker) {
        device.mac = mac;
        String vendor = RadioRules.cameraVendor(mac);
        if (vendor != null) {
            device.vendor = vendor;
            device.vendorSymbol = Symbol.CAMERA;
            device.addCamera(device.t("Scheda di rete di un produttore di telecamere: ",
                "Network card from a camera maker: ") + vendor, 70);
        } else if (RadioRules.isRandomMac(mac)) {
            device.addNote(device.t(
                "Indirizzo casuale: di solito è un telefono, un tablet o un computer",
                "Random address: usually a phone, a tablet or a computer"));
            device.suggest(Symbol.PHONE);
        } else if (maker != null) {
            device.vendor = maker.name;
            device.vendorSymbol = maker.symbol;
            applyMaker(device, maker);
        }
    }

    /** Chi ha fabbricato la scheda di rete è un indizio, più o meno forte secondo la marca. */
    private static void applyMaker(Device device, Vendors.Maker maker) {
        if (maker.symbol == Symbol.CAMERA) {
            device.addCamera(device.t("Scheda di rete di un produttore di telecamere: ",
                "Network card from a camera maker: ") + maker.name, 70);
        } else if (maker.symbol == Symbol.SMART) {
            device.addSmart(device.t("Scheda di rete usata negli apparecchi smart: ",
                "Network card used in smart devices: ") + maker.name);
        } else if (maker.symbol == Symbol.VACUUM) {
            device.addSmart(device.t("Scheda di rete di un produttore di robot domestici: "
                + maker.name + ". Alcuni modelli hanno una telecamera",
                "Network card from a maker of household robots: " + maker.name
                + ". Some models have a camera"));
            device.addHint(Symbol.VACUUM);
        } else if (maker.symbol == Symbol.SPEAKER) {
            device.addMicrophone(device.t("Scheda di rete di " + maker.name
                + ", che produce altoparlanti e assistenti vocali",
                "Network card from " + maker.name + ", which makes speakers and voice "
                + "assistants"));
        } else if (maker.symbol != null) {
            device.suggest(maker.symbol);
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

    /** Chi sta adesso a ogni indirizzo, secondo il telefono: indirizzo IP e MAC. */
    static Map<String, String> neighbours() {
        return new SystemNeighbours().read();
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
