package com.ciunix.sentinella;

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
import java.util.ArrayList;
import java.util.List;

/**
 * Collaudi di ciò che sta sotto ogni telecomando di rete: una richiesta HTTP parte una volta sola e
 * non segue rinvii, e un JSON scritto male o per far danni si legge come vuoto.
 */
public class WebTest {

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

    /** La rete del PC così com'è. */
    static class PcLink implements Link {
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
    }

    /** Un apparecchio che risponde sempre la stessa cosa e tiene il conto delle richieste. */
    static class Device extends Thread {
        private final ServerSocket server;
        private final String answer;
        final List<String> requests = new ArrayList<String>();

        Device(String answer) throws IOException {
            this.server = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
            this.answer = answer;
            setDaemon(true);
            start();
        }

        int port() {
            return server.getLocalPort();
        }

        @Override
        public void run() {
            while (true) {
                try (Socket socket = server.accept()) {
                    byte[] chunk = new byte[8192];
                    InputStream input = socket.getInputStream();
                    int count = input.read(chunk);
                    synchronized (requests) {
                        requests.add(new String(chunk, 0, Math.max(0, count),
                            StandardCharsets.UTF_8));
                    }
                    socket.getOutputStream().write(answer.getBytes(StandardCharsets.UTF_8));
                } catch (IOException ignored) {
                    // Chi chiedeva se n'è andato
                }
            }
        }
    }

    private static void testWeb() throws IOException {
        Link link = new PcLink();
        InetAddress here = InetAddress.getByName("127.0.0.1");
        Device plain = new Device("HTTP/1.1 200 OK\r\nContent-Length: 6\r\nX-Nome: TV\r\n"
            + "\r\nciào!");
        Web.Reply reply = Web.ask(link, here, plain.port(), false, "POST", "/tasto/su", "",
            "corpo", 2000);
        check("Risposta letta", reply.isOk() && reply.text.equals("ciào!")
            && reply.header("x-nome").equals("TV"));
        check("Richiesta con il suo corpo", plain.requests.size() == 1
            && plain.requests.get(0).startsWith("POST /tasto/su HTTP/1.1\r\n")
            && plain.requests.get(0).endsWith("Content-Length: 5\r\n\r\ncorpo"));
        Device pieces = new Device("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n"
            + "4\r\nuno \r\n3\r\ndue\r\n0\r\n\r\n");
        check("Risposta a pezzi",
            Web.get(link, here, pieces.port(), "/").text.equals("uno due"));
        Device moved = new Device("HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:"
            + plain.port() + "/\r\nContent-Length: 0\r\n\r\n");
        check("I rinvii non si seguono", Web.get(link, here, moved.port(), "/").status == 302
            && plain.requests.size() == 1);
        Device mute = new Device("");
        boolean refused = false;
        try {
            Web.get(link, here, mute.port(), "/accendi");
        } catch (IOException expected) {
            refused = true;
        }
        check("Chi chiude senza rispondere non riceve il comando due volte",
            refused && mute.requests.size() == 1);
        boolean stopped = false;
        try {
            Web.get(link, here, plain.port(), "/a HTTP/1.1\r\nX: y");
        } catch (IOException expected) {
            stopped = true;
        }
        check("Un a capo nel percorso non passa", stopped && plain.requests.size() == 1);
    }

    private static void testJson() {
        Json json = Json.parse(" {\"a\": {\"b\": [1, -2.5, \"tre\\u0020\\n\"]}, \"si\": true,"
            + " \"no\": null} ");
        check("Valori letti", json.get("a").get("b").at(1).number(0) == -2.5
            && json.get("a").get("b").at(2).text().equals("tre \n") && json.get("si").isTrue()
            && json.get("a").get("b").size() == 3);
        check("Ciò che manca è vuoto", json.get("x").get("y").at(3).text().isEmpty()
            && json.get("no").text().isEmpty() && json.get("x").number(7) == 7);
        check("JSON rotto: niente", Json.parse("{\"a\":1").names().isEmpty()
            && Json.parse("{\"a\":1} x").names().isEmpty() && Json.parse("").names().isEmpty()
            && Json.parse("{a:1}").names().isEmpty());
        StringBuilder deep = new StringBuilder();
        for (int index = 0; index < 5000; index++) {
            deep.append('[');
        }
        check("Troppo profondo: niente, e non cade", Json.parse(deep.toString()).size() == 0);
        check("Testo da spedire", Json.quote("a\"b\\c\nd").equals("\"a\\\"b\\\\c\\u000ad\"")
            && Json.parse(Json.quote("è \"così\"\n")).text().equals("è \"così\"\n"));
    }

    public static void main(String[] args) throws Exception {
        testWeb();
        testJson();
        System.out.println();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
