package com.ciunix.sentinella;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/**
 * Lo schermo di un computer della persona, con il protocollo RFB (VNC, RFC 6143): lo si guarda,
 * si tocca, si scrive. Portato dalla versione 5.4 di un altro ramo e riscritto qui. Riceve un
 * collegamento già aperto e già controllato (la rete, il MAC): non sceglie dove andare.
 * La password la scrive la persona, si usa una volta e non si salva; se è sbagliata ci si ferma,
 * non si riprova. Tutto ciò che arriva è ostile: misure, quantità e rettangoli si controllano
 * prima di leggere, e uno schermo troppo grande si rifiuta.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Vnc implements Closeable {

    /** Uno schermo 4K: oltre, il telefono userebbe troppa memoria. */
    static final int MAX_PIXELS = 3840 * 2160;
    /** Per il saluto e l'accesso; dopo si aspetta finché la persona tiene la pagina aperta. */
    static final int HELLO_MS = 15000;
    private static final int MAX_TEXT = 1024 * 1024;
    private static final int MAX_REASON = 4096;

    // Tipi di accesso (RFC 6143, 7.1.2)
    private static final int NONE = 1;
    private static final int VNC_AUTH = 2;

    // Codifiche chieste: Raw, CopyRect, RRE, Hextile e il cambio di misura dello schermo
    private static final int RAW = 0;
    private static final int COPY_RECT = 1;
    private static final int RRE = 2;
    private static final int HEXTILE = 5;
    private static final int DESKTOP_SIZE = -223;

    /** Riceve le novità, dal thread che legge. */
    interface Listener {
        void ready(String name, int width, int height);

        /** Lo schermo è cambiato: leggerlo con lock in mano. */
        void frame();
    }

    /** Perché non si è potuto entrare: la pagina lo dice con parole sue. */
    enum Why { NOT_VNC, PASSWORD_NEEDED, REFUSED, NO_METHOD, TOO_BIG, BROKEN }

    /** Un problema che la persona può capire. */
    static class Failure extends IOException {
        private static final long serialVersionUID = 1L;
        final Why why;
        /** Il motivo scritto dall'apparecchio, se l'ha dato; ripulito. */
        final String reason;

        Failure(Why why, String reason) {
            super(why.name());
            this.why = why;
            this.reason = reason;
        }
    }

    private final Socket socket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private final String password;
    private final Listener listener;
    private final Object writing = new Object();
    /** Da tenere in mano per leggere pixels, width e height. */
    final Object lock = new Object();
    int[] pixels = new int[0];
    int width = 0;
    int height = 0;
    private int minor = 3;
    private volatile boolean closed = false;

    Vnc(Socket socket, String password, Listener listener) throws IOException {
        this.socket = socket;
        this.in = new DataInputStream(socket.getInputStream());
        this.out = new DataOutputStream(socket.getOutputStream());
        String typed = "";
        if (password != null) {
            typed = password;
        }
        this.password = typed;
        this.listener = listener;
    }

    /** Entra e poi legge lo schermo finché qualcuno chiude. */
    void run() throws IOException {
        try {
            socket.setSoTimeout(HELLO_MS);
            socket.setTcpNoDelay(true);
            hello();
            // Uno schermo fermo non manda nulla per ore: non è un guasto
            socket.setSoTimeout(0);
            while (!closed) {
                message();
            }
        } catch (IOException error) {
            if (!closed) {
                throw error;
            }
        } catch (RuntimeException error) {
            // Dati scritti apposta per far danni: si chiude e basta
            if (!closed) {
                throw new Failure(Why.BROKEN, "");
            }
        } finally {
            close();
        }
    }

    // ---------------------------------------------------------------- entrata

    private void hello() throws IOException {
        byte[] version = new byte[12];
        in.readFully(version);
        String banner = new String(version, StandardCharsets.US_ASCII);
        if (!banner.matches("RFB 00[0-9]\\.[0-9]{3}\n")) {
            throw new Failure(Why.NOT_VNC, "");
        }
        int major = Integer.parseInt(banner.substring(4, 7));
        int offered = Integer.parseInt(banner.substring(8, 11));
        // Si parla la versione più alta che tutti e due conoscono: 3.3, 3.7 o 3.8
        minor = 8;
        if (major == 3 && offered < 7) {
            minor = 3;
        } else if (major == 3 && offered == 7) {
            minor = 7;
        }
        out.write(("RFB 003.00" + minor + "\n").getBytes(StandardCharsets.US_ASCII));
        out.flush();
        int method = method();
        if (method == VNC_AUTH) {
            if (password.isEmpty()) {
                throw new Failure(Why.PASSWORD_NEEDED, "");
            }
            byte[] challenge = new byte[16];
            in.readFully(challenge);
            out.write(answer(challenge, password));
            out.flush();
        }
        // In 3.3 e 3.7 l'esito c'è solo con la password; in 3.8 sempre
        if (minor == 8 || method == VNC_AUTH) {
            if (in.readInt() != 0) {
                String reason = "";
                if (minor == 8) {
                    reason = reason();
                }
                throw new Failure(Why.REFUSED, reason);
            }
        }
        // Lo schermo si condivide con chi lo sta già guardando
        out.writeByte(1);
        out.flush();
        int wide = in.readUnsignedShort();
        int high = in.readUnsignedShort();
        resize(wide, high);
        skip(16);
        int length = in.readInt();
        if (length < 0 || length > MAX_REASON) {
            throw new Failure(Why.BROKEN, "");
        }
        byte[] name = new byte[length];
        in.readFully(name);
        format();
        listener.ready(NetworkScanner.clean(new String(name, StandardCharsets.UTF_8), 80),
            wide, high);
        request(false);
    }

    /** Il modo di entrare: senza password se lo lascia, altrimenti con. */
    private int method() throws IOException {
        if (minor == 3) {
            int chosen = in.readInt();
            if (chosen == 0) {
                throw new Failure(Why.REFUSED, reason());
            }
            if (chosen != NONE && chosen != VNC_AUTH) {
                throw new Failure(Why.NO_METHOD, "");
            }
            return chosen;
        }
        int count = in.readUnsignedByte();
        if (count == 0) {
            throw new Failure(Why.REFUSED, reason());
        }
        boolean none = false;
        boolean auth = false;
        for (int index = 0; index < count; index++) {
            int one = in.readUnsignedByte();
            none = none || one == NONE;
            auth = auth || one == VNC_AUTH;
        }
        int chosen;
        if (none) {
            chosen = NONE;
        } else if (auth) {
            chosen = VNC_AUTH;
        } else {
            throw new Failure(Why.NO_METHOD, "");
        }
        out.writeByte(chosen);
        out.flush();
        return chosen;
    }

    /**
     * La risposta alla sfida: DES con la password come chiave, ogni byte con i bit al contrario.
     * È il modo del protocollo, debole e senza cifrare ciò che passa dopo.
     */
    static byte[] answer(byte[] challenge, String password) throws IOException {
        byte[] typed = password.getBytes(StandardCharsets.ISO_8859_1);
        byte[] key = new byte[8];
        for (int index = 0; index < key.length && index < typed.length; index++) {
            key[index] = (byte) (Integer.reverse(typed[index] & 0xFF) >>> 24);
        }
        try {
            Cipher des = Cipher.getInstance("DES/ECB/NoPadding");
            des.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "DES"));
            return des.doFinal(challenge);
        } catch (GeneralSecurityException error) {
            throw new IOException(error);
        }
    }

    /** Pixel da 32 bit, rosso in alto: diventano colori Android senza conti. */
    private void format() throws IOException {
        synchronized (writing) {
            out.writeByte(0);
            out.write(new byte[3]);
            out.writeByte(32);
            out.writeByte(24);
            out.writeByte(0);
            out.writeByte(1);
            out.writeShort(255);
            out.writeShort(255);
            out.writeShort(255);
            out.writeByte(16);
            out.writeByte(8);
            out.writeByte(0);
            out.write(new byte[3]);
            int[] wanted = {RAW, COPY_RECT, RRE, HEXTILE, DESKTOP_SIZE};
            out.writeByte(2);
            out.writeByte(0);
            out.writeShort(wanted.length);
            for (int encoding : wanted) {
                out.writeInt(encoding);
            }
            out.flush();
        }
    }

    // ---------------------------------------------------------------- schermo

    private void message() throws IOException {
        int type = in.readUnsignedByte();
        if (type == 0) {
            skip(1);
            int count = in.readUnsignedShort();
            for (int index = 0; index < count; index++) {
                rectangle();
            }
            listener.frame();
            request(true);
        } else if (type == 1) {
            // Tavolozza: con i colori veri non serve, si salta
            skip(3);
            int colours = in.readUnsignedShort();
            skip(colours * 6);
        } else if (type == 2) {
            // Il campanello: niente da fare
            return;
        } else if (type == 3) {
            skip(3);
            int length = in.readInt();
            if (length < 0 || length > MAX_TEXT) {
                throw new Failure(Why.BROKEN, "");
            }
            skip(length);
        } else {
            throw new Failure(Why.BROKEN, "");
        }
    }

    private void rectangle() throws IOException {
        int x = in.readUnsignedShort();
        int y = in.readUnsignedShort();
        int w = in.readUnsignedShort();
        int h = in.readUnsignedShort();
        int encoding = in.readInt();
        if (encoding == DESKTOP_SIZE) {
            resize(w, h);
            return;
        }
        if (w == 0 || h == 0) {
            return;
        }
        inside(x, y, w, h, width, height);
        if (encoding == RAW) {
            raw(x, y, w, h);
        } else if (encoding == COPY_RECT) {
            int fromX = in.readUnsignedShort();
            int fromY = in.readUnsignedShort();
            inside(fromX, fromY, w, h, width, height);
            copy(fromX, fromY, x, y, w, h);
        } else if (encoding == RRE) {
            rre(x, y, w, h);
        } else if (encoding == HEXTILE) {
            hextile(x, y, w, h);
        } else {
            throw new Failure(Why.BROKEN, "");
        }
    }

    private void resize(int wide, int high) throws IOException {
        if (wide <= 0 || high <= 0 || (long) wide * high > MAX_PIXELS) {
            throw new Failure(Why.TOO_BIG, wide + " × " + high);
        }
        synchronized (lock) {
            width = wide;
            height = high;
            pixels = new int[wide * high];
        }
    }

    private void raw(int x, int y, int w, int h) throws IOException {
        byte[] row = new byte[w * 4];
        for (int line = 0; line < h; line++) {
            in.readFully(row);
            synchronized (lock) {
                int at = (y + line) * width + x;
                for (int column = 0; column < w; column++) {
                    pixels[at + column] = colour(row, column * 4);
                }
            }
        }
    }

    private void copy(int fromX, int fromY, int x, int y, int w, int h) {
        synchronized (lock) {
            int[] block = new int[w * h];
            for (int line = 0; line < h; line++) {
                System.arraycopy(pixels, (fromY + line) * width + fromX, block, line * w, w);
            }
            for (int line = 0; line < h; line++) {
                System.arraycopy(block, line * w, pixels, (y + line) * width + x, w);
            }
        }
    }

    private void rre(int x, int y, int w, int h) throws IOException {
        long count = in.readInt() & 0xFFFFFFFFL;
        if (count > (long) w * h) {
            throw new Failure(Why.BROKEN, "");
        }
        fill(x, y, w, h, pixel());
        for (long index = 0; index < count; index++) {
            int colour = pixel();
            int sx = in.readUnsignedShort();
            int sy = in.readUnsignedShort();
            int sw = in.readUnsignedShort();
            int sh = in.readUnsignedShort();
            inside(sx, sy, sw, sh, w, h);
            fill(x + sx, y + sy, sw, sh, colour);
        }
    }

    private void hextile(int x, int y, int w, int h) throws IOException {
        int back = 0xFF000000;
        int fore = 0xFFFFFFFF;
        for (int ty = 0; ty < h; ty = ty + 16) {
            for (int tx = 0; tx < w; tx = tx + 16) {
                int tw = Math.min(16, w - tx);
                int th = Math.min(16, h - ty);
                int flags = in.readUnsignedByte();
                if ((flags & 1) != 0) {
                    raw(x + tx, y + ty, tw, th);
                    continue;
                }
                if ((flags & 2) != 0) {
                    back = pixel();
                }
                if ((flags & 4) != 0) {
                    fore = pixel();
                }
                fill(x + tx, y + ty, tw, th, back);
                if ((flags & 8) == 0) {
                    continue;
                }
                int count = in.readUnsignedByte();
                boolean coloured = (flags & 16) != 0;
                for (int index = 0; index < count; index++) {
                    if (coloured) {
                        fore = pixel();
                    }
                    int place = in.readUnsignedByte();
                    int size = in.readUnsignedByte();
                    int sx = place >> 4;
                    int sy = place & 15;
                    int sw = (size >> 4) + 1;
                    int sh = (size & 15) + 1;
                    inside(sx, sy, sw, sh, tw, th);
                    fill(x + tx + sx, y + ty + sy, sw, sh, fore);
                }
            }
        }
    }

    private void fill(int x, int y, int w, int h, int colour) {
        synchronized (lock) {
            for (int line = 0; line < h; line++) {
                int at = (y + line) * width + x;
                Arrays.fill(pixels, at, at + w, colour);
            }
        }
    }

    private int pixel() throws IOException {
        byte[] four = new byte[4];
        in.readFully(four);
        return colour(four, 0);
    }

    /** Un pixel da 32 bit con il byte basso per primo, sempre opaco. */
    private static int colour(byte[] data, int at) {
        return 0xFF000000 | (data[at] & 0xFF) | ((data[at + 1] & 0xFF) << 8)
            | ((data[at + 2] & 0xFF) << 16);
    }

    /** Un rettangolo deve stare tutto dentro: altrimenti si scriverebbe fuori dallo schermo. */
    private static void inside(int x, int y, int w, int h, int wide, int high)
            throws Failure {
        if (x < 0 || y < 0 || w <= 0 || h <= 0 || (long) x + w > wide || (long) y + h > high) {
            throw new Failure(Why.BROKEN, "");
        }
    }

    // ---------------------------------------------------------------- tocchi e tasti

    private void request(boolean onlyChanges) throws IOException {
        synchronized (writing) {
            out.writeByte(3);
            int changes = 0;
            if (onlyChanges) {
                changes = 1;
            }
            out.writeByte(changes);
            out.writeShort(0);
            out.writeShort(0);
            out.writeShort(width);
            out.writeShort(height);
            out.flush();
        }
    }

    /** Il puntatore in x, y; buttons: 1 sinistro, 2 centrale, 4 destro, 0 nessuno. */
    void pointer(int x, int y, int buttons) throws IOException {
        synchronized (writing) {
            out.writeByte(5);
            out.writeByte(buttons);
            out.writeShort(Math.max(0, Math.min(width - 1, x)));
            out.writeShort(Math.max(0, Math.min(height - 1, y)));
            out.flush();
        }
    }

    /** Un tasto premuto o lasciato; keysym come in X11. */
    void key(int keysym, boolean down) throws IOException {
        synchronized (writing) {
            out.writeByte(4);
            int pressed = 0;
            if (down) {
                pressed = 1;
            }
            out.writeByte(pressed);
            out.writeShort(0);
            out.writeInt(keysym);
            out.flush();
        }
    }

    /** Un tasto premuto e lasciato. */
    void tap(int keysym) throws IOException {
        key(keysym, true);
        key(keysym, false);
    }

    /** Scrive un testo, una lettera alla volta. */
    void type(String text) throws IOException {
        int at = 0;
        while (at < text.length()) {
            int letter = text.codePointAt(at);
            at = at + Character.charCount(letter);
            tap(keysym(letter));
        }
    }

    /** La lettera come la vuole X11: Latin-1 così com'è, il resto con 0x01000000. */
    static int keysym(int letter) {
        if (letter == '\n' || letter == '\r') {
            return 0xFF0D;
        }
        if (letter < 0x100) {
            return letter;
        }
        return 0x01000000 | letter;
    }

    // ---------------------------------------------------------------- aiuti

    private String reason() throws IOException {
        int length = in.readInt();
        if (length < 0 || length > MAX_REASON) {
            return "";
        }
        byte[] text = new byte[length];
        in.readFully(text);
        return NetworkScanner.clean(new String(text, StandardCharsets.UTF_8), 200);
    }

    private void skip(int count) throws IOException {
        if (count < 0) {
            throw new EOFException();
        }
        int left = count;
        while (left > 0) {
            int gone = in.skipBytes(left);
            if (gone <= 0) {
                in.readByte();
                gone = 1;
            }
            left = left - gone;
        }
    }

    @Override
    public void close() {
        closed = true;
        try {
            socket.close();
        } catch (IOException ignored) {
            // Già chiuso
        }
    }
}
