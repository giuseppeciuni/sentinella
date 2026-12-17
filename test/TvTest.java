package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Collaudi dei telecomandi delle TV contro TV finte su questo PC: il permesso si chiede la prima
 * volta e non la seconda, il gettone non va a chi mostra un altro certificato, un tasto arriva
 * una volta sola, e una TV ostile finisce in un errore, in fretta.
 *
 * I messaggi attesi non li ha scritti chi ha scritto le classi: li hanno prodotti, con gli stessi
 * dati, le librerie che le persone usano con TV vere (samsungtvws, aiowebostv, androidtvremote2,
 * pychromecast).
 */
public class TvTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean good) {
        if (good) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failed = failed + 1;
            System.out.println("FAIL " + name);
        }
    }

    // ---------------------------------------------------------------- una casa finta

    private static class Memory implements Dialect.Memory {
        private final Map<String, String> values = new HashMap<String, String>();

        @Override
        public String get(String name) {
            return values.get(name);
        }

        @Override
        public void put(String name, String value) {
            values.put(name, value);
        }
    }

    /** Chi sta davanti alla TV: risponde alla domanda solo dopo che l'app gliel'ha detto. */
    private static class Person implements Dialect.Prompt {
        private final CountDownLatch called = new CountDownLatch(1);
        private volatile int times = 0;

        @Override
        public void onConsent() {
            times = times + 1;
            called.countDown();
        }
    }

    /** Una TV finta: un thread per ogni collegamento, che fa ciò che dice serve(). */
    private abstract static class Tv {
        private static int count = 0;
        final InetAddress host;
        final Memory memory = new Memory();
        /** Ciò che le è arrivato, in ordine. */
        final List<String> got = Collections.synchronizedList(new ArrayList<String>());
        volatile Person person = new Person();
        private final Map<Integer, ServerSocket> servers = new HashMap<Integer, ServerSocket>();
        private final Map<Integer, Thread> threads = new HashMap<Integer, Thread>();

        Tv() throws IOException {
            count = count + 1;
            // Le porte sono fisse: ogni TV ha un indirizzo suo
            host = InetAddress.getByName("127.0.1." + count);
        }

        Dialect.Target target() {
            return new Dialect.Target(new WebTest.PcLink(), host, memory);
        }

        abstract void serve(int port, Socket socket) throws Exception;

        /** identity: il certificato della TV, null per una porta senza cifratura. */
        void listen(final int port, Identity identity) throws Exception {
            final ServerSocket server;
            if (identity == null) {
                server = new ServerSocket(port, 10, host);
            } else {
                SSLContext context = SSLContext.getInstance("TLS");
                context.init(identity.managers(), new TrustManager[] {new Anyone()}, null);
                server = context.getServerSocketFactory().createServerSocket(port, 10, host);
                ((SSLServerSocket) server).setNeedClientAuth(port == 6466 || port == 6467);
            }
            Thread thread = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (!server.isClosed()) {
                        try {
                            answer(port, server.accept());
                        } catch (IOException closed) {
                            // Spenta
                        }
                    }
                }
            });
            thread.setDaemon(true);
            thread.start();
            servers.put(port, server);
            threads.put(port, thread);
        }

        /** Chiude una porta. Finché qualcuno ci ascolta il sistema non la lascia riaprire. */
        void stop(int port) throws Exception {
            servers.remove(port).close();
            threads.remove(port).join(2000);
        }

        private void answer(final int port, final Socket socket) {
            Thread thread = new Thread(new Runnable() {
                @Override
                public void run() {
                    try (Socket open = socket) {
                        serve(port, open);
                    } catch (Exception gone) {
                        // Chi chiamava se n'è andato
                    }
                }
            });
            thread.setDaemon(true);
            thread.start();
        }

        /** Aspetta che sia arrivato un certo numero di messaggi, e che non ne arrivino altri. */
        List<String> got(int wanted) throws InterruptedException {
            long end = TvLine.deadline(2000);
            while (got.size() < wanted && TvLine.left(end) > 0) {
                Thread.sleep(5);
            }
            Thread.sleep(50);
            return new ArrayList<String>(got);
        }
    }

    private static class Anyone implements X509TrustManager {
        @Override
        public void checkClientTrusted(X509Certificate[] chain, String type) {
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String type) {
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }

    /** Il lato della TV di un WebSocket. */
    private static class Screen {
        final DataInputStream input;
        final OutputStream output;
        final String path;

        Screen(Socket socket) throws IOException {
            input = new DataInputStream(socket.getInputStream());
            output = socket.getOutputStream();
            String head = head(input);
            path = head.split(" ")[1];
            String key = head.replaceAll("(?s).*Sec-WebSocket-Key: (\\S+)\r\n.*", "$1");
            if (head.contains("Upgrade: websocket\r\n")) {
                output.write(("HTTP/1.1 101 Switching Protocols\r\nupgrade: websocket\r\n"
                    + "connection: Upgrade\r\nsec-websocket-accept: " + Ws.proof(key)
                    + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            }
        }

        static String head(DataInputStream input) throws IOException {
            StringBuilder head = new StringBuilder();
            while (!head.toString().endsWith("\r\n\r\n")) {
                head.append((char) input.readUnsignedByte());
            }
            return head.toString();
        }

        /** Un testo; un errore se chi chiama non maschera, come vuole la regola. */
        String read() throws IOException {
            int first = input.readUnsignedByte();
            int second = input.readUnsignedByte();
            int length = second & 0x7F;
            if (length == 126) {
                length = input.readUnsignedShort();
            }
            if ((second & 0x80) == 0) {
                throw new IOException("Senza maschera");
            }
            byte[] mask = new byte[4];
            input.readFully(mask);
            byte[] data = new byte[length];
            input.readFully(data);
            for (int index = 0; index < length; index++) {
                data[index] = (byte) (data[index] ^ mask[index % 4]);
            }
            String text = new String(data, StandardCharsets.UTF_8);
            if (first != 0x81) {
                return (first & 0x0F) + ":" + text;
            }
            return text;
        }

        void write(String text) throws IOException {
            write(0x81, text.getBytes(StandardCharsets.UTF_8));
        }

        void write(int first, byte[] data) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(first);
            if (data.length < 126) {
                out.write(data.length);
            } else {
                out.write(126);
                out.write(data.length >> 8);
                out.write(data.length);
            }
            out.write(data, 0, data.length);
            output.write(out.toByteArray());
        }
    }

    /** Qualcosa che deve finire in un errore di rete, e presto. */
    private abstract static class Doomed {
        abstract void run() throws IOException;

        boolean failsWithin(int timeoutMs) {
            long end = TvLine.deadline(timeoutMs);
            try {
                run();
                return false;
            } catch (IOException expected) {
                return TvLine.left(end) > 0;
            }
        }
    }

    // ---------------------------------------------------------------- WebSocket

    /** Una linea che tiene ciò che arriva. */
    private static class Ear extends Ws {
        final List<String> heard = new ArrayList<String>();

        Ear(Dialect.Target target) {
            super(target, 9001, false);
        }

        @Override
        String path() {
            return "/";
        }

        @Override
        synchronized void onText(String text) {
            heard.add(text);
            notifyAll();
        }

        synchronized String hear(int wanted, int timeoutMs) throws IOException {
            long end = deadline(timeoutMs);
            while (heard.size() < wanted) {
                if (!awaitNews(end)) {
                    return "nulla";
                }
            }
            return heard.get(wanted - 1);
        }
    }

    /** Una TV che dopo il saluto manda questi byte, poi tace. */
    private static class Hostile extends Tv {
        private final byte[] bytes;

        Hostile(int... bytes) throws Exception {
            this.bytes = new byte[bytes.length];
            for (int index = 0; index < bytes.length; index++) {
                this.bytes[index] = (byte) bytes[index];
            }
            listen(9001, null);
        }

        @Override
        void serve(int port, Socket socket) throws Exception {
            Screen screen = new Screen(socket);
            screen.output.write(bytes);
            while (true) {
                got.add(screen.read());
            }
        }

        /** Vero se la linea cade da sola, invece di aspettare o di credere a ciò che legge. */
        boolean isCutOff() throws IOException {
            final Ear ear = new Ear(target());
            ear.open(2000);
            return new Doomed() {
                @Override
                void run() throws IOException {
                    ear.hear(1, 1500);
                }
            } .failsWithin(1000);
        }
    }

    private static void testWs() throws Exception {
        // Esempio della RFC 6455, punto 1.3
        check("Prova del saluto, come nella regola", Ws.proof("dGhlIHNhbXBsZSBub25jZQ==")
            .equals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo="));
        // "ci" e "ao" in due pezzi, con in mezzo un ping mascherato come fanno certe TV
        Hostile pieces = new Hostile(0x01, 2, 'c', 'i', 0x89, 0x81, 1, 2, 3, 4, 'x' ^ 1,
            0x80, 2, 'a', 'o');
        Ear ear = new Ear(pieces.target());
        ear.open(2000);
        check("Messaggio a pezzi, e ping con la sua risposta",
            ear.hear(1, 1000).equals("ciao") && pieces.got(1).get(0).equals("10:x"));
        ear.close();
        check("Messaggi enormi, fuori posto o chiusi: la linea cade",
            new Hostile(0x81, 127, 0x7F, 255, 255, 255, 255, 255, 255, 255).isCutOff()
            && new Hostile(0x81, 127, 0, 0, 0, 0, 0, 1, 0, 1).isCutOff()
            && new Hostile(0x80, 1, 'a').isCutOff() && new Hostile(0xF1, 1, 'a').isCutOff()
            && new Hostile(0x09, 0).isCutOff() && new Hostile(0x88, 0).isCutOff());
        final Ear liar = new Ear(new Tv() {
            @Override
            void serve(int port, Socket socket) throws Exception {
                socket.getOutputStream().write(("HTTP/1.1 101 OK\r\nSec-WebSocket-Accept: "
                    + "s3pPLMBiTxaQ9kYGzzhZRbK+xOo=\r\n\r\n").getBytes("US-ASCII"));
                socket.getInputStream().read(new byte[2000]);
            }

            Dialect.Target ready() throws Exception {
                listen(9001, null);
                return target();
            }
        } .ready());
        final Ear slow = new Ear(new Tv() {
            @Override
            void serve(int port, Socket socket) throws Exception {
                while (true) {
                    // Un byte alla volta, all'infinito: ogni lettura riesce, il tempo passa
                    socket.getOutputStream().write('H');
                    Thread.sleep(20);
                }
            }

            Dialect.Target ready() throws Exception {
                listen(9001, null);
                return target();
            }
        } .ready());
        check("Chi risponde a caso o un byte alla volta non tiene fermo nessuno", new Doomed() {
            @Override
            void run() throws IOException {
                liar.open(2000);
            }
        } .failsWithin(1500) && new Doomed() {
            @Override
            void run() throws IOException {
                slow.open(300);
            }
        } .failsWithin(1000));
    }

    // ---------------------------------------------------------------- Samsung

    private static final String SAMSUNG_PATH =
        "/api/v2/channels/samsung.remote.control?name=U2VudGluZWxsYQ%3D%3D";

    private static class Samsung extends Tv {
        volatile boolean accepts = true;

        Samsung() throws IOException {
            super();
        }

        @Override
        void serve(int port, Socket socket) throws Exception {
            Screen screen = new Screen(socket);
            got.add(port + " " + screen.path);
            if (screen.path.equals("/api/v2/")) {
                screen.output.write(("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n"
                    + "{\"device\":{\"PowerState\":\"on\",\"TokenAuthSupport\":\"true\","
                    + "\"modelName\":\"QE55Q60TAU\"},\"type\":\"Samsung SmartTV\"}")
                    .getBytes(StandardCharsets.UTF_8));
                return;
            }
            screen.write("{\"event\":\"ms.remote.touchDisable\"}");
            if (!screen.path.endsWith("&token=12345678")) {
                person.called.await(3, TimeUnit.SECONDS);
            }
            if (!accepts) {
                screen.write("{\"event\":\"ms.channel.unauthorized\"}");
                return;
            }
            screen.write("{\"data\":{\"clients\":[],\"id\":\"x\",\"token\":\"12345678\"},"
                + "\"event\":\"ms.channel.connect\"}");
            while (true) {
                got.add(screen.read());
            }
        }
    }

    private static void testSamsung(Identity first, Identity second) throws Exception {
        Samsung tv = new Samsung();
        tv.listen(8001, null);
        tv.listen(8002, first);
        Dialect remote = SamsungTv.find(tv.target());
        check("Samsung: riconosciuta con una sola domanda di lettura", remote != null
            && tv.got(1).equals(Collections.singletonList("8001 /api/v2/")));
        tv.got.clear();
        check("Samsung: la prima volta chiede il permesso", remote.open(tv.person)
            == Dialect.Reply.DONE && tv.person.times == 1
            && tv.got(1).equals(Collections.singletonList("8002 " + SAMSUNG_PATH)));
        tv.got.clear();
        Dialect.Reply reply = remote.press(RemoteKey.VOLUME_UP);
        check("Samsung: un tasto è un messaggio solo, quello di samsungtvws",
            reply == Dialect.Reply.SENT && tv.got(1).equals(Collections.singletonList(
                "{\"method\": \"ms.remote.control\", \"params\": {\"Cmd\": \"Click\", "
                + "\"DataOfCmd\": \"KEY_VOLUP\", \"Option\": \"false\", "
                + "\"TypeOfRemote\": \"SendRemoteKey\"}}")));
        remote.close();

        tv.got.clear();
        tv.person = new Person();
        remote = SamsungTv.find(tv.target());
        check("Samsung: la seconda volta manda il gettone e non chiede nulla",
            remote.open(tv.person) == Dialect.Reply.DONE && tv.person.times == 0
            && tv.got(2).get(1).equals("8002 " + SAMSUNG_PATH + "&token=12345678"));
        remote.close();

        tv.stop(8002);
        tv.listen(8002, second);
        tv.got.clear();
        check("Samsung: a un altro certificato il gettone non va, si chiede di nuovo",
            SamsungTv.find(tv.target()).open(tv.person) == Dialect.Reply.DONE
            && tv.person.times == 1 && tv.got(2).get(1).equals("8002 " + SAMSUNG_PATH));

        tv.accepts = false;
        check("Samsung: un no è un no, e il gettone rifiutato si dimentica",
            SamsungTv.find(tv.target()).open(tv.person) == Dialect.Reply.REFUSED
            && tv.memory.get("samsung") == null);

        tv.stop(8002);
        tv.accepts = true;
        tv.got.clear();
        tv.memory.put("samsung", " 12345678");
        remote = SamsungTv.find(tv.target());
        check("Samsung: se c'è solo la porta in chiaro ci va, senza gettone",
            remote.open(tv.person) == Dialect.Reply.DONE
            && tv.got(2).get(1).equals("8001 " + SAMSUNG_PATH));
        remote.close();
    }

    // ---------------------------------------------------------------- LG

    /** Come la TV finta di aiowebostv. */
    private static class Lg extends Tv {
        volatile boolean accepts = true;
        volatile boolean blocksSigned = false;
        volatile boolean isBooting = false;
        volatile String pad;

        Lg() throws IOException {
            super();
            pad = "wss://" + host.getHostAddress() + ":3001/resources/a1/netinput.pointer.sock";
        }

        @Override
        void serve(int port, Socket socket) throws Exception {
            Screen screen = new Screen(socket);
            if (!screen.path.equals("/")) {
                got.add(screen.path);
            }
            while (true) {
                String text = screen.read();
                got.add(text);
                Json json = Json.parse(text);
                String type = json.get("type").text();
                String id = Json.quote(json.get("id").text());
                if (type.equals("hello")) {
                    screen.write("{\"type\":\"hello\",\"id\":\"hello\",\"payload\":{}}");
                } else if (type.equals("register")) {
                    register(screen, json.get("payload"));
                } else if (text.contains("getPointerInputSocket")) {
                    answer(screen, id, "\"socketPath\":\"" + pad + "\",");
                } else if (text.contains("getVolume")) {
                    answer(screen, id, "\"volumeStatus\":{\"volume\":12,\"muteStatus\":false},");
                } else if (text.contains("channelUp")) {
                    screen.write("{\"type\":\"error\",\"id\":" + id + ",\"error\":\"500\"}");
                } else if (text.contains("turnOff")) {
                    return;
                } else if (type.equals("request")) {
                    answer(screen, id, "");
                }
            }
        }

        private void answer(Screen screen, String id, String fields) throws IOException {
            screen.write("{\"type\":\"response\",\"id\":" + id + ",\"payload\":{" + fields
                + "\"returnValue\":true}}");
        }

        private void register(Screen screen, Json payload) throws Exception {
            String error = "{\"type\":\"error\",\"id\":\"register_0\",\"error\":\"403\"}";
            if (isBooting || blocksSigned && payload.get("manifest").has("signatures")) {
                screen.write(error);
                return;
            }
            if (!payload.get("client-key").text().equals("chiave-1")) {
                screen.write("{\"type\":\"response\",\"id\":\"register_0\",\"payload\":"
                    + "{\"pairingType\":\"PROMPT\",\"returnValue\":true}}");
                person.called.await(3, TimeUnit.SECONDS);
            }
            if (!accepts) {
                screen.write(error);
                return;
            }
            screen.write("{\"type\":\"registered\",\"id\":\"register_0\",\"payload\":"
                + "{\"client-key\":\"chiave-1\"}}");
        }
    }

    /** Le richieste di entrare arrivate, ognuna come impronta: sono lunghe duemila lettere. */
    private static List<String> registrations(Tv tv) throws Exception {
        List<String> prints = new ArrayList<String>();
        for (String text : tv.got(1)) {
            if (text.contains("register_0")) {
                byte[] print = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
                prints.add(Facts.hex(print, 0, 4, 4).replace(" ", ""));
            }
        }
        tv.got.clear();
        return prints;
    }

    private static void testLg(Identity first, Identity second) throws Exception {
        // Impronte dei messaggi di aiowebostv: con e senza firma, la prima volta e la seconda
        String signed = "B2889E45";
        String known = "C74C4F56";
        String unsigned = "C262DB02";
        Lg tv = new Lg();
        tv.listen(3001, first);
        Dialect remote = LgTv.find(tv.target());
        check("LG: riconosciuta con un saluto", remote != null && tv.got(1).equals(
            Arrays.asList("{\"id\": \"hello\", \"type\": \"hello\", \"payload\": {}}")));
        tv.got.clear();
        check("LG: la prima volta chiede il permesso, con il messaggio di aiowebostv",
            remote.open(tv.person) == Dialect.Reply.DONE && tv.person.times == 1
            && registrations(tv).equals(Arrays.asList(signed)));
        check("LG: un ordine e un tasto, uno per tocco, come quelli di aiowebostv",
            remote.press(RemoteKey.VOLUME_UP) == Dialect.Reply.DONE
            && remote.press(RemoteKey.UP) == Dialect.Reply.SENT && tv.got(2).equals(Arrays.asList(
                "{\"id\": 1, \"type\": \"request\", \"uri\": \"ssap://audio/volumeUp\", "
                + "\"payload\": {}}", "type:button\nname:UP\n\n")));
        check("LG: dice il volume, e se la TV rifiuta un ordine si sa",
            remote.state(Lang.EN).equals("Volume 12")
            && remote.press(RemoteKey.CHANNEL_UP) == Dialect.Reply.REFUSED);
        check("LG: spegnendosi chiude senza rispondere, ed è riuscito",
            remote.press(RemoteKey.OFF) == Dialect.Reply.DONE);
        remote.close();

        tv.got.clear();
        tv.person = new Person();
        tv.pad = "wss://127.0.0.1:3001/resources/a1/netinput.pointer.sock";
        remote = LgTv.find(tv.target());
        check("LG: la seconda volta manda la chiave e non chiede nulla",
            remote.open(tv.person) == Dialect.Reply.DONE && tv.person.times == 0
            && registrations(tv).equals(Arrays.asList(known)));
        check("LG: il canale dei tasti su un altro apparecchio non si apre",
            !remote.keys().contains(RemoteKey.UP) && remote.keys().contains(RemoteKey.OFF)
            && remote.press(RemoteKey.UP) == Dialect.Reply.REFUSED && tv.got(0).isEmpty());
        remote.close();

        tv.isBooting = true;
        final Dialect early = LgTv.find(tv.target());
        check("LG: mentre si accende rifiuta tutti, ma la chiave si tiene", new Doomed() {
            @Override
            void run() throws IOException {
                early.open(null);
            }
        } .failsWithin(1000) && tv.memory.get("lg").endsWith(" chiave-1"));
        tv.isBooting = false;

        tv.stop(3001);
        tv.listen(3001, second);
        tv.got.clear();
        tv.blocksSigned = true;
        tv.accepts = false;
        check("LG: a un altro certificato la chiave non va; firma rifiutata, una volta senza",
            LgTv.find(tv.target()).open(tv.person) == Dialect.Reply.REFUSED
            && tv.person.times == 1
            && registrations(tv).equals(Arrays.asList(signed, unsigned)));
    }

    // ---------------------------------------------------------------- Android TV

    private static class Android extends Tv {
        private final Identity own;
        /** I certificati che conosce, e il codice che mostra. */
        private final Set<Certificate> known =
            Collections.synchronizedSet(new HashSet<Certificate>());
        private volatile String code = "";

        Android(Identity own) throws IOException {
            super();
            this.own = own;
        }

        @Override
        void serve(int port, Socket socket) throws Exception {
            Certificate client = ((SSLSocket) socket).getSession().getPeerCertificates()[0];
            DataInputStream input = new DataInputStream(socket.getInputStream());
            OutputStream output = socket.getOutputStream();
            if (port == 6467) {
                pair(client, input, output);
            } else if (known.contains(client)) {
                // Configurazione con 639, poi 622, un ping, accesa, volume 12 di 100 muto
                output.write(bytes("290a2708ff0412220a11534849454c4420416e64726f696420545612064e"
                    + "56494449413205312e322e33"));
                got.add(read(input));
                output.write(bytes("05120308ee04"));
                got.add(read(input));
                output.write(bytes("0442020819" + "099203063064380c4001" + "05c202020801"));
                while (true) {
                    got.add(read(input));
                }
            }
            // A chi non conosce chiude la porta, senza dire perché
        }

        private void pair(Certificate client, DataInputStream input, OutputStream output)
                throws Exception {
            for (String answer : new String[] {"07080210c8015a00", "10080210c801a20108120408031006"
                    + "1801", "08080210c801fa0100"}) {
                got.add(read(input));
                if (answer.startsWith("08")) {
                    code = code(client);
                }
                output.write(bytes(answer));
            }
            String text = read(input);
            got.add(text);
            byte[] secret = AndroidTv.secret(code, numbers(client));
            if (text.equals("2a080210c801c202220a20" + hex(secret))) {
                known.add(client);
                output.write(bytes("08080210c801ca0200"));
            } else {
                output.write(bytes("050802109203"));
            }
        }

        private BigInteger[] numbers(Certificate client) {
            RSAPublicKey theirs = (RSAPublicKey) client.getPublicKey();
            RSAPublicKey ours = (RSAPublicKey) own.certificate.getPublicKey();
            return new BigInteger[] {theirs.getModulus(), theirs.getPublicExponent(),
                ours.getModulus(), ours.getPublicExponent()};
        }

        /** Le ultime quattro cifre le sceglie la TV, le prime due vengono dall'impronta. */
        private String code(Certificate client) throws IOException {
            for (int first = 0; first < 256; first++) {
                String code = String.format("%02XABCD", first);
                if (AndroidTv.secret(code, numbers(client)) != null) {
                    return code;
                }
            }
            return "";
        }

        /** Un messaggio con davanti la sua misura, in esadecimale. */
        private static String read(DataInputStream input) throws IOException {
            byte[] data = new byte[input.readUnsignedByte() + 1];
            data[0] = (byte) (data.length - 1);
            input.readFully(data, 1, data.length - 1);
            return hex(data);
        }
    }

    private static String hex(byte[] data) {
        StringBuilder out = new StringBuilder();
        for (byte piece : data) {
            out.append(String.format("%02x", piece));
        }
        return out.toString();
    }

    private static byte[] bytes(String hex) {
        byte[] data = new byte[hex.length() / 2];
        for (int index = 0; index < data.length; index++) {
            data[index] = (byte) Integer.parseInt(hex.substring(index * 2, index * 2 + 2), 16);
        }
        return data;
    }

    /** Vero se non si legge come protobuf, e lo si dice con un errore di rete. */
    private static boolean isBroken(final String hex) {
        return new Doomed() {
            @Override
            void run() throws IOException {
                Proto.parse(bytes(hex)).message(1).message(1);
            }
        } .failsWithin(1000);
    }

    private static void testAndroid(Identity first, Identity second) throws Exception {
        X509Certificate ours = Identity.read(first.save()).certificate;
        ours.verify(ours.getPublicKey());
        ours.checkValidity();
        check("Il nostro certificato si rilegge, e la firma torna", ours.getVersion() == 3
            && ours.getSubjectX500Principal().getName().equals("CN=Sentinella")
            && ours.getBasicConstraints() == 0 && ours.getSubjectAlternativeNames().size() == 1
            && Identity.read("a b") == null && Identity.read("") == null);
        check("Messaggi protobuf rotti: un errore", isBroken("0a05ff") && isBroken("0b")
            && isBroken("0000") && isBroken("08ffffffffffffffffffff01") && isBroken("0a02ffff")
            && isBroken("0affffffffffffffff7f"));
        // Numeri scelti a caso, impronta calcolata da androidtvremote2
        BigInteger[] numbers = {BigInteger.valueOf(0xABC), BigInteger.valueOf(0x11),
            BigInteger.valueOf(0xFEDC), BigInteger.valueOf(0x10001)};
        check("Android TV: la prova del codice è quella di androidtvremote2",
            hex(AndroidTv.secret(" c3abcd", numbers)).equals(
                "c3daf94aece0bbde30c75f6bdeacfea1a78bf8a56dc1bfb7808f6fe12e45627c")
            && AndroidTv.secret("C4ABCD", numbers) == null
            && AndroidTv.secret("12345", numbers) == null);

        Android tv = new Android(first);
        tv.listen(6467, first);
        tv.listen(6466, first);
        Dialect remote = AndroidTv.find(tv.target());
        check("Android TV: riconosciuta senza mandare nulla",
            remote != null && tv.got(0).isEmpty());
        check("Android TV: la prima volta mostra il codice, con i messaggi di androidtvremote2",
            remote.open(null) == Dialect.Reply.CODE && tv.got(3).equals(Arrays.asList(
                "1e080210c80152170a0961747672656d6f7465120a53656e74696e656c6c61",
                "10080210c801a201080a04080310061801", "10080210c801f201080a04080310061001"))
            && tv.memory.values.isEmpty());
        tv.got.clear();
        check("Android TV: un codice scritto male non parte, e si può riscrivere",
            remote.enter("00ABCE") == Dialect.Reply.REFUSED && tv.got(0).isEmpty()
            && remote.enter(tv.code.toLowerCase(Locale.ROOT)) == Dialect.Reply.DONE);
        check("Android TV: risponde alla TV e manda i tasti come androidtvremote2",
            remote.press(RemoteKey.VOLUME_UP) == Dialect.Reply.SENT
            && tv.got(5).subList(1, 5).equals(Arrays.asList(
                "1d0a1b0863121718012201312a0961747672656d6f74653205312e302e30", "0412020863",
                "044a020819", "06520408181003"))
            && remote.state(Lang.EN).equals("Muted"));
        remote.close();

        tv.got.clear();
        remote = AndroidTv.find(tv.target());
        check("Android TV: la seconda volta la TV ci riconosce",
            remote.open(null) == Dialect.Reply.DONE && tv.got(3).size() == 3);
        remote.close();
        tv.stop(6466);
        tv.listen(6466, second);
        check("Android TV: con un altro certificato si ricomincia dal codice",
            AndroidTv.find(tv.target()).open(null) == Dialect.Reply.CODE);
        tv.stop(6466);
        tv.listen(6466, first);
        tv.known.clear();
        check("Android TV: se ci ha dimenticati si ricomincia dal codice",
            AndroidTv.find(tv.target()).open(null) == Dialect.Reply.CODE);
        tv.stop(6467);
        check("Android TV: senza le due porte non è lei", AndroidTv.find(tv.target()) == null);
    }

    // ---------------------------------------------------------------- Cast

    private static class Speaker extends Tv {
        private static final String SPACE = "urn:x-cast:com.google.cast.";
        /** Il primo messaggio sul canale dell'apparecchio, byte per byte. */
        private volatile String first = "";

        Speaker() throws IOException {
            super();
        }

        @Override
        void serve(int port, Socket socket) throws Exception {
            DataInputStream input = new DataInputStream(socket.getInputStream());
            OutputStream output = socket.getOutputStream();
            say(output, SPACE + "tp.heartbeat", "{\"type\":\"PING\"}");
            while (true) {
                byte[] data = new byte[input.readInt()];
                input.readFully(data);
                Proto message = Proto.parse(data);
                Json json = Json.parse(message.text(6));
                got.add(message.text(3) + " " + message.text(6));
                if (first.isEmpty() && message.text(4).endsWith("receiver")) {
                    first = hex(data);
                }
                String number = ",\"requestId\":" + json.get("requestId").text() + "}";
                if (message.text(4).equals(SPACE + "receiver")) {
                    say(output, message.text(4), "{\"type\":\"RECEIVER_STATUS\",\"status\":{"
                        + "\"applications\":[{\"namespaces\":[{\"name\":\"" + SPACE
                        + "media\"}],\"sessionId\":\"sessione\",\"transportId\":"
                        + "\"web-5\"}],\"volume\":{\"level\":0.35,\"muted\":"
                        + json.get("volume").get("muted").isTrue() + "}}" + number);
                } else if (json.get("type").text().equals("QUEUE_UPDATE")) {
                    say(output, message.text(4), "{\"type\":\"INVALID_REQUEST\"" + number);
                } else if (message.text(4).equals(SPACE + "media")) {
                    say(output, message.text(4), "{\"type\":\"MEDIA_STATUS\",\"status\":[{"
                        + "\"mediaSessionId\":7,\"supportedMediaCommands\":65}]" + number);
                }
            }
        }

        private static void say(OutputStream output, String space, String json)
                throws IOException {
            byte[] data = new Proto().put(1, 0).put(2, from(space)).put(3, "*").put(4, space)
                .put(5, 0).put(6, json).bytes();
            output.write(new byte[] {0, 0, (byte) (data.length >> 8), (byte) data.length});
            output.write(data);
        }

        private static String from(String space) {
            if (space.endsWith("media")) {
                return "web-5";
            }
            return "receiver-0";
        }
    }

    private static void testCast(Identity identity) throws Exception {
        Speaker speaker = new Speaker();
        speaker.listen(8009, identity);
        Dialect remote = Cast.find(speaker.target());
        check("Cast: riconosciuto chiedendogli come sta, e risponde ai suoi ping", remote != null
            && speaker.got(3).contains("receiver-0 {\"type\": \"PONG\"}")
            && speaker.first.equals("0800120873656e6465722d301a0a72656365697665722d30222375726e3a"
                + "782d636173743a636f6d2e676f6f676c652e636173742e7265636569766572280032267b227479"
                + "7065223a20224745545f535441545553222c2022726571756573744964223a20317d"));
        check("Cast: i tasti sono quelli che l'app in corso accetta",
            remote.open(null) == Dialect.Reply.DONE && remote.state(Lang.IT).equals("Volume 35")
            && remote.keys().equals(Arrays.asList(RemoteKey.VOLUME_UP, RemoteKey.VOLUME_DOWN,
                RemoteKey.MUTE, RemoteKey.PLAY, RemoteKey.PAUSE, RemoteKey.STOP, RemoteKey.NEXT)));
        speaker.got(1);
        speaker.got.clear();
        check("Cast: ogni tasto un comando, come quelli di pychromecast; un no si sa",
            remote.press(RemoteKey.MUTE) == Dialect.Reply.DONE
            && remote.press(RemoteKey.PAUSE) == Dialect.Reply.DONE
            && remote.press(RemoteKey.NEXT) == Dialect.Reply.REFUSED
            && remote.press(RemoteKey.PREVIOUS) == Dialect.Reply.REFUSED
            && speaker.got(3).equals(Arrays.asList("receiver-0 {\"type\": \"SET_VOLUME\", "
                + "\"volume\": {\"muted\": true}, \"requestId\": 3}", "web-5 {\"type\": "
                + "\"PAUSE\", \"mediaSessionId\": 7, \"requestId\": 4, \"sessionId\": "
                + "\"sessione\"}", "web-5 {\"type\": \"QUEUE_UPDATE\", \"jump\": 1, "
                + "\"mediaSessionId\": 7, \"requestId\": 5, \"sessionId\": \"sessione\"}")));
        remote.close();
    }

    // ---------------------------------------------------------------- TCL

    /** Una TCL senza Android: legge un messaggio per collegamento, poi chiude, tace o parla. */
    private static class Tcl extends Tv {
        static final int CLOSES = 0;
        static final int QUIET = 1;
        static final int FLOOD = 2;
        volatile int after = CLOSES;

        Tcl() throws IOException {
            super();
        }

        @Override
        void serve(int port, Socket socket) throws Exception {
            ByteArrayOutputStream message = new ByteArrayOutputStream();
            byte[] buffer = new byte[256];
            int read = socket.getInputStream().read(buffer);
            while (read >= 0) {
                message.write(buffer, 0, read);
                read = socket.getInputStream().read(buffer);
            }
            if (message.size() > 0) {
                got.add(new String(message.toByteArray(), StandardCharsets.UTF_8));
            }
            long end = TvLine.deadline(3000);
            while (after != CLOSES && TvLine.left(end) > 0) {
                if (after == FLOOD) {
                    socket.getOutputStream().write(buffer);
                } else {
                    Thread.sleep(10);
                }
            }
        }
    }

    /** I messaggi attesi sono quelli che l'app nScreen di TCL manda davvero (tcl-link). */
    private static void testTcl() throws Exception {
        Tcl tv = new Tcl();
        tv.listen(4123, null);
        final Dialect remote = TclTv.find(tv.target());
        check("TCL: riconosciuta senza mandare nulla; dalla rete si spegne soltanto",
            remote != null && tv.got(0).isEmpty() && remote.keys().contains(RemoteKey.OFF)
            && !remote.keys().contains(RemoteKey.POWER) && !remote.keys().contains(RemoteKey.ON));
        check("TCL: un tasto è un messaggio solo, quello dell'app nScreen",
            remote.press(RemoteKey.VOLUME_UP) == Dialect.Reply.SENT
            && remote.press(RemoteKey.OFF) == Dialect.Reply.SENT
            && tv.got(2).equals(Arrays.asList("<?xml version=\"1.0\" encoding=\"utf-8\"?><root>"
                + "<action name=\"setKey\" eventAction=\"TR_DOWN\" keyCode=\"TR_KEY_VOL_UP\" />"
                + "</root>", "<?xml version=\"1.0\" encoding=\"utf-8\"?><root><action "
                + "name=\"setKey\" eventAction=\"TR_DOWN\" keyCode=\"TR_KEY_POWER\" /></root>")));
        long start = System.nanoTime();
        tv.after = Tcl.QUIET;
        boolean sent = remote.press(RemoteKey.MUTE) == Dialect.Reply.SENT;
        tv.after = Tcl.FLOOD;
        sent = sent && remote.press(RemoteKey.OK) == Dialect.Reply.SENT;
        tv.after = Tcl.CLOSES;
        check("TCL: chi tace o risponde a fiumi non tiene ferma la pagina", sent
            && TvLine.left(start + 2000 * 1000000L) > 0 && tv.got(4).size() == 4);
        remote.close();
        check("TCL: chiusa non manda più nulla, e senza la porta 4123 non è lei", new Doomed() {
            @Override
            void run() throws IOException {
                remote.press(RemoteKey.OK);
            }
        } .failsWithin(300) && tv.got(5).size() == 4 && TclTv.find(new Tcl().target()) == null);
    }

    // ---------------------------------------------------------------- chiusura

    private static int listeners() {
        int count = 0;
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.getName().equals("sentinella-tv")) {
                count = count + 1;
            }
        }
        return count;
    }

    /** Chiudere la pagina mentre la TV aspetta un sì libera subito chi aspettava. */
    private static void testClose(Identity identity) throws Exception {
        int before = listeners();
        final Samsung tv = new Samsung();
        tv.listen(8001, null);
        tv.listen(8002, identity);
        final Dialect remote = SamsungTv.find(tv.target());
        final Dialect.Prompt leaving = new Dialect.Prompt() {
            @Override
            public void onConsent() {
                // Da un altro thread, quando questo sta già aspettando la TV
                new Timer(true).schedule(new TimerTask() {
                    @Override
                    public void run() {
                        remote.close();
                    }
                }, 200);
            }
        };
        check("Chiudere interrompe l'attesa, e dopo non ci si ricollega", new Doomed() {
            @Override
            void run() throws IOException {
                remote.open(leaving);
            }
        } .failsWithin(2500) && new Doomed() {
            @Override
            void run() throws IOException {
                remote.open(leaving);
            }
        } .failsWithin(200) && new Doomed() {
            @Override
            void run() throws IOException {
                remote.press(RemoteKey.OK);
            }
        } .failsWithin(200));
        long end = TvLine.deadline(2000);
        while (listeners() > before && TvLine.left(end) > 0) {
            Thread.sleep(10);
        }
        check("Con la chiusura finisce anche il thread che ascoltava", listeners() <= before);
    }

    public static void main(String[] args) throws Exception {
        Identity first = Identity.create();
        Identity second = Identity.create();
        testWs();
        testSamsung(first, second);
        testLg(first, second);
        testAndroid(first, second);
        testTcl();
        testCast(first);
        testClose(first);
        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
