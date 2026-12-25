package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Mette insieme rete, Wi-Fi e Bluetooth in un unico esito, scritto in parole semplici.
 * Nessuna classe Android: tutto si collauda su un PC.
 * Regola fissa: l'esito migliore possibile è "nessun sospetto trovato", mai "sei al sicuro".
 */
public class Verdict {

    /** Un apparecchio Bluetooth solo classico, come lo numera Android. */
    private static final int CLASSIC = RadioRules.CLASSIC;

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
        /** Quelle fra le righe dei dettagli che dicono il perché, e non una misura. */
        public final List<String> clues = new ArrayList<String>();
        /** Disegno da mostrare. */
        public Symbol symbol = Symbol.UNKNOWN;
        /** Vero se il tipo è solo un'ipotesi: il disegno porta un punto interrogativo. */
        public boolean guess = false;
        /** Come chiamarlo nella grafica semplice: "Telecamera Hikvision", "TV salotto". */
        public String name = "";
        /** Che cos'è, in due parole: "Telecamera", "Forse un telefono". */
        public String type = "";
        /** Dati per la grafica tecnica, in una o due righe. */
        public String technical = "";
        /** Che cosa fare, un passo alla volta. */
        public List<Advice.Step> steps = new ArrayList<Advice.Step>();
        /** Dispositivo di rete a cui si riferisce, oppure null. */
        public NetworkScanner.Device device = null;
        /** Segnale da seguire per trovarlo ("wifi:..." o "ble:..."), vuoto se non ce n'è uno. */
        public String signal = "";
        /** Vero per un tracker: gli altri Bluetooth stanno in un'altra sezione. */
        public boolean tracker = false;
        /** Per un tracker che si è spostato con la persona: metri dal primo posto, se no 0. */
        public double travelled = 0;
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

        private void explain(String clue) {
            details.add(clue);
            clues.add(clue);
        }
    }

    /** Porte che il router lascia aperte verso uno stesso indirizzo della rete. */
    public static class Exposure {
        public final String address;
        /**
         * Chi ha adesso quell'indirizzo: il router non sa altro, e un'apertura può restare anche
         * dopo che l'apparecchio se n'è andato. Se lì non si è visto nessuno ha solo un nome.
         */
        public final Finding owner;
        public final List<Gateway.Opening> openings = new ArrayList<Gateway.Opening>();
        /** La segnalazione, oppure null se basta l'elenco. */
        public Finding risk = null;

        Exposure(String address, Finding owner) {
            this.address = address;
            this.owner = owner;
        }
    }

    /** Tutto ciò che serve per costruire l'esito. I campi null indicano controlli non fatti. */
    public static class Input {
        public String networkName = "";
        public String networkKey = "";
        /** Protezione della rete a cui si è collegati, oppure null se non è nota. */
        public String connectedCapabilities = null;
        public NetworkScanner.Result scan = null;
        /** Porte aperte verso Internet, secondo il router. */
        public Gateway.Report gateway = null;
        public List<RadioRules.WifiNet> networks = null;
        public List<RadioRules.BleDevice> bluetooth = null;
        public RadioRules.TrackerLog trackerLog = null;
        /** I beacon visti per identità, in un registro loro; null se non c'è. */
        public RadioRules.TrackerLog beaconLog = null;
        /** Censimento, per i nomi dati dall'utente; null se non c'è. */
        public Census census = null;
        public Set<String> trusted = new HashSet<String>();
        /** Falso se Android non dice il nome della rete: allora non la confronto con altre. */
        public boolean named = true;
        /** I DNS IPv4 che la rete dà adesso, separati da virgole; vuoto se non li so. */
        public String dns = "";
        /** Quanto si sono spostati i tracker con il telefono, per chiave «ble:…». */
        public Map<String, Trail.Travel> travels = new HashMap<String, Trail.Travel>();
        /** Lingua in cui scrivere l'esito. */
        public Lang lang = Lang.IT;
    }

    private static String advicePlace(Lang lang) {
        return lang.pick("Non smontarlo e non manometterlo. Fotografalo così com'è e annota "
            + "dove si trova. Se sei in un alloggio, chiedi spiegazioni a chi ti ospita o alla "
            + "piattaforma di prenotazione. Se pensi di essere ripreso o ascoltato di nascosto, "
            + "chiama il 112.",
            "Do not take it apart or tamper with it. Photograph it as it is and note where it "
            + "is. If you are in a rented place, ask your host or the booking platform for an "
            + "explanation. If you think you are being secretly filmed or listened to, call "
            + "the emergency number (112 in Europe).");
    }

    private static String adviceMine(Lang lang) {
        return lang.pick("Se invece è un apparecchio tuo o che conosci, tocca «È mio»: non "
            + "verrà più segnalato.",
            "If instead it is a device of yours or one you know, tap “It's mine”: it will "
            + "not be reported again.");
    }

    private static String adviceKnown(Lang lang) {
        return lang.pick("Se invece sai che cos'è, tocca «Lo conosco» e dagli un nome: non "
            + "verrà più segnalato.",
            "If instead you know what it is, tap “I know it” and give it a name: it will "
            + "not be reported again.");
    }

    /** Lingua in cui è scritto questo esito. */
    private Lang lang = Lang.IT;

    public Level level = Level.INCOMPLETE;
    public String headline = "";
    public String summary = "";
    /** Come summary, ma in una frase: per la grafica semplice. */
    public String brief = "";
    /** Tutte le voci: prima quelle da guardare, poi il resto. */
    public final List<Finding> findings = new ArrayList<Finding>();
    /** Chi è raggiungibile da Internet secondo il router; prima chi merita un avviso. */
    public final List<Exposure> exposures = new ArrayList<Exposure>();
    /** Controlli che non è stato possibile fare, in parole semplici. */
    public final List<String> gaps = new ArrayList<String>();
    public int deviceCount = 0;
    public int unknownCount = 0;
    public int networkCount = 0;
    public int bluetoothCount = 0;

    /** Costruisce l'esito a partire dai controlli fatti. */
    public static Verdict build(Input input) {
        Verdict verdict = new Verdict();
        Lang lang = input.lang;
        if (lang == null) {
            lang = Lang.IT;
        }
        verdict.lang = lang;
        if (input.scan != null) {
            verdict.addDevices(input);
            verdict.addNetworkRisks(input);
        } else {
            verdict.gaps.add(lang.pick("I dispositivi in rete non sono stati controllati: serve "
                + "essere collegati a un Wi-Fi.",
                "The devices on the network were not checked: you need to be connected to a "
                + "Wi-Fi."));
        }
        if (input.networks != null) {
            verdict.addWifi(input);
        } else {
            verdict.gaps.add(lang.pick("Le reti Wi-Fi nei paraggi non sono state controllate.",
                "The Wi-Fi networks nearby were not checked."));
        }
        if (input.bluetooth != null) {
            verdict.addBluetooth(input);
        } else {
            verdict.gaps.add(lang.pick("Il Bluetooth non è stato controllato: tracker non "
                + "cercati.", "Bluetooth was not checked: trackers not searched for."));
        }
        for (Finding finding : verdict.findings) {
            finding.trusted = finding.trusted || input.trusted.contains(finding.key);
        }
        verdict.sortFindings();
        verdict.decide(input);
        return verdict;
    }

    // ---------------------------------------------------------------- dispositivi

    /** Chiave di un dispositivo: quella del censimento, oppure il MAC, oppure rete e indirizzo. */
    public static String deviceKey(String networkKey, NetworkScanner.Device device) {
        if (!device.key.isEmpty()) {
            return device.key;
        }
        if (RadioRules.isMac(device.mac)) {
            return "mac:" + device.mac;
        }
        return "dev:" + networkKey + "|" + device.ip;
    }

    private void addDevices(Input input) {
        for (NetworkScanner.Device device : input.scan.devices) {
            deviceCount = deviceCount + 1;
            String key = deviceKey(input.networkKey, device);
            Census.Known known = null;
            if (input.census != null) {
                known = input.census.knownFor(key);
            }
            Finding finding = describe(device, key, known, lang);
            if (!finding.identified) {
                unknownCount = unknownCount + 1;
            }
            findings.add(finding);
        }
    }

    /** Scheda di un dispositivo: la stessa per chi è in rete adesso e per chi c'era prima. */
    public static Finding describe(NetworkScanner.Device device, String key, Census.Known known,
                                   Lang lang) {
        Finding finding = new Finding();
        finding.source = Source.DEVICE;
        finding.key = key;
        finding.device = device;
        finding.trusted = known != null;
        finding.title = device.getTitle(lang);
        finding.subtitle = deviceSubtitle(device, lang);
        finding.details.addAll(device.getEvidence());
        addTechnicalDetails(finding, device, lang);
        NetworkScanner.Kind kind = device.getKind();
        NetworkScanner.Level deviceLevel = device.getLevel();
        if (deviceLevel == NetworkScanner.Level.ALERT) {
            finding.level = Level.ALERT;
        } else if (deviceLevel == NetworkScanner.Level.WARN) {
            finding.level = Level.WARN;
        }
        describeDevice(finding, kind, deviceLevel, lang);
        finding.identified = kind != NetworkScanner.Kind.UNKNOWN;
        finding.steps = Advice.forDevice(device, lang);
        finding.technical = technicalLine(device, lang);
        finding.symbol = device.getSymbol();
        finding.guess = device.isGuess();
        finding.type = finding.symbol.label(lang);
        if (finding.guess) {
            finding.type = finding.symbol.maybe(lang);
        }
        finding.name = deviceName(device, finding.type, lang);
        if (known != null) {
            finding.guess = false;
            finding.symbol = known.symbol;
            if (known.symbol != Symbol.UNKNOWN) {
                finding.type = known.symbol.label(lang);
            }
            if (!known.name.isEmpty()) {
                finding.name = known.name;
            }
        }
        return finding;
    }

    /** Nome comprensibile: quello dichiarato, oppure tipo e marca. */
    private static String deviceName(NetworkScanner.Device device, String type, Lang lang) {
        if (!device.getName().isEmpty()) {
            return device.getName();
        }
        if (device.vendor.isEmpty()) {
            return type;
        }
        // Su una telecamera la marca del chip ("AltoBeam") confonde: conta solo chi fa telecamere
        boolean chipOnly = device.getKind() == NetworkScanner.Kind.CAMERA
            && device.vendorSymbol != Symbol.CAMERA;
        if (chipOnly) {
            return type;
        }
        if (device.isGuess() || device.getSymbol() == Symbol.UNKNOWN) {
            return lang.pick("Dispositivo " + device.vendor, device.vendor + " device");
        }
        return lang.pick(type + " " + device.vendor, device.vendor + " " + lower(type));
    }

    /** "Camera" dopo una marca diventa "camera"; le sigle come "TV" restano. */
    private static String lower(String type) {
        if (type.length() > 1 && Character.isLowerCase(type.charAt(1))) {
            return type.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + type.substring(1);
        }
        return type;
    }

    private static String technicalLine(NetworkScanner.Device device, Lang lang) {
        StringBuilder line = new StringBuilder(device.ip);
        if (!device.mac.isEmpty()) {
            line.append('\n').append(device.mac);
        }
        line.append('\n');
        if (RadioRules.isRandomMac(device.mac)) {
            line.append(lang.pick("MAC casuale", "random MAC"));
        } else if (device.vendor.isEmpty()) {
            line.append(lang.pick("produttore ignoto", "unknown maker"));
        } else {
            line.append(device.vendor);
        }
        List<Integer> ports = device.getOpenPorts();
        if (ports.isEmpty()) {
            line.append(lang.pick(" · nessuna porta aperta", " · no open ports"));
        } else {
            line.append(lang.pick(" · porte ", " · ports ")).append(portList(ports));
        }
        return line.toString();
    }

    private static String portList(List<Integer> ports) {
        return ports.toString().replace("[", "").replace("]", "");
    }

    private static String deviceSubtitle(NetworkScanner.Device device, Lang lang) {
        String name = device.getName();
        if (name.isEmpty()) {
            return lang.pick("Indirizzo ", "Address ") + device.ip;
        }
        return name + " · " + device.ip;
    }

    private static void addTechnicalDetails(Finding finding, NetworkScanner.Device device,
                                            Lang lang) {
        finding.details.add(lang.pick("Indirizzo IP: ", "IP address: ") + device.ip);
        if (!device.mac.isEmpty()) {
            finding.details.add(lang.pick("Indirizzo MAC: ", "MAC address: ") + device.mac);
        }
        if (!device.vendor.isEmpty()) {
            finding.details.add(lang.pick("Produttore: ", "Maker: ") + device.vendor);
        }
        List<Integer> ports = device.getOpenPorts();
        if (!ports.isEmpty()) {
            finding.details.add(lang.pick("Porte aperte: ", "Open ports: ") + portList(ports));
        }
        if (device.getKind() == NetworkScanner.Kind.CAMERA) {
            finding.details.add(lang.pick("Punteggio telecamera: " + device.getCameraScore()
                + " su 100 (da " + NetworkScanner.CAMERA_LIKELY + " è probabile, da "
                + NetworkScanner.CAMERA_POSSIBLE + " è da verificare)",
                "Camera score: " + device.getCameraScore() + " out of 100 (from "
                + NetworkScanner.CAMERA_LIKELY + " it is likely, from "
                + NetworkScanner.CAMERA_POSSIBLE + " it needs checking)"));
        }
    }

    private static void describeDevice(Finding finding, NetworkScanner.Kind kind,
                                       NetworkScanner.Level deviceLevel, Lang lang) {
        String place = advicePlace(lang);
        String known = adviceKnown(lang);
        if (kind == NetworkScanner.Kind.CAMERA) {
            if (deviceLevel == NetworkScanner.Level.ALERT) {
                finding.what = lang.pick("In questa rete c'è un apparecchio che si comporta "
                    + "come una telecamera o un videoregistratore.",
                    "On this network there is a device that behaves like a camera or a video "
                    + "recorder.");
                finding.advice = lang.pick("Cercalo nella stanza seguendo la guida al controllo "
                    + "a vista. ", "Look for it in the room following the visual check guide. ")
                    + place + " " + known;
            } else {
                finding.what = lang.pick("Alcuni indizi fanno pensare a una telecamera, ma non "
                    + "bastano per esserne certi.",
                    "Some clues point to a camera, but they are not enough to be sure.");
                finding.advice = lang.pick("Fai il controllo a vista della stanza con la guida. "
                    + "Se trovi qualcosa: ",
                    "Do a visual check of the room with the guide. If you find something: ")
                    + place + " " + known;
            }
        } else if (kind == NetworkScanner.Kind.MICROPHONE) {
            finding.what = lang.pick("Altoparlanti intelligenti, assistenti vocali, smart TV e "
                + "baby monitor possono avere un microfono, a volte anche una telecamera.",
                "Smart speakers, voice assistants, smart TVs and baby monitors may have a "
                + "microphone, sometimes a camera too.");
            finding.advice = lang.pick("Se non è tuo e non ti è stato detto che c'era, puoi "
                + "staccarne la spina finché resti lì, oppure chiedere a chi ti ospita. ",
                "If it is not yours and nobody told you it was there, you can unplug it while "
                + "you stay there, or ask your host. ") + known;
        } else if (kind == NetworkScanner.Kind.SMART) {
            finding.what = lang.pick("È un apparecchio per la casa smart. Dall'esterno non si "
                + "capisce se è una semplice presa o lampadina oppure qualcosa con telecamera o "
                + "microfono.",
                "It is a smart home device. From the outside there is no telling whether it "
                + "is a simple plug or light bulb, or something with a camera or a microphone.");
            finding.advice = lang.pick("Cerca nella stanza di che cosa si tratta. Se non lo "
                + "trovi o non ti convince, chiedi a chi ti ospita. ",
                "Look around the room for what it is. If you cannot find it or it does not "
                + "convince you, ask your host. ") + known;
        } else if (kind == NetworkScanner.Kind.REMOTE) {
            finding.what = lang.pick("Questo apparecchio accetta di essere comandato da "
                + "lontano. Può essere un computer, ma anche un apparecchio economico poco "
                + "protetto.",
                "This device accepts being controlled remotely. It may be a computer, but "
                + "also a cheap, poorly protected device.");
            finding.advice = lang.pick("Se la rete non è tua, evita di usarla per cose "
                + "delicate. ", "If the network is not yours, avoid using it for sensitive "
                + "things. ") + known;
        } else if (kind == NetworkScanner.Kind.ROUTER) {
            finding.what = lang.pick("È l'apparecchio che distribuisce la rete.",
                "It is the device that provides the network.");
        } else if (kind == NetworkScanner.Kind.ORDINARY) {
            finding.what = lang.pick("Apparecchio comune, riconosciuto da ciò che dichiara in "
                + "rete. È lui stesso a dirlo: se non sai di chi è, chiedi.",
                "An ordinary device, recognised by what it declares on the network. It says "
                + "so itself: if you do not know whose it is, ask.");
        } else {
            finding.what = lang.pick("Non ha dichiarato nulla che permetta di capire che "
                + "cos'è. Non identificato non vuol dire innocuo.",
                "It declared nothing that tells what it is. Unidentified does not mean "
                + "harmless.");
            finding.advice = lang.pick("Di solito sono telefoni, computer o tablet di altre "
                + "persone. Se il numero ti sembra strano per il posto in cui sei, fai il "
                + "controllo a vista. ",
                "They are usually other people's phones, computers or tablets. If the number "
                + "seems odd for the place you are in, do the visual check. ") + known;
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
            finding.title = lang.pick("Possibile intercettazione del traffico",
                "Possible traffic interception");
            sketch(finding, Symbol.INTERCEPTION,
                lang.pick("Traffico intercettato?", "Traffic intercepted?"),
                Advice.forNetwork(lang));
            finding.subtitle = lang.pick("Più indirizzi si presentano come il router",
                "Several addresses present themselves as the router");
            finding.what = lang.pick("Un apparecchio della rete sembra farsi passare per il "
                + "router. È la tecnica usata per leggere il traffico degli altri. Può anche "
                + "essere un semplice ripetitore Wi-Fi.",
                "A device on the network seems to pass itself off as the router. That is the "
                + "technique used to read other people's traffic. It may also be a plain "
                + "Wi-Fi extender.");
            finding.advice = lang.pick("Finché non è chiarito, su questa rete evita banca, "
                + "acquisti e password: usa i dati mobili oppure una VPN. Se la rete è tua e "
                + "hai un ripetitore, tocca «È normale».",
                "Until this is cleared up, avoid banking, shopping and passwords on this "
                + "network: use mobile data or a VPN. If the network is yours and you have an "
                + "extender, tap “It's normal”.");
            finding.details.add(lang.pick("MAC del router: ", "Router MAC: ") + scan.gatewayMac);
            finding.details.add(lang.pick("Stesso MAC dichiarato da: ",
                "Same MAC declared by: ") + join(scan.gatewayMacSharedBy));
            findings.add(finding);
        }
        addChangedNetwork(input);
        if (input.connectedCapabilities != null) {
            int rank = RadioRules.securityRank(input.connectedCapabilities);
            if (rank <= 1) {
                Finding finding = new Finding();
                finding.source = Source.NETWORK;
                finding.level = Level.WARN;
                finding.key = "risk:open|" + input.networkKey;
                finding.title = lang.pick("Rete Wi-Fi senza protezione",
                    "Unprotected Wi-Fi network");
                sketch(finding, Symbol.WIFI_OPEN, input.networkName, Advice.forNetwork(lang));
                finding.subtitle = input.networkName;
                finding.what = lang.pick("Questa rete non è cifrata, o lo è in modo ormai "
                    + "inutile. Chi è nei paraggi può leggere ciò che non viaggia già "
                    + "protetto.",
                    "This network is not encrypted, or only in a way that is now useless. "
                    + "Anyone nearby can read whatever does not travel already protected.");
                finding.advice = lang.pick("Evita operazioni delicate oppure usa una VPN o i "
                    + "dati mobili. Se la conosci e ti va bene così, tocca «È normale».",
                    "Avoid sensitive operations, or use a VPN or mobile data. If you know it "
                    + "and are fine with it, tap “It's normal”.");
                finding.details.add(lang.pick("Protezione: ", "Security: ")
                    + RadioRules.security(input.connectedCapabilities, lang));
                findings.add(finding);
            }
        }
        if (input.gateway != null) {
            addExposures(input);
        }
    }

    /** Abbina ogni apertura dichiarata dal router a chi ha adesso quell'indirizzo. */
    /**
     * La stessa rete di prima con un router diverso, o con DNS diversi: può essere un router
     * finto con il nome di quello vero, o qualcuno che ha cambiato il router per leggere il
     * traffico. Più spesso è un router nuovo o un altro posto con una rete dallo stesso nome:
     * resta «da verificare», e «È normale» la tace per quel router o per quei DNS.
     */
    private void addChangedNetwork(Input input) {
        NetworkScanner.Result scan = input.scan;
        if (input.census == null || !input.named) {
            return;
        }
        List<String> routers = input.census.otherRouters(input.networkName, scan.gatewayIp,
            scan.gatewayMac);
        if (!routers.isEmpty()) {
            Finding finding = changedNetwork(input, "risk:router|" + input.networkName + "|"
                + scan.gatewayIp + "|" + scan.gatewayMac);
            finding.subtitle = lang.pick("Il router non è quello delle altre volte",
                "The router is not the one from the other times");
            finding.what = lang.pick("La rete ha lo stesso nome e lo stesso indirizzo delle "
                + "altre volte, ma risponde un router diverso. Può essere un router nuovo, un "
                + "altro posto con una rete dallo stesso nome, oppure un router finto messo al "
                + "posto di quello vero.",
                "The network has the same name and address as the other times, but a different "
                + "router answers. It may be a new router, another place with a network of the "
                + "same name, or a fake router put in place of the real one.");
            finding.explain(lang.pick("MAC del router adesso: ", "Router MAC now: ")
                + scan.gatewayMac);
            finding.explain(lang.pick("Le altre volte: ", "Other times: ") + join(routers));
            findings.add(finding);
        }
        Census.Net net = input.census.find(input.networkName, scan.gatewayIp, scan.gatewayMac);
        if (net != null && !net.dns.isEmpty() && !input.dns.isEmpty()
                && !net.dns.equals(input.dns)) {
            Finding finding = changedNetwork(input, "risk:dns|" + input.networkName + "|"
                + scan.gatewayIp + "|" + input.dns);
            finding.subtitle = lang.pick("I DNS non sono quelli delle altre volte",
                "The DNS servers are not the ones from the other times");
            finding.what = lang.pick("I DNS traducono i nomi dei siti in indirizzi. Questa rete "
                + "adesso ne dà di diversi dalle altre volte: chi controlla i DNS può mandarti "
                + "su siti falsi. Spesso è solo il gestore o il router che li ha cambiati.",
                "DNS servers turn site names into addresses. This network now gives different "
                + "ones from the other times: whoever controls DNS can send you to fake sites. "
                + "Often it is just the provider or the router that changed them.");
            finding.explain(lang.pick("DNS adesso: ", "DNS now: ") + input.dns);
            finding.explain(lang.pick("Le altre volte: ", "Other times: ") + net.dns);
            findings.add(finding);
        }
    }

    private Finding changedNetwork(Input input, String key) {
        Finding finding = new Finding();
        finding.source = Source.NETWORK;
        finding.level = Level.WARN;
        finding.key = key;
        finding.title = lang.pick("La rete è cambiata", "The network has changed");
        sketch(finding, Symbol.INTERCEPTION, input.networkName, Advice.forNetwork(lang));
        finding.advice = lang.pick("Finché non è chiarito, su questa rete evita banca, acquisti "
            + "e password: usa i dati mobili oppure una VPN. Se la rete è tua e l'hai cambiata "
            + "tu, o sei in un altro posto con una rete dallo stesso nome, tocca «È normale».",
            "Until this is cleared up, avoid banking, shopping and passwords on this network: "
            + "use mobile data or a VPN. If the network is yours and you changed it, or you are "
            + "in another place with a network of the same name, tap “It's normal”.");
        return finding;
    }

    private void addExposures(Input input) {
        Map<String, Exposure> byAddress = new LinkedHashMap<String, Exposure>();
        for (Gateway.Opening opening : input.gateway.openings) {
            Exposure exposure = byAddress.get(opening.address);
            if (exposure == null) {
                exposure = new Exposure(opening.address, ownerOf(opening.address, input));
                byAddress.put(opening.address, exposure);
            }
            exposure.openings.add(opening);
        }
        for (Exposure exposure : byAddress.values()) {
            // Se il router sta dietro un'altra rete, da Internet di solito non ci si arriva
            if (input.gateway.reach != Gateway.Reach.BEHIND && isRisky(exposure)) {
                exposure.risk = describeRisk(exposure, input);
                findings.add(exposure.risk);
                exposures.add(exposure);
            }
        }
        for (Exposure exposure : byAddress.values()) {
            if (exposure.risk == null) {
                exposures.add(exposure);
            }
        }
    }

    /** Scheda di chi ha quell'indirizzo, o una con il solo nome se lì non si è visto nessuno. */
    private Finding ownerOf(String address, Input input) {
        for (Finding finding : findings) {
            if (finding.device != null && finding.device.ip.equals(address)) {
                return finding;
            }
        }
        Finding other = new Finding();
        if (isPhone(address, input)) {
            other.symbol = Symbol.PHONE;
            other.name = lang.pick("Questo telefono", "This phone");
            other.trusted = true;
        } else {
            other.name = lang.pick("Apparecchio non visto in questo controllo",
                "Device not seen in this check");
            other.identified = false;
        }
        other.type = other.symbol.label(lang);
        return other;
    }

    /** Il telefono non compare fra i dispositivi trovati: lo si riconosce dall'indirizzo. */
    private static boolean isPhone(String address, Input input) {
        return address.equals(input.scan.localIp);
    }

    /**
     * Un'apertura merita un avviso in due casi. Per chi c'è dietro: ciò che riprende, ascolta o
     * custodisce file, e ciò di cui non so dire che cosa sia. Oppure per la porta: un video,
     * un'amministrazione o un comando a distanza sono un rischio su qualunque apparecchio. Le
     * altre le aprono da sole le console, le chiamate e gli scambi di file: un avviso per ognuna
     * insegnerebbe a non leggerli più, quindi restano solo nell'elenco.
     */
    private static boolean isRisky(Exposure exposure) {
        boolean sensitive = isSensitive(exposure.owner);
        for (Gateway.Opening opening : exposure.openings) {
            if (opening.enabled && (sensitive || opening.isSensitive())) {
                return true;
            }
        }
        return false;
    }

    /** Conta ciò che si è capito in rete, e anche ciò che ha detto l'utente: basta uno dei due. */
    private static boolean isSensitive(Finding owner) {
        if (owner.device == null) {
            return false;
        }
        NetworkScanner.Kind kind = owner.device.getKind();
        Symbol symbol = owner.symbol;
        boolean senses = kind == NetworkScanner.Kind.CAMERA || symbol.isCamera()
            || kind == NetworkScanner.Kind.MICROPHONE || symbol == Symbol.SPEAKER
            || symbol == Symbol.TV || symbol == Symbol.BABY_MONITOR;
        boolean mystery = kind == NetworkScanner.Kind.SMART || symbol == Symbol.UNKNOWN
            || (!owner.identified && !owner.trusted);
        return senses || mystery || symbol == Symbol.STORAGE;
    }

    /** Vale anche per un apparecchio noto: può essere la propria telecamera, aperta a tutti. */
    private Finding describeRisk(Exposure exposure, Input input) {
        Finding owner = exposure.owner;
        String place = owner.key;
        if (place.isEmpty()) {
            place = "dev:" + input.networkKey + "|" + exposure.address;
        }
        Finding finding = new Finding();
        finding.source = Source.NETWORK;
        finding.level = Level.WARN;
        // Con le porte nella chiave, «È normale» non vale più se se ne apre un'altra
        finding.key = "risk:exposed|" + place + "|" + Gateway.signature(exposure.openings);
        List<Advice.Step> steps = Advice.forExposed(owner.trusted, owner.symbol.isCamera(), lang);
        if (isPhone(exposure.address, input)) {
            // Cambiare la password di un telefono non chiude nulla
            steps = Advice.forExposedPhone(lang);
        }
        sketch(finding, owner.symbol, owner.name + lang.pick(": raggiungibile da Internet",
            ": reachable from the Internet"), steps);
        finding.title = finding.name;
        finding.type = owner.type;
        finding.guess = owner.guess;
        finding.identified = owner.identified;
        finding.what = (riskText(exposure, input) + " "
            + Gateway.caveat(input.gateway.reach, lang)).trim();
        for (Gateway.Opening opening : exposure.openings) {
            finding.details.add(opening.describe(lang));
        }
        finding.details.add(lang.pick("Indirizzo IP: ", "IP address: ") + exposure.address);
        finding.technical = exposure.address + " · " + Gateway.ports(exposure.openings, lang);
        finding.notify = isNews(exposure);
        return finding;
    }

    /**
     * Un telefono non riconosciuto apre porte nuove a ogni chiamata, e dove non si vede nessuno di
     * solito è rimasta solo l'apertura: nell'app si leggono, ma non meritano una notifica.
     */
    private static boolean isNews(Exposure exposure) {
        Finding owner = exposure.owner;
        if (owner.device == null) {
            return false;
        }
        boolean hunch = owner.guess && !owner.identified;
        for (Gateway.Opening opening : exposure.openings) {
            hunch = hunch && !(opening.enabled && opening.isSensitive());
        }
        return !hunch;
    }

    private String riskText(Exposure exposure, Input input) {
        String ports = Gateway.ports(exposure.openings, lang);
        if (isPhone(exposure.address, input)) {
            return lang.pick("Il router lascia passare chi arriva da Internet verso questo "
                + "telefono (" + ports + "). Di solito è un'app a chiederlo: controlla quale.",
                "The router lets connections from the Internet through to this phone (" + ports
                + "). An app usually asks for it: check which one.");
        }
        if (exposure.owner.device == null) {
            return lang.pick("Il router lascia passare chi arriva da Internet verso un indirizzo "
                + "dove in questo controllo non ho visto nessuno (" + ports + "). Può dipendere da "
                + "un apparecchio che non c'è più, oppure da uno che non si fa vedere.",
                "The router lets connections from the Internet through to an address where I saw "
                + "nobody in this check (" + ports + "). It may be left over from a device that "
                + "is gone, or there is one that does not show itself.");
        }
        String text = lang.pick("Il router lascia passare chi arriva da Internet verso "
            + "l'indirizzo che adesso ha questo apparecchio (" + ports + "). È il router a dirlo: "
            + "da fuori non ho provato. Se la password è debole, o quella di fabbrica, ",
            "The router lets connections from the Internet through to the address this device has "
            + "now (" + ports + "). That is what the router says: I did not try from outside. If "
            + "the password is weak, or the factory one, ");
        if (exposure.owner.symbol.isCamera()) {
            return text + lang.pick("può guardare anche chi non dovrebbe.",
                "people who should not be watching can watch.");
        }
        return text + lang.pick("può entrare anche chi non dovrebbe.",
            "people who should not get in can.");
    }

    /** Completa la scheda con ciò che serve alla grafica semplice. */
    private void sketch(Finding finding, Symbol symbol, String name, List<Advice.Step> steps) {
        finding.symbol = symbol;
        finding.type = symbol.label(lang);
        finding.name = name;
        finding.steps = steps;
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
                finding.title = lang.pick("Rete Wi-Fi che sembra creata da una telecamera",
                    "Wi-Fi network that looks created by a camera");
                sketch(finding, Symbol.WIFI_CAMERA, wifiName(net, lang),
                    Advice.forRadioCamera(lang));
                finding.signal = "wifi:" + net.bssid;
                finding.subtitle = wifiName(net, lang) + " · "
                    + RadioRules.nearness(net.rssi, lang);
                finding.what = lang.pick("Molte telecamere creano una propria rete Wi-Fi, "
                    + "soprattutto quelle piccole e nascoste. Questa rete ne ha l'aspetto. Può "
                    + "essere anche di un vicino.",
                    "Many cameras create a Wi-Fi network of their own, especially the small, "
                    + "hidden ones. This network looks like one. It may also belong to a "
                    + "neighbour.");
                finding.advice = lang.pick("Più il segnale è forte, più è vicina: spostati e "
                    + "guarda dove aumenta, poi fai il controllo a vista. Se trovi "
                    + "l'apparecchio: ",
                    "The stronger the signal, the closer it is: move around and see where it "
                    + "grows, then do the visual check. If you find the device: ")
                    + advicePlace(lang) + " " + adviceMine(lang);
                finding.explain(net.cameraReason(lang));
                addWifiDetails(finding, net);
                findings.add(finding);
            }
            if (net.twinReason != null && sameNetworkName(net, input)) {
                Finding finding = new Finding();
                finding.source = Source.WIFI;
                finding.level = Level.WARN;
                finding.key = "twin:" + net.bssid;
                finding.title = lang.pick("Possibile rete trappola", "Possible trap network");
                sketch(finding, Symbol.WIFI_TRAP, wifiName(net, lang), Advice.forNetwork(lang));
                finding.signal = "wifi:" + net.bssid;
                finding.subtitle = wifiName(net, lang);
                finding.what = lang.pick("Nei paraggi c'è una rete con lo stesso nome di quella "
                    + "che stai usando, ma senza protezione. È un trucco usato per far "
                    + "collegare le persone alla rete sbagliata e leggerne il traffico.",
                    "Nearby there is a network with the same name as the one you are using, "
                    + "but unprotected. It is a trick used to get people to join the wrong "
                    + "network and read their traffic.");
                finding.advice = lang.pick("Controlla che il telefono sia collegato alla rete "
                    + "con la password. Nel dubbio usa i dati mobili. Se è una rete che conosci, "
                    + "tocca «È normale».",
                    "Check that the phone is connected to the network with the password. When in "
                    + "doubt, use mobile data. If it is a network you know, tap “It's "
                    + "normal”.");
                addWifiDetails(finding, net);
                findings.add(finding);
            }
        }
    }

    private static boolean sameNetworkName(RadioRules.WifiNet net, Input input) {
        return !input.networkName.isEmpty() && input.networkName.equals(net.ssid);
    }

    /**
     * La scheda di un apparecchio Bluetooth sentito adesso, anche se nessun controllo l'ha
     * visto: la stessa voce che darebbe un controllo, oppure una voce in elenco. Senza il
     * registro dei luoghi non può dire che un tracker segue: lo dirà il controllo.
     */
    public static Finding describe(RadioRules.BleDevice device, Lang lang) {
        Verdict verdict = new Verdict();
        verdict.lang = lang;
        Input input = new Input();
        input.lang = lang;
        input.bluetooth = new ArrayList<RadioRules.BleDevice>();
        input.bluetooth.add(device);
        verdict.addBluetooth(input);
        if (!verdict.findings.isEmpty()) {
            return verdict.findings.get(0);
        }
        Finding finding = new Finding();
        finding.source = Source.BLUETOOTH;
        finding.key = "ble:" + device.address;
        if (device.kind != CLASSIC) {
            finding.signal = finding.key;
        }
        finding.name = device.title(lang);
        finding.symbol = RadioRules.symbolOf(device);
        finding.type = finding.symbol.label(lang);
        finding.title = lang.pick("Apparecchio Bluetooth", "Bluetooth device");
        finding.subtitle = device.title(lang) + " · " + RadioRules.nearness(device.rssi, lang);
        finding.technical = bleLine(device, lang);
        finding.what = lang.pick("Un apparecchio Bluetooth qui vicino. Né il nome né il "
            + "produttore fanno pensare a una telecamera o a un tracker.",
            "A Bluetooth device close by. Neither its name nor its maker suggest a camera or "
            + "a tracker.");
        if (device.beacon != null) {
            finding.title = lang.pick("Beacon, non un tracker", "Beacon, not a tracker");
            finding.what = lang.pick("Un beacon: un piccolo trasmettitore fisso che ripete un "
                + "codice, perché il telefono dei clienti capisca dove si trova (negozi, musei, "
                + "uffici, alberghi). Di solito serve solo a questo: non è fatto per registrare "
                + "né per seguire chi passa. Se lo senti in posti diversi, diventa da verificare.",
                "A beacon: a small fixed transmitter that repeats a code, so that customers' "
                + "phones know where they are (shops, museums, offices, hotels). Usually that is "
                + "all it does: it is not made to record or to follow people. If you hear it in "
                + "different places, it becomes something to check.");
        } else if (device.name.isEmpty() && device.maker.isEmpty()) {
            finding.what = lang.pick("Un apparecchio Bluetooth qui vicino che non dice né il "
                + "suo nome né chi l'ha fatto: non so che cosa sia.",
                "A Bluetooth device close by that gives neither its name nor its maker: I do "
                + "not know what it is.");
        }
        finding.details.add(lang.pick("Segnale: ", "Signal: ") + device.rssi + " dBm, "
            + RadioRules.nearness(device.rssi, lang));
        if (!device.maker.isEmpty()) {
            finding.details.add(lang.pick("Produttore: ", "Maker: ") + device.maker);
        }
        finding.details.add(lang.pick("Indirizzo Bluetooth: ", "Bluetooth address: ")
            + device.address);
        return finding;
    }

    /**
     * La scheda di un apparecchio accoppiato con il telefono che adesso tace: niente segnale e
     * niente sospetti, perché l'ha scelto chi usa il telefono. Uno solo classico non si annuncia
     * mai, quindi non si può nemmeno seguire.
     */
    public static Finding describePaired(RadioRules.BleDevice device, Lang lang) {
        Finding finding = new Finding();
        finding.source = Source.BLUETOOTH;
        finding.key = "ble:" + device.address;
        if (device.kind != CLASSIC) {
            finding.signal = finding.key;
        }
        finding.name = device.title(lang);
        finding.symbol = RadioRules.symbolOf(device);
        finding.type = finding.symbol.label(lang);
        finding.title = lang.pick("Accoppiato con il telefono", "Paired with the phone");
        finding.subtitle = finding.name;
        finding.technical = device.address;
        finding.what = lang.pick("Un apparecchio accoppiato con questo telefono. Adesso non lo "
            + "sento: è spento, lontano, o già collegato.",
            "A device paired with this phone. I cannot hear it now: it is off, far away, or "
            + "already connected.");
        finding.details.add(lang.pick("Indirizzo Bluetooth: ", "Bluetooth address: ")
            + device.address);
        return finding;
    }

    /**
     * La scheda di una rete Wi-Fi sentita adesso: la stessa voce che darebbe un controllo, se
     * sembra di una telecamera, oppure una voce in elenco. La rete trappola conta solo se ha il
     * nome di quella in uso, che qui non so: resta un dettaglio.
     */
    public static Finding describe(RadioRules.WifiNet net, Lang lang) {
        Verdict verdict = new Verdict();
        verdict.lang = lang;
        Input input = new Input();
        input.lang = lang;
        input.networks = new ArrayList<RadioRules.WifiNet>();
        input.networks.add(net);
        verdict.addWifi(input);
        if (!verdict.findings.isEmpty()) {
            return verdict.findings.get(0);
        }
        Finding finding = new Finding();
        finding.source = Source.WIFI;
        finding.key = "wifi:" + net.bssid;
        finding.signal = finding.key;
        finding.name = wifiName(net, lang);
        finding.symbol = RadioRules.symbolOf(net);
        finding.type = finding.symbol.label(lang);
        finding.title = lang.pick("Rete Wi-Fi", "Wi-Fi network");
        finding.subtitle = wifiName(net, lang) + " · " + RadioRules.nearness(net.rssi, lang);
        finding.what = lang.pick("Una rete Wi-Fi nei paraggi. Né il nome né il produttore "
            + "fanno pensare a una telecamera.",
            "A Wi-Fi network nearby. Neither its name nor its maker suggest a camera.");
        if (net.ssid.isEmpty() && net.maker == null) {
            finding.what = lang.pick("Una rete Wi-Fi nei paraggi che nasconde il suo nome, e di "
                + "cui non conosco il produttore: non so di chi sia.",
                "A Wi-Fi network nearby that hides its name, and whose maker I do not know: I "
                + "cannot tell whose it is.");
        }
        if (net.twinReason != null) {
            finding.explain(net.twinReason(lang));
        }
        if (net.maker != null) {
            finding.details.add(lang.pick("Produttore: ", "Maker: ") + net.maker.name);
        }
        verdict.addWifiDetails(finding, net);
        return finding;
    }

    public static String wifiName(RadioRules.WifiNet net, Lang lang) {
        if (net.ssid.isEmpty()) {
            return lang.pick("Rete senza nome", "Unnamed network");
        }
        return net.ssid;
    }

    private void addWifiDetails(Finding finding, RadioRules.WifiNet net) {
        finding.details.add(lang.pick("Segnale: ", "Signal: ") + net.rssi + " dBm, "
            + RadioRules.nearness(net.rssi, lang));
        finding.details.add(lang.pick("Protezione: ", "Security: ")
            + RadioRules.security(net.capabilities, lang));
        if (net.frequency > 0) {
            finding.details.add(lang.pick("Banda ", "Band ") + RadioRules.band(net.frequency)
                + lang.pick(", canale ", ", channel ") + RadioRules.channel(net.frequency));
        }
        finding.details.add(lang.pick("Identificativo radio: ", "Radio identifier: ")
            + net.bssid);
        finding.technical = wifiLine(net, lang);
    }

    /** Dati di una rete in due righe, per la grafica tecnica. */
    public static String wifiLine(RadioRules.WifiNet net, Lang lang) {
        String line = net.rssi + lang.pick(" dBm · canale ", " dBm · channel ")
            + RadioRules.channel(net.frequency) + " ("
            + RadioRules.band(net.frequency) + ", " + net.width + " MHz)\n"
            + RadioRules.security(net.capabilities, lang) + " · " + net.bssid;
        if (net.maker != null) {
            line = line + " · " + net.maker.name;
        }
        return line;
    }

    /** Dati di un dispositivo Bluetooth in due righe, per la grafica tecnica. */
    public static String bleLine(RadioRules.BleDevice device, Lang lang) {
        String line = device.rssi + " dBm · " + device.address;
        if (device.tracker != null) {
            line = line + "\n" + RadioRules.trackerType(device.tracker.type, lang) + " · "
                + RadioRules.ownerText(device.tracker.state, lang);
        } else if (!device.maker.isEmpty()) {
            line = line + "\n" + device.maker;
        }
        if (device.beacon != null) {
            line = line + "\nbeacon " + device.beacon.format;
            if (!device.beacon.id.isEmpty()) {
                line = line + " " + device.beacon.id;
            }
        }
        if (device.deviceClass != 0) {
            line = line + "\n" + lang.pick("classico, classe ", "classic, class ")
                + String.format(Locale.ROOT, "0x%04X", device.deviceClass);
        }
        return line;
    }

    // ---------------------------------------------------------------- Bluetooth

    private void addBluetooth(Input input) {
        bluetoothCount = input.bluetooth.size();
        for (RadioRules.BleDevice device : input.bluetooth) {
            if (device.tracker != null) {
                addTracker(input, device);
            } else if (device.beacon != null && input.beaconLog != null
                    && RadioRules.TrackerLog.isFollowing(
                        input.beaconLog.get(device.beacon.key()))) {
                addTravellingBeacon(device);
            } else if (device.nameReason != null && device.kind == RadioRules.CLASSIC) {
                addClassic(device);
            } else if (device.nameReason != null) {
                Finding finding = new Finding();
                finding.source = Source.BLUETOOTH;
                finding.level = Level.WARN;
                finding.key = "ble:" + device.address;
                finding.title = lang.pick("Dispositivo Bluetooth con nome da telecamera",
                    "Bluetooth device with a camera-like name");
                sketch(finding, Symbol.MINI_CAMERA, device.title(lang),
                    Advice.forRadioCamera(lang));
                finding.type = lang.pick("Bluetooth da telecamera", "Camera-like Bluetooth");
                finding.signal = finding.key;
                finding.technical = bleLine(device, lang);
                finding.subtitle = device.title(lang) + " · "
                    + RadioRules.nearness(device.rssi, lang);
                finding.what = lang.pick("Qui vicino c'è un apparecchio Bluetooth il cui nome è "
                    + "tipico di telecamere o registratori. Il Bluetooth arriva a pochi metri.",
                    "Close by there is a Bluetooth device whose name is typical of cameras or "
                    + "recorders. Bluetooth only reaches a few metres.");
                finding.advice = lang.pick("Spostati e guarda dove il segnale aumenta, poi fai "
                    + "il controllo a vista. Se trovi l'apparecchio: ",
                    "Move around and see where the signal grows, then do the visual check. If "
                    + "you find the device: ") + advicePlace(lang) + " " + adviceMine(lang);
                finding.explain(device.nameReason(lang));
                finding.details.add(lang.pick("Segnale: ", "Signal: ") + device.rssi + " dBm");
                finding.details.add(lang.pick("Indirizzo Bluetooth: ", "Bluetooth address: ")
                    + device.address);
                findings.add(finding);
            }
        }
    }

    /**
     * Un beacon sentito in posti diversi a distanza di tempo. Un beacon sta fermo in un negozio:
     * se viaggia con la persona qualcuno può usarlo come tracker. Da verificare, mai certo.
     */
    private void addTravellingBeacon(RadioRules.BleDevice device) {
        Finding finding = new Finding();
        finding.source = Source.BLUETOOTH;
        finding.level = Level.WARN;
        finding.key = "ble:" + device.address;
        finding.title = lang.pick("Beacon sentito in posti diversi",
            "Beacon heard in different places");
        sketch(finding, Symbol.TRACKER, device.title(lang), Advice.forTracker(true, lang));
        finding.type = lang.pick("Beacon che viaggia", "Travelling beacon");
        finding.signal = finding.key;
        finding.technical = bleLine(device, lang);
        finding.subtitle = device.title(lang) + " · " + RadioRules.nearness(device.rssi, lang);
        finding.what = lang.pick("Un beacon di solito sta fermo in un negozio o in un ufficio. "
            + "Questo l'ho sentito in posti diversi a distanza di tempo: forse viaggia con te, "
            + "e qualcuno potrebbe usarlo come tracker. Può anche essere uno dei tuoi oggetti.",
            "A beacon usually stays still in a shop or an office. I heard this one in different "
            + "places some time apart: it may be travelling with you, and someone could use it "
            + "as a tracker. It may also be one of your own things.");
        finding.advice = lang.pick("Cercalo con «Localizza» nelle tue cose: borsa, giacca, "
            + "auto. Se lo trovi e non è tuo: ",
            "Look for it with “Locate” among your things: bag, jacket, car. If you find it and "
            + "it is not yours: ") + advicePlace(lang);
        finding.details.add(lang.pick("Segnale: ", "Signal: ") + device.rssi + " dBm");
        finding.details.add("Beacon " + device.beacon.format + " " + device.beacon.id);
        findings.add(finding);
    }

    /**
     * Un Bluetooth classico trovato dalla ricerca attiva, con un nome o una classe da
     * microfono o da telecamera. Non si annuncia: niente «Localizza», si cerca rifacendo la
     * ricerca in punti diversi.
     */
    private void addClassic(RadioRules.BleDevice device) {
        Finding finding = new Finding();
        finding.source = Source.BLUETOOTH;
        finding.level = Level.WARN;
        finding.key = "ble:" + device.address;
        boolean microphone = RadioRules.isMicrophone(device.deviceClass);
        finding.title = lang.pick("Bluetooth classico con nome o tipo da telecamera",
            "Classic Bluetooth with a camera-like name or type");
        finding.type = lang.pick("Bluetooth da telecamera", "Camera-like Bluetooth");
        if (microphone) {
            finding.title = lang.pick("Bluetooth classico che si dichiara microfono",
                "Classic Bluetooth that declares itself a microphone");
            finding.type = lang.pick("Bluetooth da microfono", "Microphone-like Bluetooth");
        }
        sketch(finding, RadioRules.symbolOf(device), device.title(lang),
            Advice.forRadioCamera(lang));
        finding.technical = bleLine(device, lang);
        finding.subtitle = device.title(lang) + " · " + RadioRules.nearness(device.rssi, lang);
        finding.what = lang.pick("La ricerca del Bluetooth classico ha trovato qui vicino un "
            + "apparecchio che si presenta così. Lo dice lui stesso: un indizio, non una prova. "
            + "Il Bluetooth arriva a pochi metri.",
            "The classic Bluetooth search found a device close by that presents itself this "
            + "way. It says so itself: a clue, not proof. Bluetooth only reaches a few metres.");
        finding.advice = lang.pick("Rifai la ricerca in punti diversi della stanza e guarda "
            + "dove il segnale è più forte, poi fai il controllo a vista. Se trovi l'apparecchio: ",
            "Repeat the search in different spots of the room and see where the signal is "
            + "strongest, then do the visual check. If you find the device: ")
            + advicePlace(lang) + " " + adviceMine(lang);
        finding.explain(device.nameReason(lang));
        finding.details.add(lang.pick("Segnale: ", "Signal: ") + device.rssi + " dBm");
        finding.details.add(lang.pick("Indirizzo Bluetooth: ", "Bluetooth address: ")
            + device.address);
        findings.add(finding);
    }

    private void addTracker(Input input, RadioRules.BleDevice device) {
        RadioRules.Sighting sighting = null;
        if (input.trackerLog != null) {
            sighting = input.trackerLog.get(device.address);
        }
        // Segue se l'ho sentito in luoghi Wi-Fi diversi, o lontano dal primo posto per il GPS:
        // la seconda strada vale anche in auto e a piedi, dove non ci sono reti conosciute
        Trail.Travel travel = input.travels.get("ble:" + device.address);
        boolean travelled = Trail.follows(travel);
        boolean following = RadioRules.TrackerLog.isFollowing(sighting) || travelled;
        boolean lingering = RadioRules.TrackerLog.isLingering(sighting);
        String type = RadioRules.trackerType(device.tracker.type, lang);
        Finding finding = new Finding();
        finding.source = Source.BLUETOOTH;
        finding.tracker = true;
        finding.key = "ble:" + device.address;
        finding.subtitle = type + " · " + RadioRules.nearness(device.rssi, lang);
        sketch(finding, RadioRules.symbolOf(device), type, Advice.forTracker(following, lang));
        finding.signal = finding.key;
        finding.technical = bleLine(device, lang);
        finding.explain(lang.pick("Tipo: ", "Type: ") + type);
        finding.explain(lang.pick("Stato: ", "State: ")
            + RadioRules.ownerText(device.tracker.state, lang));
        finding.details.add(lang.pick("Segnale: ", "Signal: ") + device.rssi + " dBm, "
            + RadioRules.nearness(device.rssi, lang)
            + lang.pick(" (stima indicativa)", " (rough estimate)"));
        finding.details.add(lang.pick("Indirizzo Bluetooth: ", "Bluetooth address: ")
            + device.address);
        if (sighting != null) {
            long minutes = (sighting.lastSeen - sighting.firstSeen) / 60000L;
            finding.explain(lang.pick("Visto in " + sighting.places.size()
                + " luoghi diversi, nell'arco di " + minutes + " minuti",
                "Seen in " + sighting.places.size() + " different places, over " + minutes
                + " minutes"));
        }
        if (travelled) {
            finding.travelled = travel.far;
            finding.explain(Trail.travelText(travel, lang));
            finding.details.add(lang.pick("La posizione è quella del telefono quando l'ha "
                + "sentito; il tracker era entro qualche decina di metri.",
                "The position is the phone's when it heard it; the tracker was within a few "
                + "tens of metres."));
        }
        if (following && device.tracker.state == RadioRules.OwnerState.NEAR_OWNER) {
            finding.level = Level.WARN;
            finding.title = lang.pick("Un tracker si sposta insieme a te",
                "A tracker is moving along with you");
            finding.what = lang.pick("Lo stesso tracker è stato visto vicino a te in luoghi "
                + "diversi, e dichiara di avere il proprietario accanto. Di solito è di una "
                + "persona che viaggia con te.",
                "The same tracker has been seen near you in different places, and it says "
                + "its owner is beside it. It usually belongs to someone travelling with "
                + "you.");
            finding.advice = lang.pick("Se sei in compagnia è normale: tocca «È mio». Se invece "
                + "sei da solo, controlla borse, tasche e auto, e se temi che qualcuno ti segua "
                + "chiama il 112.",
                "If you are with someone this is normal: tap “It's mine”. If instead you are "
                + "alone, check bags, pockets and car, and if you fear someone is following "
                + "you call the emergency number (112 in Europe).");
        } else if (following) {
            finding.level = Level.ALERT;
            finding.title = lang.pick("Un tracker ti sta seguendo", "A tracker is following you");
            finding.what = lang.pick("Lo stesso tracker è stato visto vicino a te in luoghi "
                + "diversi. Qualcuno potrebbe usarlo per sapere dove vai.",
                "The same tracker has been seen near you in different places. Someone could "
                + "be using it to know where you go.");
            finding.advice = lang.pick("Cercalo in borse, tasche, giacche e nell'auto. Se temi "
                + "che qualcuno ti stia seguendo, chiama il 112 prima di toglierlo o spegnerlo: "
                + "chi lo ha messo può accorgersi che lo hai trovato, e il tracker serve "
                + "come prova. Non tornare a casa con il tracker addosso. ",
                "Look for it in bags, pockets, jackets and in the car. If you fear someone is "
                + "following you, call the emergency number (112 in Europe) before removing it "
                + "or switching it off: whoever planted it may notice that you found it, and "
                + "the tracker is evidence. Do not go home with the tracker on you. ")
                + adviceMine(lang);
        } else if (device.tracker.state == RadioRules.OwnerState.SEPARATED) {
            finding.level = Level.WARN;
            finding.title = lang.pick("Tracker lontano dal suo proprietario",
                "Tracker away from its owner");
            if (lingering) {
                finding.title = lang.pick("Un tracker senza proprietario resta vicino a te",
                    "A tracker without its owner is staying near you");
            }
            finding.what = lang.pick("Qui vicino c'è un tracker che non ha accanto il telefono "
                + "del proprietario. Può essere un oggetto dimenticato da qualcuno, oppure "
                + "essere stato messo apposta tra le tue cose.",
                "Close by there is a tracker that does not have its owner's phone beside it. "
                + "It may be something someone forgot, or it may have been placed among your "
                + "things on purpose.");
            finding.advice = lang.pick("Spostati in un altro posto e rifai il controllo: se lo "
                + "ritrovo anche lì, ti avviso che ti sta seguendo. Intanto guarda in borse, "
                + "tasche e auto. ",
                "Move to another place and run the check again: if I find it there too, I "
                + "will warn you that it is following you. Meanwhile look in bags, pockets "
                + "and car. ") + adviceMine(lang);
            // Un tracker smarrito appena incrociato non merita una notifica: solo se resta
            finding.notify = lingering;
        } else {
            finding.level = Level.CLEAR;
            finding.title = lang.pick("Tracker nei paraggi", "Tracker nearby");
            finding.what = lang.pick("Un tracker con il proprietario vicino, o che non dichiara "
                + "il suo stato. Di solito è di una persona che ti sta accanto.",
                "A tracker with its owner nearby, or one that does not declare its state. It "
                + "usually belongs to someone next to you.");
            finding.advice = lang.pick("Nessuna azione richiesta. Se lo rivedo in un altro "
                + "luogo ti avviso.",
                "No action needed. If I see it again in another place I will warn you.");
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
                gaps.add(lang.pick("Il controllo della rete è stato interrotto prima della "
                    + "fine.", "The network check was stopped before the end."));
            }
            if (input.scan.isIsolationLikely()) {
                isolated = true;
                gaps.add(lang.pick("Questa rete nasconde i dispositivi gli uni agli altri: non "
                    + "posso vedere che cosa c'è collegato.",
                    "This network hides devices from one another: I cannot see what is "
                    + "connected."));
            }
            if (input.scan.partial) {
                gaps.add(lang.pick("La rete è molto grande: ho controllato solo la parte "
                    + "vicina al tuo telefono (" + input.scan.scannedHosts + " indirizzi).",
                    "The network is very large: I only checked the part close to your phone ("
                    + input.scan.scannedHosts + " addresses)."));
            }
            if (!input.scan.macAvailable) {
                gaps.add(lang.pick("Il telefono non lascia leggere gli indirizzi fisici dei "
                    + "dispositivi: quelli del tutto silenziosi possono sfuggire.",
                    "The phone does not let me read the devices' hardware addresses: "
                    + "completely silent ones may slip through."));
            }
        }
        String counted = countText();
        if (alerts > 0) {
            level = Level.ALERT;
            headline = lang.pick("Attenzione: trovato qualcosa di sospetto",
                "Warning: found something suspicious");
            summary = firstActiveTitle() + lang.pick(". Tocca la voce qui sotto per sapere "
                + "cosa fare.", ". Tap the item below to know what to do.");
            brief = lang.pick("Tocca le voci in rosso: ti dico che cosa fare.",
                "Tap the items in red: I will tell you what to do.");
        } else if (warnings > 0) {
            level = Level.WARN;
            if (warnings == 1) {
                headline = lang.pick("C'è una cosa da verificare", "There is one thing to check");
                summary = lang.pick("Non è detto che sia pericolosa: toccala per capire che "
                    + "cos'è e che cosa fare.",
                    "It is not necessarily dangerous: tap it to understand what it is and what "
                    + "to do.");
                brief = lang.pick("Non è detto che sia pericolosa: toccala per capire che cos'è.",
                    "It is not necessarily dangerous: tap it to see what it is.");
            } else {
                headline = lang.pick("Ci sono " + warnings + " cose da verificare",
                    "There are " + warnings + " things to check");
                summary = lang.pick("Non è detto che siano pericolose: tocca ogni voce per "
                    + "capire che cos'è e che cosa fare.",
                    "They are not necessarily dangerous: tap each item to understand what it is "
                    + "and what to do.");
                brief = lang.pick("Non è detto che siano pericolose: toccale per capire che cosa "
                    + "sono.",
                    "They are not necessarily dangerous: tap them to see what they are.");
            }
        } else if (input.scan == null || isolated || input.scan.cancelled) {
            level = Level.INCOMPLETE;
            headline = lang.pick("Controllo incompleto", "Incomplete check");
            summary = lang.pick("Non ho trovato sospetti, ma non ho potuto controllare tutto. ",
                "I found nothing suspicious, but I could not check everything. ")
                + counted + lang.pick(" Fai anche il controllo a vista.",
                " Do the visual check too.");
            brief = lang.pick("Non ho potuto guardare tutto: controlla anche la stanza.",
                "I could not look at everything: check the room too.");
        } else {
            level = Level.CLEAR;
            headline = lang.pick("Nessun sospetto trovato", "Nothing suspicious found");
            summary = counted + lang.pick(" Non significa che il posto sia sicuro: ciò che è "
                + "spento, nascosto bene o su un'altra rete non si vede.",
                " This does not mean the place is safe: what is switched off, well hidden or "
                + "on another network cannot be seen.");
            brief = lang.pick("Non è una garanzia: guarda anche la stanza.",
                "This is no guarantee: look around the room too.");
        }
        if (unknownCount > 0 && level != Level.ALERT) {
            if (unknownCount == 1) {
                summary = summary + lang.pick(" Un dispositivo non è stato identificato.",
                    " One device was not identified.");
            } else {
                summary = summary + " " + unknownCount + lang.pick(
                    " dispositivi non sono stati identificati.", " devices were not identified.");
            }
        }
    }

    private String countText() {
        return lang.pick("Ho controllato " + deviceCount + " dispositivi in rete, " + networkCount
            + " reti Wi-Fi e " + bluetoothCount + " dispositivi Bluetooth.",
            "I checked " + deviceCount + " devices on the network, " + networkCount
            + " Wi-Fi networks and " + bluetoothCount + " Bluetooth devices.");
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
}
