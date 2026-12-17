package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chiede al router quali porte lascia aperte verso Internet, con il protocollo UPnP (IGD).
 * - Legge soltanto, e solo ciò che il router dà a chiunque: può essere quello di un albergo. Le
 *   domande possibili sono quelle di Action, e da qui non ne può partire nessun'altra.
 * - Parla solo con il router: contano le risposte che arrivano dal suo indirizzo, e una pagina
 *   che dice di stare altrove viene ignorata.
 * - Il silenzio non dimostra nulla, perché su molti router questa funzione è spenta: gli esiti
 *   restano distinti, e nessuno vuol dire "è tutto chiuso".
 * Ogni oggetto fa la domanda una volta sola.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Gateway {

    /**
     * Le sole azioni che l'app può chiedere, tutte di lettura. Le altre mancano apposta:
     * - quelle che aggiungono, tolgono, impostano, collegano o scollegano qualcosa
     *   (AddPortMapping, DeletePortMapping, SetConnectionType, ForceTermination, AddPinhole…);
     * - GetSpecificPortMappingEntry, che sembra una lettura ma su certi router apre una porta
     *   per un minuto, per vedere se era libera (RFC 6970, 5.7).
     */
    private enum Action {
        ENTRY("GetGenericPortMappingEntry"),
        ADDRESS("GetExternalIPAddress"),
        STATUS("GetStatusInfo"),
        FIREWALL("GetFirewallStatus");

        final String soapName;

        Action(String soapName) {
            this.soapName = soapName;
        }
    }

    /** Che cosa ha risposto il router. */
    enum Outcome {
        /** Nulla, oppure non offre questa funzione: non dimostra che sia tutto chiuso. */
        SILENT,
        /** C'è, ma non lascia leggere l'elenco. */
        REFUSED,
        /** Nessuna apertura leggibile, ma una parte dell'elenco resta nascosta. */
        PARTIAL,
        /** Elenco letto fino in fondo: non dichiara aperture. */
        EMPTY,
        /** Dichiara almeno un'apertura; l'elenco può non essere intero, vedi Report.partial. */
        OPEN
    }

    /** Se da Internet si può arrivare al router, e quindi alle sue aperture. */
    enum Reach {
        /** Ha un indirizzo pubblico. */
        PUBLIC,
        /** Sta a sua volta dietro un'altra rete: un altro router, oppure quella dell'operatore. */
        BEHIND,
        UNKNOWN
    }

    /** Filtro degli ingressi IPv6: senza, si arriva agli apparecchi anche senza aperture. */
    enum Firewall { ON, OFF, UNKNOWN }

    /** Porta dichiarata quando vale per tutte quelle non assegnate ad altri. */
    static final int ALL_PORTS = 0;

    // Le porte che cerca anche NetworkScanner: video, pagine di amministrazione, comando a
    // distanza. In UDP gli stessi numeri servono ad altro, per esempio alle console
    private static final int[] SENSITIVE_TCP = {
        22, 23, 80, 81, 88, 443, 554, 3389, 5000, 5900, 8000, 8080, 8081, 8443, 8554, 8899, 9000,
        10554, 34567, 37777
    };
    private static final int[] SENSITIVE_UDP = {3702, 32108};

    /** Una porta che il router lascia aperta verso un apparecchio della rete. */
    static class Opening {
        /** Indirizzo dell'apparecchio come lo scrive il router: può essere anche un nome. */
        String address = "";
        /** Porta che si vede da fuori, oppure ALL_PORTS. */
        int outside = ALL_PORTS;
        /** Porta dell'apparecchio a cui si arriva; ALL_PORTS se da fuori valgono tutte. */
        int inside = ALL_PORTS;
        /** "TCP" o "UDP". */
        String protocol = "TCP";
        /** Testo di chi ha aperto la porta: si mostra, ma non dice che cos'è l'apparecchio. */
        String description = "";
        boolean enabled = true;
        /** Vero se passa solo chi chiama da un certo indirizzo. */
        boolean limited = false;
        /** Quando scade, in millisecondi; zero se il router non dichiara una scadenza. */
        long expiry = 0;

        /** Vero se lì di solito risponde un video, un'amministrazione o un comando a distanza. */
        boolean isSensitive() {
            int[] ports = SENSITIVE_TCP;
            if (protocol.equals("UDP")) {
                ports = SENSITIVE_UDP;
            }
            for (int port : ports) {
                if (port == inside) {
                    return true;
                }
            }
            // Se valgono tutte, ci sono anche queste
            return inside == ALL_PORTS;
        }

        /** Tutto ciò che il router ne dichiara, in una riga. */
        String describe(Lang lang) {
            StringBuilder line = new StringBuilder(protocol);
            if (outside == ALL_PORTS) {
                line.append(lang.pick(", tutte le porte", ", all ports"));
            } else {
                line.append(' ').append(outside).append(" → ").append(inside);
            }
            if (!enabled) {
                line.append(lang.pick(" · spenta", " · off"));
            }
            if (limited) {
                line.append(lang.pick(" · solo da un certo indirizzo",
                    " · only from a certain address"));
            }
            if (expiry > 0) {
                line.append(lang.pick(" · scadenza ", " · expiry ")).append(Times.moment(expiry,
                    System.currentTimeMillis(), ZoneId.systemDefault(), lang));
            } else {
                line.append(lang.pick(" · senza scadenza", " · no expiry"));
            }
            if (!description.isEmpty()) {
                line.append(lang.pick(" · «" + description + "»", " · “" + description + "”"));
            }
            return line.toString();
        }
    }

    /** Risposta del router. */
    static class Report {
        Outcome outcome = Outcome.SILENT;
        final List<Opening> openings = new ArrayList<Opening>();
        /** Vero se il router nasconde qualche voce, o se non ho potuto leggerle tutte. */
        boolean partial = false;
        Reach reach = Reach.UNKNOWN;
        Firewall firewall = Firewall.UNKNOWN;
        /** Quando è stato interrogato. */
        long time = 0;
    }

    /** Un servizio del router: il tipo scritto nella sua scheda e la pagina a cui chiedere. */
    private static class Service {
        final String type;
        final String page;
        /** Vero se ho letto da qui almeno un'apertura accesa. */
        boolean active = false;

        Service(String type, String page) {
            this.type = type;
            this.page = page;
        }

        boolean isFirewall() {
            return type.contains("WANIPv6FirewallControl");
        }
    }

    /** Risposta di un servizio a una delle domande di Action. */
    private static class Answer {
        /** OK, NO_ANSWER, UNREADABLE, oppure il codice con cui il router rifiuta. */
        final int error;
        final Xml xml;

        Answer(int error, Xml xml) {
            this.error = error;
            this.xml = xml;
        }
    }

    private static final int OK = 0;
    private static final int UNREADABLE = -1;
    private static final int NO_ANSWER = -2;
    private static final int NOT_AUTHORIZED = 606;
    private static final int NO_SUCH_INDEX = 713;
    private static final int NO_SUCH_ENTRY = 714;

    private static final int SEARCH_PORT = 1900;
    private static final String SEARCH_GROUP = "239.255.255.250";
    private static final String[] SEARCH_TARGETS = {
        "urn:schemas-upnp-org:device:InternetGatewayDevice:1",
        "urn:schemas-upnp-org:service:WANIPConnection:1",
        "urn:schemas-upnp-org:service:WANPPPConnection:1",
        "urn:schemas-upnp-org:device:InternetGatewayDevice:2"
    };
    /** Il tipo torna al router dentro la domanda: dev'essere proprio uno di questi. */
    private static final Pattern SERVICE_TYPE = Pattern.compile("urn:schemas-upnp-org:service:"
        + "(WANIPConnection|WANPPPConnection|WANIPv6FirewallControl):[0-9]{1,2}");

    // Scadenze, in millisecondi dall'inizio: valgono anche se il router risponde a gocce
    private static final int REPEAT_AT_MS = 300;
    private static final int SILENCE_AT_MS = 2500;
    private static final int LISTS_UNTIL_MS = 7000;
    /** Oltre, la domanda finisce comunque: Inspector ci misura la barra. */
    static final int ALL_UNTIL_MS = 10000;
    // Attese
    private static final int LATECOMERS_MS = 1000;
    private static final int CONNECT_MS = 1500;
    private static final int CALL_MS = 3000;
    /** Ogni quanto guardo, mentre aspetto, se il controllo è stato fermato. */
    private static final int SLICE_MS = 200;

    private static final int MAX_DESCRIPTIONS = 5;
    private static final int MAX_SERVICES = 16;
    private static final int MAX_ENTRIES = 128;
    private static final int MAX_HIDDEN = 16;
    private static final int MAX_URL = 500;
    private static final int MAX_DATAGRAM = 4096;
    private static final int MAX_DESCRIPTION_BYTES = 128 * 1024;
    private static final int MAX_ANSWER_BYTES = 32 * 1024;
    private static final int MAX_PORTS_SHOWN = 5;

    private static final Pattern CHUNK_SIZE = Pattern.compile("\\s*([0-9a-fA-F]{1,6})\\s*(;.*)?");

    /** Reti da cui Internet non può chiamare: private, dell'operatore, riservate. */
    private static final String[] NOT_PUBLIC = {
        "0.0.0.0/8", "10.0.0.0/8", "100.64.0.0/10", "127.0.0.0/8", "169.254.0.0/16",
        "172.16.0.0/12", "192.0.0.0/24", "192.0.2.0/24", "192.31.196.0/24", "192.52.193.0/24",
        "192.88.99.0/24", "192.168.0.0/16", "192.175.48.0/24", "198.18.0.0/15",
        "198.51.100.0/24", "203.0.113.0/24", "224.0.0.0/4", "240.0.0.0/4"
    };

    private final Link link;
    private final String routerIp;
    private final int searchPort;
    private final Report report = new Report();
    private final List<Service> services = new ArrayList<Service>();
    /** Aperture già lette: lo stesso elenco può comparire in più servizi. */
    private final Set<String> known = new HashSet<String>();
    private InetAddress router;
    private long start = 0;
    private volatile boolean cancelled = false;

    Gateway(Link link, String routerIp) {
        this(link, routerIp, SEARCH_PORT);
    }

    /** Come sopra, con un'altra porta di scoperta: serve solo ai collaudi. */
    Gateway(Link link, String routerIp, int searchPort) {
        this.link = link;
        this.routerIp = routerIp;
        this.searchPort = searchPort;
    }

    /** Smette appena possibile. Ciò che ask restituisce dopo è monco: non va usato. */
    void cancel() {
        cancelled = true;
    }

    /**
     * Interroga il router: circa tre secondi se tace, una decina nel caso peggiore. Va chiamato
     * fuori dal thread grafico.
     */
    Report ask() {
        start = System.nanoTime();
        for (String page : search()) {
            readDescription(page);
        }
        report.outcome = readLists();
        for (Service service : services) {
            if (service.active) {
                readReach(service);
            } else if (service.isFirewall()) {
                readFirewall(service);
            }
        }
        report.time = System.currentTimeMillis();
        return report;
    }

    private int elapsed() {
        return (int) ((System.nanoTime() - start) / 1000000L);
    }

    private boolean isOver(int untilMs) {
        return cancelled || elapsed() >= untilMs;
    }

    // ---------------------------------------------------------------- dove stanno i servizi

    /** Pagine in cui il router si descrive; vuoto se non risponde. */
    private List<String> search() {
        List<String> pages = new ArrayList<String>();
        try (DatagramSocket socket = link.udp()) {
            socket.setSoTimeout(SLICE_MS);
            router = link.resolve(routerIp);
            InetAddress group = link.resolve(SEARCH_GROUP);
            // Due volte, perché UDP può perdere pacchetti
            for (int untilMs : new int[] {REPEAT_AT_MS, SILENCE_AT_MS}) {
                if (!isOver(untilMs)) {
                    sendSearch(socket, group);
                    listen(socket, untilMs, pages);
                }
            }
        } catch (IOException ignored) {
            // Senza UDP non si può chiedere: resta ciò che è arrivato
        }
        return pages;
    }

    private void sendSearch(DatagramSocket socket, InetAddress group) {
        for (String target : SEARCH_TARGETS) {
            sendSearch(socket, group, SEARCH_GROUP, target);
            sendSearch(socket, router, routerIp, target);
        }
    }

    /** MX serve anche nella domanda diretta: certi router scartano quelle che non ce l'hanno. */
    private void sendSearch(DatagramSocket socket, InetAddress to, String host, String target) {
        String text = "M-SEARCH * HTTP/1.1\r\nHOST: " + host + ":" + searchPort + "\r\n"
            + "MAN: \"ssdp:discover\"\r\nMX: 1\r\nST: " + target + "\r\n\r\n";
        byte[] data = text.getBytes(StandardCharsets.US_ASCII);
        try {
            socket.send(new DatagramPacket(data, data.length, to, searchPort));
        } catch (IOException ignored) {
            // Molte reti bloccano il multicast: può bastare la domanda diretta
        }
    }

    private void listen(DatagramSocket socket, int untilMs, List<String> pages)
            throws IOException {
        byte[] buffer = new byte[MAX_DATAGRAM];
        int end = untilMs;
        if (!pages.isEmpty()) {
            end = Math.min(untilMs, elapsed() + LATECOMERS_MS);
        }
        while (!isOver(end) && pages.size() < MAX_DESCRIPTIONS) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
            } catch (SocketTimeoutException quiet) {
                continue;
            }
            // Alla domanda di gruppo può rispondere chiunque, anche chi si finge il router
            if (!packet.getAddress().equals(router)) {
                continue;
            }
            String text = new String(buffer, 0, packet.getLength(), StandardCharsets.ISO_8859_1);
            String page = onRouter(header(text, "location"), "http://" + routerIp + "/");
            if (text.startsWith("HTTP/1.") && page != null && !pages.contains(page)) {
                pages.add(page);
                // Con MX 1 le altre schede arrivano entro un secondo
                end = Math.min(untilMs, elapsed() + LATECOMERS_MS);
            }
        }
    }

    /** Valore di un'intestazione, vuoto se manca. Lo spazio dopo i due punti è facoltativo. */
    private static String header(String text, String name) {
        for (String line : text.split("\n")) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase(name)) {
                return line.substring(colon + 1).trim();
            }
        }
        return "";
    }

    /**
     * Indirizzo completo di una pagina del router, oppure null se non è http o se porta altrove.
     * base è la pagina in cui l'indirizzo è scritto, per quelli lasciati a metà.
     */
    private String onRouter(String address, String base) {
        if (address.isEmpty() || address.length() > MAX_URL) {
            return null;
        }
        URI page;
        try {
            page = new URI(base).resolve(new URI(address));
        } catch (URISyntaxException malformed) {
            return null;
        }
        int port = page.getPort();
        if (port == -1) {
            port = 80;
        }
        // Dev'essere scritto uguale: un nome potrebbe portare altrove
        boolean own = "http".equalsIgnoreCase(page.getScheme()) && routerIp.equals(page.getHost())
            && port > 0 && port <= 65535;
        if (!own) {
            return null;
        }
        String path = page.getRawPath();
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        if (page.getRawQuery() != null) {
            path = path + "?" + page.getRawQuery();
        }
        return "http://" + routerIp + ":" + port + path;
    }

    /** Legge una scheda e ne prende i servizi utili, a qualunque profondità e di ogni versione. */
    private void readDescription(String page) {
        Reply reply;
        try {
            reply = exchange(page, requestLine("GET", page) + "\r\n", MAX_DESCRIPTION_BYTES,
                LISTS_UNTIL_MS);
        } catch (IOException ignored) {
            return;
        }
        Xml xml = Xml.parse(reply.text);
        String base = onRouter(xml.textOf("URLBase"), page);
        if (base == null) {
            base = page;
        }
        for (Xml item : xml.all("service")) {
            String type = item.childText("serviceType");
            String control = onRouter(item.childText("controlURL"), base);
            if (SERVICE_TYPE.matcher(type).matches() && control != null) {
                addService(type, control);
            }
        }
    }

    private void addService(String type, String page) {
        for (Service service : services) {
            if (service.type.equals(type) && service.page.equals(page)) {
                return;
            }
        }
        if (services.size() < MAX_SERVICES) {
            services.add(new Service(type, page));
        } else {
            report.partial = true;
        }
    }

    // ---------------------------------------------------------------- elenco delle aperture

    private Outcome readLists() {
        List<Service> refused = new ArrayList<Service>();
        boolean read = false;
        for (Service service : services) {
            if (!service.isFirewall()) {
                if (readList(service)) {
                    read = true;
                } else {
                    refused.add(service);
                }
            }
        }
        if (!read && refused.isEmpty()) {
            return Outcome.SILENT;
        }
        if (!read) {
            return Outcome.REFUSED;
        }
        for (Service service : refused) {
            // Un collegamento spento non fa entrare nessuno; di uno acceso, o che tace, non so
            String state = stateOf(service);
            report.partial = report.partial || state.isEmpty() || isUp(state);
        }
        if (!report.openings.isEmpty()) {
            return Outcome.OPEN;
        }
        if (report.partial) {
            return Outcome.PARTIAL;
        }
        return Outcome.EMPTY;
    }

    /**
     * Legge l'elenco di un servizio, una voce per volta, finché il router dice che è finito. Il
     * codice giusto sarebbe 713, ma ogni marca ha il suo: dopo la prima voce vale qualunque
     * errore. Il 606 invece nasconde una voce sola, e dopo possono essercene altre.
     * Falso se il router non lascia leggere l'elenco: non vuol dire che è vuoto.
     */
    private boolean readList(Service service) {
        Set<String> seen = new HashSet<String>();
        int hidden = 0;
        for (int index = 0; report.openings.size() < MAX_ENTRIES && index < MAX_ENTRIES; index++) {
            Answer answer = call(service, Action.ENTRY, "<NewPortMappingIndex>" + index
                + "</NewPortMappingIndex>", LISTS_UNTIL_MS);
            boolean entry = answer.error == OK
                && !answer.xml.textOf("NewInternalClient").isEmpty();
            Opening opening = null;
            if (entry) {
                opening = readOpening(answer.xml);
            }
            if (answer.error == NOT_AUTHORIZED || (entry && opening == null)) {
                report.partial = true;
                hidden = hidden + 1;
                if (hidden == MAX_HIDDEN) {
                    // Se le ha rifiutate tutte fin dalla prima, non so nemmeno se ce ne sono
                    return index >= MAX_HIDDEN;
                }
            } else if (opening == null) {
                boolean finished = answer.error == NO_SUCH_INDEX || answer.error == NO_SUCH_ENTRY;
                // Un collegamento che cade a metà non è la fine dell'elenco
                report.partial = report.partial || (index > 0 && answer.error == NO_ANSWER);
                return index > 0 || finished;
            } else {
                hidden = 0;
                String mark = opening.protocol + "|" + opening.outside + "|" + opening.inside + "|"
                    + opening.address + "|"
                    + NetworkScanner.clean(answer.xml.textOf("NewRemoteHost"), 40);
                if (!seen.add(mark)) {
                    // Non guarda il numero che chiedo e ripete la stessa voce: le altre non le so
                    report.partial = true;
                    return true;
                }
                service.active = service.active || opening.enabled;
                if (known.add(mark)) {
                    report.openings.add(opening);
                }
            }
        }
        report.partial = true;
        return true;
    }

    /** Legge una voce; null se le porte non si capiscono. */
    private static Opening readOpening(Xml xml) {
        Opening opening = new Opening();
        opening.outside = port(xml.textOf("NewExternalPort"));
        opening.inside = port(xml.textOf("NewInternalPort"));
        if (opening.outside < 0 || opening.inside < 0) {
            return null;
        }
        if (opening.outside == ALL_PORTS || opening.inside == ALL_PORTS) {
            // Se da fuori valgono tutte, quella interna non conta; se manca, è la stessa
            opening.inside = opening.outside;
        }
        opening.address = NetworkScanner.clean(xml.textOf("NewInternalClient"), 40);
        opening.protocol = NetworkScanner.clean(xml.textOf("NewProtocol"), 10)
            .toUpperCase(Locale.ROOT);
        opening.description = NetworkScanner.clean(xml.textOf("NewPortMappingDescription"), 60);
        opening.enabled = !isNo(xml.textOf("NewEnabled"));
        // Vuoto, "*" e 0.0.0.0 vogliono dire "chiunque"; nel dubbio lo intendo così
        long caller = ipv4(xml.textOf("NewRemoteHost"));
        opening.limited = caller > 0 && caller < 0xFFFFFFFFL;
        String lease = xml.textOf("NewLeaseDuration");
        if (lease.matches("[0-9]{1,10}") && Long.parseLong(lease) > 0) {
            opening.expiry = System.currentTimeMillis() + Long.parseLong(lease) * 1000L;
        }
        return opening;
    }

    /** Numero di porta, oppure -1 se non lo è. */
    private static int port(String text) {
        if (text.matches("[0-9]{1,5}") && Integer.parseInt(text) <= 65535) {
            return Integer.parseInt(text);
        }
        return -1;
    }

    private static boolean isNo(String text) {
        return text.equals("0") || text.equalsIgnoreCase("false") || text.equalsIgnoreCase("no");
    }

    private static boolean isYes(String text) {
        return text.equals("1") || text.equalsIgnoreCase("true") || text.equalsIgnoreCase("yes");
    }

    // ---------------------------------------------------------------- quanto contano

    /**
     * Guarda se l'indirizzo esterno è pubblico, senza conservarlo. Si chiede solo a un servizio
     * che ha già un'apertura accesa: gli altri, se il router passa dal NAT dell'operatore, per
     * rispondere potrebbero aprire una porta di prova (RFC 6970, 4.2).
     */
    private void readReach(Service service) {
        if (report.reach == Reach.PUBLIC) {
            return;
        }
        Answer answer = call(service, Action.ADDRESS, "", ALL_UNTIL_MS);
        if (answer.error != OK) {
            return;
        }
        String address = answer.xml.textOf("NewExternalIPAddress");
        long number = ipv4(address);
        if (number > 0 && isPublic(number)) {
            report.reach = Reach.PUBLIC;
        } else if (number > 0) {
            report.reach = Reach.BEHIND;
        } else if ((number == 0 || address.isEmpty()) && isUp(stateOf(service))) {
            // Molti router non dicono un indirizzo che non è pubblico: se il collegamento è su,
            // il vuoto vuol dire questo e non che manca la linea
            report.reach = Reach.BEHIND;
        }
    }

    /** Stato dichiarato del collegamento a Internet, vuoto se il router non lo dice. */
    private String stateOf(Service service) {
        return call(service, Action.STATUS, "", ALL_UNTIL_MS).xml.textOf("NewConnectionStatus");
    }

    private static boolean isUp(String state) {
        return state.equalsIgnoreCase("Connected") || state.equalsIgnoreCase("Up");
    }

    private void readFirewall(Service service) {
        String enabled = call(service, Action.FIREWALL, "", ALL_UNTIL_MS).xml
            .textOf("FirewallEnabled");
        if (isNo(enabled)) {
            report.firewall = Firewall.OFF;
        } else if (isYes(enabled) && report.firewall == Firewall.UNKNOWN) {
            report.firewall = Firewall.ON;
        }
    }

    /** Indirizzo IPv4 come numero, oppure -1 se il testo non lo è. */
    private static long ipv4(String text) {
        if (!text.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) {
            return -1;
        }
        long value = 0;
        for (String part : text.split("\\.")) {
            if (Integer.parseInt(part) > 255) {
                return -1;
            }
            value = value * 256 + Integer.parseInt(part);
        }
        return value;
    }

    private static boolean isPublic(long address) {
        for (String range : NOT_PUBLIC) {
            int slash = range.indexOf('/');
            int free = 32 - Integer.parseInt(range.substring(slash + 1));
            if (address >> free == ipv4(range.substring(0, slash)) >> free) {
                return false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- richieste

    /** Fa una domanda a un servizio. argument è vuoto per quelle che non ne hanno. */
    private Answer call(Service service, Action action, String argument, int untilMs) {
        String body = "<?xml version=\"1.0\"?>\r\n"
            + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\""
            + " s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:"
            + action.soapName + " xmlns:u=\"" + service.type + "\">" + argument + "</u:"
            + action.soapName + "></s:Body></s:Envelope>\r\n";
        Reply reply;
        try {
            reply = exchange(service.page, requestLine("POST", service.page)
                + "Content-Type: text/xml; charset=\"utf-8\"\r\nContent-Length: " + body.length()
                + "\r\nSOAPAction: \"" + service.type + "#" + action.soapName + "\"\r\n\r\n"
                + body, MAX_ANSWER_BYTES, untilMs);
        } catch (IOException silence) {
            return new Answer(NO_ANSWER, Xml.parse(""));
        }
        Xml xml = Xml.parse(reply.text);
        // Conta il codice nel testo: certi router scrivono un errore dentro una risposta "200"
        int error = xml.numberOf("errorCode");
        if (error == OK && reply.status != 200) {
            error = UNREADABLE;
        }
        return new Answer(error, xml);
    }

    /** Prime righe di una richiesta. In Host va il numero: un nome verrebbe rifiutato. */
    private String requestLine(String method, String page) {
        int port = URI.create(page).getPort();
        String host = routerIp;
        if (port != 80) {
            host = host + ":" + port;
        }
        // Le pagine sono scritte tutte da onRouter: dopo l'indirizzo comincia il percorso
        String path = page.substring(page.indexOf('/', "http://".length()));
        return method + " " + path + " HTTP/1.1\r\nHost: " + host
            + "\r\nUser-Agent: Sentinella\r\nConnection: close\r\n";
    }

    /**
     * Manda una richiesta a una pagina del router e legge la risposta, anche di errore: è lì che
     * scrive il motivo. I rinvii ad altre pagine non si seguono.
     */
    private Reply exchange(String page, String request, int maxBytes, int untilMs)
            throws IOException {
        if (isOver(untilMs)) {
            throw new SocketTimeoutException("Tempo finito");
        }
        int end = Math.min(untilMs, elapsed() + CALL_MS);
        int wait = Math.max(1, Math.min(CONNECT_MS, end - elapsed()));
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        Reply reply = new Reply();
        try (Socket socket = link.tcp(router, URI.create(page).getPort(), wait)) {
            socket.setSoTimeout(SLICE_MS);
            // Tutto in un colpo: certi router leggono solo il primo pacchetto
            socket.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));
            InputStream input = socket.getInputStream();
            byte[] chunk = new byte[4096];
            int count = 0;
            while (count >= 0 && !reply.whole && data.size() < maxBytes) {
                if (isOver(end)) {
                    throw new SocketTimeoutException("Tempo finito");
                }
                count = read(input, chunk, data.size() > 0);
                if (count > 0) {
                    data.write(chunk, 0, count);
                    reply = Reply.read(data.toByteArray());
                }
            }
        }
        return reply;
    }

    /** Byte arrivati: zero se per ora non c'è nulla, -1 se è finita. */
    private static int read(InputStream input, byte[] chunk, boolean started)
            throws IOException {
        try {
            return input.read(chunk);
        } catch (SocketTimeoutException quiet) {
            return 0;
        } catch (IOException reset) {
            // Qualche router chiude di colpo appena ha finito di scrivere
            if (started) {
                return -1;
            }
            throw reset;
        }
    }

    /** Risposta HTTP letta fin qui. */
    private static class Reply {
        int status = 0;
        String text = "";
        /** Vero se è arrivata tutta. Se il router non dice quanto è lunga, lo dice chiudendo. */
        boolean whole = false;

        static Reply read(byte[] data) {
            Reply reply = new Reply();
            String raw = new String(data, StandardCharsets.ISO_8859_1);
            int split = raw.indexOf("\r\n\r\n");
            if (split < 0) {
                return reply;
            }
            String head = raw.substring(0, split);
            String body = raw.substring(split + 4);
            String[] words = head.split("\\s+", 3);
            if (words.length > 1 && words[1].matches("[0-9]{3}")) {
                reply.status = Integer.parseInt(words[1]);
            }
            String length = header(head, "content-length");
            if (header(head, "transfer-encoding").equalsIgnoreCase("chunked")) {
                body = reply.joinChunks(body);
            } else if (length.matches("[0-9]{1,7}")) {
                reply.whole = body.length() >= Integer.parseInt(length);
            }
            reply.text = new String(body.getBytes(StandardCharsets.ISO_8859_1),
                StandardCharsets.UTF_8);
            return reply;
        }

        /** Toglie le misure dei pezzi: qualche router manda sempre le risposte così. */
        private String joinChunks(String body) {
            StringBuilder out = new StringBuilder();
            int at = 0;
            int line = body.indexOf("\r\n");
            while (line >= 0 && !whole) {
                Matcher size = CHUNK_SIZE.matcher(body.substring(at, line));
                if (!size.matches()) {
                    break;
                }
                int length = Integer.parseInt(size.group(1), 16);
                int from = line + 2;
                out.append(body, from, Math.min(from + length, body.length()));
                whole = length == 0;
                at = from + length + 2;
                line = -1;
                if (at < body.length()) {
                    line = body.indexOf("\r\n", at);
                }
            }
            return out.toString();
        }
    }

    // ---------------------------------------------------------------- parole

    /** Porte accese viste da fuori: "porta 8080", "porte 80, 554". Vuoto se sono tutte spente. */
    static String ports(List<Opening> openings, Lang lang) {
        TreeSet<Integer> numbers = new TreeSet<Integer>();
        boolean limited = true;
        for (Opening opening : openings) {
            if (opening.enabled) {
                numbers.add(opening.outside);
                limited = limited && opening.limited;
            }
        }
        if (numbers.isEmpty()) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        if (numbers.contains(ALL_PORTS)) {
            text.append(lang.pick("tutte le porte", "all ports"));
        } else if (numbers.size() == 1) {
            text.append(lang.pick("porta ", "port ")).append(numbers.first());
        } else {
            List<Integer> shown = new ArrayList<Integer>(numbers);
            int more = Math.max(0, shown.size() - MAX_PORTS_SHOWN);
            text.append(lang.pick("porte ", "ports ")).append(shown.subList(0, shown.size() - more)
                .toString().replace("[", "").replace("]", ""));
            if (more > 0) {
                text.append(lang.pick(" e altre " + more, " and " + more + " more"));
            }
        }
        if (limited) {
            text.append(lang.pick(", solo da un certo indirizzo", ", only from a certain address"));
        }
        return text.toString();
    }

    /** Perché da Internet può non funzionare; vuoto se il router ha un indirizzo pubblico. */
    static String caveat(Reach reach, Lang lang) {
        if (reach == Reach.BEHIND) {
            return lang.pick("Il router però sta dietro un'altra rete: da Internet probabilmente "
                + "non ci si arriva.",
                "However, the router sits behind another network: from the Internet this probably "
                + "does not work.");
        }
        if (reach == Reach.UNKNOWN) {
            return lang.pick("Non so se il router è direttamente su Internet: se sta dietro "
                + "un'altra rete, da fuori probabilmente non ci si arriva.",
                "I cannot tell whether the router is directly on the Internet: if it sits behind "
                + "another network, this probably does not work from outside.");
        }
        return "";
    }

    /**
     * Impronta delle aperture accese: cambia se se ne aggiunge una. Conta la porta
     * dell'apparecchio, perché quella esterna certi programmi la cambiano a ogni rinnovo.
     */
    static String signature(List<Opening> openings) {
        TreeSet<String> marks = new TreeSet<String>();
        for (Opening opening : openings) {
            String mark = opening.inside + "/" + opening.protocol;
            if (opening.limited) {
                // Se poi la stessa porta si apre a chiunque, conta come una nuova
                mark = mark + "/1";
            }
            if (opening.enabled) {
                marks.add(mark);
            }
        }
        return marks.toString();
    }
}
