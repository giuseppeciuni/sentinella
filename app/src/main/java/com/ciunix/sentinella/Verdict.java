package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Mette insieme rete, Wi-Fi e Bluetooth in un unico esito, scritto in parole semplici.
 * Nessuna classe Android: tutto si collauda su un PC.
 * Regola fissa: l'esito migliore possibile è "nessun sospetto trovato", mai "sei al sicuro".
 */
public class Verdict {

    /** Esito complessivo, dal più grave al meno grave. */
    public enum Level { ALERT, WARN, INCOMPLETE, CLEAR }

    /** Da dove viene una segnalazione. */
    public enum Source { DEVICE, NETWORK, WIFI, BLUETOOTH }

    /** Una cosa trovata, con la spiegazione e il consiglio. */
    public static class Finding {
        /** Chiave stabile: serve per ricordare "è mio" e per non ripetere gli avvisi. */
        public String key = "";
        public Source source = Source.DEVICE;
        /** ALERT o WARN se va segnalata, CLEAR se è solo in elenco. */
        public Level level = Level.CLEAR;
        public String title = "";
        public String subtitle = "";
        public String what = "";
        public String advice = "";
        public final List<String> details = new ArrayList<String>();
        /** Falso per i dispositivi di cui non si è capito nulla. */
        public boolean identified = true;
        /** Vero se l'utente ha detto che è suo o che è normale. */
        public boolean trusted = false;
        /**
         * Falso per le voci che non meritano una notifica da sole, come un tracker
         * smarrito appena incrociato per strada: restano visibili nell'app.
         */
        public boolean notify = true;

        /** Vero se va segnalata anche con una notifica. */
        public boolean isNotifiable() {
            return isActive() && notify;
        }

        public boolean isActive() {
            return !trusted && (level == Level.ALERT || level == Level.WARN);
        }
    }

    /** Tutto ciò che serve per costruire l'esito. I campi null indicano controlli non fatti. */
    public static class Input {
        public String networkName = "";
        public String networkKey = "";
        /** Protezione della rete a cui si è collegati, oppure null se non è nota. */
        public String connectedCapabilities = null;
        public NetworkScanner.Result scan = null;
        public List<RadioRules.WifiNet> networks = null;
        public List<RadioRules.BleDevice> bluetooth = null;
        public RadioRules.TrackerLog trackerLog = null;
        public Set<String> trusted = new HashSet<String>();
    }

    public static final String ADVICE_PLACE =
        "Non smontarlo e non manometterlo. Fotografalo così com'è e annota dove si trova. "
        + "Se sei in un alloggio, chiedi spiegazioni a chi ti ospita o alla piattaforma di "
        + "prenotazione. Se pensi di essere ripreso o ascoltato di nascosto, chiama il 112.";

    public static final String ADVICE_MINE =
        "Se invece è un apparecchio tuo o che conosci, tocca «È mio»: non verrà più segnalato.";

    /** Limiti da dichiarare sempre, qualunque sia l'esito. */
    public static final String[] LIMITS = {
        "Una telecamera spenta o che registra su scheda di memoria non si vede in rete.",
        "Un apparecchio che usa una SIM o un'altra rete Wi-Fi resta invisibile.",
        "Molte reti di alberghi e locali nascondono i dispositivi gli uni agli altri.",
        "Un microfono o un registratore senza collegamenti radio non si può rilevare.",
        "I tracker cambiano identità di continuo: non sempre si capisce se è lo stesso.",
        "Per questo conviene sempre fare anche il controllo a vista della stanza."
    };

    /** Guida al controllo manuale: resta sempre disponibile nell'app. */
    public static final String[] GUIDE = {
        "Guarda dove punterebbe una telecamera: letto, doccia, bagno, zona dove ti cambi.",
        "Controlla gli oggetti rivolti verso quei punti: rilevatori di fumo, sveglie, "
            + "caricabatterie, prese multiple, cornici, peluche, purificatori d'aria, televisori.",
        "Cerca forellini o vetrini scuri fuori posto, anche in griglie e viti.",
        "Spegni le luci e illumina lentamente la stanza con la torcia del telefono: "
            + "un obiettivo riflette un puntino brillante.",
        "Al buio inquadra la stanza con la fotocamera anteriore del telefono: alcune "
            + "telecamere notturne mostrano lucine violacee che a occhio nudo non si vedono.",
        "Guarda se ci sono apparecchi collegati alla corrente o al router che non hanno "
            + "una funzione evidente, e cavi che spariscono dietro i mobili.",
        "Per i tracker: controlla borse, tasche delle giacche, fodere, sotto i sedili "
            + "dell'auto, passaruota, paraurti e vano della ruota di scorta.",
        "Se trovi qualcosa: non smontarlo, fotografalo, avvisa chi ti ospita o la "
            + "piattaforma di prenotazione e, se ti senti in pericolo, chiama il 112."
    };

    public Level level = Level.INCOMPLETE;
    public String headline = "";
    public String summary = "";
    /** Tutte le voci: prima quelle da guardare, poi il resto. */
    public final List<Finding> findings = new ArrayList<Finding>();
    /** Controlli che non è stato possibile fare, in parole semplici. */
    public final List<String> gaps = new ArrayList<String>();
    public int deviceCount = 0;
    public int unknownCount = 0;
    public int networkCount = 0;
    public int bluetoothCount = 0;

    /** Costruisce l'esito a partire dai controlli fatti. */
    public static Verdict build(Input input) {
        Verdict verdict = new Verdict();
        if (input.scan != null) {
            verdict.addDevices(input);
            verdict.addNetworkRisks(input);
        } else {
            verdict.gaps.add("I dispositivi in rete non sono stati controllati: serve "
                + "essere collegati a un Wi-Fi.");
        }
        if (input.networks != null) {
            verdict.addWifi(input);
        } else {
            verdict.gaps.add("Le reti Wi-Fi nei paraggi non sono state controllate.");
        }
        if (input.bluetooth != null) {
            verdict.addBluetooth(input);
        } else {
            verdict.gaps.add("Il Bluetooth non è stato controllato: tracker non cercati.");
        }
        for (Finding finding : verdict.findings) {
            finding.trusted = input.trusted.contains(finding.key);
        }
        verdict.sortFindings();
        verdict.decide(input);
        return verdict;
    }

    // ---------------------------------------------------------------- dispositivi

    /** Chiave di un dispositivo: il MAC se è stabile, altrimenti rete e indirizzo. */
    public static String deviceKey(String networkKey, NetworkScanner.Device device) {
        if (RadioRules.isMac(device.mac) && !RadioRules.isRandomMac(device.mac)) {
            return "mac:" + device.mac;
        }
        return "dev:" + networkKey + "|" + device.ip;
    }

    private void addDevices(Input input) {
        for (NetworkScanner.Device device : input.scan.devices) {
            deviceCount = deviceCount + 1;
            Finding finding = new Finding();
            finding.source = Source.DEVICE;
            finding.key = deviceKey(input.networkKey, device);
            finding.title = device.getTitle();
            finding.subtitle = deviceSubtitle(device);
            finding.details.addAll(device.getEvidence());
            addTechnicalDetails(finding, device);
            NetworkScanner.Kind kind = device.getKind();
            NetworkScanner.Level deviceLevel = device.getLevel();
            if (deviceLevel == NetworkScanner.Level.ALERT) {
                finding.level = Level.ALERT;
            } else if (deviceLevel == NetworkScanner.Level.WARN) {
                finding.level = Level.WARN;
            }
            describeDevice(finding, kind, deviceLevel);
            if (kind == NetworkScanner.Kind.UNKNOWN) {
                finding.identified = false;
                unknownCount = unknownCount + 1;
            }
            findings.add(finding);
        }
    }

    private static String deviceSubtitle(NetworkScanner.Device device) {
        String name = device.getName();
        if (name.isEmpty()) {
            return "Indirizzo " + device.ip;
        }
        return name + " · " + device.ip;
    }

    private static void addTechnicalDetails(Finding finding, NetworkScanner.Device device) {
        finding.details.add("Indirizzo IP: " + device.ip);
        if (!device.mac.isEmpty()) {
            finding.details.add("Indirizzo MAC: " + device.mac);
        }
        List<Integer> ports = device.getOpenPorts();
        if (!ports.isEmpty()) {
            finding.details.add("Porte aperte: " + ports.toString().replace("[", "")
                .replace("]", ""));
        }
        if (device.getKind() == NetworkScanner.Kind.CAMERA) {
            finding.details.add("Punteggio telecamera: " + device.getCameraScore()
                + " su 100 (da " + NetworkScanner.CAMERA_LIKELY + " è probabile, da "
                + NetworkScanner.CAMERA_POSSIBLE + " è da verificare)");
        }
    }

    private static void describeDevice(Finding finding, NetworkScanner.Kind kind,
                                       NetworkScanner.Level deviceLevel) {
        if (kind == NetworkScanner.Kind.CAMERA) {
            if (deviceLevel == NetworkScanner.Level.ALERT) {
                finding.what = "In questa rete c'è un apparecchio che si comporta come una "
                    + "telecamera o un videoregistratore.";
                finding.advice = "Cercalo nella stanza seguendo la guida al controllo a vista. "
                    + ADVICE_PLACE + " " + ADVICE_MINE;
            } else {
                finding.what = "Alcuni indizi fanno pensare a una telecamera, ma non bastano "
                    + "per esserne certi.";
                finding.advice = "Fai il controllo a vista della stanza con la guida. "
                    + "Se trovi qualcosa: " + ADVICE_PLACE + " " + ADVICE_MINE;
            }
        } else if (kind == NetworkScanner.Kind.MICROPHONE) {
            finding.what = "Altoparlanti intelligenti, assistenti vocali, smart TV e baby "
                + "monitor possono avere un microfono, a volte anche una telecamera.";
            finding.advice = "Se non è tuo e non ti è stato detto che c'era, puoi staccarne "
                + "la spina finché resti lì, oppure chiedere a chi ti ospita. " + ADVICE_MINE;
        } else if (kind == NetworkScanner.Kind.SMART) {
            finding.what = "È un apparecchio per la casa smart. Dall'esterno non si capisce "
                + "se è una semplice presa o lampadina oppure qualcosa con telecamera o "
                + "microfono.";
            finding.advice = "Cerca nella stanza di che cosa si tratta. Se non lo trovi o non "
                + "ti convince, chiedi a chi ti ospita. " + ADVICE_MINE;
        } else if (kind == NetworkScanner.Kind.REMOTE) {
            finding.what = "Questo apparecchio accetta di essere comandato da lontano. "
                + "Può essere un computer, ma anche un apparecchio economico poco protetto.";
            finding.advice = "Se la rete non è tua, evita di usarla per cose delicate. "
                + ADVICE_MINE;
        } else if (kind == NetworkScanner.Kind.ROUTER) {
            finding.what = "È l'apparecchio che distribuisce la rete.";
        } else if (kind == NetworkScanner.Kind.ORDINARY) {
            finding.what = "Apparecchio comune, riconosciuto da ciò che dichiara in rete.";
        } else {
            finding.what = "Non ha dichiarato nulla che permetta di capire che cos'è. "
                + "Non identificato non vuol dire innocuo.";
            finding.advice = "Di solito sono telefoni, computer o tablet di altre persone. "
                + "Se il numero ti sembra strano per il posto in cui sei, fai il controllo a vista.";
        }
    }

    // ---------------------------------------------------------------- rischi di rete

    private void addNetworkRisks(Input input) {
        NetworkScanner.Result scan = input.scan;
        if (!scan.gatewayMacSharedBy.isEmpty()) {
            Finding finding = new Finding();
            finding.source = Source.NETWORK;
            finding.level = Level.WARN;
            finding.key = "risk:arp|" + input.networkKey;
            finding.title = "Possibile intercettazione del traffico";
            finding.subtitle = "Più indirizzi si presentano come il router";
            finding.what = "Un apparecchio della rete sembra farsi passare per il router. "
                + "È la tecnica usata per leggere il traffico degli altri. Può anche essere "
                + "un semplice ripetitore Wi-Fi.";
            finding.advice = "Finché non è chiarito, su questa rete evita banca, acquisti e "
                + "password: usa i dati mobili oppure una VPN. Se la rete è tua e hai un "
                + "ripetitore, tocca «È normale».";
            finding.details.add("MAC del router: " + scan.gatewayMac);
            finding.details.add("Stesso MAC dichiarato da: "
                + join(scan.gatewayMacSharedBy));
            findings.add(finding);
        }
        if (input.connectedCapabilities != null) {
            int rank = RadioRules.securityRank(input.connectedCapabilities);
            if (rank <= 1) {
                Finding finding = new Finding();
                finding.source = Source.NETWORK;
                finding.level = Level.WARN;
                finding.key = "risk:open|" + input.networkKey;
                finding.title = "Rete Wi-Fi senza protezione";
                finding.subtitle = input.networkName;
                finding.what = "Questa rete non è cifrata, o lo è in modo ormai inutile. "
                    + "Chi è nei paraggi può leggere ciò che non viaggia già protetto.";
                finding.advice = "Evita operazioni delicate oppure usa una VPN o i dati "
                    + "mobili. Se la conosci e ti va bene così, tocca «È normale».";
                finding.details.add("Protezione: "
                    + RadioRules.security(input.connectedCapabilities));
                findings.add(finding);
            }
        }
    }

    // ---------------------------------------------------------------- Wi-Fi

    private void addWifi(Input input) {
        networkCount = input.networks.size();
        for (RadioRules.WifiNet net : input.networks) {
            if (net.cameraReason != null) {
                Finding finding = new Finding();
                finding.source = Source.WIFI;
                finding.level = Level.WARN;
                finding.key = "wifi:" + net.bssid;
                finding.title = "Rete Wi-Fi che sembra creata da una telecamera";
                finding.subtitle = wifiName(net) + " · " + RadioRules.nearness(net.rssi);
                finding.what = "Molte telecamere creano una propria rete Wi-Fi, soprattutto "
                    + "quelle piccole e nascoste. Questa rete ne ha l'aspetto. Può essere "
                    + "anche di un vicino.";
                finding.advice = "Più il segnale è forte, più è vicina: spostati e guarda "
                    + "dove aumenta, poi fai il controllo a vista. Se trovi l'apparecchio: "
                    + ADVICE_PLACE + " " + ADVICE_MINE;
                finding.details.add(net.cameraReason);
                addWifiDetails(finding, net);
                findings.add(finding);
            }
            if (net.twinReason != null && sameNetworkName(net, input)) {
                Finding finding = new Finding();
                finding.source = Source.WIFI;
                finding.level = Level.WARN;
                finding.key = "twin:" + net.bssid;
                finding.title = "Possibile rete trappola";
                finding.subtitle = wifiName(net);
                finding.what = "Nei paraggi c'è una rete con lo stesso nome di quella che "
                    + "stai usando, ma senza protezione. È un trucco usato per far collegare "
                    + "le persone alla rete sbagliata e leggerne il traffico.";
                finding.advice = "Controlla di essere collegato alla rete con la password. "
                    + "Nel dubbio usa i dati mobili. Se è una rete che conosci, tocca "
                    + "«È normale».";
                addWifiDetails(finding, net);
                findings.add(finding);
            }
        }
    }

    private static boolean sameNetworkName(RadioRules.WifiNet net, Input input) {
        return !input.networkName.isEmpty() && input.networkName.equals(net.ssid);
    }

    public static String wifiName(RadioRules.WifiNet net) {
        if (net.ssid.isEmpty()) {
            return "Rete senza nome";
        }
        return net.ssid;
    }

    private static void addWifiDetails(Finding finding, RadioRules.WifiNet net) {
        finding.details.add("Segnale: " + net.rssi + " dBm, " + RadioRules.nearness(net.rssi));
        finding.details.add("Protezione: " + RadioRules.security(net.capabilities));
        if (net.frequency > 0) {
            finding.details.add("Banda " + RadioRules.band(net.frequency) + ", canale "
                + RadioRules.channel(net.frequency));
        }
        finding.details.add("Identificativo radio: " + net.bssid);
    }

    // ---------------------------------------------------------------- Bluetooth

    private void addBluetooth(Input input) {
        bluetoothCount = input.bluetooth.size();
        for (RadioRules.BleDevice device : input.bluetooth) {
            if (device.tracker != null) {
                addTracker(input, device);
            } else if (device.nameReason != null) {
                Finding finding = new Finding();
                finding.source = Source.BLUETOOTH;
                finding.level = Level.WARN;
                finding.key = "ble:" + device.address;
                finding.title = "Dispositivo Bluetooth con nome da telecamera";
                finding.subtitle = device.name + " · " + RadioRules.nearness(device.rssi);
                finding.what = "Qui vicino c'è un apparecchio Bluetooth il cui nome è tipico "
                    + "di telecamere o registratori. Il Bluetooth arriva a pochi metri.";
                finding.advice = "Spostati e guarda dove il segnale aumenta, poi fai il "
                    + "controllo a vista. Se trovi l'apparecchio: " + ADVICE_PLACE + " "
                    + ADVICE_MINE;
                finding.details.add(device.nameReason);
                finding.details.add("Segnale: " + device.rssi + " dBm");
                finding.details.add("Indirizzo Bluetooth: " + device.address);
                findings.add(finding);
            }
        }
    }

    private void addTracker(Input input, RadioRules.BleDevice device) {
        RadioRules.Sighting sighting = null;
        if (input.trackerLog != null) {
            sighting = input.trackerLog.get(device.address);
        }
        boolean following = RadioRules.TrackerLog.isFollowing(sighting);
        boolean lingering = RadioRules.TrackerLog.isLingering(sighting);
        Finding finding = new Finding();
        finding.source = Source.BLUETOOTH;
        finding.key = "ble:" + device.address;
        finding.subtitle = device.tracker.type + " · " + RadioRules.nearness(device.rssi);
        finding.details.add("Tipo: " + device.tracker.type);
        finding.details.add("Stato: " + RadioRules.ownerText(device.tracker.state));
        finding.details.add("Segnale: " + device.rssi + " dBm, "
            + RadioRules.nearness(device.rssi) + " (stima indicativa)");
        finding.details.add("Indirizzo Bluetooth: " + device.address);
        if (sighting != null) {
            long minutes = (sighting.lastSeen - sighting.firstSeen) / 60000L;
            finding.details.add("Visto in " + sighting.places.size() + " luoghi diversi, "
                + "nell'arco di " + minutes + " minuti");
        }
        if (following && device.tracker.state == RadioRules.OwnerState.NEAR_OWNER) {
            finding.level = Level.WARN;
            finding.title = "Un tracker si sposta insieme a te";
            finding.what = "Lo stesso tracker è stato visto vicino a te in luoghi diversi, "
                + "e dichiara di avere il proprietario accanto. Di solito è di una persona "
                + "che viaggia con te.";
            finding.advice = "Se sei in compagnia è normale: tocca «È mio». Se invece sei "
                + "da solo, controlla borse, tasche e auto, e se temi che qualcuno ti segua "
                + "chiama il 112.";
        } else if (following) {
            finding.level = Level.ALERT;
            finding.title = "Un tracker ti sta seguendo";
            finding.what = "Lo stesso tracker è stato visto vicino a te in luoghi diversi. "
                + "Qualcuno potrebbe usarlo per sapere dove vai.";
            finding.advice = "Cercalo in borse, tasche, giacche e nell'auto. Se temi che "
                + "qualcuno ti stia seguendo, chiama il 112 prima di toglierlo o spegnerlo: "
                + "chi lo ha messo può accorgersi che lo hai trovato, e il tracker serve "
                + "come prova. Non tornare a casa con il tracker addosso. " + ADVICE_MINE;
        } else if (device.tracker.state == RadioRules.OwnerState.SEPARATED) {
            finding.level = Level.WARN;
            finding.title = "Tracker lontano dal suo proprietario";
            if (lingering) {
                finding.title = "Un tracker senza proprietario resta vicino a te";
            }
            finding.what = "Qui vicino c'è un tracker che non ha accanto il telefono del "
                + "proprietario. Può essere un oggetto dimenticato da qualcuno, oppure "
                + "essere stato messo apposta tra le tue cose.";
            finding.advice = "Spostati in un altro posto e rifai il controllo: se lo ritrovo "
                + "anche lì, ti avviso che ti sta seguendo. Intanto guarda in borse, tasche "
                + "e auto. " + ADVICE_MINE;
            // Un tracker smarrito appena incrociato non merita una notifica: solo se resta
            finding.notify = lingering;
        } else {
            finding.level = Level.CLEAR;
            finding.title = "Tracker nei paraggi";
            finding.what = "Un tracker con il proprietario vicino, o che non dichiara il "
                + "suo stato. Di solito è di una persona che ti sta accanto.";
            finding.advice = "Nessuna azione richiesta. Se lo rivedo in un altro luogo ti "
                + "avviso.";
        }
        findings.add(finding);
    }

    // ---------------------------------------------------------------- esito

    private void sortFindings() {
        List<Finding> active = new ArrayList<Finding>();
        List<Finding> warn = new ArrayList<Finding>();
        List<Finding> rest = new ArrayList<Finding>();
        for (Finding finding : findings) {
            if (finding.isActive() && finding.level == Level.ALERT) {
                active.add(finding);
            } else if (finding.isActive()) {
                warn.add(finding);
            } else {
                rest.add(finding);
            }
        }
        findings.clear();
        findings.addAll(active);
        findings.addAll(warn);
        findings.addAll(rest);
    }

    private void decide(Input input) {
        int alerts = 0;
        int warnings = 0;
        for (Finding finding : findings) {
            if (finding.isActive() && finding.level == Level.ALERT) {
                alerts = alerts + 1;
            } else if (finding.isActive()) {
                warnings = warnings + 1;
            }
        }
        boolean isolated = false;
        if (input.scan != null) {
            if (input.scan.cancelled) {
                gaps.add("Il controllo della rete è stato interrotto prima della fine.");
            }
            if (input.scan.isIsolationLikely()) {
                isolated = true;
                gaps.add("Questa rete nasconde i dispositivi gli uni agli altri: non posso "
                    + "vedere che cosa c'è collegato.");
            }
            if (input.scan.partial) {
                gaps.add("La rete è molto grande: ho controllato solo la parte vicina al "
                    + "tuo telefono (" + input.scan.scannedHosts + " indirizzi).");
            }
            if (!input.scan.macAvailable) {
                gaps.add("Il telefono non lascia leggere gli indirizzi fisici dei "
                    + "dispositivi: quelli del tutto silenziosi possono sfuggire.");
            }
        }
        String counted = countText();
        if (alerts > 0) {
            level = Level.ALERT;
            headline = "Attenzione: trovato qualcosa di sospetto";
            summary = firstActiveTitle() + ". Tocca la voce qui sotto per sapere cosa fare.";
        } else if (warnings > 0) {
            level = Level.WARN;
            if (warnings == 1) {
                headline = "C'è una cosa da verificare";
            } else {
                headline = "Ci sono " + warnings + " cose da verificare";
            }
            summary = "Non è detto che siano pericolose: tocca ogni voce per capire che "
                + "cos'è e che cosa fare.";
        } else if (input.scan == null || isolated || input.scan.cancelled) {
            level = Level.INCOMPLETE;
            headline = "Controllo incompleto";
            summary = "Non ho trovato sospetti, ma non ho potuto controllare tutto. "
                + counted + " Fai anche il controllo a vista.";
        } else {
            level = Level.CLEAR;
            headline = "Nessun sospetto trovato";
            summary = counted + " Non significa che il posto sia sicuro: ciò che è spento, "
                + "nascosto bene o su un'altra rete non si vede.";
        }
        if (unknownCount > 0 && level != Level.ALERT) {
            if (unknownCount == 1) {
                summary = summary + " Un dispositivo non è stato identificato.";
            } else {
                summary = summary + " " + unknownCount
                    + " dispositivi non sono stati identificati.";
            }
        }
    }

    private String countText() {
        return "Ho controllato " + deviceCount + " dispositivi in rete, " + networkCount
            + " reti Wi-Fi e " + bluetoothCount + " dispositivi Bluetooth.";
    }

    private String firstActiveTitle() {
        for (Finding finding : findings) {
            if (finding.isActive()) {
                return finding.title;
            }
        }
        return "";
    }

    /** Titolo della prima voce che merita una notifica, oppure null se non ce ne sono. */
    public String alertTitle() {
        for (Finding finding : findings) {
            if (finding.isNotifiable()) {
                return finding.title;
            }
        }
        return null;
    }

    /** Numero di voci che meritano una notifica. */
    public int notifiableCount() {
        int count = 0;
        for (Finding finding : findings) {
            if (finding.isNotifiable()) {
                count = count + 1;
            }
        }
        return count;
    }

    /** Numero di voci da segnalare. */
    public int activeCount() {
        int count = 0;
        for (Finding finding : findings) {
            if (finding.isActive()) {
                count = count + 1;
            }
        }
        return count;
    }

    /** Impronta delle voci da notificare: se non cambia, l'avviso non va ripetuto. */
    public String signature() {
        TreeSet<String> keys = new TreeSet<String>();
        for (Finding finding : findings) {
            if (finding.isNotifiable()) {
                keys.add(finding.level.name() + ":" + finding.key);
            }
        }
        return join(keys);
    }

    private static String join(Iterable<String> items) {
        StringBuilder out = new StringBuilder();
        for (String item : items) {
            if (out.length() > 0) {
                out.append(", ");
            }
            out.append(item);
        }
        return out.toString();
    }

    /** Elenco non modificabile dei limiti, per la schermata e per i collaudi. */
    public static List<String> limits() {
        List<String> all = new ArrayList<String>();
        Collections.addAll(all, LIMITS);
        return Collections.unmodifiableList(all);
    }
}
