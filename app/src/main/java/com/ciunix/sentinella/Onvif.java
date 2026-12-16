package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chiede a una telecamera propria, con il protocollo ONVIF, a quali indirizzi trasmette il video.
 * È solo un aiuto per riempire il campo dell'indirizzo: se non risponde, l'utente lo scrive a mano.
 * - Si parla solo con l'apparecchio indicato, alla porta che annuncia lui stesso oppure a quella
 *   normale: non si provano altre porte.
 * - Si usano esattamente le credenziali scritte dall'utente, e a ogni richiesta di accesso si
 *   risponde una volta sola. Se la telecamera le rifiuta ci si ferma: insistere la bloccherebbe.
 * - Le credenziali non partono finché l'apparecchio non ha dimostrato di parlare ONVIF.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Onvif {

    /** Perché non c'è un indirizzo da proporre. */
    enum Problem {
        /** A quell'indirizzo non risponde nessun servizio ONVIF. */
        SILENT,
        /** La telecamera vuole nome utente e password e l'utente non li ha scritti. */
        PASSWORD_NEEDED,
        /** La telecamera non accetta le credenziali scritte dall'utente. */
        PASSWORD_WRONG,
        /** Il servizio risponde, ma non indica nessun flusso RTSP. */
        NO_STREAM
    }

    /** La ricerca non ha dato un indirizzo, e perché. */
    static class Failure extends IOException {
        private static final long serialVersionUID = 1L;
        final Problem problem;

        Failure(Problem problem) {
            super(problem.toString());
            this.problem = problem;
        }
    }

    /** Un flusso video offerto dalla telecamera. */
    static class Stream {
        /** Indirizzo RTSP, senza credenziali e sempre sulla telecamera interrogata. */
        final String url;
        /** "H.264", "H.265", "MJPEG", oppure vuoto se non lo dichiara. */
        final String codec;
        /** Risoluzione dichiarata; zero se manca. */
        final int width;
        final int height;
        final String name;

        Stream(String url, String codec, int width, int height, String name) {
            this.url = url;
            this.codec = codec;
            this.width = width;
            this.height = height;
            this.name = name;
        }
    }

    private static final int DISCOVERY_PORT = 3702;
    private static final String DISCOVERY_GROUP = "239.255.255.250";
    private static final int PROBE_ROUNDS = 2;
    private static final int PROBE_WAIT_MS = 750;
    private static final int MAX_SERVICES = 3;
    private static final int MAX_PROFILES = 8;
    private static final int MAX_URL = 500;
    private static final int CONNECT_MS = 4000;
    private static final int READ_MS = 6000;
    /** Tempo massimo per una risposta intera: una che arriva a gocce non deve bloccare tutto. */
    private static final long WHOLE_READ_MS = 10000L;
    private static final int MAX_BYTES = 1024 * 1024;
    private static final int NONCE_LENGTH = 16;
    private static final String RTSP = "rtsp://";

    private static final String DEVICE_PATH = "/onvif/device_service";
    private static final String DEVICE_NS = "http://www.onvif.org/ver10/device/wsdl";
    private static final String MEDIA_NS = "http://www.onvif.org/ver10/media/wsdl";
    private static final String SCHEMA_NS = "http://www.onvif.org/ver10/schema";
    private static final String SOAP_NS = "http://www.w3.org/2003/05/soap-envelope";
    private static final String WSS = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-";
    private static final DateTimeFormatter TIMESTAMP =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC);

    private final Link link;
    private final String ip;
    private final Login login;
    /** Di quanto l'orologio della telecamera è avanti rispetto al nostro, in millisecondi. */
    private long clockShift = 0;
    /** Vero se la telecamera vuole le credenziali nell'HTTP e non dentro il messaggio SOAP. */
    private boolean httpLogin = false;

    private Onvif(Link link, String ip, Login login) {
        this.link = link;
        this.ip = ip;
        this.login = login;
    }

    /** Flussi della telecamera, il più adatto per primo. Va chiamato fuori dal thread grafico. */
    static List<Stream> find(Link link, String ip, Login login) throws Failure {
        return find(link, ip, login, DISCOVERY_PORT);
    }

    /** Come sopra, con un'altra porta di scoperta: serve solo ai collaudi. */
    static List<Stream> find(Link link, String ip, Login login, int discoveryPort)
            throws Failure {
        Onvif search = new Onvif(link, ip, login);
        List<String> services = search.discover(discoveryPort);
        if (services.isEmpty()) {
            services.add("http://" + ip + DEVICE_PATH);
        }
        String device = search.firstAnswering(services);
        try {
            return search.streams(search.mediaService(device));
        } catch (Failure failure) {
            throw failure;
        } catch (IOException error) {
            throw new Failure(Problem.SILENT);
        }
    }

    // ---------------------------------------------------------------- dove sta il servizio

    /** Indirizzi del servizio annunciati dalla telecamera stessa; vuoto se non risponde. */
    private List<String> discover(int port) {
        List<String> found = new ArrayList<String>();
        try (DatagramSocket socket = link.udp()) {
            InetAddress camera = link.resolve(ip);
            InetAddress group = link.resolve(DISCOVERY_GROUP);
            for (int round = 0; round < PROBE_ROUNDS && found.isEmpty(); round++) {
                sendProbe(socket, camera, port);
                sendProbe(socket, group, port);
                listen(socket, camera, found);
            }
        } catch (IOException ignored) {
            // Senza UDP resta l'indirizzo normale del servizio
        }
        return found;
    }

    private static void sendProbe(DatagramSocket socket, InetAddress target, int port) {
        byte[] probe = NetworkScanner.buildOnvifProbe();
        try {
            socket.send(new DatagramPacket(probe, probe.length, target, port));
        } catch (IOException ignored) {
            // Molte reti bloccano il multicast: può bastare la domanda diretta
        }
    }

    private void listen(DatagramSocket socket, InetAddress camera, List<String> found)
            throws IOException {
        byte[] buffer = new byte[16384];
        long end = System.nanoTime() + PROBE_WAIT_MS * 1000000L;
        int left = PROBE_WAIT_MS;
        while (found.isEmpty() && left > 0) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            socket.setSoTimeout(left);
            try {
                socket.receive(packet);
            } catch (SocketTimeoutException timeout) {
                return;
            }
            // Alla domanda di gruppo rispondono tutte le telecamere della rete: conta solo questa
            if (packet.getAddress().equals(camera)) {
                readMatch(new String(buffer, 0, packet.getLength(), StandardCharsets.UTF_8), found);
            }
            left = (int) ((end - System.nanoTime()) / 1000000L);
        }
    }

    private void readMatch(String text, List<String> found) {
        List<Node> matches = Node.parse(text).all("ProbeMatch");
        // Meglio gli indirizzi giusti; se la telecamera ne dichiara uno vecchio o di un'altra
        // rete, la porta e il percorso valgono lo stesso
        for (boolean strict : new boolean[] {true, false}) {
            for (Node match : matches) {
                for (String address : match.textOf("XAddrs").split("\\s+")) {
                    String service = onCamera(address, strict);
                    if (service != null && !found.contains(service)
                            && found.size() < MAX_SERVICES) {
                        found.add(service);
                    }
                }
            }
            if (!found.isEmpty()) {
                return;
            }
        }
    }

    /**
     * Indirizzo di un servizio riportato sulla telecamera: ne tengo porta e percorso, mai l'host.
     * Null se non è un indirizzo http o se, con strict, dichiara di stare su un altro apparecchio.
     */
    private String onCamera(String address, boolean strict) {
        try {
            URL url = new URL(address.trim());
            boolean usable = url.getProtocol().equalsIgnoreCase("http") && url.getPort() <= 65535
                && (!strict || url.getHost().equals(ip));
            if (!usable) {
                return null;
            }
            String port = "";
            if (url.getPort() > 0) {
                port = ":" + url.getPort();
            }
            String file = url.getFile();
            if (!file.startsWith("/")) {
                file = "/" + file;
            }
            return "http://" + ip + port + file;
        } catch (MalformedURLException error) {
            return null;
        }
    }

    /**
     * Primo indirizzo da cui risponde davvero un servizio ONVIF. La domanda è l'ora, che è aperta
     * a tutti: così leggo l'orologio della telecamera senza mandare ancora nessuna credenziale.
     */
    private String firstAnswering(List<String> services) throws Failure {
        for (String service : services) {
            try {
                Reply reply = post(service, DEVICE_NS + "/GetSystemDateAndTime",
                    "<GetSystemDateAndTime xmlns=\"" + DEVICE_NS + "\"/>", false, null);
                if (reply.isSoap() || reply.code == HttpURLConnection.HTTP_UNAUTHORIZED) {
                    clockShift = readClock(reply.xml);
                    return service;
                }
            } catch (IOException ignored) {
                // Qui non risponde nessuno: passo al prossimo indirizzo annunciato
            }
        }
        throw new Failure(Problem.SILENT);
    }

    /**
     * Molte telecamere hanno l'orologio sbagliato e rifiutano le credenziali che non portano la
     * loro ora: lo scarto serve a scriverle come se le aspettano. Zero se non la dicono.
     */
    private static long readClock(Node xml) {
        Node utc = xml.first("UTCDateTime");
        if (utc == null) {
            return 0;
        }
        try {
            LocalDateTime time = LocalDateTime.of(utc.numberOf("Year"), utc.numberOf("Month"),
                utc.numberOf("Day"), utc.numberOf("Hour"), utc.numberOf("Minute"),
                utc.numberOf("Second"));
            return time.toInstant(ZoneOffset.UTC).toEpochMilli() - System.currentTimeMillis();
        } catch (DateTimeException error) {
            return 0;
        }
    }

    // ---------------------------------------------------------------- flussi

    /** Indirizzo del servizio che conosce i flussi; spesso è diverso da quello principale. */
    private String mediaService(String device) throws Failure {
        Node xml;
        try {
            xml = ask(device, DEVICE_NS + "/GetCapabilities", "<GetCapabilities xmlns=\""
                + DEVICE_NS + "\"><Category>Media</Category></GetCapabilities>");
        } catch (Failure refused) {
            throw refused;
        } catch (IOException error) {
            return device;
        }
        Node media = xml.first("Media");
        String address = null;
        if (media != null) {
            address = onCamera(media.textOf("XAddr"), false);
        }
        if (address == null) {
            return device;
        }
        return address;
    }

    private List<Stream> streams(String media) throws IOException {
        Node xml = ask(media, MEDIA_NS + "/GetProfiles",
            "<GetProfiles xmlns=\"" + MEDIA_NS + "\"/>");
        List<Stream> found = new ArrayList<Stream>();
        int asked = 0;
        for (Node profile : xml.all("Profiles")) {
            String token = profile.attribute("token");
            if (token.isEmpty() || asked == MAX_PROFILES) {
                continue;
            }
            asked = asked + 1;
            try {
                String url = streamUrl(media, token);
                if (url != null && !contains(found, url)) {
                    found.add(describe(profile, url));
                }
            } catch (IOException error) {
                // Se un flusso c'è già, quello vale anche se la telecamera ha smesso di rispondere
                if (found.isEmpty()) {
                    throw error;
                }
                break;
            }
        }
        if (found.isEmpty()) {
            throw new Failure(Problem.NO_STREAM);
        }
        Collections.sort(found, new Comparator<Stream>() {
            @Override
            public int compare(Stream first, Stream second) {
                int byCodec = Integer.compare(rank(first), rank(second));
                if (byCodec != 0) {
                    return byCodec;
                }
                return Long.compare((long) second.width * second.height,
                    (long) first.width * first.height);
            }
        });
        return found;
    }

    private static boolean contains(List<Stream> found, String url) {
        for (Stream stream : found) {
            if (stream.url.equals(url)) {
                return true;
            }
        }
        return false;
    }

    /** Prima i formati che ogni telefono sa leggere. */
    private static int rank(Stream stream) {
        if (stream.codec.equals("H.264")) {
            return 0;
        }
        if (stream.codec.equals("H.265")) {
            return 1;
        }
        if (stream.codec.isEmpty()) {
            return 2;
        }
        return 3;
    }

    private static Stream describe(Node profile, String url) {
        String codec = "";
        int width = 0;
        int height = 0;
        // Anche l'audio ha il suo "Encoding": guardo solo dentro la configurazione del video
        Node video = profile.first("VideoEncoderConfiguration");
        if (video != null) {
            codec = codecName(video.textOf("Encoding"));
            width = video.numberOf("Width");
            height = video.numberOf("Height");
        }
        return new Stream(url, codec, width, height,
            NetworkScanner.clean(profile.childText("Name"), 40));
    }

    private static String codecName(String encoding) {
        String plain = encoding.toUpperCase(Locale.ROOT).replace(".", "");
        if (plain.equals("H264")) {
            return "H.264";
        }
        if (plain.equals("H265") || plain.equals("HEVC")) {
            return "H.265";
        }
        if (plain.equals("JPEG") || plain.equals("MJPEG")) {
            return "MJPEG";
        }
        return "";
    }

    /** Indirizzo del flusso di un profilo, null se la telecamera non ne indica uno RTSP. */
    private String streamUrl(String media, String token) throws IOException {
        Node xml = ask(media, MEDIA_NS + "/GetStreamUri", "<GetStreamUri xmlns=\"" + MEDIA_NS
            + "\"><StreamSetup><Stream xmlns=\"" + SCHEMA_NS + "\">RTP-Unicast</Stream>"
            + "<Transport xmlns=\"" + SCHEMA_NS + "\"><Protocol>RTSP</Protocol></Transport>"
            + "</StreamSetup><ProfileToken>" + escape(token) + "</ProfileToken></GetStreamUri>");
        // Qualche telecamera codifica la "&" due volte: in un indirizzo vero "&amp;" non esiste
        String uri = NetworkScanner.clean(xml.textOf("Uri"), MAX_URL).replace("&amp;", "&")
            .replace(" ", "%20");
        if (!uri.toLowerCase(Locale.ROOT).startsWith(RTSP)) {
            return null;
        }
        int end = RTSP.length();
        while (end < uri.length() && "/?#".indexOf(uri.charAt(end)) < 0) {
            end = end + 1;
        }
        // L'apparecchio può dichiarare un indirizzo vecchio o di un'altra rete: le credenziali
        // dell'utente non devono finire altrove, quindi l'host resta quello interrogato
        String server = uri.substring(RTSP.length(), end);
        server = server.substring(server.lastIndexOf('@') + 1);
        String port = server.substring(server.lastIndexOf(':') + 1);
        boolean explicit = server.lastIndexOf(':') > server.lastIndexOf(']')
            && port.matches("[0-9]{1,5}") && Integer.parseInt(port) > 0
            && Integer.parseInt(port) <= 65535;
        String path = uri.substring(end);
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        if (explicit) {
            return RTSP + ip + ":" + port + path;
        }
        return RTSP + ip + path;
    }

    // ---------------------------------------------------------------- richieste

    /** Risposta della telecamera: codice HTTP, richieste di accesso e contenuto. */
    private static class Reply {
        final int code;
        final List<String> challenges = new ArrayList<String>();
        Node xml = Node.parse("");

        Reply(int code) {
            this.code = code;
        }

        boolean isSoap() {
            return xml.first("Envelope") != null;
        }

        /** Vero se la telecamera non lascia entrare: con il codice HTTP o con un errore SOAP. */
        boolean isRefused() {
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED) {
                return true;
            }
            Node fault = xml.first("Fault");
            if (fault == null) {
                return false;
            }
            String text = fault.allText().toLowerCase(Locale.ROOT);
            return text.contains("notauthorized") || text.contains("not authorized")
                || text.contains("failedauthentication");
        }
    }

    /**
     * Domanda con le credenziali dell'utente, se le ha scritte. Se la telecamera le vuole
     * nell'HTTP rispondo alla sua richiesta una volta sola; una seconda soltanto se dice che il
     * codice era scaduto, cioè che la password non c'entrava.
     */
    private Node ask(String endpoint, String action, String body) throws IOException {
        Reply reply = post(endpoint, action, body, !login.isEmpty() && !httpLogin, null);
        int answers = 0;
        while (reply.code == HttpURLConnection.HTTP_UNAUTHORIZED && !login.isEmpty()) {
            Login.Challenge challenge = Login.choose(reply.challenges);
            boolean allowed = challenge != null
                && (answers == 0 || (answers == 1 && challenge.isStale()));
            if (!allowed) {
                break;
            }
            answers = answers + 1;
            // Da qui in poi niente credenziali nel SOAP: le regole ONVIF chiedono una sola via
            httpLogin = true;
            reply = post(endpoint, action, body, false, challenge);
        }
        if (reply.isRefused()) {
            if (login.isEmpty()) {
                throw new Failure(Problem.PASSWORD_NEEDED);
            }
            throw new Failure(Problem.PASSWORD_WRONG);
        }
        return reply.xml;
    }

    private Reply post(String endpoint, String action, String body, boolean soapLogin,
                       Login.Challenge challenge) throws IOException {
        URL url = new URL(endpoint);
        byte[] payload = envelope(body, soapLogin).getBytes(StandardCharsets.UTF_8);
        HttpURLConnection connection = link.http(url);
        try {
            connection.setConnectTimeout(CONNECT_MS);
            connection.setReadTimeout(READ_MS);
            // Niente rinvii: si parla solo con l'indirizzo della telecamera
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setDoOutput(true);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type",
                "application/soap+xml; charset=utf-8; action=\"" + action + "\"");
            // Alcune telecamere si confondono se la connessione viene riusata
            connection.setRequestProperty("Connection", "close");
            if (challenge != null) {
                connection.setRequestProperty("Authorization",
                    challenge.answer(login, "POST", url.getFile()));
            }
            try (OutputStream out = connection.getOutputStream()) {
                out.write(payload);
            }
            Reply reply = new Reply(connection.getResponseCode());
            for (Map.Entry<String, List<String>> field : connection.getHeaderFields().entrySet()) {
                if ("WWW-Authenticate".equalsIgnoreCase(field.getKey())) {
                    reply.challenges.addAll(field.getValue());
                }
            }
            InputStream stream = connection.getErrorStream();
            if (reply.code >= 200 && reply.code < 300) {
                stream = connection.getInputStream();
            }
            if (stream != null) {
                reply.xml = Node.parse(read(stream));
            }
            return reply;
        } catch (RuntimeException error) {
            // Intestazioni che Android rifiuta, per esempio con lettere accentate
            throw new IOException(error);
        } finally {
            connection.disconnect();
        }
    }

    private static String read(InputStream source) throws IOException {
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        long end = System.nanoTime() + WHOLE_READ_MS * 1000000L;
        try (InputStream stream = source) {
            int count = stream.read(chunk);
            while (count >= 0 && text.size() < MAX_BYTES && System.nanoTime() < end) {
                text.write(chunk, 0, count);
                count = stream.read(chunk);
            }
        }
        return new String(text.toByteArray(), StandardCharsets.UTF_8);
    }

    private String envelope(String body, boolean soapLogin) {
        String header = "";
        if (soapLogin) {
            header = "<s:Header>" + security() + "</s:Header>";
        }
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><s:Envelope xmlns:s=\"" + SOAP_NS + "\">"
            + header + "<s:Body>" + body + "</s:Body></s:Envelope>";
    }

    /** Credenziali dentro il messaggio: la password non viaggia, solo un'impronta con l'ora. */
    private String security() {
        byte[] nonce = new byte[NONCE_LENGTH];
        new SecureRandom().nextBytes(nonce);
        String created = TIMESTAMP.format(Instant.now().plusMillis(clockShift));
        byte[] digest;
        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            sha1.update(nonce);
            sha1.update(created.getBytes(StandardCharsets.UTF_8));
            digest = sha1.digest(login.password.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException error) {
            // SHA-1 c'è su ogni Android e su ogni Java
            throw new IllegalStateException(error);
        }
        return "<wsse:Security s:mustUnderstand=\"1\" xmlns:wsse=\"" + WSS
            + "wssecurity-secext-1.0.xsd\" xmlns:wsu=\"" + WSS + "wssecurity-utility-1.0.xsd\">"
            + "<wsse:UsernameToken><wsse:Username>" + escape(login.user) + "</wsse:Username>"
            + "<wsse:Password Type=\"" + WSS + "username-token-profile-1.0#PasswordDigest\">"
            + Base64.getEncoder().encodeToString(digest) + "</wsse:Password>"
            + "<wsse:Nonce EncodingType=\"" + WSS + "soap-message-security-1.0#Base64Binary\">"
            + Base64.getEncoder().encodeToString(nonce) + "</wsse:Nonce>"
            + "<wsu:Created>" + created + "</wsu:Created></wsse:UsernameToken></wsse:Security>";
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&apos;");
    }

    // ---------------------------------------------------------------- XML

    /**
     * Elemento XML, quanto basta per leggere le risposte di una telecamera. Sta al posto di un
     * parser vero perché non segue DTD né entità esterne, e perché regge gli errori comuni, come
     * una "&" non codificata in un indirizzo. I nomi sono senza prefisso: ogni marca usa i suoi.
     */
    private static class Node {
        private static final int MAX_DEPTH = 64;
        private static final int MAX_NODES = 20000;
        private static final int MAX_TAG = 4096;
        private static final Pattern ATTRIBUTE =
            Pattern.compile("([^\\s=/\"']+)\\s*=\\s*(\"[^\"]*\"|'[^']*')");
        private static final Pattern ENTITY =
            Pattern.compile("&(amp|lt|gt|quot|apos|#[0-9]{1,6}|#x[0-9a-fA-F]{1,5});");

        private final String name;
        private final Map<String, String> attributes = new HashMap<String, String>();
        private final List<Node> children = new ArrayList<Node>();
        private final StringBuilder text = new StringBuilder();

        private Node(String name) {
            this.name = name;
        }

        /** Legge un testo XML in una passata sola. Ciò che è scritto male viene saltato. */
        static Node parse(String xml) {
            Node root = new Node("");
            List<Node> open = new ArrayList<Node>();
            open.add(root);
            int nodes = 0;
            int at = 0;
            while (at < xml.length() && nodes < MAX_NODES) {
                Node current = open.get(open.size() - 1);
                int tag = xml.indexOf('<', at);
                if (tag < 0) {
                    tag = xml.length();
                }
                current.text.append(unescape(xml.substring(at, tag)));
                int end;
                if (xml.startsWith("<![CDATA[", tag)) {
                    end = endOf(xml, "]]>", tag);
                    current.text.append(xml, Math.min(tag + 9, end - 3), end - 3);
                } else if (xml.startsWith("<!--", tag)) {
                    end = endOf(xml, "-->", tag);
                } else if (xml.startsWith("<!", tag) || xml.startsWith("<?", tag)) {
                    end = endOf(xml, ">", tag);
                } else {
                    end = endOfTag(xml, tag);
                    String body = "";
                    if (end > tag + 2) {
                        body = xml.substring(tag + 1, end - 1);
                    }
                    if (body.startsWith("/")) {
                        close(open, localName(body.substring(1).trim()));
                    } else if (!body.isEmpty()) {
                        Node node = readTag(body);
                        nodes = nodes + 1;
                        current.children.add(node);
                        if (!body.endsWith("/") && open.size() < MAX_DEPTH) {
                            open.add(node);
                        }
                    }
                }
                at = end;
            }
            return root;
        }

        /** Posizione dopo il segno cercato, oppure la fine del testo aumentata del segno. */
        private static int endOf(String xml, String mark, int from) {
            int found = xml.indexOf(mark, from);
            if (found < 0) {
                return xml.length() + mark.length();
            }
            return found + mark.length();
        }

        /** Posizione dopo la ">" che chiude il tag; quelle fra apici non contano. */
        private static int endOfTag(String xml, int from) {
            char quote = 0;
            for (int at = from; at < xml.length(); at++) {
                char letter = xml.charAt(at);
                if (quote != 0) {
                    if (letter == quote) {
                        quote = 0;
                    }
                } else if (letter == '"' || letter == '\'') {
                    quote = letter;
                } else if (letter == '>') {
                    return at + 1;
                }
            }
            return xml.length() + 1;
        }

        private static void close(List<Node> open, String name) {
            for (int index = open.size() - 1; index > 0; index--) {
                if (open.get(index).name.equals(name)) {
                    open.subList(index, open.size()).clear();
                    return;
                }
            }
        }

        private static Node readTag(String body) {
            int end = 0;
            while (end < body.length() && " \t\r\n/".indexOf(body.charAt(end)) < 0) {
                end = end + 1;
            }
            Node node = new Node(localName(body.substring(0, end)));
            if (body.length() <= MAX_TAG) {
                Matcher matcher = ATTRIBUTE.matcher(body.substring(end));
                while (matcher.find()) {
                    String value = matcher.group(2);
                    node.attributes.put(localName(matcher.group(1)),
                        unescape(value.substring(1, value.length() - 1)));
                }
            }
            return node;
        }

        private static String localName(String name) {
            return name.substring(name.indexOf(':') + 1);
        }

        /** Una "&" che non apre un'entità conosciuta resta com'è. */
        private static String unescape(String text) {
            if (text.indexOf('&') < 0) {
                return text;
            }
            StringBuilder out = new StringBuilder();
            Matcher matcher = ENTITY.matcher(text);
            int from = 0;
            while (matcher.find()) {
                out.append(text, from, matcher.start());
                String code = matcher.group(1);
                if (code.startsWith("#x")) {
                    out.appendCodePoint(Integer.parseInt(code.substring(2), 16));
                } else if (code.startsWith("#")) {
                    out.appendCodePoint(Integer.parseInt(code.substring(1)));
                } else if (code.equals("amp")) {
                    out.append('&');
                } else if (code.equals("lt")) {
                    out.append('<');
                } else if (code.equals("gt")) {
                    out.append('>');
                } else if (code.equals("quot")) {
                    out.append('"');
                } else {
                    out.append('\'');
                }
                from = matcher.end();
            }
            return out.append(text, from, text.length()).toString();
        }

        /** Tutti gli elementi con quel nome, a qualunque profondità. */
        List<Node> all(String wanted) {
            List<Node> found = new ArrayList<Node>();
            collect(wanted, found);
            return found;
        }

        private void collect(String wanted, List<Node> found) {
            for (Node child : children) {
                if (child.name.equals(wanted)) {
                    found.add(child);
                }
                child.collect(wanted, found);
            }
        }

        /** Il primo elemento con quel nome, oppure null. */
        Node first(String wanted) {
            for (Node child : children) {
                if (child.name.equals(wanted)) {
                    return child;
                }
                Node inner = child.first(wanted);
                if (inner != null) {
                    return inner;
                }
            }
            return null;
        }

        /** Testo del primo elemento con quel nome, vuoto se manca. */
        String textOf(String wanted) {
            Node node = first(wanted);
            if (node == null) {
                return "";
            }
            return node.text.toString().trim();
        }

        /** Come textOf, ma solo fra i figli diretti. */
        String childText(String wanted) {
            for (Node child : children) {
                if (child.name.equals(wanted)) {
                    return child.text.toString().trim();
                }
            }
            return "";
        }

        int numberOf(String wanted) {
            String digits = textOf(wanted);
            if (digits.matches("[0-9]{1,5}")) {
                return Integer.parseInt(digits);
            }
            return 0;
        }

        String attribute(String wanted) {
            String value = attributes.get(wanted);
            if (value == null) {
                return "";
            }
            return value;
        }

        String allText() {
            StringBuilder all = new StringBuilder(text);
            for (Node child : children) {
                all.append(' ').append(child.allText());
            }
            return all.toString();
        }
    }
}
