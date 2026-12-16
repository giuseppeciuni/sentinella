package com.ciunix.sentinella;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Riceve il video di una telecamera propria con il protocollo RTSP, tutto dentro una sola
 * connessione TCP: passa anche dove il Wi-Fi scarta i pacchetti UDP.
 * Non si usa il lettore di Android perché apre le connessioni in un processo di sistema: lì il
 * vincolo al Wi-Fi non vale, le password con caratteri speciali non passano e l'audio G.711,
 * il più comune nelle telecamere, non si sente.
 * Le credenziali sono solo quelle scritte dall'utente e si mandano una volta: se la telecamera
 * le rifiuta ci si ferma.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Rtsp {

    /** Perché il video non parte o si è interrotto. */
    enum Problem {
        /** Il telefono non è collegato a un Wi-Fi. */
        NO_WIFI,
        /** Indirizzo scritto male. */
        BAD_ADDRESS,
        /** L'indirizzo porta fuori dalla rete locale: lì le credenziali non vanno mandate. */
        NOT_LOCAL,
        /** A quell'indirizzo non risponde nessuno. */
        SILENT,
        /** L'apparecchio c'è, ma quella porta è chiusa. */
        REFUSED,
        /** La porta è aperta, ma chi risponde non parla RTSP. */
        NOT_RTSP,
        /** La telecamera vuole nome utente e password e l'utente non li ha scritti. */
        PASSWORD_NEEDED,
        /** La telecamera non accetta le credenziali scritte dall'utente. */
        PASSWORD_WRONG,
        /** Credenziali giuste, ma senza il diritto di vedere il video. */
        FORBIDDEN,
        /** La telecamera non conosce quel percorso. */
        WRONG_PATH,
        /** Troppe persone collegate, o telecamera occupata. */
        BUSY,
        /** Il flusso non contiene un video, o la telecamera rifiuta di mandarlo. */
        NO_VIDEO,
        /** Video in un formato che non so leggere. */
        UNSUPPORTED,
        /** Il video c'era e si è interrotto. */
        LOST
    }

    /** Il video non parte o si è interrotto, e perché. */
    static class Failure extends IOException {
        private static final long serialVersionUID = 1L;
        final Problem problem;
        /** Risposta della telecamera o formato, per la grafica tecnica; vuoto se non c'è. */
        final String detail;

        Failure(Problem problem, String detail) {
            super(problem + " " + detail);
            this.problem = problem;
            this.detail = detail;
        }
    }

    /** Ciò che serve a preparare il decodificatore video. */
    static class Video {
        /** Nome da mostrare: "H.264", "H.265". */
        final String codec;
        /** Tipo per MediaCodec: "video/avc", "video/hevc". */
        final String mime;
        final int width;
        final int height;
        /** Forma dei pixel: 1 e 1 se sono quadrati, come quasi sempre. */
        final int pixelWidth;
        final int pixelHeight;
        /** Parametri iniziali in formato Annex-B: un elemento per ogni csd-N di MediaCodec. */
        final byte[][] setup;

        Video(String codec, String mime, int[] size, byte[][] setup) {
            this.codec = codec;
            this.mime = mime;
            this.width = size[0];
            this.height = size[1];
            this.pixelWidth = size[2];
            this.pixelHeight = size[3];
            this.setup = setup;
        }
    }

    /** Ciò che serve a riprodurre l'audio. */
    static class Audio {
        /** Nome da mostrare: "AAC", "G.711". */
        final String codec;
        /** Tipo per MediaCodec; vuoto se i dati sono già campioni PCM a 16 bit little endian. */
        final String mime;
        final int rate;
        final int channels;
        /** csd-0 di MediaCodec; vuoto se non serve. */
        final byte[] setup;

        Audio(String codec, String mime, int rate, int channels, byte[] setup) {
            this.codec = codec;
            this.mime = mime;
            this.rate = rate;
            this.channels = channels;
            this.setup = setup;
        }
    }

    /** Riceve il flusso, sempre dal thread che ha chiamato play. */
    interface Listener {
        /** Prima del primo fotogramma, e di nuovo ogni volta che cambia la risoluzione. */
        void onVideoFormat(Video video);

        /** Una volta sola, prima dei dati. Non arriva se l'audio manca o non lo so leggere. */
        void onAudioFormat(Audio audio);

        /**
         * Un fotogramma completo in formato Annex-B. Il primo è sempre un fotogramma chiave, e
         * ogni fotogramma chiave porta con sé i parametri: si può ripartire da uno qualunque.
         */
        void onVideo(byte[] unit, long timeUs, boolean key);

        /** Un blocco AAC senza intestazione, oppure campioni PCM a 16 bit little endian. */
        void onAudio(byte[] data, long timeUs);
    }

    // ---------------------------------------------------------------- indirizzo

    /** Indirizzo di un flusso, con le credenziali eventualmente scritte al suo interno. */
    static class Address {
        static final int USUAL_PORT = 554;
        private static final String SCHEME = "rtsp://";
        private static final String PLAIN =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~";

        final String host;
        final int port;
        /** Percorso e parametri, sempre con la barra iniziale. */
        final String path;
        final Login login;

        Address(String host, int port, String path, Login login) {
            this.host = host;
            this.port = port;
            this.path = path;
            this.login = login;
        }

        /** Legge un indirizzo scritto a mano o copiato da un manuale; null se non ha senso. */
        static Address parse(String text) {
            String whole = text.trim();
            if (!whole.toLowerCase(Locale.ROOT).startsWith(SCHEME)) {
                return null;
            }
            String rest = whole.substring(SCHEME.length());
            for (int index = 0; index < rest.length(); index++) {
                if (rest.charAt(index) < ' ' || rest.charAt(index) == 127) {
                    return null;
                }
            }
            int slash = rest.indexOf('/');
            if (slash < 0) {
                slash = rest.length();
            }
            Address address = split(rest, rest.lastIndexOf('@', slash), slash);
            int at = rest.lastIndexOf('@');
            if (address == null && at > slash) {
                // Password con una barra, scritta senza codificarla: comincia tutto più avanti
                slash = rest.indexOf('/', at);
                if (slash < 0) {
                    slash = rest.length();
                }
                address = split(rest, at, slash);
            }
            return address;
        }

        private static Address split(String rest, int at, int slash) {
            String where = rest.substring(at + 1, slash);
            String host = where;
            String port = "";
            int colon = where.lastIndexOf(':');
            if (where.startsWith("[")) {
                int end = where.indexOf(']');
                if (end < 0 || (end + 1 < where.length() && colon != end + 1)) {
                    return null;
                }
                host = where.substring(1, end);
                port = where.substring(Math.min(end + 2, where.length()));
            } else if (colon >= 0) {
                host = where.substring(0, colon);
                port = where.substring(colon + 1);
            }
            int number = USUAL_PORT;
            if (port.matches("[0-9]{1,5}")) {
                number = Integer.parseInt(port);
            } else if (!port.isEmpty()) {
                return null;
            }
            boolean six = where.startsWith("[") && host.matches("[0-9A-Fa-f:.]+(%[0-9A-Za-z]+)?");
            if (number < 1 || number > 65535 || (!six && !host.matches("[0-9A-Za-z._-]+"))) {
                return null;
            }
            String path = rest.substring(slash).trim().replace(" ", "%20");
            if (path.isEmpty()) {
                path = "/";
            }
            Login login = Login.NONE;
            if (at >= 0) {
                String pair = rest.substring(0, at);
                int middle = pair.indexOf(':');
                if (middle < 0) {
                    login = new Login(decode(pair), "");
                } else {
                    login = new Login(decode(pair.substring(0, middle)),
                        decode(pair.substring(middle + 1)));
                }
            }
            return new Address(host, number, path, login);
        }

        /** Lo stesso flusso su un apparecchio che ha cambiato indirizzo. */
        Address withHost(String other) {
            return new Address(other, port, path, login);
        }

        private String place() {
            if (host.indexOf(':') >= 0) {
                return "[" + host + "]:" + port + path;
            }
            return host + ":" + port + path;
        }

        /** Indirizzo da mostrare, da salvare e da chiedere: mai con le credenziali. */
        String text() {
            return SCHEME + place();
        }

        /** Indirizzo con le credenziali, per un lettore esterno: chi lo riceve le può leggere. */
        String textWith(Login own) {
            if (own.isEmpty()) {
                return text();
            }
            String pair = encode(own.user);
            if (!own.password.isEmpty()) {
                pair = pair + ":" + encode(own.password);
            }
            return SCHEME + pair + "@" + place();
        }

        private static String encode(String text) {
            StringBuilder out = new StringBuilder();
            for (byte part : text.getBytes(StandardCharsets.UTF_8)) {
                if (PLAIN.indexOf((char) (part & 0xFF)) >= 0) {
                    out.append((char) part);
                } else {
                    out.append(String.format(Locale.ROOT, "%%%02X", part & 0xFF));
                }
            }
            return out.toString();
        }

        /** Riporta %21 a "!"; un "%" che non introduce un codice resta com'è. */
        private static String decode(String text) {
            byte[] source = text.getBytes(StandardCharsets.UTF_8);
            byte[] out = new byte[source.length];
            int count = 0;
            int at = 0;
            while (at < source.length) {
                int high = -1;
                int low = -1;
                if (source[at] == '%' && at + 2 < source.length) {
                    high = Character.digit(source[at + 1], 16);
                    low = Character.digit(source[at + 2], 16);
                }
                if (high >= 0 && low >= 0) {
                    out[count] = (byte) (high * 16 + low);
                    at = at + 3;
                } else {
                    out[count] = source[at];
                    at = at + 1;
                }
                count = count + 1;
            }
            return new String(out, 0, count, StandardCharsets.UTF_8);
        }
    }

    /**
     * Percorsi che le marche più diffuse documentano per il flusso principale. Servono solo a
     * proporre un indirizzo da controllare: l'app non li prova da sé.
     */
    private static final String[][] USUAL_PATHS = {
        {"hikvision", "/Streaming/Channels/101"},
        {"hilook", "/Streaming/Channels/101"},
        {"annke", "/Streaming/Channels/101"},
        {"ezviz", "/Streaming/Channels/101"},
        {"dahua", "/cam/realmonitor?channel=1&subtype=0"},
        {"amcrest", "/cam/realmonitor?channel=1&subtype=0"},
        {"lorex", "/cam/realmonitor?channel=1&subtype=0"},
        {"imou", "/cam/realmonitor?channel=1&subtype=0"},
        {"reolink", "/h264Preview_01_main"},
        {"tp-link", "/stream1"},
        {"tapo", "/stream1"},
        {"axis", "/axis-media/media.amp"},
        {"foscam", "/videoMain"},
        {"uniview", "/media/video1"},
        {"vivotek", "/live.sdp"},
        {"hanwha", "/profile2/media.smp"}
    };

    /** Percorso consueto per una marca, vuoto se non la conosco. */
    static String usualPath(String vendor) {
        String lower = vendor.toLowerCase(Locale.ROOT);
        for (String[] pair : USUAL_PATHS) {
            if (lower.contains(pair[0])) {
                return pair[1];
            }
        }
        return "";
    }

    /** Vero per gli indirizzi che non escono mai su Internet. */
    static boolean isLocal(InetAddress address) {
        if (address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()) {
            return true;
        }
        byte[] raw = address.getAddress();
        if (raw.length == 16) {
            return (raw[0] & 0xFE) == 0xFC;
        }
        // 100.64.0.0/10: riservato a chi condivide un indirizzo pubblico fra più clienti
        return (raw[0] & 0xFF) == 100 && (raw[1] & 0xC0) == 64;
    }

    // ---------------------------------------------------------------- descrizione del flusso

    /** Una traccia, come la descrive la telecamera (SDP). */
    static class Media {
        final String type;
        String codec = "";
        int payloadType = -1;
        int clock = 0;
        int channels = 1;
        String control = "";
        /** Vero se è l'audio che la telecamera vorrebbe ricevere, non quello che manda. */
        boolean inward = false;
        final Map<String, String> options = new HashMap<String, String>();

        private Media(String type) {
            this.type = type;
        }

        private void read(String name) {
            String[] parts = name.trim().split("/");
            codec = parts[0].toUpperCase(Locale.ROOT);
            if (parts.length > 1) {
                clock = number(parts[1], 0);
            }
            if (parts.length > 2) {
                channels = Math.max(1, number(parts[2], 1));
            }
        }

        private String option(String name) {
            String value = options.get(name);
            if (value == null) {
                return "";
            }
            return value;
        }

        private boolean isVideo() {
            return type.equals("video");
        }

        private boolean isKnown() {
            if (isVideo()) {
                return codec.equals("H264") || codec.equals("H265");
            }
            return type.equals("audio") && !inward && clock > 0 && (codec.equals("PCMU")
                || codec.equals("PCMA") || codec.equals("MPEG4-GENERIC"));
        }
    }

    /** Formati che non hanno bisogno di presentarsi: il numero basta (RFC 3551). */
    private static final String[][] STATIC_TYPES = {
        {"0", "PCMU/8000"}, {"8", "PCMA/8000"}, {"14", "MPA/90000"}, {"26", "JPEG/90000"},
        {"32", "MPV/90000"}, {"33", "MP2T/90000"}
    };

    private static int number(String text, int fallback) {
        String digits = text.trim();
        if (digits.matches("[0-9]{1,9}")) {
            return Integer.parseInt(digits);
        }
        return fallback;
    }

    /** Tracce descritte dalla telecamera. La prima, di tipo vuoto, vale per tutto il flusso. */
    static List<Media> describe(String text) {
        List<Media> all = new ArrayList<Media>();
        Media current = new Media("");
        all.add(current);
        for (String line : text.split("[\r\n]+")) {
            if (line.startsWith("m=")) {
                String[] parts = line.substring(2).trim().split("\\s+");
                current = new Media(parts[0].toLowerCase(Locale.ROOT));
                if (parts.length > 3) {
                    current.payloadType = number(parts[3], -1);
                }
                for (String[] known : STATIC_TYPES) {
                    if (known[0].equals(String.valueOf(current.payloadType))) {
                        current.read(known[1]);
                    }
                }
                all.add(current);
            } else if (line.startsWith("a=control:")) {
                current.control = line.substring(10).trim();
            } else if (line.startsWith("a=sendonly")) {
                // Nel verso della telecamera: è l'audio per parlare attraverso di lei
                current.inward = true;
            } else if (line.startsWith("a=rtpmap:") || line.startsWith("a=fmtp:")) {
                String[] parts = line.substring(line.indexOf(':') + 1).trim().split("\\s+", 2);
                if (parts.length == 2 && number(parts[0], -2) == current.payloadType) {
                    if (line.startsWith("a=rtpmap:")) {
                        current.read(parts[1]);
                    } else {
                        readOptions(current, parts[1]);
                    }
                }
            }
        }
        return all;
    }

    private static void readOptions(Media media, String text) {
        for (String part : text.split(";")) {
            int equals = part.indexOf('=');
            if (equals > 0) {
                media.options.put(part.substring(0, equals).trim().toLowerCase(Locale.ROOT),
                    part.substring(equals + 1).trim());
            }
        }
    }

    // ---------------------------------------------------------------- sessione

    private static final int CONNECT_MS = 5000;
    /** Quanto aspetto la risposta a una richiesta. */
    private static final int ANSWER_MS = 8000;
    /** Ogni quanto, nel silenzio, controllo se devo fermarmi. */
    private static final int TICK_MS = 500;
    /** Silenzio oltre il quale il video si considera interrotto. */
    private static final int SILENCE_MS = 10000;
    /** Attesa massima del primo fotogramma da cui si può cominciare. */
    private static final int FIRST_MS = 20000;
    private static final int MAX_LINE = 8192;
    private static final int MAX_BODY = 64 * 1024;
    /** Righe senza senso tollerate prima di concludere che la connessione è rovinata. */
    private static final int MAX_NOISE = 200;
    private static final byte[] NOTHING = new byte[0];

    /** Risposta della telecamera. I nomi delle intestazioni sono in minuscolo. */
    private static class Reply {
        int status = 0;
        String reason = "";
        final Map<String, List<String>> headers = new HashMap<String, List<String>>();
        String body = "";

        String header(String name) {
            List<String> values = all(name);
            if (values.isEmpty()) {
                return "";
            }
            return values.get(0);
        }

        List<String> all(String name) {
            List<String> values = headers.get(name);
            if (values == null) {
                return new ArrayList<String>();
            }
            return values;
        }

        String summary() {
            return NetworkScanner.clean(status + " " + reason, 60);
        }
    }

    private final Link link;
    private final Address address;
    private final Login login;
    private volatile boolean stopped = false;
    private volatile boolean playing = false;
    private volatile Socket socket = null;
    private InputStream input = null;
    private final byte[] buffer = new byte[65536];
    private int bufferAt = 0;
    private int bufferEnd = 0;
    private final byte[] packet = new byte[65536];
    private final Map<Integer, Rtp.Track> tracks = new HashMap<Integer, Rtp.Track>();
    private int videoChannel = -1;
    private Login.Challenge challenge = null;
    /** Vero se la telecamera ha già accettato queste credenziali: allora sono giuste. */
    private boolean accepted = false;
    /** Che cosa dire se la connessione cade adesso: dipende da dove si è arrivati. */
    private Problem stage = Problem.SILENT;
    private int sequence = 0;
    private String session = "";
    private int sessionSeconds = 60;
    private String aliveMethod = "OPTIONS";
    private int aliveSequence = -1;
    private boolean aliveRepeated = false;
    private String base = "";
    private long deadline = 0;
    private long nextAlive = 0;
    private long started = 0;
    private long lastVideo = 0;
    private boolean seen = false;
    private int noise = 0;

    Rtsp(Link link, Address address, Login login) {
        this.link = link;
        this.address = address;
        this.login = login;
    }

    private static long now() {
        return System.nanoTime() / 1000000L;
    }

    /** Chiude il collegamento al più presto. Si può chiamare da qualunque thread. */
    void stop() {
        stopped = true;
        Socket current = socket;
        // Durante la riproduzione si saluta la telecamera: quelle economiche reggono pochi
        // collegamenti e uno non chiuso resta occupato per un minuto
        if (current != null && !playing) {
            close(current);
        }
    }

    private static void close(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // Era già chiusa
        }
    }

    /**
     * Si collega e riceve il video finché dura. Torna normalmente solo dopo stop(); in ogni altro
     * caso lancia Failure. Va chiamato una volta sola, fuori dal thread grafico.
     */
    void play(final Listener target) throws Failure {
        Listener gate = new Listener() {
            @Override
            public void onVideoFormat(Video video) {
                if (!stopped) {
                    target.onVideoFormat(video);
                }
            }

            @Override
            public void onAudioFormat(Audio audio) {
                if (!stopped) {
                    target.onAudioFormat(audio);
                }
            }

            @Override
            public void onVideo(byte[] unit, long timeUs, boolean key) {
                seen = true;
                if (!stopped) {
                    target.onVideo(unit, timeUs, key);
                }
            }

            @Override
            public void onAudio(byte[] data, long timeUs) {
                if (!stopped) {
                    target.onAudio(data, timeUs);
                }
            }
        };
        try {
            connect();
            if (!stopped) {
                negotiate(gate);
                receive();
            }
            goodbye();
        } catch (Failure failure) {
            goodbye();
            if (!stopped) {
                throw failure;
            }
        } catch (IOException error) {
            if (!stopped) {
                throw new Failure(stage, "");
            }
        } catch (RuntimeException error) {
            // Risposta che non so interpretare: un apparecchio difettoso non deve chiudere l'app
            if (!stopped) {
                throw new Failure(stage, String.valueOf(error.getMessage()));
            }
        } finally {
            if (socket != null) {
                close(socket);
            }
        }
    }

    private void connect() throws IOException {
        InetAddress target;
        try {
            target = link.resolve(address.host);
        } catch (IOException error) {
            throw new Failure(Problem.SILENT, address.host);
        }
        if (!isLocal(target) && !link.isNear(target)) {
            throw new Failure(Problem.NOT_LOCAL, address.host);
        }
        Socket opened;
        try {
            opened = link.tcp(target, address.port, CONNECT_MS);
        } catch (IOException error) {
            // Conta il tipo di errore: il testo cambia con la lingua del sistema
            String message = String.valueOf(error.getMessage()).toLowerCase(Locale.ROOT);
            if (error instanceof ConnectException && !message.contains("unreach")
                    && !message.contains("timed out")) {
                throw new Failure(Problem.REFUSED, address.host + ":" + address.port);
            }
            throw new Failure(Problem.SILENT, address.host + ":" + address.port);
        }
        socket = opened;
        stage = Problem.NOT_RTSP;
        opened.setSoTimeout(TICK_MS);
        opened.setTcpNoDelay(true);
        input = opened.getInputStream();
    }

    /** Chiede che cosa trasmette la telecamera, sceglie video e audio e fa partire il flusso. */
    private void negotiate(Listener listener) throws IOException {
        Reply options = exchange("OPTIONS", address.text(), "");
        if (options.status == 401) {
            challenge = Login.choose(options.all("www-authenticate"));
        } else if (options.header("public").toUpperCase(Locale.ROOT).contains("GET_PARAMETER")) {
            aliveMethod = "GET_PARAMETER";
        }
        Reply described = ask("DESCRIBE", address.text(), "Accept: application/sdp\r\n");
        base = address.text();
        for (String name : new String[] {"content-location", "content-base"}) {
            if (described.header(name).toLowerCase(Locale.ROOT).startsWith("rtsp://")) {
                base = described.header(name).replace(" ", "%20");
            }
        }
        List<Media> all = describe(described.body);
        String whole = base;
        if (all.get(0).control.toLowerCase(Locale.ROOT).startsWith("rtsp://")) {
            whole = resolve(all.get(0).control);
        }
        Media video = choose(all, "video");
        int channel = 0;
        if (video == null) {
            throw new Failure(Problem.NO_VIDEO, "");
        }
        if (!video.isKnown()) {
            throw new Failure(Problem.UNSUPPORTED, shown(video.codec));
        }
        Reply ready = setUp(video, channel);
        if (ready.status != 200) {
            throw refusal(ready);
        }
        videoChannel = channelOf(ready, channel);
        tracks.put(videoChannel, videoTrack(video, listener));
        Media audio = choose(all, "audio");
        if (audio != null && audio.isKnown()) {
            channel = 2;
            ready = setUp(audio, channel);
            // Senza audio il video si vede lo stesso
            if (ready.status == 200) {
                tracks.put(channelOf(ready, channel), audioTrack(audio, listener));
            }
        }
        started = now();
        lastVideo = started;
        ask("PLAY", whole, "Range: npt=0.000-\r\n");
        base = whole;
        playing = true;
        nextAlive = now() + aliveEvery();
    }

    /** La prima traccia leggibile di quel tipo; se nessuna lo è, la prima che c'è. */
    private static Media choose(List<Media> all, String type) {
        Media fallback = null;
        for (Media media : all) {
            if (!media.type.equals(type)) {
                continue;
            }
            if (media.isKnown()) {
                return media;
            }
            if (fallback == null) {
                fallback = media;
            }
        }
        return fallback;
    }

    /** Nome da mostrare per un formato che non so leggere. */
    private static String shown(String codec) {
        if (codec.equals("JPEG")) {
            return "MJPEG";
        }
        return NetworkScanner.clean(codec, 20);
    }

    private String resolve(String control) {
        String text = control.replace(" ", "%20");
        if (text.isEmpty() || text.equals("*")) {
            return base;
        }
        if (text.toLowerCase(Locale.ROOT).startsWith("rtsp://")) {
            return text;
        }
        if (base.endsWith("/")) {
            return base + text;
        }
        return base + "/" + text;
    }

    private Reply setUp(Media media, int channel) throws IOException {
        Reply reply = request("SETUP", resolve(media.control), "Transport: RTP/AVP/TCP;unicast;"
            + "interleaved=" + channel + "-" + (channel + 1) + "\r\n");
        if (reply.status == 200) {
            String[] parts = reply.header("session").split(";");
            if (!parts[0].trim().isEmpty()) {
                session = parts[0].trim();
            }
            for (String part : parts) {
                String option = part.trim().toLowerCase(Locale.ROOT);
                if (option.startsWith("timeout=")) {
                    sessionSeconds = number(option.substring(8), sessionSeconds);
                }
            }
        }
        return reply;
    }

    /** Canale assegnato dalla telecamera, che può non essere quello chiesto. */
    private static int channelOf(Reply reply, int asked) throws Failure {
        String transport = reply.header("transport").toLowerCase(Locale.ROOT);
        for (String part : transport.split(";")) {
            if (part.trim().startsWith("interleaved=")) {
                return number(part.trim().substring(12).split("-")[0], asked);
            }
        }
        if (transport.contains("client_port")) {
            // Ha ignorato la richiesta e manderebbe i dati per un'altra strada
            throw new Failure(Problem.NO_VIDEO, "RTP/UDP");
        }
        return asked;
    }

    private static Rtp.Track videoTrack(Media media, Listener listener) {
        List<byte[]> known = new ArrayList<byte[]>();
        int clock = 90000;
        if (media.clock > 0) {
            clock = media.clock;
        }
        if (media.codec.equals("H264")) {
            known.addAll(Rtp.pieces(media.option("sprop-parameter-sets")));
            return new Rtp.H264(listener, media.payloadType, clock, known);
        }
        known.addAll(Rtp.pieces(media.option("sprop-vps")));
        known.addAll(Rtp.pieces(media.option("sprop-sps")));
        known.addAll(Rtp.pieces(media.option("sprop-pps")));
        return new Rtp.H265(listener, media.payloadType, clock, known);
    }

    private static Rtp.Track audioTrack(Media media, Listener listener) {
        if (!media.codec.equals("MPEG4-GENERIC")) {
            listener.onAudioFormat(new Audio("G.711", "", media.clock, media.channels, NOTHING));
            return new Rtp.G711(listener, media.payloadType, media.clock,
                media.codec.equals("PCMA"));
        }
        byte[] config = Rtp.aacConfig(media.option("config"), media.clock, media.channels);
        int[] lengths = {number(media.option("sizelength"), 0),
            number(media.option("indexlength"), 0),
            number(media.option("indexdeltalength"), 0)};
        listener.onAudioFormat(new Audio("AAC", "audio/mp4a-latm", media.clock, media.channels,
            config));
        return new Rtp.Aac(listener, media.payloadType, media.clock, lengths);
    }

    // ---------------------------------------------------------------- domande e risposte

    /** Come request, ma pretende una risposta positiva. */
    private Reply ask(String method, String uri, String extra) throws IOException {
        Reply reply = request(method, uri, extra);
        if (reply.status != 200) {
            throw refusal(reply);
        }
        return reply;
    }

    private static Failure refusal(Reply reply) {
        Problem problem = Problem.NO_VIDEO;
        if (reply.status == 403) {
            problem = Problem.FORBIDDEN;
        } else if (reply.status == 400 || reply.status == 404 || reply.status == 410
                || reply.status == 451 || reply.status == 454) {
            problem = Problem.WRONG_PATH;
        } else if (reply.status == 453 || reply.status == 500 || reply.status == 503) {
            problem = Problem.BUSY;
        }
        return new Failure(problem, reply.summary());
    }

    /**
     * Manda una richiesta e, se la telecamera vuole le credenziali, la ripete una volta con
     * quelle scritte dall'utente. Un secondo rifiuto è definitivo. Si risponde di nuovo solo se
     * è scaduto il codice usa e getta della telecamera: lì la password non c'entra.
     */
    private Reply request(String method, String uri, String extra) throws IOException {
        boolean renewed = false;
        while (true) {
            boolean shown = challenge != null && !login.isEmpty();
            Reply reply = exchange(method, uri, extra);
            if (reply.status != 401) {
                accepted = accepted || shown;
                return reply;
            }
            if (login.isEmpty()) {
                throw new Failure(Problem.PASSWORD_NEEDED, "");
            }
            Login.Challenge fresh = Login.choose(reply.all("www-authenticate"));
            if (fresh == null) {
                throw new Failure(Problem.NO_VIDEO, reply.summary() + " "
                    + NetworkScanner.clean(reply.header("www-authenticate"), 40));
            }
            if (shown) {
                if (renewed || !(accepted || fresh.isStale())) {
                    throw new Failure(Problem.PASSWORD_WRONG, "");
                }
                renewed = true;
            }
            challenge = fresh;
        }
    }

    /** Una domanda e la sua risposta, qualunque sia. */
    private Reply exchange(String method, String uri, String extra) throws IOException {
        int number = send(method, uri, extra);
        deadline = now() + ANSWER_MS;
        while (true) {
            Reply reply = next();
            // Chi non numera le risposte manda comunque quella alla domanda appena fatta
            if (reply != null && number(reply.header("cseq"), number) == number) {
                deadline = 0;
                return reply;
            }
        }
    }

    private int send(String method, String uri, String extra) throws IOException {
        sequence = sequence + 1;
        StringBuilder text = new StringBuilder();
        text.append(method).append(' ').append(uri).append(" RTSP/1.0\r\n");
        text.append("CSeq: ").append(sequence).append("\r\nUser-Agent: Sentinella\r\n");
        if (!session.isEmpty()) {
            text.append("Session: ").append(session).append("\r\n");
        }
        if (challenge != null && !login.isEmpty()) {
            text.append("Authorization: ").append(challenge.answer(login, method, uri))
                .append("\r\n");
        }
        text.append(extra).append("\r\n");
        write(text.toString());
        return sequence;
    }

    private void write(String text) throws IOException {
        socket.getOutputStream().write(text.getBytes(StandardCharsets.UTF_8));
        socket.getOutputStream().flush();
    }

    /**
     * Legge la prossima cosa che arriva. Restituisce una risposta, oppure null se era un
     * pacchetto di dati, una richiesta della telecamera o qualcosa di incomprensibile.
     */
    private Reply next() throws IOException {
        int first = read();
        if (first == '$') {
            int channel = read();
            int length = (read() << 8) | read();
            read(packet, length);
            Rtp.Track track = tracks.get(channel);
            if (channel == videoChannel) {
                lastVideo = now();
            }
            if (track != null) {
                track.packet(packet, length);
            }
            return null;
        }
        String line = line(first);
        if (line.startsWith("RTSP/")) {
            return reply(line);
        }
        if (line.endsWith(" RTSP/1.0")) {
            answerCamera(line);
            return null;
        }
        if (stage == Problem.NOT_RTSP && !line.isEmpty()) {
            throw new Failure(Problem.NOT_RTSP, NetworkScanner.clean(line, 40));
        }
        noise = noise + 1;
        if (noise > MAX_NOISE) {
            throw new Failure(stage, "");
        }
        return null;
    }

    private Reply reply(String line) throws IOException {
        Reply reply = new Reply();
        String[] parts = line.split(" ", 3);
        if (parts.length > 1) {
            reply.status = number(parts[1], 0);
        }
        if (parts.length > 2) {
            reply.reason = parts[2];
        }
        reply.body = readHeaders(reply.headers);
        if (stage == Problem.NOT_RTSP) {
            stage = Problem.NO_VIDEO;
        }
        return reply;
    }

    /** Legge le intestazioni fino alla riga vuota e, se c'è, il testo che segue. */
    private String readHeaders(Map<String, List<String>> headers) throws IOException {
        String line = line(read());
        int count = 0;
        while (!line.isEmpty() && count < 100) {
            int colon = line.indexOf(':');
            if (colon > 0) {
                String name = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                if (!headers.containsKey(name)) {
                    headers.put(name, new ArrayList<String>());
                }
                headers.get(name).add(line.substring(colon + 1).trim());
            }
            count = count + 1;
            line = line(read());
        }
        int length = 0;
        if (headers.containsKey("content-length")) {
            length = number(headers.get("content-length").get(0), 0);
        }
        if (length > MAX_BODY) {
            throw new Failure(stage, "Content-Length " + length);
        }
        byte[] body = new byte[length];
        read(body, length);
        return new String(body, StandardCharsets.UTF_8);
    }

    /** Anche la telecamera può fare domande, per esempio per sapere se ci sono ancora. */
    private void answerCamera(String line) throws IOException {
        Map<String, List<String>> headers = new HashMap<String, List<String>>();
        readHeaders(headers);
        String number = "0";
        if (headers.containsKey("cseq")) {
            number = headers.get("cseq").get(0);
        }
        write("RTSP/1.0 200 OK\r\nCSeq: " + number + "\r\n\r\n");
        if (line.startsWith("TEARDOWN")) {
            throw new Failure(Problem.LOST, "TEARDOWN");
        }
    }

    // ---------------------------------------------------------------- flusso

    private long aliveEvery() {
        return Math.max(2, Math.min(sessionSeconds / 2, 25)) * 1000L;
    }

    private void receive() throws IOException {
        while (!stopped) {
            Reply reply = next();
            if (reply != null) {
                readAlive(reply);
            }
            check();
        }
    }

    /** Risposta al segnale "ci sono ancora", senza il quale la telecamera chiude. */
    private void readAlive(Reply reply) throws IOException {
        if (number(reply.header("cseq"), aliveSequence) != aliveSequence || aliveRepeated) {
            return;
        }
        if (reply.status == 401) {
            Login.Challenge fresh = Login.choose(reply.all("www-authenticate"));
            if (fresh == null || !accepted) {
                return;
            }
            challenge = fresh;
        } else if (reply.status >= 400 && !aliveMethod.equals("OPTIONS")) {
            aliveMethod = "OPTIONS";
        } else {
            return;
        }
        aliveRepeated = true;
        aliveSequence = send(aliveMethod, base, "");
    }

    /**
     * Ciò che va fatto ogni tanto, anche mentre non arriva nulla: dire alla telecamera che ci
     * sono ancora e smettere di aspettare quando è ora.
     */
    private void check() throws IOException {
        long now = now();
        if (stopped) {
            throw new Failure(Problem.LOST, "");
        }
        if (deadline > 0 && now > deadline) {
            throw new Failure(stage, "");
        }
        if (seen) {
            stage = Problem.LOST;
        }
        if (playing && now - lastVideo > SILENCE_MS) {
            throw new Failure(stage, "");
        }
        if (playing && !seen && now - started > FIRST_MS) {
            throw new Failure(Problem.NO_VIDEO, "");
        }
        if (playing && now >= nextAlive) {
            nextAlive = now + aliveEvery();
            aliveRepeated = false;
            aliveSequence = send(aliveMethod, base, "");
        }
    }

    /** Saluta la telecamera, così libera subito il posto. Qualunque errore qui non conta. */
    private void goodbye() {
        if (session.isEmpty() || socket == null || socket.isClosed()) {
            return;
        }
        try {
            send("TEARDOWN", base, "");
            socket.shutdownOutput();
            // Chiudere con dati non letti annullerebbe anche il saluto: li butto per un attimo
            long limit = now() + TICK_MS;
            while (now() < limit && input.read(buffer) >= 0) {
                bufferAt = 0;
                bufferEnd = 0;
            }
        } catch (IOException ignored) {
            // La connessione era già caduta
        }
    }

    // ---------------------------------------------------------------- lettura

    private int read() throws IOException {
        while (bufferAt == bufferEnd) {
            try {
                int count = input.read(buffer, 0, buffer.length);
                if (count < 0) {
                    throw new EOFException();
                }
                bufferAt = 0;
                bufferEnd = count;
            } catch (SocketTimeoutException silence) {
                check();
            }
        }
        int value = buffer[bufferAt] & 0xFF;
        bufferAt = bufferAt + 1;
        return value;
    }

    private void read(byte[] target, int length) throws IOException {
        int done = 0;
        while (done < length) {
            target[done] = (byte) read();
            done = done + 1;
            int block = Math.min(length - done, bufferEnd - bufferAt);
            System.arraycopy(buffer, bufferAt, target, done, block);
            bufferAt = bufferAt + block;
            done = done + block;
        }
    }

    /** Riga che comincia con un carattere già letto, senza il fine riga. */
    private String line(int first) throws IOException {
        StringBuilder text = new StringBuilder();
        int letter = first;
        while (letter != '\n') {
            if (letter != '\r') {
                text.append((char) letter);
            }
            if (text.length() > MAX_LINE) {
                throw new Failure(stage, "");
            }
            letter = read();
        }
        return text.toString();
    }
}
