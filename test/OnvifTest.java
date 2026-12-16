package com.ciunix.sentinella;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Collaudo su PC della ricerca ONVIF, senza Android: telecamere finte su 127.0.0.x, ognuna con un
 * difetto di quelle vere. Controllano davvero le credenziali e contano quante volte arrivano.
 * Uso: java -cp OUT com.ciunix.sentinella.OnvifTest
 */
public class OnvifTest {

    private static final long HOUR_MS = 60L * 60L * 1000L;
    private static final String USER = "admin";
    /** Caratteri che vanno protetti nell'XML e che non devono cambiare per strada. */
    private static final String PASSWORD = "Pa&s<\"1'>è";
    private static final Login RIGHT = new Login(USER, PASSWORD);
    private static final Login WRONG = new Login(USER, "sbagliata");

    private static int failures = 0;
    private static int passed = 0;
    private static final List<Camera> CAMERAS =
        Collections.synchronizedList(new ArrayList<Camera>());

    public static void main(String[] args) throws Exception {
        testDahua();
        testHttpDigest();
        testPasswords();
        testForeignAddresses();
        testWrongAnnouncement();
        testOrder();
        testSilence();
        for (Camera camera : CAMERAS) {
            camera.close();
        }
        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failures);
        if (failures > 0) {
            System.exit(1);
        }
        System.out.println("Tutti i test superati");
        System.exit(0);
    }

    private static void check(String name, Object expected, Object actual) {
        if (String.valueOf(expected).equals(String.valueOf(actual))) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failures = failures + 1;
            System.out.println("FAIL " + name + ": atteso " + expected + ", ottenuto " + actual);
        }
    }

    /** Esito in una riga: i flussi trovati, oppure il motivo per cui non ce ne sono. */
    private static String search(Camera camera, Login login) {
        try {
            StringBuilder text = new StringBuilder();
            for (Onvif.Stream stream : Onvif.find(camera.link, camera.ip, login,
                    camera.discoveryPort())) {
                if (text.length() > 0) {
                    text.append(" | ");
                }
                text.append(stream.codec).append(' ').append(stream.width).append('x')
                    .append(stream.height).append(' ').append(stream.name).append(' ')
                    .append(stream.url);
            }
            return text.toString();
        } catch (Onvif.Failure failure) {
            return failure.problem.toString();
        }
    }

    // ---------------------------------------------------------------- casi

    /** "&" nell'indirizzo, servizio su un'altra porta, media a parte, orologio sballato. */
    private static void testDahua() throws Exception {
        Camera camera = new Camera("127.0.0.21");
        camera.clockShift = -7 * HOUR_MS;
        camera.profile("MediaProfile000", "MediaProfile_Channel1_MainStream", "H264", 1920, 1080,
            "rtsp://127.0.0.21:554/cam/realmonitor?channel=1&amp;subtype=0&amp;proto=Onvif");
        check("Dahua: indirizzo senza &amp;",
            "H.264 1920x1080 MediaProfile_Channel1_MainStream "
                + "rtsp://127.0.0.21:554/cam/realmonitor?channel=1&subtype=0&proto=Onvif",
            search(camera, RIGHT));
        check("Orologio indietro di sette ore: credenziali accettate al primo colpo", 0,
            camera.refused);
    }

    private static void testHttpDigest() throws Exception {
        Camera camera = new Camera("127.0.0.22");
        camera.httpOnly = true;
        camera.profile("p1", "main", "H264", 1280, 720, "rtsp://127.0.0.22/live");
        camera.profile("p2", "sub", "H264", 640, 360, "rtsp://127.0.0.22/sub");
        check("Solo Digest HTTP, con un codice nuovo a ogni richiesta",
            "H.264 1280x720 main rtsp://127.0.0.22/live | "
                + "H.264 640x360 sub rtsp://127.0.0.22/sub", search(camera, RIGHT));
    }

    private static void testPasswords() throws Exception {
        Camera camera = new Camera("127.0.0.24");
        camera.profile("p1", "main", "H264", 1280, 720, "rtsp://127.0.0.24/live");
        check("Credenziali assenti", "PASSWORD_NEEDED", search(camera, Login.NONE));
        check("Credenziali sbagliate", "PASSWORD_WRONG", search(camera, WRONG));
        check("Credenziali sbagliate: un tentativo solo", 1,
            camera.soapLogins + camera.httpLogins);
    }

    /** La telecamera dichiara indirizzi di un altro apparecchio: si resta su quella interrogata. */
    private static void testForeignAddresses() throws Exception {
        Camera camera = new Camera("127.0.0.26");
        camera.mediaHost = "203.0.113.9";
        camera.profile("p1", "main", "H265", 2560, 1440,
            "rtsp://admin:segreta@203.0.113.9:8554/Streaming/Channels/101?transportmode=unicast");
        camera.profile("p2", "sito", "H264", 640, 360, "http://203.0.113.9/video.mjpg");
        check("Host estraneo e credenziali tolti, porta e percorso tenuti",
            "H.265 2560x1440 main "
                + "rtsp://127.0.0.26:8554/Streaming/Channels/101?transportmode=unicast",
            search(camera, RIGHT));
    }

    /** Indirizzo vecchio nell'annuncio: porta e percorso valgono lo stesso, l'host no. */
    private static void testWrongAnnouncement() throws Exception {
        Camera camera = new Camera("127.0.0.32");
        camera.announcedHost = "203.0.113.9";
        camera.profile("p1", "main", "H264", 1280, 720, "rtsp://127.0.0.32/live");
        check("Annuncio con un indirizzo vecchio", "H.264 1280x720 main rtsp://127.0.0.32/live",
            search(camera, RIGHT));
    }

    private static void testOrder() throws Exception {
        Camera camera = new Camera("127.0.0.28");
        camera.profile("a", "foto", "JPEG", 3840, 2160, "rtsp://127.0.0.28/jpeg");
        camera.profile("b", "quattro k", "H265", 3840, 2160, "rtsp://127.0.0.28/h265");
        camera.profile("c", "piccolo", "H264", 640, 360, "rtsp://127.0.0.28/h264s");
        camera.profile("d", "grande", "H264", 1920, 1080, "rtsp://127.0.0.28/h264");
        camera.profile("e", "copia", "H264", 1920, 1080, "rtsp://127.0.0.28/h264");
        check("Ordine: H.264 più grande, H.264 piccolo, H.265, MJPEG; niente doppioni",
            "H.264 1920x1080 grande rtsp://127.0.0.28/h264 | "
                + "H.264 640x360 piccolo rtsp://127.0.0.28/h264s | "
                + "H.265 3840x2160 quattro k rtsp://127.0.0.28/h265 | "
                + "MJPEG 3840x2160 foto rtsp://127.0.0.28/jpeg", search(camera, RIGHT));
    }

    private static void testSilence() throws Exception {
        Camera site = new Camera("127.0.0.31");
        site.onvif = false;
        check("Una pagina web che non parla ONVIF", "SILENT", search(site, RIGHT));
        check("A chi non parla ONVIF non si mandano credenziali", 0,
            site.soapLogins + site.httpLogins);
    }

    // ---------------------------------------------------------------- rete del PC

    /** La rete del PC, senza vincoli. */
    private static class PcLink implements Link {
        @Override
        public InetAddress resolve(String host) throws IOException {
            return InetAddress.getByName(host);
        }

        @Override
        public Socket tcp(InetAddress address, int port, int timeoutMs) throws IOException {
            Socket socket = new Socket();
            socket.connect(new InetSocketAddress(address, port), timeoutMs);
            return socket;
        }

        @Override
        public DatagramSocket udp() throws IOException {
            // Legato a 127.0.0.1: la domanda di gruppo non deve uscire nella rete vera
            return new DatagramSocket(new InetSocketAddress("127.0.0.1", 0));
        }

        @Override
        public HttpURLConnection http(URL url) throws IOException {
            return (HttpURLConnection) url.openConnection();
        }
    }

    // ---------------------------------------------------------------- telecamera finta

    private static class Camera implements HttpHandler {
        private static final String TYPE = "application/soap+xml; charset=utf-8";
        final String ip;
        final PcLink link = new PcLink();
        /** Di quanto il suo orologio è avanti rispetto a quello del PC. */
        volatile long clockShift = 0;
        /** Vero se accetta le credenziali solo nell'HTTP. */
        volatile boolean httpOnly = false;
        /** Falso se è una pagina web qualunque. */
        volatile boolean onvif = true;
        /** Host dichiarato alla scoperta e host dichiarato del servizio media. */
        volatile String announcedHost;
        volatile String mediaHost;
        volatile int soapLogins = 0;
        volatile int httpLogins = 0;
        volatile int refused = 0;
        private final List<String[]> profiles = new ArrayList<String[]>();
        private final HttpServer server;
        private final DatagramSocket radio;
        private volatile String nonce = "";
        private int nonces = 0;

        Camera(String ip) throws IOException {
            this.ip = ip;
            announcedHost = ip;
            mediaHost = ip;
            server = HttpServer.create(new InetSocketAddress(ip, 0), 0);
            server.createContext("/", this);
            server.start();
            radio = new DatagramSocket(new InetSocketAddress(ip, 0));
            Thread thread = new Thread(new Runnable() {
                @Override
                public void run() {
                    announce();
                }
            });
            thread.setDaemon(true);
            thread.start();
            CAMERAS.add(this);
        }

        int port() {
            return server.getAddress().getPort();
        }

        int discoveryPort() {
            return radio.getLocalPort();
        }

        void profile(String token, String name, String codec, int width, int height, String uri) {
            profiles.add(new String[] {token, name, codec, String.valueOf(width),
                String.valueOf(height), uri});
        }

        void close() {
            server.stop(0);
            radio.close();
        }

        /** Risponde alla scoperta, con un indirizzo IPv6 in più come fanno quelle vere. */
        private void announce() {
            byte[] buffer = new byte[8192];
            while (!radio.isClosed()) {
                try {
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    radio.receive(packet);
                    String text = new String(buffer, 0, packet.getLength(), StandardCharsets.UTF_8);
                    if (!text.contains("NetworkVideoTransmitter")) {
                        continue;
                    }
                    byte[] reply = ("<?xml version='1.0'?><SOAP-ENV:Envelope><SOAP-ENV:Body>"
                        + "<wsdd:ProbeMatches><wsdd:ProbeMatch><wsdd:XAddrs>"
                        + "http://[fe80::1]/onvif/device_service http://" + announcedHost + ":"
                        + port()
                        + "/onvif/device_service\n</wsdd:XAddrs></wsdd:ProbeMatch>"
                        + "</wsdd:ProbeMatches></SOAP-ENV:Body></SOAP-ENV:Envelope>")
                        .getBytes(StandardCharsets.UTF_8);
                    radio.send(new DatagramPacket(reply, reply.length,
                        packet.getSocketAddress()));
                } catch (IOException closed) {
                    // Chiusa a fine collaudo
                }
            }
        }

        @Override
        public synchronized void handle(HttpExchange exchange) throws IOException {
            String request = new String(exchange.getRequestBody().readAllBytes(),
                StandardCharsets.UTF_8);
            String path = exchange.getRequestURI().getPath();
            String login = exchange.getRequestHeaders().getFirst("Authorization");
            if (login != null) {
                httpLogins = httpLogins + 1;
            }
            if (request.contains("UsernameToken")) {
                soapLogins = soapLogins + 1;
            }
            try {
                if (!onvif) {
                    send(exchange, 404, "text/html", "<html><body>Not Found</body></html>");
                } else if (request.contains("<GetSystemDateAndTime")) {
                    send(exchange, 200, TYPE, clock());
                } else if (httpOnly && !isHttpLoginGood(login)) {
                    refuseHttp(exchange);
                } else if (!httpOnly && !isSoapLoginGood(request)) {
                    if (request.contains("UsernameToken")) {
                        refused = refused + 1;
                    }
                    send(exchange, 400, TYPE, fault("NotAuthorized"));
                } else {
                    send(exchange, 200, TYPE, answer(path, request));
                }
            } catch (Exception error) {
                // Un errore del finto deve far fallire il collaudo, non restare nascosto
                send(exchange, 500, "text/plain", error.toString());
            }
        }

        private static void send(HttpExchange exchange, int code, String type, String text)
                throws IOException {
            byte[] body = text.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", type);
            exchange.sendResponseHeaders(code, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        }

        private String clock() {
            LocalDateTime now = LocalDateTime.ofInstant(
                Instant.now().plusMillis(clockShift), ZoneOffset.UTC);
            return soap("<tds:GetSystemDateAndTimeResponse><tds:SystemDateAndTime>"
                + "<tt:UTCDateTime><tt:Time><tt:Hour>" + now.getHour() + "</tt:Hour><tt:Minute>"
                + now.getMinute() + "</tt:Minute><tt:Second>" + now.getSecond()
                + "</tt:Second></tt:Time><tt:Date><tt:Year>" + now.getYear()
                + "</tt:Year><tt:Month>" + now.getMonthValue() + "</tt:Month><tt:Day>"
                + now.getDayOfMonth() + "</tt:Day></tt:Date></tt:UTCDateTime>"
                + "</tds:SystemDateAndTime></tds:GetSystemDateAndTimeResponse>");
        }

        /** Ogni servizio conosce solo le sue domande, come nelle telecamere più rigide. */
        private String answer(String path, String request) {
            boolean media = path.equals("/onvif/media_service");
            if (!media && request.contains("<GetCapabilities")) {
                return soap("<tds:GetCapabilitiesResponse><tds:Capabilities><tt:Media><tt:XAddr>"
                    + "http://" + mediaHost + ":" + port() + "/onvif/media_service</tt:XAddr>"
                    + "</tt:Media></tds:Capabilities></tds:GetCapabilitiesResponse>");
            }
            if (media && request.contains("<GetProfiles")) {
                StringBuilder all = new StringBuilder("<trt:GetProfilesResponse>");
                for (String[] profile : profiles) {
                    // Apici singoli, spazi e l'audio prima del video: tutto lecito in XML
                    all.append("<trt:Profiles fixed=\"true\" token = '").append(profile[0])
                       .append("'>\n <tt:Name>").append(profile[1]).append("</tt:Name>")
                       .append("<tt:AudioEncoderConfiguration token=\"a\"><tt:Name>audio</tt:Name>")
                       .append("<tt:Encoding>G711</tt:Encoding></tt:AudioEncoderConfiguration>")
                       .append("<tt:VideoEncoderConfiguration token=\"v\"><tt:Encoding>")
                       .append(profile[2]).append("</tt:Encoding><tt:Resolution><tt:Width>")
                       .append(profile[3]).append("</tt:Width><tt:Height>").append(profile[4])
                       .append("</tt:Height></tt:Resolution></tt:VideoEncoderConfiguration>")
                       .append("</trt:Profiles>");
                }
                return soap(all.append("</trt:GetProfilesResponse>").toString());
            }
            for (String[] profile : profiles) {
                if (media && request.contains("<ProfileToken>" + profile[0] + "</ProfileToken>")) {
                    return soap("<trt:GetStreamUriResponse><trt:MediaUri><tt:Uri>" + profile[5]
                        + "</tt:Uri></trt:MediaUri></trt:GetStreamUriResponse>");
                }
            }
            return fault("ActionNotSupported");
        }

        private static String soap(String body) {
            return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<env:Envelope xmlns:env=\"x\">"
                + "<env:Body>" + body + "</env:Body></env:Envelope>";
        }

        private static String fault(String code) {
            return soap("<env:Fault><env:Code><env:Value>env:Sender</env:Value><env:Subcode>"
                + "<env:Value>ter:" + code + "</env:Value></env:Subcode></env:Code></env:Fault>");
        }

        /** Rifà il conto dell'impronta e rifiuta un'ora lontana più di cinque minuti dalla sua. */
        private boolean isSoapLoginGood(String request) throws Exception {
            if (!request.contains("UsernameToken")) {
                return false;
            }
            String created = inside(request, "<wsu:Created>([^<]+)<");
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            sha1.update(Base64.getDecoder().decode(inside(request, "<wsse:Nonce[^>]*>([^<]+)<")));
            sha1.update(created.getBytes(StandardCharsets.UTF_8));
            sha1.update(PASSWORD.getBytes(StandardCharsets.UTF_8));
            long distance = Instant.parse(created).toEpochMilli()
                - (System.currentTimeMillis() + clockShift);
            return USER.equals(inside(request, "<wsse:Username>([^<]+)<"))
                && Math.abs(distance) < 5L * 60L * 1000L
                && Base64.getEncoder().encodeToString(sha1.digest())
                    .equals(inside(request, "<wsse:Password[^>]*>([^<]+)<"));
        }

        /** Digest con qop, e ogni codice vale una volta sola. */
        private boolean isHttpLoginGood(String login) throws Exception {
            if (login == null || nonce.isEmpty() || !login.contains("nonce=\"" + nonce + "\"")) {
                return false;
            }
            String first = md5(USER + ":IP Camera(C1234):" + PASSWORD);
            String second = md5("POST:" + inside(login, "uri=\"([^\"]+)\""));
            String wanted = md5(first + ":" + nonce + ":" + inside(login, "nc=([0-9a-f]+)") + ":"
                + inside(login, "cnonce=\"([^\"]+)\"") + ":auth:" + second);
            nonce = "";
            return wanted.equals(inside(login, "response=\"([^\"]+)\""));
        }

        private void refuseHttp(HttpExchange exchange) throws IOException {
            nonces = nonces + 1;
            nonce = "codice" + nonces;
            exchange.getResponseHeaders().add("WWW-Authenticate",
                "Digest realm=\"IP Camera(C1234)\", qop=\"auth\", nonce=\"" + nonce + "\"");
            send(exchange, 401, "text/html", "<html>401</html>");
        }

        private static String md5(String text) throws Exception {
            StringBuilder out = new StringBuilder();
            for (byte part : MessageDigest.getInstance("MD5")
                    .digest(text.getBytes(StandardCharsets.UTF_8))) {
                out.append(String.format("%02x", part));
            }
            return out.toString();
        }

        private static String inside(String text, String pattern) {
            Matcher matcher = Pattern.compile(pattern).matcher(text);
            if (matcher.find()) {
                return matcher.group(1);
            }
            return "";
        }
    }
}
