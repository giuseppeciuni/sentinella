package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Collaudi dei telecomandi delle TV contro TV finte su questo PC: il permesso si chiede la prima
 * volta e non la seconda, il gettone non va a chi mostra un altro certificato, un tasto arriva
 * una volta sola, e una TV ostile finisce in un errore, in fretta.
 *
 * I messaggi attesi non li ha scritti chi ha scritto le classi: li hanno prodotti, con gli stessi
 * dati, le librerie che le persone usano con TV vere (samsungtvws, aiowebostv, androidtvremote2).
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
        ServerSocket listen(final int port, Identity identity) throws Exception {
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
            return server;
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
            long end = Line.deadline(2000);
            while (got.size() < wanted && Line.left(end) > 0) {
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
            long end = Line.deadline(timeoutMs);
            try {
                run();
                return false;
            } catch (IOException expected) {
                return Line.left(end) > 0;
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
        ServerSocket server = tv.listen(8002, first);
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

        server.close();
        server = tv.listen(8002, second);
        tv.got.clear();
        check("Samsung: a un altro certificato il gettone non va, si chiede di nuovo",
            SamsungTv.find(tv.target()).open(tv.person) == Dialect.Reply.DONE
            && tv.person.times == 1 && tv.got(2).get(1).equals("8002 " + SAMSUNG_PATH));

        tv.accepts = false;
        check("Samsung: un no è un no, e il gettone rifiutato si dimentica",
            SamsungTv.find(tv.target()).open(tv.person) == Dialect.Reply.REFUSED
            && tv.memory.get("samsung") == null);

        server.close();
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
        ServerSocket server = tv.listen(3001, first);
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
            remote.state(Lang.of("en")).equals("Volume 12")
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

        server.close();
        tv.listen(3001, second);
        tv.got.clear();
        tv.blocksSigned = true;
        tv.accepts = false;
        check("LG: a un altro certificato la chiave non va; firma rifiutata, una volta senza",
            LgTv.find(tv.target()).open(tv.person) == Dialect.Reply.REFUSED
            && tv.person.times == 1
            && registrations(tv).equals(Arrays.asList(signed, unsigned)));
    }

    /** Chiudere la pagina mentre la TV aspetta un sì libera subito chi aspettava. */
    private static void testClose(Identity identity) throws Exception {
        final Samsung tv = new Samsung();
        tv.listen(8001, null);
        tv.listen(8002, identity);
        final Dialect remote = SamsungTv.find(tv.target());
        final Dialect.Prompt leaving = new Dialect.Prompt() {
            @Override
            public void onConsent() {
                remote.close();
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
    }

    public static void main(String[] args) throws Exception {
        Identity first = Identity.create();
        Identity second = Identity.create();
        testWs();
        testSamsung(first, second);
        testLg(first, second);
        testClose(first);
        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
