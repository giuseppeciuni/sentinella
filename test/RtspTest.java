package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Collaudo su PC, senza Android, del video di una telecamera propria: indirizzi, credenziali,
 * ricostruzione dei fotogrammi e conversazione RTSP con una telecamera finta su 127.0.0.1.
 * La telecamera finta ricalcola da sé l'impronta delle credenziali e conta i tentativi.
 * Uso: java -cp OUT com.ciunix.sentinella.RtspTest
 */
public class RtspTest {

    private static final String USER = "admin";
    /** Caratteri che in un indirizzo hanno un altro significato: qui devono passare tutti. */
    private static final String PASSWORD = "Pa@ss/w:rd %21?\u00E8";
    private static final String SPS = "67640c1fac18d00a00b760203c2211a8";
    private static final String PPS = "68ee3c80";

    private static int failures = 0;
    private static int passed = 0;

    public static void main(String[] args) throws Exception {
        testAddresses();
        testSizes();
        testSound();
        testSloppyCameras();
        testSession();
        testRefusals();
        testAlive();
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

    // ---------------------------------------------------------------- indirizzi

    private static String read(String text) {
        Rtsp.Address address = Rtsp.Address.parse(text);
        if (address == null) {
            return "null";
        }
        return address.text() + " " + address.login.user + " " + address.login.password;
    }

    private static void testAddresses() throws Exception {
        check("Credenziali codificate", "rtsp://10.0.0.5:554/x admin Pa@ss/w!",
            read("rtsp://admin:Pa%40ss%2Fw%21@10.0.0.5/x"));
        check("Password con chiocciola", "rtsp://10.0.0.5:554/x admin Pa@ss",
            read("rtsp://admin:Pa@ss@10.0.0.5/x"));
        check("A capo nell'indirizzo: rifiutato", "null", read("rtsp://h/x\r\nTeardown: 1"));
        Rtsp.Address address = Rtsp.Address.parse("rtsp://10.0.0.5/x?y=1");
        String full = address.textWith(new Login(USER, PASSWORD));
        check("Credenziali andata e ritorno", PASSWORD, Rtsp.Address.parse(full).login.password);
        check("Rete di casa", true, Rtsp.isLocal(InetAddress.getByName("192.168.1.64")));
        check("Internet", false, Rtsp.isLocal(InetAddress.getByName("8.8.8.8")));
    }

    // ---------------------------------------------------------------- fotogrammi

    private static byte[] hex(String text) {
        byte[] bytes = new byte[text.length() / 2];
        for (int index = 0; index < bytes.length; index++) {
            bytes[index] = (byte) Integer.parseInt(text.substring(index * 2, index * 2 + 2), 16);
        }
        return bytes;
    }

    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder();
        for (byte part : bytes) {
            text.append(String.format("%02x", part & 0xFF));
        }
        return text.toString();
    }

    /** I parametri vengono da video veri, codificati con ffmpeg. */
    private static void testSizes() {
        check("H.264 ritagliato da 1088", "[1920, 1080, 1, 1]",
            Arrays.toString(Rtp.sizeH264(hex("6742c0288c680780227e5c0407844235"))));
        check("H.264 con pixel non quadrati", "[704, 576, 12, 11]",
            Arrays.toString(Rtp.sizeH264(hex("6742c01e8c680b0126c08078442350"))));
        check("H.265 1920x1080", "[1920, 1080, 1, 1]", Arrays.toString(Rtp.sizeH265(
            hex("4201020160000003008000000300000300ba0000a003c08010e5a0811924c2b0101000000300"
                + "10000003014080"))));
    }

    private static void testSound() {
        check("A-law", "8 -8 32256 -32256", Rtp.G711.fromALaw((byte) 0xD5) + " "
            + Rtp.G711.fromALaw((byte) 0x55) + " " + Rtp.G711.fromALaw((byte) 0xAA) + " "
            + Rtp.G711.fromALaw((byte) 0x2A));
    }

    /** Ciò che arriva al lettore, scritto in breve: formato, fotogrammi, audio. */
    private static class Recorder implements Rtsp.Listener {
        final List<String> events = new ArrayList<String>();

        private synchronized void add(String text) {
            events.add(text);
            notifyAll();
        }

        @Override
        public void onVideoFormat(Rtsp.Video video) {
            add(video.codec + " " + video.width + "x" + video.height);
        }

        @Override
        public void onAudioFormat(Rtsp.Audio audio) {
            add(audio.codec + " " + audio.rate + "/" + audio.channels + " " + hex(audio.setup));
        }

        @Override
        public void onVideo(byte[] unit, long timeUs, boolean key) {
            String mark = "P";
            if (key) {
                mark = "K";
            }
            add(mark + hex(unit).replace("00000001", " ").replace(SPS, "sps").replace(PPS, "pps"));
        }

        @Override
        public void onAudio(byte[] data, long timeUs) {
            add("A" + hex(data) + "@" + timeUs / 1000);
        }

        synchronized boolean waitFor(int count) throws InterruptedException {
            long end = System.nanoTime() + 5000000000L;
            while (events.size() < count && System.nanoTime() < end) {
                wait(100);
            }
            return events.size() >= count;
        }

        synchronized String all() {
            return String.join(" | ", events);
        }
    }

    private static byte[] rtp(int type, int sequence, int stamp, boolean last, String payload) {
        byte[] content = hex(payload);
        byte[] packet = new byte[12 + content.length];
        packet[0] = (byte) 0x80;
        packet[1] = (byte) type;
        if (last) {
            packet[1] = (byte) (type | 0x80);
        }
        packet[2] = (byte) (sequence >> 8);
        packet[3] = (byte) sequence;
        for (int index = 0; index < 4; index++) {
            packet[4 + index] = (byte) (stamp >> (24 - index * 8));
        }
        packet[11] = 7;
        System.arraycopy(content, 0, packet, 12, content.length);
        return packet;
    }

    /** Passa i pacchetti a una traccia H.264 che conosce già i parametri, e dice che cosa esce. */
    private static String frames(byte[]... packets) {
        Recorder recorder = new Recorder();
        List<byte[]> known = new ArrayList<byte[]>();
        known.add(hex(SPS));
        known.add(hex(PPS));
        Rtp.Track track = new Rtp.H264(recorder, 96, 90000, known);
        for (byte[] packet : packets) {
            track.packet(packet, packet.length);
        }
        return recorder.all().replace("H.264 1280x720 | ", "");
    }

    /** Immagini finte: 65 chiave, 41 normale; 88 e 9a aprono l'immagine, 11 la continua. */
    private static void testSloppyCameras() {
        check("Frammenti riuniti, parametri davanti", "K sps pps 658801020304 | P 419a05", frames(
            rtp(96, 1, 0, false, "7c858801"), rtp(96, 2, 0, false, "7c050203"),
            rtp(96, 3, 0, true, "7c4504"), rtp(96, 4, 3600, true, "419a05")));
        check("Pacchetto perso: il fotogramma a metà si scarta", "K sps pps 658801 | P 419a09",
            frames(rtp(96, 1, 0, true, "658801"), rtp(96, 2, 3600, false, "7c819a01"),
                rtp(96, 4, 3600, true, "7c4103"), rtp(96, 5, 7200, true, "419a09")));
        check("Fine segnata su ogni pezzo", "K sps pps 658801 | P 419a02 411103", frames(
            rtp(96, 1, 0, true, "658801"), rtp(96, 2, 0, true, "651102"),
            rtp(96, 3, 3600, true, "419a02"), rtp(96, 4, 3600, true, "411103"),
            rtp(96, 5, 7200, true, "419a04")));
        check("Pacchetti privati nello stesso canale", "K sps pps 65880102", frames(
            rtp(96, 1, 0, false, "7c858801"), rtp(112, 2, 0, false, "ffff"),
            rtp(96, 3, 0, true, "7c4502")));
    }

    // ---------------------------------------------------------------- telecamera finta

    private static final String SDP = "v=0\r\no=- 0 0 IN IP4 0.0.0.0\r\ns=Media\r\nt=0 0\r\n"
        + "a=control:*\r\nm=video 0 RTP/AVP 96\r\na=rtpmap:96 H264/90000\r\n"
        + "a=fmtp:96 packetization-mode=1;sprop-parameter-sets="
        + Base64.getEncoder().encodeToString(hex(SPS)) + ","
        + Base64.getEncoder().encodeToString(hex(PPS)) + "\r\na=control:trackID=1\r\n";

    /** Una telecamera che parla RTSP, con i difetti e le pretese che le si chiedono. */
    private static class Camera implements Runnable {
        final ServerSocket server = new ServerSocket();
        String sdp = SDP;
        String algorithm = "";
        String qop = "";
        boolean open = false;
        boolean newNonceEachTime = false;
        int describeStatus = 200;
        int timeout = 60;
        /** Pacchetti da mandare: i primi prima ancora di rispondere a PLAY. */
        final List<byte[]> packets = new ArrayList<byte[]>();
        boolean dropAfterPackets = false;
        volatile int withLogin = 0;
        volatile int alive = 0;
        volatile boolean farewell = false;
        private int nonce = 1000;

        Camera() throws IOException {
            server.bind(new InetSocketAddress("127.0.0.1", 0));
            Thread thread = new Thread(this);
            thread.setDaemon(true);
            thread.start();
        }

        String url() {
            return "rtsp://127.0.0.1:" + server.getLocalPort() + "/live?channel=1";
        }

        @Override
        public void run() {
            while (!server.isClosed()) {
                try (Socket client = server.accept()) {
                    serve(client);
                } catch (Exception closed) {
                    // Il cliente se n'è andato
                }
            }
        }

        private void serve(Socket client) throws Exception {
            InputStream input = client.getInputStream();
            String request = request(input);
            while (!request.isEmpty()) {
                String method = request.substring(0, request.indexOf(' '));
                String head = "\r\nCSeq: " + field(request, "CSeq: (\\d+)") + "\r\n";
                boolean shown = request.contains("\r\nAuthorization: ");
                if (shown && method.equals("DESCRIBE")) {
                    withLogin = withLogin + 1;
                }
                if (!open && !isRight(request)) {
                    answer(client, "401 Unauthorized" + head + challenge());
                } else if (method.equals("OPTIONS")) {
                    alive = alive + 1;
                    answer(client, "200 OK" + head + "Public: DESCRIBE, SETUP, PLAY\r\n\r\n");
                } else if (method.equals("DESCRIBE") && describeStatus != 200) {
                    answer(client, describeStatus + " No" + head + "\r\n");
                } else if (method.equals("DESCRIBE")) {
                    answer(client, "200 OK" + head + "content-base: " + url() + "/\r\n"
                        + "Content-Type: application/sdp\r\nContent-Length: " + sdp.length()
                        + "\r\n\r\n" + sdp);
                } else if (method.equals("SETUP")) {
                    answer(client, "200 OK" + head + "Session: 77;timeout=" + timeout
                        + "\r\nTransport: RTP/AVP/TCP;unicast;"
                        + field(request, "(interleaved=[0-9-]+)") + "\r\n\r\n");
                } else if (method.equals("PLAY")) {
                    send(client, 0, packets.size() / 2);
                    answer(client, "200 OK" + head + "\r\n");
                    send(client, packets.size() / 2, packets.size());
                    if (dropAfterPackets) {
                        return;
                    }
                } else if (method.equals("TEARDOWN")) {
                    farewell = true;
                    return;
                }
                request = request(input);
            }
        }

        private void send(Socket client, int from, int to) throws IOException {
            for (int index = from; index < to; index++) {
                byte[] packet = packets.get(index);
                int channel = 0;
                if ((packet[1] & 0x7F) != 96) {
                    channel = 2;
                }
                client.getOutputStream().write(new byte[] {'$', (byte) channel,
                    (byte) (packet.length >> 8), (byte) packet.length});
                client.getOutputStream().write(packet);
            }
        }

        private static void answer(Socket client, String text) throws IOException {
            client.getOutputStream().write(("RTSP/1.0 " + text).getBytes(StandardCharsets.UTF_8));
        }

        private static String request(InputStream input) throws IOException {
            ByteArrayOutputStream text = new ByteArrayOutputStream();
            while (!text.toString("UTF-8").endsWith("\r\n\r\n")) {
                int letter = input.read();
                if (letter < 0) {
                    return "";
                }
                text.write(letter);
            }
            return text.toString("UTF-8");
        }

        private static String field(String text, String pattern) {
            Matcher matcher = Pattern.compile(pattern).matcher(text);
            if (matcher.find()) {
                return matcher.group(1);
            }
            return "";
        }

        private String challenge() {
            String text = "WWW-Authenticate: Basic realm=\"cam\"\r\nWWW-Authenticate: Digest "
                + "realm=\"IP Camera(C123)\", nonce=\"" + nonce + "\"";
            if (!algorithm.isEmpty()) {
                text = text + ", algorithm=" + algorithm;
            }
            if (!qop.isEmpty()) {
                text = text + ", qop=\"" + qop + "\"";
            }
            return text + ", stale=\"FALSE\"\r\n\r\n";
        }

        /** Ricalcola l'impronta per conto suo, dai dati della richiesta. */
        private boolean isRight(String request) throws Exception {
            String login = field(request, "\r\nAuthorization: ([^\r]+)");
            if (!login.startsWith("Digest ") || !field(login, "nonce=\"(\\d+)\"").equals(
                    String.valueOf(nonce))) {
                return false;
            }
            String hash = "MD5";
            if (algorithm.startsWith("SHA-256")) {
                hash = "SHA-256";
            }
            String[] line = request.substring(0, request.indexOf("\r\n")).split(" ");
            String who = digest(hash, USER + ":IP Camera(C123):" + PASSWORD);
            String middle = "";
            if (!qop.isEmpty()) {
                middle = ":" + field(login, "nc=([0-9a-f]{8})") + ":"
                    + field(login, "cnonce=\"([^\"]+)\"") + ":auth";
            }
            boolean right = line[1].equals(field(login, "uri=\"([^\"]+)\""))
                && field(login, "response=\"([^\"]+)\"").equals(digest(hash, who + ":" + nonce
                    + middle + ":" + digest(hash, line[0] + ":" + line[1])));
            if (right && newNonceEachTime) {
                nonce = nonce + 1;
            }
            return right;
        }

        private static String digest(String hash, String text) throws Exception {
            return hex(MessageDigest.getInstance(hash).digest(
                text.getBytes(StandardCharsets.UTF_8)));
        }
    }

    /** La rete del PC, senza vincoli. */
    private static final Link PC = new Link() {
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
            return new DatagramSocket();
        }

        @Override
        public HttpURLConnection http(URL url) throws IOException {
            return (HttpURLConnection) url.openConnection();
        }
    };

    /** Guarda la telecamera finché non arrivano tutti gli eventi attesi, poi saluta. */
    private static String watch(Camera camera, final int events) throws Exception {
        final Recorder recorder = new Recorder();
        final Rtsp session = new Rtsp(PC, Rtsp.Address.parse(camera.url()),
            new Login(USER, PASSWORD));
        Thread guard = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    recorder.waitFor(events);
                } catch (InterruptedException ignored) {
                    // Il collaudo è finito
                }
                session.stop();
            }
        });
        guard.start();
        String outcome = "";
        try {
            session.play(recorder);
        } catch (Rtsp.Failure failure) {
            outcome = " | " + failure.problem;
        }
        guard.join(6000);
        return recorder.all() + outcome;
    }

    private static void testSession() throws Exception {
        Camera camera = new Camera();
        camera.qop = "auth";
        camera.sdp = SDP + "m=audio 0 RTP/AVP 8\r\na=control:trackID=2\r\n";
        camera.packets.add(rtp(96, 1, 0, true, "658801"));
        camera.packets.add(rtp(8, 1, 0, true, "d555"));
        camera.packets.add(rtp(8, 2, 800, true, "d5"));
        camera.packets.add(rtp(96, 2, 3600, true, "419a02"));
        String expected = "G.711 8000/1  | H.264 1280x720 | K sps pps 658801 | A0800f8ff@0"
            + " | A0800@100 | P 419a02";
        check("Digest con qop, audio A-law, dati prima di PLAY", expected, watch(camera, 6));
        check("Credenziali mandate una volta sola", 1, camera.withLogin);
        check("La telecamera viene salutata", true, camera.farewell);

        camera = new Camera();
        camera.algorithm = "SHA-256";
        camera.qop = "auth,auth-int";
        camera.newNonceEachTime = true;
        camera.sdp = SDP + "m=audio 0 RTP/AVP 97\r\na=rtpmap:97 mpeg4-generic/16000/1\r\n"
            + "a=fmtp:97 streamtype=5; mode=AAC-hbr; config=1408; sizeLength=13; indexLength=3; "
            + "indexDeltaLength=3\r\na=control:trackID=2\r\n";
        camera.packets.add(rtp(97, 1, 0, true, "0020" + "0010" + "0018" + "aabb" + "ccddee"));
        camera.packets.add(rtp(96, 1, 0, true, "658801"));
        check("SHA-256, codice nuovo a ogni domanda, AAC", "AAC 16000/1 1408 | Aaabb@0 | "
            + "Accddee@64 | H.264 1280x720 | K sps pps 658801", watch(camera, 5));

        camera = new Camera();
        camera.open = true;
        camera.dropAfterPackets = true;
        camera.packets.add(rtp(96, 1, 0, true, "658801"));
        check("Interruzione dichiarata, non un'immagine ferma",
            "H.264 1280x720 | K sps pps 658801 | LOST", watch(camera, 9));
    }

    // ---------------------------------------------------------------- rifiuti

    private static String outcome(Camera camera, Login login) {
        try {
            new Rtsp(PC, Rtsp.Address.parse(camera.url()), login).play(new Recorder());
            return "nessun errore";
        } catch (Rtsp.Failure failure) {
            return (failure.problem + " " + failure.detail).trim();
        }
    }

    private static void testRefusals() throws Exception {
        Camera camera = new Camera();
        check("Credenziali mancanti", "PASSWORD_NEEDED", outcome(camera, Login.NONE));
        check("Password sbagliata", "PASSWORD_WRONG", outcome(camera, new Login(USER, "no")));
        check("Password sbagliata: un solo tentativo", 1, camera.withLogin);

        camera = new Camera();
        camera.open = true;
        camera.describeStatus = 404;
        check("Percorso sbagliato", "WRONG_PATH 404 No", outcome(camera, Login.NONE));
        camera.describeStatus = 200;
        camera.sdp = "v=0\r\nm=video 0 RTP/AVP 26\r\na=control:trackID=1\r\n";
        check("Formato non leggibile", "UNSUPPORTED MJPEG", outcome(camera, Login.NONE));
        camera.server.close();
        String outcome = outcome(camera, Login.NONE);
        check("Porta chiusa", "REFUSED", outcome.split(" ")[0]);
        check("Fuori dalla rete locale", "NOT_LOCAL 8.8.8.8", outsideNetwork());
    }

    /** L'indirizzo è su Internet: ci si deve fermare prima di aprire qualunque connessione. */
    private static String outsideNetwork() {
        try {
            new Rtsp(PC, Rtsp.Address.parse("rtsp://8.8.8.8/x"), new Login(USER, PASSWORD))
                .play(new Recorder());
            return "nessun errore";
        } catch (Rtsp.Failure failure) {
            return failure.problem + " " + failure.detail;
        }
    }

    /** Senza un segnale ogni tanto la telecamera chiude: qui dichiara una pazienza minima. */
    private static void testAlive() throws Exception {
        Camera camera = new Camera();
        camera.timeout = 2;
        camera.newNonceEachTime = true;
        camera.packets.add(rtp(96, 1, 0, true, "658801"));
        // Il terzo evento non arriva mai: si resta collegati finché il collaudo non si stanca
        watch(camera, 9);
        Thread.sleep(300);
        check("Segnale di vita durante il video", true, camera.alive >= 1);
    }
}
