package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Regole radio: reti Wi-Fi sospette, tracker e dispositivi Bluetooth,
 * registro degli avvistamenti per capire se un tracker segue l'utente.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class RadioRules {

    /** Stato del tracker rispetto al suo proprietario. */
    public enum OwnerState { SEPARATED, NEAR_OWNER, UNKNOWN }

    /** Tracker riconosciuto da un annuncio Bluetooth. */
    public static class Tracker {
        public final String type;
        public final OwnerState state;

        Tracker(String type, OwnerState state) {
            this.type = type;
            this.state = state;
        }
    }

    /**
     * Un elemento informativo dell'annuncio di una rete: numero, numero esteso (-1 se non c'è) e
     * contenuto, già limitato da chi lo legge.
     */
    public static class Element {
        public final int id;
        public final int ext;
        public final byte[] data;

        public Element(int id, int ext, byte[] data) {
            this.id = id;
            this.ext = ext;
            this.data = data;
        }
    }

    /** Un collegamento di un punto di accesso Wi-Fi 7: indirizzo, banda di Android, canale. */
    public static class Affiliate {
        public final String mac;
        public final int band;
        public final int channel;
        public final int id;

        public Affiliate(String mac, int band, int channel, int id) {
            this.mac = mac;
            this.band = band;
            this.channel = channel;
            this.id = id;
        }
    }

    /** Rete Wi-Fi vista nei paraggi. */
    public static class WifiNet {
        public String ssid = "";
        public String bssid = "";
        public int rssi = -100;
        public int frequency = 0;
        public String capabilities = "";
        public boolean connected = false;
        /** Centro del canale in MHz, 0 se Android non lo dice; larghezza in MHz. */
        public int center = 0;
        public int width = 20;
        /** Da quanti secondi il telefono ha sentito questa rete. */
        public int age = 0;
        /** Produttore del punto di accesso, oppure null. */
        public Vendors.Maker maker = null;
        /** Motivo del sospetto "telecamera", oppure null. */
        public String cameraReason = null;
        /** Motivo del sospetto "rete gemella", oppure null. */
        public String twinReason = null;
        /** Centro del secondo segmento di un canale 80+80 MHz, 0 se non c'è. */
        public int center1 = 0;
        /** Generazione dichiarata (codici di Android: 1 a/b/g, 4 n, 5 ac, 6 ax, 7 ad, 8 be). */
        public int standard = 0;
        /** Vero se risponde alle misure di distanza 802.11mc. */
        public boolean ranging = false;
        /** Rete Passpoint (Hotspot 2.0) e i nomi che dichiara. */
        public boolean passpoint = false;
        public String operator = "";
        public String venue = "";
        /** Indirizzo del punto di accesso multi-collegamento (Wi-Fi 7), vuoto se non c'è. */
        public String mld = "";
        public int linkId = -1;
        /** I collegamenti dello stesso punto di accesso Wi-Fi 7. */
        public final List<Affiliate> links = new ArrayList<Affiliate>();
        /** Elementi informativi del suo annuncio, da Android 11; vuoto prima. */
        public final List<Element> elements = new ArrayList<Element>();
        /** Produttore di ogni prefisso dei suoi elementi del fornitore ("00:50:F2"). */
        public final Map<String, String> ouiMakers = new HashMap<String, String>();

        public boolean isSuspicious() {
            return cameraReason != null || twinReason != null;
        }

        /** Motivo del sospetto "telecamera" nella lingua chiesta, oppure null. */
        public String cameraReason(Lang lang) {
            if (cameraReason == null) {
                return null;
            }
            String reason = suspiciousNetwork(ssid, bssid, lang);
            if (reason == null && maker != null) {
                reason = madeByCameraVendor(maker.name, lang);
            }
            if (reason == null) {
                reason = cameraReason;
            }
            return reason;
        }

        /** Motivo del sospetto "rete gemella" nella lingua chiesta, oppure null. */
        public String twinReason(Lang lang) {
            if (twinReason == null) {
                return null;
            }
            return twinText(lang);
        }

        /** Centro della banda occupata: per i canali larghi non coincide con la frequenza. */
        public int middle() {
            if (center > 0) {
                return center;
            }
            return frequency;
        }
    }

    /** Valore che manca: Android non l'ha detto. */
    public static final int NONE = Integer.MIN_VALUE;
    /** Quanti intervalli fra due annunci si tengono per la mediana. */
    private static final int GAPS = 15;

    /** Dispositivo Bluetooth visto nei paraggi. */
    public static class BleDevice {
        public String address = "";
        public String name = "";
        public int rssi = -100;
        /** Tracker riconosciuto, oppure null. */
        public Tracker tracker = null;
        /** Motivo del sospetto dovuto al nome o al produttore, oppure null. */
        public String nameReason = null;
        /** Produttore dichiarato nell'annuncio, vuoto se non si sa. */
        public String maker = "";
        /** Quando è arrivato l'ultimo annuncio, in millisecondi dall'accensione. */
        public long seenAt = 0;
        /** Quando è arrivato il primo, e quanti ne sono arrivati. */
        public long firstSeen = 0;
        public int count = 0;
        /** Letture più forte e più debole, in dBm, così come sono arrivate. */
        public int strongest = NONE;
        public int weakest = NONE;
        /** Ultimi intervalli fra due annunci ricevuti, in millisecondi; gapCount quelli validi. */
        public int[] gaps = new int[GAPS];
        public int gapCount = 0;
        /**
         * Byte dell'ultimo annuncio. Android vi unisce la risposta alla ricerca, se è arrivata:
         * le due parti non si possono più separare.
         */
        public byte[] raw = null;
        /** Vero se l'annuncio era più lungo di quanto tengo. */
        public boolean rawCut = false;
        /** Dati dall'intestazione degli annunci estesi (Android 8): NONE se non si sa. */
        public int txPower = NONE;
        public int connectable = NONE;
        public int legacy = NONE;
        public int primaryPhy = NONE;
        public int secondaryPhy = NONE;
        public int sid = NONE;
        /** Intervallo dell'annuncio periodico in unità di 1,25 ms, 0 se non c'è. */
        public int periodic = 0;
        /** Vero se il controllore non ha ricevuto tutti i pezzi di un annuncio esteso. */
        public boolean truncated = false;
        /** Tipo secondo Android: 1 classico, 2 LE, 3 entrambi; NONE se non si sa. */
        public int kind = NONE;
        /**
         * Classe che un Bluetooth classico dichiara nella ricerca attiva (categoria e tipo, come
         * BluetoothClass.getDeviceClass); 0 se non la dice o se l'ho sentito solo in LE.
         */
        public int deviceClass = 0;
        /** Accoppiamento secondo Android: 10 no, 11 in corso, 12 sì; NONE se non si sa. */
        public int bond = NONE;
        /** Tipo di indirizzo da Android 15: 0 pubblico, 1 casuale, 255 anonimo; NONE prima. */
        public int addressType = NONE;
        /** Quando si sono chiesti ad Android questi tre, 0 se mai. */
        public long askedAt = 0;
        /** Produttore del prefisso dell'indirizzo, solo se l'indirizzo è pubblico. */
        public String ouiMaker = "";
        /** Beacon riconosciuto dall'annuncio (iBeacon, AltBeacon, Eddystone), oppure null. */
        public Beacon beacon = null;

        /** Registra una lettura: limiti, conteggio e intervallo dal precedente. */
        public void heard(int reading, long at, BleDevice previous) {
            strongest = reading;
            weakest = reading;
            firstSeen = at;
            count = 1;
            if (previous == null) {
                return;
            }
            firstSeen = previous.firstSeen;
            count = previous.count + 1;
            if (previous.strongest != NONE) {
                strongest = Math.max(reading, previous.strongest);
                weakest = Math.min(reading, previous.weakest);
            }
            gaps = previous.gaps.clone();
            gapCount = previous.gapCount;
            long gap = at - previous.seenAt;
            if (previous.seenAt > 0 && gap >= 0 && gap < 600000L) {
                gaps[gapCount % GAPS] = (int) gap;
                gapCount = gapCount + 1;
            }
        }

        /** Intervallo tipico fra due annunci ricevuti (mediana), in millisecondi; -1 se pochi. */
        public int typicalGap() {
            int used = Math.min(gapCount, GAPS);
            if (used < 2) {
                return -1;
            }
            int[] sorted = new int[used];
            System.arraycopy(gaps, 0, sorted, 0, used);
            Arrays.sort(sorted);
            return sorted[used / 2];
        }

        /** Come chiamarlo davanti all'utente. */
        public String title(Lang lang) {
            if (!name.isEmpty()) {
                return name;
            }
            if (tracker != null) {
                return trackerType(tracker.type, lang);
            }
            if (beacon != null) {
                return "Beacon " + beacon.format;
            }
            if (!maker.isEmpty()) {
                return lang.pick("Dispositivo " + maker, maker + " device");
            }
            return lang.pick("Bluetooth senza nome", "Unnamed Bluetooth");
        }

        /** Motivo del sospetto nella lingua chiesta, oppure null. */
        public String nameReason(Lang lang) {
            if (nameReason == null) {
                return null;
            }
            String reason = suspiciousName(name, lang);
            if (reason == null) {
                reason = classReason(deviceClass, lang);
            }
            if (reason == null && !maker.isEmpty()) {
                reason = lang.pick("Annuncio di " + maker + ", produttore di telecamere",
                    "Advertised by " + maker + ", a camera maker");
            }
            if (reason == null) {
                reason = nameReason;
            }
            return reason;
        }
    }

    // Prefissi MAC registrati da produttori di videosorveglianza
    private static final String[][] VENDORS = {
        {"Hikvision", "00:BC:99 04:03:12 04:EE:CD 08:3B:C1 08:54:11 08:A1:89 08:CC:81 "
            + "0C:75:D2 10:12:FB 18:68:CB 18:80:25 24:0F:9B 24:28:FD 24:32:AE "
            + "24:48:45 28:57:BE 2C:A5:9C 34:09:62 3C:1B:F8 40:AC:BF 40:B5:70 "
            + "44:19:B6 44:47:CC 44:A6:42 48:78:5B 4C:1F:86 4C:62:DF 4C:BD:8F "
            + "4C:F5:DC 50:E5:38 54:8C:81 54:C4:15 58:03:FB 58:50:ED 5C:34:5B "
            + "64:DB:8B 68:6D:BC 74:3F:C2 80:48:9F 80:7C:62 80:BE:AF 80:F5:AE "
            + "84:94:59 84:9A:40 88:DE:39 8C:22:D2 8C:E7:48 94:E1:AC 98:8B:0A "
            + "98:9D:E5 98:DF:82 98:F1:12 A0:FF:0C A4:14:37 A4:29:02 A4:4B:D9 "
            + "A4:A4:59 A4:D5:C2 AC:B9:2F AC:CB:51 B0:FF:0D B4:A3:82 BC:5E:33 "
            + "BC:9B:5E BC:AD:28 BC:BA:C2 C0:51:7E C0:56:E3 C0:6D:ED C4:2F:90 "
            + "C8:A7:02 CC:13:F3 D4:E8:53 DC:07:F8 DC:D2:6A E0:BA:AD E0:CA:3C "
            + "E0:DF:13 E4:D5:8B E8:A0:ED EC:A9:71 EC:C8:9C F8:4D:FC FC:9F:FD"},
        {"Dahua", "14:A7:8B 38:AF:29 3C:EF:8C 4C:11:BF 90:02:A9 BC:32:5F E0:50:8B"},
        {"Axis", "00:40:8C AC:CC:8E"},
        {"Amcrest", "00:65:1E 9C:8E:CD A0:60:32"},
        {"Avigilon", "00:18:85 00:1F:92"},
        {"Hanwha / Samsung Techwin", "E4:30:22 00:09:18"}
    };

    private static final Map<String, String> VENDOR_BY_PREFIX = loadVendors();

    // Codici dei produttori negli annunci Bluetooth (elenco pubblico del Bluetooth SIG)
    private static final Map<Integer, String> BLE_MAKERS = loadBleMakers();
    private static final Map<Integer, String> BLE_CAMERA_MAKERS = new HashMap<Integer, String>();

    static {
        BLE_CAMERA_MAKERS.put(0x0E25, "Hikvision");
        BLE_CAMERA_MAKERS.put(0x0C19, "Arlo");
        BLE_CAMERA_MAKERS.put(0x0870, "Wyze");
    }

    // "camera" da sola non compare mai: in italiano indica anche una stanza d'albergo
    private static final String[] NAME_WORDS = {
        "ipcam", "ip_cam", "ip-cam", "ip cam", "wificam", "wifi_cam", "wifi-cam", "wifi cam",
        "hdcam", "hdwifi", "netcam", "spycam", "minicam", "lookcam", "v380", "tapo_cam",
        "esp32-cam", "esp32cam", "hikvision", "dahua", "reolink", "ezviz", "foscam"
    };

    private static Map<String, String> loadVendors() {
        Map<String, String> vendors = new HashMap<String, String>();
        for (String[] entry : VENDORS) {
            for (String prefix : entry[1].trim().split("\\s+")) {
                vendors.put(prefix, entry[0]);
            }
        }
        return vendors;
    }

    private static Map<Integer, String> loadBleMakers() {
        Map<Integer, String> makers = new HashMap<Integer, String>();
        makers.put(0x004C, "Apple");
        makers.put(0x0075, "Samsung");
        makers.put(0x0006, "Microsoft");
        makers.put(0x00E0, "Google");
        makers.put(0x0171, "Amazon");
        makers.put(0x027D, "Huawei");
        makers.put(0x038F, "Xiaomi");
        makers.put(0x0157, "Amazfit");
        makers.put(0x0087, "Garmin");
        makers.put(0x012D, "Sony");
        makers.put(0x00C4, "LG");
        makers.put(0x009E, "Bose");
        makers.put(0x0057, "JBL / Harman");
        makers.put(0x00CC, "Beats");
        makers.put(0x0103, "Bang & Olufsen");
        makers.put(0x0494, "Sennheiser");
        makers.put(0x05A7, "Sonos");
        makers.put(0x01DA, "Logitech");
        makers.put(0x0553, "Nintendo");
        makers.put(0x0065, "HP");
        makers.put(0x0040, "Epson");
        makers.put(0x01A9, "Canon");
        makers.put(0x060F, "Philips Hue");
        makers.put(0x0BA9, "Shelly");
        makers.put(0x07D0, "Tuya");
        makers.put(0x02E5, "Espressif");
        return makers;
    }

    // ---------------------------------------------------------------- MAC

    /** Vero se il testo è un indirizzo MAC scritto per esteso. */
    public static boolean isMac(String mac) {
        return mac != null && mac.matches("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}");
    }

    /** Restituisce il produttore di telecamere, oppure null. */
    public static String cameraVendor(String mac) {
        if (!isMac(mac)) {
            return null;
        }
        return VENDOR_BY_PREFIX.get(mac.substring(0, 8).toUpperCase(Locale.ROOT));
    }

    /** Vero se il MAC è generato a caso e non assegnato da un produttore. */
    public static boolean isRandomMac(String mac) {
        if (!isMac(mac)) {
            return false;
        }
        int first = Integer.parseInt(mac.substring(0, 2), 16);
        return (first & 0x02) != 0;
    }

    // ---------------------------------------------------------------- nomi

    /** Spiega perché un nome (Wi-Fi o Bluetooth) sembra quello di una telecamera, oppure null. */
    public static String suspiciousName(String name) {
        return suspiciousName(name, Lang.IT);
    }

    /** Come sopra, nella lingua chiesta. */
    public static String suspiciousName(String name, Lang lang) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        // Identificativo P2P: lettere, sei o sette cifre, cinque lettere di controllo
        if (name.matches("[A-Z]{3,8}-?[0-9]{6,7}-?[A-Z]{5}")) {
            return lang.pick("Il nome ha il formato dei codici delle mini telecamere P2P",
                "The name has the format of P2P mini camera codes");
        }
        if (name.matches("MV[0-9]{8}")) {
            return lang.pick("Il nome ha il formato delle telecamere V380",
                "The name has the format of V380 cameras");
        }
        String lower = name.toLowerCase(Locale.ROOT);
        for (String word : NAME_WORDS) {
            if (lower.contains(word)) {
                return lang.pick("Il nome contiene \"" + word + "\"",
                    "The name contains \"" + word + "\"");
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- Wi-Fi

    /** Spiega perché una rete sembra creata da una telecamera, oppure null. */
    public static String suspiciousNetwork(String ssid, String bssid) {
        return suspiciousNetwork(ssid, bssid, Lang.IT);
    }

    /** Come sopra, nella lingua chiesta. */
    public static String suspiciousNetwork(String ssid, String bssid, Lang lang) {
        String vendor = cameraVendor(bssid);
        if (vendor != null) {
            return madeByCameraVendor(vendor, lang);
        }
        return suspiciousName(ssid, lang);
    }

    private static String madeByCameraVendor(String vendor, Lang lang) {
        return lang.pick("È trasmessa da un apparecchio " + vendor + ", produttore di telecamere",
            "It is broadcast by a device from " + vendor + ", a camera maker");
    }

    private static String twinText(Lang lang) {
        return lang.pick("Ha lo stesso nome di una rete protetta, ma questa è "
            + "senza protezione: può essere una rete trappola che imita quella vera",
            "It has the same name as a protected network, but this one is unprotected: it "
            + "may be a trap network imitating the real one");
    }

    /** Grado di protezione: 0 nessuna, 1 molto debole, 2 debole, 3 buona, 4 ottima. */
    public static int securityRank(String capabilities) {
        String text = capabilities;
        if (text == null) {
            text = "";
        }
        if (text.contains("SAE")) {
            return 4;
        }
        if (text.contains("WPA2") || text.contains("RSN")) {
            return 3;
        }
        if (text.contains("WPA")) {
            return 2;
        }
        if (text.contains("WEP")) {
            return 1;
        }
        if (text.contains("OWE")) {
            return 3;
        }
        return 0;
    }

    public static String security(String capabilities, Lang lang) {
        String text = capabilities;
        if (text == null) {
            text = "";
        }
        if (text.contains("SAE")) {
            return "WPA3";
        }
        if (text.contains("WPA2") || text.contains("RSN")) {
            return "WPA2";
        }
        if (text.contains("WPA")) {
            return lang.pick("WPA (debole)", "WPA (weak)");
        }
        if (text.contains("WEP")) {
            return lang.pick("WEP (insicura)", "WEP (insecure)");
        }
        if (text.contains("OWE")) {
            return lang.pick("Aperta ma cifrata", "Open but encrypted");
        }
        return lang.pick("Aperta, senza password", "Open, no password");
    }

    /**
     * Compila i motivi di sospetto di ogni rete e mette prima quelle sospette.
     * Rete gemella: stesso nome di una rete protetta, ma aperta o quasi.
     */
    public static void analyzeNetworks(List<WifiNet> networks) {
        Map<String, Integer> bestRank = new HashMap<String, Integer>();
        for (WifiNet net : networks) {
            net.cameraReason = suspiciousNetwork(net.ssid, net.bssid);
            if (net.cameraReason == null && net.maker != null
                    && net.maker.symbol == Symbol.CAMERA) {
                net.cameraReason = madeByCameraVendor(net.maker.name, Lang.IT);
            }
            net.twinReason = null;
            if (net.ssid.isEmpty()) {
                continue;
            }
            int rank = securityRank(net.capabilities);
            Integer previous = bestRank.get(net.ssid);
            if (previous == null || previous < rank) {
                bestRank.put(net.ssid, rank);
            }
        }
        for (WifiNet net : networks) {
            Integer best = bestRank.get(net.ssid);
            if (best == null) {
                continue;
            }
            int rank = securityRank(net.capabilities);
            if (rank <= 1 && best >= 2) {
                net.twinReason = twinText(Lang.IT);
            }
        }
        sortNetworks(networks);
    }

    private static void sortNetworks(List<WifiNet> networks) {
        // Ordinamento a inserimento, stabile: sospette, poi segnale più forte
        for (int index = 1; index < networks.size(); index++) {
            WifiNet current = networks.get(index);
            int position = index - 1;
            while (position >= 0 && comesBefore(current, networks.get(position))) {
                networks.set(position + 1, networks.get(position));
                position = position - 1;
            }
            networks.set(position + 1, current);
        }
    }

    private static boolean comesBefore(WifiNet first, WifiNet second) {
        if (first.isSuspicious() != second.isSuspicious()) {
            return first.isSuspicious();
        }
        return first.rssi > second.rssi;
    }

    public static int channel(int frequency) {
        if (frequency == 2484) {
            return 14;
        }
        if (frequency >= 2412 && frequency < 2484) {
            return (frequency - 2407) / 5;
        }
        if (frequency >= 5955) {
            return (frequency - 5950) / 5;
        }
        if (frequency >= 5000) {
            return (frequency - 5000) / 5;
        }
        return 0;
    }

    public static String band(int frequency) {
        if (frequency <= 0) {
            return "";
        }
        if (frequency < 3000) {
            return "2,4 GHz";
        }
        if (frequency < 5955) {
            return "5 GHz";
        }
        return "6 GHz";
    }

    /** Simbolo di una rete: telecamera e trappola prima di tutto, poi se è senza password. */
    public static Symbol symbolOf(WifiNet net) {
        if (net.cameraReason != null) {
            return Symbol.WIFI_CAMERA;
        }
        if (net.twinReason != null) {
            return Symbol.WIFI_TRAP;
        }
        if (securityRank(net.capabilities) == 0) {
            return Symbol.WIFI_OPEN;
        }
        return Symbol.WIFI;
    }

    /** Simbolo di un dispositivo Bluetooth: tracker, poi nome, poi produttore. */
    public static Symbol symbolOf(BleDevice device) {
        if (device.tracker != null) {
            if (device.tracker.type.equals("AirPods")) {
                return Symbol.HEADPHONES;
            }
            return Symbol.TRACKER;
        }
        // Un microfono non è una telecamera: resta un Bluetooth, segnalato dal suo motivo
        if (isMicrophone(device.deviceClass)) {
            return Symbol.BLUETOOTH;
        }
        if (device.nameReason != null) {
            return Symbol.MINI_CAMERA;
        }
        Symbol declared = classSymbol(device.deviceClass);
        if (declared != null) {
            return declared;
        }
        List<Symbol> guesses = Names.guess(device.name + " " + device.maker);
        if (!guesses.isEmpty()) {
            return guesses.get(0);
        }
        if (device.maker.equals("Microsoft")) {
            return Symbol.COMPUTER;
        }
        return Symbol.BLUETOOTH;
    }

    /** Segna il produttore dichiarato nell'annuncio; se fabbrica telecamere è un indizio. */
    public static void applyMaker(BleDevice device, Collection<Integer> companyIds) {
        for (Integer id : companyIds) {
            String camera = BLE_CAMERA_MAKERS.get(id);
            if (camera != null) {
                device.maker = camera;
                if (device.nameReason == null) {
                    device.nameReason = "Annuncio di " + camera + ", produttore di telecamere";
                }
            } else if (device.maker.isEmpty() && BLE_MAKERS.containsKey(id)) {
                device.maker = BLE_MAKERS.get(id);
            }
        }
    }

    /** Descrive il segnale con una o due parole, per i grafici. */
    public static String nearnessShort(int rssi, Lang lang) {
        if (rssi >= -55) {
            return lang.pick("a pochi passi", "a few steps away");
        }
        if (rssi >= -70) {
            return lang.pick("nella stanza", "in the room");
        }
        if (rssi >= -85) {
            return lang.pick("nei paraggi", "nearby");
        }
        return lang.pick("lontano", "far away");
    }

    /** Descrive il segnale a parole. La distanza è solo indicativa: muri e ostacoli la falsano. */
    public static String nearness(int rssi, Lang lang) {
        if (rssi >= -55) {
            return lang.pick("molto vicino (a pochi passi)", "very close (a few steps away)");
        }
        if (rssi >= -70) {
            return lang.pick("vicino (probabilmente nella stessa stanza)",
                "close (probably in the same room)");
        }
        if (rssi >= -85) {
            return lang.pick("nei paraggi", "nearby");
        }
        return lang.pick("lontano", "far away");
    }

    /**
     * Nome di un tipo di tracker nella lingua chiesta. I tipi sono salvati in italiano: qui
     * si traducono solo quelli che non sono nomi di prodotto.
     */
    public static String trackerType(String type, Lang lang) {
        if (!lang.isEnglish()) {
            return type;
        }
        if (type.equals("Tracker della rete Apple")) {
            return "Apple network tracker";
        }
        if (type.equals("Tracker della rete Google")) {
            return "Google network tracker";
        }
        if (type.equals("Accessorio della rete Apple Dov'è")) {
            return "Apple Find My network accessory";
        }
        return type;
    }

    // ---------------------------------------------------------------- Bluetooth

    /**
     * Riconosce un tracker dal suo annuncio Bluetooth, oppure restituisce null.
     * appleData: dati del produttore Apple (0x004C) senza il codice azienda.
     */
    public static Tracker classifyTracker(byte[] appleData, Map<Integer, byte[]> serviceData,
                                          Collection<Integer> serviceIds) {
        // Formato comune contro il tracciamento indesiderato (DULT): servizio 0xFCB2
        byte[] common = serviceData.get(0xFCB2);
        if (common != null && common.length >= 2) {
            String network = "Tracker";
            if (common[0] == 1) {
                network = "Tracker della rete Apple";
            } else if (common[0] == 2) {
                network = "Tracker della rete Google";
            }
            // Bit meno significativo a 1: il proprietario è vicino
            if ((common[1] & 0x01) == 0) {
                return new Tracker(network, OwnerState.SEPARATED);
            }
            return new Tracker(network, OwnerState.NEAR_OWNER);
        }
        Tracker apple = classifyApple(appleData);
        if (apple != null) {
            return apple;
        }
        byte[] google = serviceData.get(0xFEAA);
        if (google != null && google.length > 0) {
            // 0x40 e 0x41 sono Find Hub; gli altri valori sono normali beacon Eddystone
            if (google[0] == 0x41) {
                return new Tracker("Tracker Google Find Hub", OwnerState.SEPARATED);
            }
            if (google[0] == 0x40) {
                return new Tracker("Tracker Google Find Hub", OwnerState.UNKNOWN);
            }
        }
        if (has(0xFD5A, serviceData, serviceIds)) {
            return new Tracker("Samsung SmartTag", OwnerState.UNKNOWN);
        }
        if (has(0xFEED, serviceData, serviceIds) || has(0xFEEC, serviceData, serviceIds)) {
            return new Tracker("Tile", OwnerState.UNKNOWN);
        }
        if (has(0xFE33, serviceData, serviceIds)) {
            return new Tracker("Chipolo", OwnerState.UNKNOWN);
        }
        if (has(0xFA25, serviceData, serviceIds)) {
            return new Tracker("Pebblebee", OwnerState.UNKNOWN);
        }
        return null;
    }

    private static Tracker classifyApple(byte[] data) {
        if (data == null) {
            return null;
        }
        // I messaggi Apple sono in sequenza: tipo, lunghezza, contenuto
        int index = 0;
        while (index + 2 < data.length) {
            int type = data[index] & 0xFF;
            int length = data[index + 1] & 0xFF;
            if (type == 0x12) {
                int kind = (data[index + 2] >> 4) & 0x03;
                if (kind == 0) {
                    // iPhone, iPad o Mac: non sono tracker
                    return null;
                }
                String name = "AirTag";
                if (kind == 2) {
                    name = "Accessorio della rete Apple Dov'è";
                } else if (kind == 3) {
                    name = "AirPods";
                }
                if (length == 0x19) {
                    return new Tracker(name, OwnerState.SEPARATED);
                }
                return new Tracker(name, OwnerState.NEAR_OWNER);
            }
            index = index + 2 + length;
        }
        return null;
    }

    private static boolean has(int id, Map<Integer, byte[]> serviceData,
                               Collection<Integer> serviceIds) {
        return serviceData.containsKey(id) || serviceIds.contains(id);
    }

    /** Classifica un annuncio Bluetooth: tracker, nome sospetto o dispositivo qualunque. */
    public static BleDevice classifyBle(String address, String name, int rssi, byte[] appleData,
                                        Map<Integer, byte[]> serviceData,
                                        Collection<Integer> serviceIds) {
        BleDevice device = new BleDevice();
        device.address = address;
        if (name != null) {
            device.name = name;
        }
        device.rssi = rssi;
        device.tracker = classifyTracker(appleData, serviceData, serviceIds);
        device.nameReason = suspiciousName(device.name);
        return device;
    }

    // ---------------------------------------------------------------- beacon

    /**
     * Un beacon: un trasmettitore fisso che ripete un codice perché i telefoni capiscano dove
     * sono (negozi, musei, uffici). id resta lo stesso anche se l'indirizzo cambia; vuoto se il
     * formato non ne ha uno fisso (Eddystone TLM ed EID).
     */
    public static final class Beacon {
        public final String format;
        public final String id;

        Beacon(String format, String id) {
            this.format = format;
            this.id = id;
        }

        /** La chiave nel registro dei beacon; vuota se non si può seguire. */
        public String key() {
            if (id.isEmpty()) {
                return "";
            }
            return "beacon:" + format + ":" + id;
        }
    }

    private static final int APPLE = 0x004C;
    private static final int EDDYSTONE = 0xFEAA;

    /**
     * Cerca un beacon nei byte di un annuncio: pezzi di lunghezza, tipo, contenuto. Ostile: ogni
     * lunghezza si controlla prima di leggere. Null se non è un beacon.
     */
    public static Beacon beaconOf(byte[] raw) {
        if (raw == null) {
            return null;
        }
        int index = 0;
        while (index < raw.length) {
            int length = raw[index] & 0xFF;
            // Lunghezza zero: il resto è riempitivo; troppo lunga: annuncio rotto
            if (length == 0 || index + 1 + length > raw.length || length < 2) {
                return null;
            }
            int type = raw[index + 1] & 0xFF;
            int start = index + 2;
            int size = length - 1;
            Beacon found = null;
            if (type == 0xFF && size >= 4) {
                found = manufacturerBeacon(raw, start, size);
            } else if (type == 0x16 && size >= 3 && le16(raw, start) == EDDYSTONE) {
                found = eddystone(raw, start + 2, size - 2);
            }
            if (found != null) {
                return found;
            }
            index = index + 1 + length;
        }
        return null;
    }

    private static Beacon manufacturerBeacon(byte[] raw, int start, int size) {
        int company = le16(raw, start);
        int from = start + 2;
        int left = size - 2;
        if (company == APPLE && left >= 23 && raw[from] == 0x02 && raw[from + 1] == 0x15) {
            String uuid = hex(raw, from + 2, 16);
            int major = be16(raw, from + 18);
            int minor = be16(raw, from + 20);
            return new Beacon("iBeacon", uuid + "-" + major + "-" + minor);
        }
        if (left >= 22 && (raw[from] & 0xFF) == 0xBE && (raw[from + 1] & 0xFF) == 0xAC) {
            return new Beacon("AltBeacon", hex(raw, from + 2, 20));
        }
        return null;
    }

    private static Beacon eddystone(byte[] raw, int start, int size) {
        if (size < 1) {
            return null;
        }
        int frame = raw[start] & 0xFF;
        if (frame == 0x00 && size >= 18) {
            // UID: potenza, poi 10 byte di spazio dei nomi e 6 di istanza
            return new Beacon("Eddystone", hex(raw, start + 2, 16));
        }
        if (frame == 0x10 && size >= 3) {
            // URL: potenza, schema, indirizzo compresso; fisso finché non lo cambiano
            return new Beacon("Eddystone", hex(raw, start + 2, Math.min(size - 2, 18)));
        }
        if (frame == 0x20 || frame == 0x30) {
            // Telemetria o identità che cambia: è un beacon, ma non si può seguire
            return new Beacon("Eddystone", "");
        }
        return null;
    }

    private static int le16(byte[] raw, int at) {
        return (raw[at] & 0xFF) | ((raw[at + 1] & 0xFF) << 8);
    }

    private static int be16(byte[] raw, int at) {
        return ((raw[at] & 0xFF) << 8) | (raw[at + 1] & 0xFF);
    }

    private static String hex(byte[] raw, int at, int count) {
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < count; index++) {
            text.append(String.format(Locale.ROOT, "%02X", raw[at + index] & 0xFF));
        }
        return text.toString();
    }

    // ---------------------------------------------------------------- Bluetooth classico

    /** Tipo di Bluetooth secondo Android: solo classico. */
    public static final int CLASSIC = 1;
    private static final int MAJOR_MASK = 0x1F00;
    private static final int COMPUTER = 0x0100;
    private static final int PHONE = 0x0200;
    private static final int AUDIO_VIDEO = 0x0400;
    private static final int IMAGING = 0x0600;
    private static final int WEARABLE = 0x0700;
    private static final int MICROPHONE = 0x0410;
    private static final int VIDEO_CAMERA = 0x0430;
    private static final int CAMCORDER = 0x0434;
    private static final int IMAGING_CAMERA = 0x0020;
    private static final int IMAGING_PRINTER = 0x0080;

    /**
     * Un apparecchio trovato dalla ricerca attiva del Bluetooth classico. Nome e classe li
     * scrive l'apparecchio stesso: il nome si pulisce, la classe è solo un indizio, mai una prova.
     */
    public static BleDevice classifyClassic(String address, String name, int deviceClass,
                                            int rssi) {
        BleDevice device = new BleDevice();
        if (address != null) {
            device.address = address.toUpperCase(Locale.ROOT);
        }
        device.name = NetworkScanner.clean(name, 60);
        device.kind = CLASSIC;
        device.deviceClass = deviceClass & 0x1FFC;
        device.rssi = Math.max(-127, Math.min(20, rssi));
        device.nameReason = suspiciousName(device.name);
        if (device.nameReason == null) {
            device.nameReason = classReason(device.deviceClass, Lang.IT);
        }
        return device;
    }

    /** Si dichiara microfono o videocamera: chi si nasconde non lo dice, ma qualcuno sì. */
    public static String classReason(int deviceClass, Lang lang) {
        if (isMicrophone(deviceClass)) {
            return lang.pick("Si dichiara microfono", "Declares itself a microphone");
        }
        boolean imagingCamera = (deviceClass & MAJOR_MASK) == IMAGING
            && (deviceClass & IMAGING_CAMERA) != 0;
        if (deviceClass == VIDEO_CAMERA || deviceClass == CAMCORDER || imagingCamera) {
            return lang.pick("Si dichiara videocamera", "Declares itself a video camera");
        }
        return null;
    }

    public static boolean isMicrophone(int deviceClass) {
        return deviceClass == MICROPHONE;
    }

    /** Cuffie con microfono e vivavoce, come BluetoothClass.Device li chiama. */
    private static final int HEADSET = 0x0404;
    private static final int HANDS_FREE = 0x0408;

    /**
     * Vero se dichiara di avere un microfono: la classe del Bluetooth classico (cuffie con
     * microfono, vivavoce, microfono) o un nome che lo dice. Lo scrive l'apparecchio stesso: un
     * indizio, mai una prova, e chi registra di nascosto di solito non lo dichiara.
     */
    public static boolean hasMicrophone(BleDevice device) {
        int declared = device.deviceClass & 0x1FFC;
        if (declared == MICROPHONE || declared == HEADSET || declared == HANDS_FREE) {
            return true;
        }
        String name = device.name.toLowerCase(Locale.ROOT);
        return name.contains("headset") || name.contains("microphone")
            || name.contains("microfono") || name.matches(".*\\bmic\\b.*");
    }

    /** Il disegno secondo la classe dichiarata; null se la classe non basta a dirlo. */
    static Symbol classSymbol(int deviceClass) {
        int major = deviceClass & MAJOR_MASK;
        if (major == COMPUTER) {
            return Symbol.COMPUTER;
        }
        if (major == PHONE) {
            return Symbol.PHONE;
        }
        if (major == WEARABLE) {
            return Symbol.WATCH;
        }
        if (major == IMAGING && (deviceClass & IMAGING_PRINTER) != 0) {
            return Symbol.PRINTER;
        }
        if (major == AUDIO_VIDEO) {
            int minor = deviceClass & 0xFC;
            // Cuffie, vivavoce e lettori portatili; poi casse e impianti; poi schermi
            if (minor == 0x04 || minor == 0x08 || minor == 0x18 || minor == 0x1C) {
                return Symbol.HEADPHONES;
            }
            if (minor == 0x14 || minor == 0x20 || minor == 0x28) {
                return Symbol.SPEAKER;
            }
            if (minor == 0x24 || minor == 0x38 || minor == 0x3C) {
                return Symbol.TV;
            }
        }
        return null;
    }

    public static String ownerText(OwnerState state, Lang lang) {
        if (state == OwnerState.SEPARATED) {
            return lang.pick("lontano dal suo proprietario", "away from its owner");
        }
        if (state == OwnerState.NEAR_OWNER) {
            return lang.pick("il proprietario è nei paraggi", "its owner is nearby");
        }
        return lang.pick("non dichiara se il proprietario è vicino",
            "does not say whether its owner is near");
    }

    // ---------------------------------------------------------------- registro tracker

    /** Storia di un tracker, riconosciuto dal suo indirizzo Bluetooth. */
    public static class Sighting {
        public String address = "";
        public String type = "";
        public OwnerState state = OwnerState.UNKNOWN;
        public long firstSeen = 0;
        public long lastSeen = 0;
        public int rssi = -100;
        public final TreeSet<Integer> places = new TreeSet<Integer>();
    }

    /**
     * Registro degli avvistamenti. Un "luogo" è riconosciuto dalle reti Wi-Fi visibili:
     * due insiemi di reti senza elementi in comune sono due luoghi diversi.
     * Limite dichiarato: l'indirizzo di un tracker cambia (circa ogni 15 minuti vicino al
     * proprietario, circa ogni 24 ore se separato), quindi si può seguire nel tempo solo
     * un tracker separato dal proprietario, e per non più di un giorno circa.
     */
    public static class TrackerLog {

        public static final long FOLLOW_MIN_MS = 10L * 60L * 1000L;
        public static final long LINGER_MIN_MS = 30L * 60L * 1000L;
        private static final long KEEP_MS = 48L * 60L * 60L * 1000L;
        private static final int MAX_PLACES = 30;
        private static final int MAX_PLACE_NETWORKS = 12;

        private final Map<String, Sighting> sightings = new LinkedHashMap<String, Sighting>();
        private final Map<Integer, Set<String>> places = new LinkedHashMap<Integer, Set<String>>();
        private int currentPlace = 0;
        private int nextPlace = 1;

        /**
         * Stabilisce in quale luogo ci si trova. Senza reti visibili il luogo resta
         * quello di prima: non si può sapere se ci si è spostati.
         */
        public synchronized int resolvePlace(Collection<String> visibleBssids) {
            Set<String> visible = new HashSet<String>();
            for (String bssid : visibleBssids) {
                if (visible.size() < MAX_PLACE_NETWORKS) {
                    visible.add(bssid.toUpperCase(Locale.ROOT));
                }
            }
            if (visible.isEmpty()) {
                if (currentPlace == 0) {
                    currentPlace = newPlace(visible);
                }
                return currentPlace;
            }
            // Un luogo appena dichiarato dall'utente, ancora senza reti, prende quelle viste ora
            Set<String> current = places.get(currentPlace);
            if (current != null && current.isEmpty()) {
                current.addAll(visible);
                return currentPlace;
            }
            if (current != null && overlaps(current, visible)) {
                return currentPlace;
            }
            for (Map.Entry<Integer, Set<String>> entry : places.entrySet()) {
                if (overlaps(entry.getValue(), visible)) {
                    currentPlace = entry.getKey();
                    return currentPlace;
                }
            }
            currentPlace = newPlace(visible);
            return currentPlace;
        }

        /** L'utente dichiara di essersi spostato: serve dove non ci sono reti Wi-Fi. */
        public synchronized int markMoved() {
            currentPlace = newPlace(new HashSet<String>());
            return currentPlace;
        }

        private int newPlace(Set<String> networks) {
            int id = nextPlace;
            nextPlace = nextPlace + 1;
            places.put(id, networks);
            if (places.size() > MAX_PLACES) {
                Integer oldest = places.keySet().iterator().next();
                places.remove(oldest);
            }
            return id;
        }

        private static boolean overlaps(Set<String> first, Set<String> second) {
            for (String item : first) {
                if (second.contains(item)) {
                    return true;
                }
            }
            return false;
        }

        /** Registra un tracker visto adesso nel luogo indicato. */
        public synchronized Sighting record(BleDevice device, int place, long now) {
            if (device.tracker == null) {
                return null;
            }
            Sighting sighting = sightings.get(device.address);
            if (sighting == null) {
                sighting = new Sighting();
                sighting.address = device.address;
                sighting.firstSeen = now;
                sightings.put(device.address, sighting);
            }
            sighting.type = device.tracker.type;
            sighting.state = device.tracker.state;
            sighting.lastSeen = now;
            sighting.rssi = device.rssi;
            sighting.places.add(place);
            return sighting;
        }

        /**
         * Registra un beacon visto adesso: per la sua identità, non per l'indirizzo, che può
         * cambiare. Nel registro dei beacon, mai in quello dei tracker.
         */
        public synchronized Sighting recordBeacon(BleDevice device, int place, long now) {
            if (device.beacon == null || device.tracker != null) {
                return null;
            }
            String key = device.beacon.key();
            if (key.isEmpty()) {
                return null;
            }
            Sighting sighting = sightings.get(key);
            if (sighting == null) {
                sighting = new Sighting();
                sighting.address = key;
                sighting.firstSeen = now;
                sightings.put(key, sighting);
            }
            sighting.type = "Beacon " + device.beacon.format;
            sighting.lastSeen = now;
            sighting.rssi = device.rssi;
            sighting.places.add(place);
            return sighting;
        }

        public synchronized Sighting get(String address) {
            return sightings.get(address);
        }

        public synchronized List<Sighting> all() {
            return new ArrayList<Sighting>(sightings.values());
        }

        /** Vero se lo stesso tracker è stato visto in luoghi diversi a distanza di tempo. */
        public static boolean isFollowing(Sighting sighting) {
            if (sighting == null) {
                return false;
            }
            return sighting.places.size() >= 2
                && sighting.lastSeen - sighting.firstSeen >= FOLLOW_MIN_MS;
        }

        /** Vero se un tracker senza proprietario resta vicino da molto tempo. */
        public static boolean isLingering(Sighting sighting) {
            if (sighting == null) {
                return false;
            }
            return sighting.state == OwnerState.SEPARATED
                && sighting.lastSeen - sighting.firstSeen >= LINGER_MIN_MS;
        }

        /** Elimina gli avvistamenti troppo vecchi per essere utili. */
        public synchronized void prune(long now) {
            List<String> expired = new ArrayList<String>();
            for (Sighting sighting : sightings.values()) {
                if (now - sighting.lastSeen > KEEP_MS) {
                    expired.add(sighting.address);
                }
            }
            for (String address : expired) {
                sightings.remove(address);
            }
        }

        public synchronized void clear() {
            sightings.clear();
            places.clear();
            currentPlace = 0;
        }

        /** Trasforma il registro in testo, per salvarlo nelle preferenze. */
        public synchronized String serialize() {
            StringBuilder out = new StringBuilder();
            out.append("N|").append(nextPlace).append('|').append(currentPlace).append('\n');
            for (Map.Entry<Integer, Set<String>> entry : places.entrySet()) {
                out.append("P|").append(entry.getKey()).append('|');
                out.append(join(entry.getValue())).append('\n');
            }
            for (Sighting sighting : sightings.values()) {
                out.append("S|").append(sighting.address).append('|');
                out.append(sighting.type.replace('|', ' ').replace('\n', ' ')).append('|');
                out.append(sighting.state.name()).append('|');
                out.append(sighting.firstSeen).append('|').append(sighting.lastSeen).append('|');
                out.append(sighting.rssi).append('|').append(join(sighting.places)).append('\n');
            }
            return out.toString();
        }

        private static String join(Collection<?> items) {
            StringBuilder out = new StringBuilder();
            for (Object item : items) {
                if (out.length() > 0) {
                    out.append(',');
                }
                out.append(item);
            }
            return out.toString();
        }

        /** Ricostruisce il registro dal testo salvato. Le righe rovinate vengono saltate. */
        public static TrackerLog parse(String text) {
            TrackerLog log = new TrackerLog();
            if (text == null) {
                return log;
            }
            for (String line : text.split("\n")) {
                try {
                    log.parseLine(line.split("\\|", -1));
                } catch (RuntimeException ignored) {
                    // Riga non valida: la ignoro e tengo il resto
                }
            }
            if (log.nextPlace <= log.currentPlace) {
                log.nextPlace = log.currentPlace + 1;
            }
            return log;
        }

        private void parseLine(String[] parts) {
            if (parts[0].equals("N") && parts.length >= 3) {
                nextPlace = Math.max(1, Integer.parseInt(parts[1]));
                currentPlace = Integer.parseInt(parts[2]);
            } else if (parts[0].equals("P") && parts.length >= 3) {
                Set<String> networks = new HashSet<String>();
                for (String bssid : parts[2].split(",")) {
                    if (!bssid.isEmpty()) {
                        networks.add(bssid);
                    }
                }
                int id = Integer.parseInt(parts[1]);
                places.put(id, networks);
                if (id >= nextPlace) {
                    nextPlace = id + 1;
                }
            } else if (parts[0].equals("S") && parts.length >= 8) {
                Sighting sighting = new Sighting();
                sighting.address = parts[1];
                sighting.type = parts[2];
                sighting.state = OwnerState.valueOf(parts[3]);
                sighting.firstSeen = Long.parseLong(parts[4]);
                sighting.lastSeen = Long.parseLong(parts[5]);
                sighting.rssi = Integer.parseInt(parts[6]);
                for (String place : parts[7].split(",")) {
                    if (!place.isEmpty()) {
                        sighting.places.add(Integer.parseInt(place));
                    }
                }
                sightings.put(sighting.address, sighting);
            }
        }
    }
}
