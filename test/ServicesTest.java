package com.ciunix.sentinella;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Collaudi dei servizi di una porta: quali pulsanti, «Analizza HTTP» contro una pagina finta e
 * lo schermo VNC contro un server finto che segue la RFC 6143. Nessun apparecchio vero.
 */
public class ServicesTest {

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

    private static Ports.Open open(int port, String protocol, boolean answered) {
        Ports.Open open = new Ports.Open(port, false);
        open.protocol = protocol;
        if (answered) {
            open.how = Ports.How.ANSWER;
        }
        return open;
    }

    private static boolean has(List<Services.Action> actions, Services.Kind kind) {
        for (Services.Action action : actions) {
            if (action.kind == kind) {
                return true;
            }
        }
        return false;
    }

    private static void testButtons() {
        List<Services.Action> web = Services.of(open(8080, "HTTP", true), false);
        check("Una pagina: aprila e analizzala", has(web, Services.Kind.WEB)
            && has(web, Services.Kind.HTTP) && web.get(0).sure && !web.get(0).secure);
        Ports.Open tls = open(443, "HTTPS", true);
        tls.secure = true;
        check("HTTPS resta cifrato", Services.of(tls, false).get(0).secure);
        check("Dal numero non è riconosciuto", !Services.of(open(8000, "HTTP", false), false)
            .get(0).sure);
        List<Services.Action> vnc = Services.of(open(5900, "VNC", true), false);
        check("VNC di un altro: spento", has(vnc, Services.Kind.VNC) && vnc.get(0).locked);
        check("VNC della persona: acceso", !Services.of(open(5900, "VNC", true), true).get(0)
            .locked);
        check("RDP con un'altra app", has(Services.of(open(3389, "", false), false),
            Services.Kind.RDP));
        check("Il resto: solo l'indirizzo", Services.of(open(22, "SSH", true), true).size() == 1
            && Services.of(open(22, "SSH", true), true).get(0).kind == Services.Kind.COPY);
        check("UDP: niente", Services.of(new Ports.Open(53, true), true).isEmpty());
        check("Indirizzi", Services.page("10.0.0.2", 8443, true).equals("https://10.0.0.2:8443/")
            && Services.address("fe80::1", 80).equals("[fe80::1]:80")
            && Services.rdp("10.0.0.3", 3389).equals("rdp://full%20address=s:10.0.0.3:3389"));
    }

    private static void testHttp() throws IOException {
        InetAddress here = InetAddress.getByName("127.0.0.1");
        WebTest.Device page = new WebTest.Device("HTTP/1.1 301 Moved\r\nServer: Mini\r\n"
            + "Location: http://203.0.113.9/login\r\nContent-Length: 39\r\n\r\n"
            + "<html><TITLE> Router\n di casa</TITLE>x");
        Facts facts = HttpCheck.run(new WebTest.PcLink(), here, page.port(), false,
            Lang.IT);
        String text = facts.text();
        check("Stato, titolo e intestazioni", text.contains("HTTP/1.1 301 Moved")
            && text.contains("Router di casa") && text.contains("Server: Mini"));
        check("Il rinvio fuori si dice e non si segue", text.contains("porta fuori")
            && page.requests.size() == 1);
        check("In chiaro si dice", text.contains("nessuna: chi è nella rete"));
        check("Un rinvio relativo resta qui", !HttpCheck.leaves("/admin", here)
            && HttpCheck.leaves("http://10.9.9.9/", here)
            && !HttpCheck.leaves("http://127.0.0.1:8080/x", here));
    }

    /** Un server VNC che recita la sua parte: 3.8, password, schermo 4×2, un aggiornamento. */
    static class Screen extends Thread {
        private final ServerSocket server;
        private final int wide;
        private final int high;
        private final boolean outside;
        volatile byte[] answer = new byte[0];

        Screen(int wide, int high, boolean outside) throws IOException {
            this.server = new ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"));
            this.wide = wide;
            this.high = high;
            this.outside = outside;
            setDaemon(true);
            start();
        }

        @Override
        public void run() {
            try (Socket socket = server.accept()) {
                DataInputStream in = new DataInputStream(socket.getInputStream());
                DataOutputStream out = new DataOutputStream(socket.getOutputStream());
                out.write("RFB 003.008\n".getBytes(StandardCharsets.US_ASCII));
                in.readFully(new byte[12]);
                out.writeByte(1);
                out.writeByte(2);
                in.readUnsignedByte();
                byte[] challenge = new byte[16];
                for (int index = 0; index < 16; index++) {
                    challenge[index] = (byte) index;
                }
                out.write(challenge);
                byte[] got = new byte[16];
                in.readFully(got);
                answer = got;
                boolean good = java.util.Arrays.equals(got, Vnc.answer(challenge, "segreta"));
                if (!good) {
                    out.writeInt(1);
                    byte[] why = "Password errata".getBytes(StandardCharsets.UTF_8);
                    out.writeInt(why.length);
                    out.write(why);
                    return;
                }
                out.writeInt(0);
                in.readUnsignedByte();
                out.writeShort(wide);
                out.writeShort(high);
                out.write(new byte[16]);
                out.writeInt(4);
                out.write("test".getBytes(StandardCharsets.US_ASCII));
                in.readFully(new byte[20 + 24 + 10]);
                out.writeByte(0);
                out.writeByte(0);
                out.writeShort(1);
                int x = 1;
                if (outside) {
                    x = 3;
                }
                out.writeShort(x);
                out.writeShort(0);
                out.writeShort(2);
                out.writeShort(1);
                out.writeInt(0);
                // Due pixel: rosso e blu, il byte basso per primo
                out.write(new byte[] {0, 0, (byte) 0xFF, 0, (byte) 0xFF, 0, 0, 0});
                out.flush();
                in.readFully(new byte[10]);
            } catch (IOException ignored) {
                // Il telefono ha chiuso
            }
        }

        int port() {
            return server.getLocalPort();
        }
    }

    /** Collega, aspetta il primo schermo e chiude; restituisce il client o il guasto. */
    private static Object watch(Screen screen, String password) throws IOException {
        Socket socket = new Socket(InetAddress.getByName("127.0.0.1"), screen.port());
        final Vnc[] client = new Vnc[1];
        client[0] = new Vnc(socket, password, new Vnc.Listener() {
            @Override
            public void ready(String name, int width, int height) {
                // Niente da fare: basta che arrivi lo schermo
            }

            @Override
            public void frame() {
                client[0].close();
            }
        });
        try {
            client[0].run();
            return client[0];
        } catch (Vnc.Failure failure) {
            return failure;
        }
    }

    private static void testVnc() throws IOException {
        Object good = watch(new Screen(4, 2, false), "segreta");
        boolean painted = false;
        if (good instanceof Vnc) {
            Vnc vnc = (Vnc) good;
            painted = vnc.width == 4 && vnc.height == 2 && vnc.pixels[1] == 0xFFFF0000
                && vnc.pixels[2] == 0xFF0000FF && vnc.pixels[0] == 0;
        }
        check("Entra con la password e disegna i pixel", painted);
        Object wrong = watch(new Screen(4, 2, false), "sbagliata");
        check("Password sbagliata: ci si ferma, con il motivo",
            wrong instanceof Vnc.Failure && ((Vnc.Failure) wrong).why == Vnc.Why.REFUSED
            && ((Vnc.Failure) wrong).reason.equals("Password errata"));
        Object none = watch(new Screen(4, 2, false), "");
        check("Senza password non si prova", none instanceof Vnc.Failure
            && ((Vnc.Failure) none).why == Vnc.Why.PASSWORD_NEEDED);
        Object huge = watch(new Screen(8000, 8000, false), "segreta");
        check("Schermo enorme: rifiutato", huge instanceof Vnc.Failure
            && ((Vnc.Failure) huge).why == Vnc.Why.TOO_BIG);
        Object outside = watch(new Screen(4, 2, true), "segreta");
        check("Un rettangolo fuori dallo schermo non si scrive", outside instanceof Vnc.Failure
            && ((Vnc.Failure) outside).why == Vnc.Why.BROKEN);
        check("Lettere e invio come X11", Vnc.keysym('a') == 'a' && Vnc.keysym('\n') == 0xFF0D
            && Vnc.keysym('€') == 0x010020AC);
    }

    public static void main(String[] args) throws Exception {
        testButtons();
        testHttp();
        testVnc();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
