package com.ciunix.sentinella;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.function.BooleanSupplier;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * «Telecomando» di un apparecchio della rete, dalla pagina fino ai socket, con apparecchi finti su
 * questo PC. Una TV Samsung chiede il permesso sullo schermo, poi riceve un tasto per ogni tocco,
 * una volta sola, e quando si lascia la pagina il collegamento si chiude. Un climatizzatore Daikin
 * dice come sta, e un tocco cambia solo i gradi. Uno spento non è uno sconosciuto, e se il telefono
 * è in un'altra rete non si cerca nessuno. Immagini rete*.png.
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
        /** Dove sta davvero la porta 80, che qui non si può aprire. */
        private final int web;
        /** Falso se il telefono è in un'altra rete. */
        private final boolean near;
        volatile int asked = 0;

        Pc(int web, boolean near) {
            this.web = web;
            this.near = near;
        }

        @Override
        public boolean isNear(InetAddress address) {
            return near;
        }

        @Override
        public InetAddress resolve(String host) throws IOException {
            return InetAddress.getByName(host);
        }

        @Override
        public Socket tcp(InetAddress address, int port, int timeoutMs) throws IOException {
            asked = asked + 1;
            int real = port;
            if (port == 80) {
                real = web;
            }
            Socket socket = new Socket();
            socket.connect(new InetSocketAddress(address, real), timeoutMs);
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

    /** Un Daikin che si ricorda i gradi chiesti. orders: i comandi che ha ricevuto. */
    private static HttpServer daikin(List<String> orders) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(HERE, 0), 0);
        String[] degrees = {"21.0"};
        server.createContext("/aircon/get_control_info", call -> answer(call, "ret=OK,pow=1,"
            + "mode=4,adv=,stemp=" + degrees[0] + ",shum=0,f_rate=5,f_dir=0"));
        server.createContext("/aircon/get_sensor_info", call -> answer(call,
            "ret=OK,htemp=19.5,hhum=-,otemp=7.0,err=0,cmpfreq=0"));
        server.createContext("/aircon/set_control_info", call -> {
            String order = call.getRequestURI().getQuery();
            orders.add(order);
            degrees[0] = order.replaceAll(".*stemp=([0-9.]+).*", "$1");
            answer(call, "ret=OK,adv=");
        });
        server.start();
        return server;
    }

    private static void answer(HttpExchange call, String text) throws IOException {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        call.sendResponseHeaders(200, body.length);
        call.getResponseBody().write(body);
        call.close();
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

    private void apri() throws Exception {
        Aiuti.prepara();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        a = c.get();
        c.create().start().resume().visible();
        Fake.install(a);
        Inspector.relocalize(a);
        a.goTo(Section.WIFI);
    }

    /** «Telecomando» dalla scheda; poi, al posto del Wi-Fi che qui non c'è, la rete del PC. */
    private NetLink telecomando(Pc pc) throws Exception {
        a.openDetail(TV);
        Aiuti.tocca(Aiuti.testo(root(), "Telecomando"));
        finché("senza Wi-Fi non si prova", () -> Aiuti.testo(root(), "Adesso non posso") != null);
        RemotePages pages = (RemotePages) Fake.get(MainActivity.class, "remotePages", a);
        pages.stopLink();
        NetLink link = new NetLink(a, Fake.dev(HERE, "8C:79:F5:33:20:AB", "Samsung", null),
                RemoteStore.tokens(a, TV), Lang.IT, (RemoteLink.Watcher) Fake.get(
                RemotePages.class, "watcher", pages)) {
            @Override
            Link link() {
                return pc;
            }

            @Override
            Map<String, String> neighbours() {
                // Il telefono vede il router, e nessuno all'indirizzo di chi è spento
                return Collections.singletonMap("127.0.0.1", "10:20:30:00:00:01");
            }
        };
        Fake.set(RemotePages.class, "link", pages, link);
        link.start();
        a.render();
        return link;
    }

    @Test
    public void unaTvChiedeIlPermessoEPoiObbedisce() throws Exception {
        apri();
        // Da guardare per il suo microfono, finché la persona non dice che è suo
        a.openDetail(SPEAKER);
        assertNotNull("anche a chi non è ancora segnato", Aiuti.testo(root(), "Telecomando"));
        try (Tv tv = new Tv()) {
            NetLink link = telecomando(new Pc(1, true));
            Shot.take(a, "rete1-cerco", true);
            finché("la TV chiede il permesso", () -> link.state == RemoteLink.State.CONSENT);
            assertNotNull(Aiuti.testo(root(), "Rispondi sullo schermo dell'apparecchio"));
            Shot.take(a, "rete2-permesso", true);
            assertFalse("un pulsante suo toccato adesso partirebbe dopo", link.open);
            tv.yes.countDown();
            finché("poi è pronta", () -> link.state == RemoteLink.State.READY && link.open);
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

    @Test
    public void unClimatizzatoreDiceComeStaEPoiObbedisce() throws Exception {
        apri();
        Inspector.setKnown(a, TV, "Climatizzatore della sala", Symbol.SMART);
        List<String> orders = Collections.synchronizedList(new ArrayList<String>());
        HttpServer unit = daikin(orders);
        try {
            NetLink link = telecomando(new Pc(unit.getAddress().getPort(), true));
            finché("si riconosce", () -> link.state == RemoteLink.State.READY);
            assertEquals("Acceso, caldo, 21°, in casa 19,5°, aria 3 di 5", link.words);
            assertEquals("guardare non comanda nulla", "[]", orders.toString());
            Aiuti.tocca(Aiuti.descritta(root(), RemoteKey.WARMER.label(Lang.IT)));
            finché("il climatizzatore conferma", () -> Aiuti.testo(root(), "Ricevuto.") != null);
            Shot.take(a, "rete5-clima", true);
            assertEquals("un grado in più, e il resto com'era",
                "[mode=4&pow=1&shum=0&stemp=22.0&f_rate=5&f_dir=0]", orders.toString());
            assertNotNull(Aiuti.testo(root(), "Acceso, caldo, 22°, in casa 19,5°, aria 3 di 5"));
        } finally {
            unit.stop(0);
        }
    }

    @Test
    public void chiÈSpentoOInUnAltraReteLoDice() throws Exception {
        apri();
        NetLink off = telecomando(new Pc(1, true));
        finché("non risponde nessuno", () -> off.state == RemoteLink.State.SILENT);
        Aiuti.tocca(Aiuti.testo(root(), "Accendi dalla rete"));
        shadowOf(off.worker.getLooper()).idle();
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull("e resta scritto di riprovare fra poco",
            Aiuti.testo(root(), a.getString(R.string.rem_woken)));
        Shot.take(a, "rete6-spento", true);
        Pc elsewhere = new Pc(1, false);
        NetLink away = telecomando(elsewhere);
        finché("serve la sua rete", () -> away.state == RemoteLink.State.UNAVAILABLE);
        assertEquals("a quell'indirizzo c'è un apparecchio di altri", 0, elsewhere.asked);
    }
}
