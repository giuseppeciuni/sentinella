package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.view.View;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.function.BooleanSupplier;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * «Telecomando» di un apparecchio della rete, dalla pagina fino ai socket, con una TV Samsung finta
 * su questo PC: chiede il permesso sullo schermo, poi riceve un tasto per ogni tocco, una volta
 * sola, e quando si lascia la pagina il collegamento si chiude. Immagini rete*.png.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "it-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ReteLab {

    private static final String HERE = "127.0.0.9";
    private static final String TV = "mac:8C:79:F5:33:20:AB";
    private static final String SPEAKER = "mac:AC:63:BE:20:11:07";

    /** La rete di questo PC, e solo lei: ciò che è per altri non parte. */
    private static class Pc implements Link {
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
            return new DatagramSocket() {
                @Override
                public void send(DatagramPacket packet) throws IOException {
                    if (packet.getAddress().isLoopbackAddress()) {
                        super.send(packet);
                    }
                }
            };
        }

        @Override
        public HttpURLConnection http(URL url) throws IOException {
            return (HttpURLConnection) url.openConnection();
        }
    }

    /** La TV: la sua scheda e, sulla stessa porta in chiaro, il canale dei tasti. */
    private static class Tv extends Thread implements Closeable {
        private final ServerSocket server =
            new ServerSocket(8001, 10, InetAddress.getByName(HERE));
        /** La persona ha risposto di sì sullo schermo. */
        final CountDownLatch yes = new CountDownLatch(1);
        final List<String> pressed = Collections.synchronizedList(new ArrayList<String>());
        volatile boolean left = false;

        Tv() throws IOException {
            setDaemon(true);
            start();
        }

        @Override
        public void run() {
            while (!server.isClosed()) {
                try {
                    Socket socket = server.accept();
                    new Thread(() -> serve(socket), "tv").start();
                } catch (IOException closed) {
                    return;
                }
            }
        }

        private void serve(Socket socket) {
            try (Socket it = socket) {
                String head = head(it.getInputStream());
                if (!head.contains("Upgrade: websocket")) {
                    String card = "{\"type\": \"Samsung SmartTV\", \"device\": {\"type\": "
                        + "\"Samsung SmartTV\", \"model\": \"20_NIKEM_UHD\"}}";
                    say(it, "HTTP/1.1 200 OK\r\nContent-Length: " + card.length() + "\r\n\r\n"
                        + card);
                    return;
                }
                String key = head.replaceAll("(?s).*Sec-WebSocket-Key: ([^\r]+).*", "$1");
                say(it, "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n"
                    + "Connection: Upgrade\r\nSec-WebSocket-Accept: " + Ws.proof(key)
                    + "\r\n\r\n");
                yes.await();
                String welcome = "{\"event\": \"ms.channel.connect\", \"data\": {}}";
                it.getOutputStream().write(new byte[] {(byte) 0x81, (byte) welcome.length()});
                say(it, welcome);
                while (true) {
                    String text = frame(it.getInputStream());
                    if (text.contains("DataOfCmd")) {
                        pressed.add(text.replaceAll(".*\"DataOfCmd\": \"([^\"]+)\".*", "$1"));
                    }
                }
            } catch (IOException | InterruptedException over) {
                left = true;
            }
        }

        private static void say(Socket socket, String text) throws IOException {
            socket.getOutputStream().write(text.getBytes(StandardCharsets.UTF_8));
            socket.getOutputStream().flush();
        }

        private static int one(InputStream input) throws IOException {
            int value = input.read();
            if (value < 0) {
                throw new IOException("Il telefono se n'è andato");
            }
            return value;
        }

        private static String head(InputStream input) throws IOException {
            StringBuilder head = new StringBuilder();
            while (head.indexOf("\r\n\r\n") < 0) {
                head.append((char) one(input));
            }
            return head.toString();
        }

        private static String frame(InputStream input) throws IOException {
            one(input);
            int length = one(input) & 0x7F;
            if (length == 126) {
                length = one(input) << 8 | one(input);
            }
            int[] mask = {one(input), one(input), one(input), one(input)};
            StringBuilder text = new StringBuilder();
            for (int index = 0; index < length; index++) {
                text.append((char) (one(input) ^ mask[index % 4]));
            }
            return text.toString();
        }

        @Override
        public void close() throws IOException {
            server.close();
        }
    }

    private MainActivity a;

    private View root() {
        return a.getWindow().getDecorView();
    }

    /** Quanto sta in basso nella pagina. */
    private static int top(View view) {
        int top = 0;
        View each = view;
        while (each.getParent() instanceof View) {
            top = top + each.getTop();
            each = (View) each.getParent();
        }
        return top;
    }

    /** Qui il tempo è vero: dall'altra parte c'è un socket. */
    private static void finché(String what, BooleanSupplier done) throws Exception {
        long end = System.nanoTime() + 20_000_000_000L;
        while (!done.getAsBoolean()) {
            assertTrue(what, System.nanoTime() < end);
            Thread.sleep(20);
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    @Test
    public void unaTvChiedeIlPermessoEPoiObbedisce() throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        c.create().start().resume().visible();
        Fake.install(a);
        Inspector.relocalize(a);
        a.goTo(Section.WIFI);
        // Da guardare per il suo microfono, finché la persona non dice che è suo
        a.openDetail(SPEAKER);
        assertNotNull("anche a chi non è ancora segnato", Aiuti.testo(root(), "Telecomando"));
        a.openDetail(TV);
        Aiuti.tocca(Aiuti.testo(root(), "Telecomando"));
        finché("senza Wi-Fi non si prova", () -> Aiuti.testo(root(), "Adesso non posso") != null);

        RemotePages pages = (RemotePages) Fake.get(MainActivity.class, "remotePages", a);
        pages.stopLink();
        try (Tv tv = new Tv()) {
            NetLink link = new NetLink(a, Fake.dev(HERE, "8C:79:F5:33:20:AB", "Samsung", null),
                    RemoteStore.tokens(a, TV), Lang.IT, (RemoteLink.Watcher) Fake.get(
                    RemotePages.class, "watcher", pages)) {
                @Override
                Link link() {
                    return new Pc();
                }
            };
            Fake.set(RemotePages.class, "link", pages, link);
            link.start();
            a.render();
            Shot.take(a, "rete1-cerco", true);
            finché("la TV chiede il permesso", () -> link.state == RemoteLink.State.CONSENT);
            assertNotNull(Aiuti.testo(root(), "Rispondi sullo schermo dell'apparecchio"));
            Shot.take(a, "rete2-permesso", true);
            tv.yes.countDown();
            finché("poi è pronta", () -> link.state == RemoteLink.State.READY);
            assertNotNull(Aiuti.testo(root(), "Pronto · TV Samsung"));
            assertEquals("guardare non preme nulla", "[]", tv.pressed.toString());
            View volume = Aiuti.descritta(root(), RemoteKey.VOLUME_UP.label(Lang.IT));
            Shot.take(a, "rete3-pronta", true);
            int before = top(volume);
            Aiuti.tocca(volume);
            finché("il tasto arriva", () -> !tv.pressed.isEmpty());
            finché("e la pagina lo dice",
                () -> Aiuti.testo(root(), "Inviato: guarda se l'ha fatto.") != null);
            Shot.take(a, "rete4-inviato", true);
            assertEquals("i tasti non si spostano sotto il dito", before, top(volume));
            a.goTo(Section.CHECK);
            finché("andando via si chiude", () -> tv.left);
            assertEquals("un tocco, un tasto", "[KEY_VOLUP]", tv.pressed.toString());
        }
    }
}
