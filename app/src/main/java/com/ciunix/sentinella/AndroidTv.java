package com.ciunix.sentinella;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.math.BigInteger;
import java.net.SocketTimeoutException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Le TV e le scatolette con Android TV o Google TV, qualunque sia la marca. Due porte: sulla prima
 * ci si fa conoscere, una volta sola, scrivendo il codice di sei lettere e cifre che compare sullo
 * schermo; sull'altra passano i tasti, e la TV ci riconosce dal nostro certificato (Identity). La
 * TV non conferma i tasti, ma dice da sé il volume e se è accesa.
 *
 * I messaggi, detti "Android TV Remote v2": https://github.com/tronikos/androidtvremote2 e il
 * wiki di https://github.com/Aymkdn/assistant-freebox-cloud. La prova del codice: i sorgenti di
 * Android, platform/external/google-tv-pairing-protocol.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class AndroidTv extends TvDialect {

    private static final int REMOTE = 6466;
    private static final int PAIRING = 6467;
    private static final int CONNECT_MS = 6000;
    private static final int ANSWER_MS = 8000;
    /** Quanto tempo ha la persona per leggere il codice sulla TV e scriverlo. */
    private static final int CODE_MS = 300000;
    /** Il nostro certificato con la sua chiave. */
    private static final String IDENTITY = "android";
    /** L'impronta della TV che ci conosce. */
    private static final String PRINT = "android-tv";

    private static final Map<RemoteKey, Integer> CODES = codes();

    private volatile Remote remote = null;
    private Pairing pairing = null;
    /** Con chi ci si sta facendo conoscere: si salva solo se la TV accetta il codice. */
    private Identity candidate = null;

    private AndroidTv(Target target) {
        super(target);
    }

    /*
     * I numeri sono i KEYCODE di Android. Manca l'ingresso: la TV riceve i tasti come da un
     * telecomando vero, e fra quelli che sa tradurre (TvKeys.h di Android) non c'è.
     */
    private static Map<RemoteKey, Integer> codes() {
        Map<RemoteKey, Integer> codes = new EnumMap<RemoteKey, Integer>(RemoteKey.class);
        codes.put(RemoteKey.POWER, 26);
        codes.put(RemoteKey.UP, 19);
        codes.put(RemoteKey.DOWN, 20);
        codes.put(RemoteKey.LEFT, 21);
        codes.put(RemoteKey.RIGHT, 22);
        codes.put(RemoteKey.OK, 23);
        codes.put(RemoteKey.BACK, 4);
        codes.put(RemoteKey.HOME, 3);
        codes.put(RemoteKey.MENU, 82);
        codes.put(RemoteKey.VOLUME_UP, 24);
        codes.put(RemoteKey.VOLUME_DOWN, 25);
        codes.put(RemoteKey.MUTE, 164);
        codes.put(RemoteKey.CHANNEL_UP, 166);
        codes.put(RemoteKey.CHANNEL_DOWN, 167);
        codes.put(RemoteKey.PLAY_PAUSE, 85);
        codes.put(RemoteKey.STOP, 86);
        codes.put(RemoteKey.PREVIOUS, 88);
        codes.put(RemoteKey.NEXT, 87);
        codes.put(RemoteKey.REWIND, 89);
        codes.put(RemoteKey.FORWARD, 90);
        for (int number = 0; number < 10; number++) {
            codes.put(RemoteKey.digit(number), 7 + number);
        }
        return codes;
    }

    /**
     * Guarda se sono aperte tutte e due le porte, che insieme usa solo questo protocollo. Non
     * manda nulla: il codice compare sulla TV solo quando open() lo chiede.
     */
    static Dialect find(Target target) throws IOException {
        try {
            target.link.tcp(target.host, PAIRING, 1400).close();
            target.link.tcp(target.host, REMOTE, 1400).close();
            return new AndroidTv(target);
        } catch (IOException closed) {
            return null;
        }
    }

    @Override
    String name(Lang lang) {
        return lang.pick("TV con Android", "Android TV");
    }

    @Override
    List<RemoteKey> keys() {
        return new ArrayList<RemoteKey>(CODES.keySet());
    }

    @Override
    String state(Lang lang) {
        Remote open = remote;
        if (open == null || !open.isOpen()) {
            return "";
        }
        return open.state(lang);
    }

    // ---------------------------------------------------------------- linee

    /** Una linea di messaggi protobuf, ognuno con davanti la sua misura. */
    private abstract static class Wire extends TvLine {
        Wire(Target target, int port, Identity own) {
            super(target, port, true, own.managers());
        }

        /** Un messaggio intero. Dal thread che ascolta. */
        abstract void onMessage(Proto message) throws IOException;

        @Override
        void greet() throws IOException {
        }

        @Override
        final void next() throws IOException {
            long length = 0;
            int shift = 0;
            int piece;
            do {
                piece = read();
                length = length | (piece & 0x7FL) << shift;
                shift = shift + 7;
            } while (piece > 0x7F && shift < 35);
            onMessage(Proto.parse(read(length)));
        }

        final void say(Proto message) throws IOException {
            write(message.framed());
        }
    }

    /** Ci si fa conoscere: una domanda, una risposta, sempre nello stesso ordine. */
    private static class Pairing extends Wire {
        private static final int REQUEST = 10;
        private static final int REQUEST_ACK = 11;
        private static final int OPTIONS = 20;
        private static final int CONFIGURATION = 30;
        private static final int CONFIGURATION_ACK = 31;
        private static final int SECRET = 40;
        private static final int SECRET_ACK = 41;
        private static final int STATUS_OK = 200;

        private Proto answer = null;

        Pairing(Target target, Identity own) {
            super(target, PAIRING, own);
        }

        @Override
        int patienceMs() {
            return CODE_MS;
        }

        @Override
        synchronized void onMessage(Proto message) {
            answer = message;
            notifyAll();
        }

        /** Vero se la TV risponde di sì, con il messaggio che viene dopo. */
        private boolean ask(int field, Proto content, int wanted) throws IOException {
            synchronized (this) {
                answer = null;
            }
            say(new Proto().put(1, 2).put(2, STATUS_OK).put(field, content));
            long end = deadline(ANSWER_MS);
            synchronized (this) {
                while (answer == null) {
                    if (!awaitNews(end)) {
                        throw new SocketTimeoutException("La TV non risponde");
                    }
                }
                return answer.number(2) == STATUS_OK && answer.has(wanted);
            }
        }

        /** Alla fine la TV mostra il codice. */
        void showCode() throws IOException {
            // Codice di sei cifre esadecimali, e chi lo scrive siamo noi
            Proto encoding = new Proto().put(1, 3).put(2, 6);
            if (!ask(REQUEST, new Proto().put(1, "atvremote").put(2, "Sentinella"), REQUEST_ACK)
                    || !ask(OPTIONS, new Proto().put(1, encoding).put(3, 1), OPTIONS)
                    || !ask(CONFIGURATION, new Proto().put(1, encoding).put(2, 1),
                        CONFIGURATION_ACK)) {
                throw new IOException("La TV non mostra il codice");
            }
        }

        boolean prove(byte[] secret) throws IOException {
            return ask(SECRET, new Proto().put(1, secret), SECRET_ACK);
        }
    }

    /** I tasti. Parla prima la TV: dice che cosa sa fare e chiede che cosa ne useremo. */
    private static class Remote extends Wire {
        private static final int CONFIGURE = 1;
        private static final int ACTIVE = 2;
        private static final int PING = 8;
        private static final int PONG = 9;
        private static final int KEY = 10;
        private static final int START = 40;
        private static final int VOLUME = 50;
        /*
         * Ping, tasti, accensione e volume. Non la tastiera (4): certe TV mostrerebbero «Usa la
         * tastiera del telefono» al posto della loro.
         */
        private static final int FEATURES = 1 | 2 | 32 | 64;

        private long features = FEATURES;
        private boolean started = false;
        private boolean on = false;
        private Proto volume = new Proto();

        Remote(Target target, Identity own) {
            super(target, REMOTE, own);
        }

        @Override
        void onMessage(Proto message) throws IOException {
            if (message.has(CONFIGURE)) {
                features = features & message.message(CONFIGURE).number(1);
                Proto device = new Proto().put(3, 1).put(4, "1").put(5, "atvremote")
                    .put(6, "1.0.0");
                say(new Proto().put(CONFIGURE, new Proto().put(1, features).put(2, device)));
            } else if (message.has(ACTIVE)) {
                say(new Proto().put(ACTIVE, new Proto().put(1, features)));
            } else if (message.has(PING)) {
                // Dopo tre senza risposta la TV ci lascia
                say(new Proto().put(PONG, new Proto().put(1, message.message(PING).number(1))));
            } else if (message.has(START)) {
                start(message.message(START).number(1) != 0);
            } else if (message.has(VOLUME)) {
                change(message.message(VOLUME));
            }
        }

        private synchronized void start(boolean on) {
            this.on = on;
            started = true;
            notifyAll();
        }

        private synchronized void change(Proto volume) {
            this.volume = volume;
        }

        /** Aspetta che la TV sia pronta per i tasti, accesa o no. */
        synchronized void awaitStart() throws IOException {
            long end = deadline(ANSWER_MS);
            while (!started) {
                if (!awaitNews(end)) {
                    throw new SocketTimeoutException("La TV non risponde");
                }
            }
        }

        void press(int code) throws IOException {
            // 3: premuto e rilasciato
            say(new Proto().put(KEY, new Proto().put(1, code).put(2, 3)));
        }

        synchronized String state(Lang lang) {
            if (!on) {
                return lang.pick("In standby", "On standby");
            }
            // Massimo zero: il volume lo tiene un altro, come una barra audio, e non si sa
            if (volume.number(6) == 0) {
                return "";
            }
            return TvDialect.volume(lang, volume.number(7), volume.number(8) != 0);
        }
    }

    // ---------------------------------------------------------------- collegamento

    @Override
    Reply open(Prompt prompt) throws IOException {
        drop();
        remote = null;
        pairing = null;
        String saved = target.memory.get(IDENTITY);
        candidate = null;
        if (saved != null) {
            candidate = Identity.read(saved);
        }
        if (candidate != null && enter(candidate)) {
            return Reply.DONE;
        }
        if (candidate == null) {
            candidate = Identity.create();
        }
        Pairing next = new Pairing(target, candidate);
        connect(next, CONNECT_MS);
        next.showCode();
        pairing = next;
        return Reply.CODE;
    }

    /**
     * Apre la linea dei tasti. False se la TV non ci riconosce, o se a mostrare la porta aperta è
     * un altro certificato: in tutti e due i casi si ricomincia dal codice.
     */
    private boolean enter(Identity own) throws IOException {
        Remote next = new Remote(target, own);
        try {
            connect(next, CONNECT_MS);
            next.awaitStart();
        } catch (IOException error) {
            boolean silent = error instanceof SocketTimeoutException
                || error.getCause() instanceof SocketTimeoutException;
            next.close();
            if (silent || !next.isReached()) {
                throw error;
            }
            // Chi non è conosciuto viene messo alla porta: a volte con un avviso, a volte senza
            return false;
        }
        String print = target.memory.get(PRINT);
        if (print != null && !print.equals(next.print())) {
            next.close();
            return false;
        }
        target.memory.put(PRINT, next.print());
        remote = next;
        return true;
    }

    /**
     * Il codice letto sulla TV. Se è scritto male la TV non lo sa, e si può riscrivere; se è lei
     * a rifiutarlo toglie il codice dallo schermo, e si ricomincia da open().
     */
    @Override
    Reply enter(String code) throws IOException {
        Pairing open = pairing;
        if (open == null || !open.isOpen()) {
            throw new IOException("La TV non aspetta più il codice");
        }
        byte[] secret = secret(code, candidate.certificate.getPublicKey(), open.peer());
        if (secret == null) {
            return Reply.REFUSED;
        }
        pairing = null;
        boolean known = open.prove(secret);
        drop();
        if (!known) {
            return Reply.REFUSED;
        }
        target.memory.put(IDENTITY, candidate.save());
        target.memory.put(PRINT, null);
        IOException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            // La TV ci mette un momento a riconoscere chi ha appena conosciuto: un secondo lo
            // aspetta anche https://github.com/louis49/androidtv-remote
            rest();
            try {
                if (enter(candidate)) {
                    return Reply.DONE;
                }
            } catch (IOException early) {
                last = early;
            }
        }
        throw new IOException("La TV ha accettato il codice ma non si lascia comandare", last);
    }

    private static void rest() throws IOException {
        try {
            Thread.sleep(1000);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        }
    }

    // ---------------------------------------------------------------- prova del codice

    /** Ciò che dimostra alla TV che il codice l'ha letto chi ha questo certificato. */
    private static byte[] secret(String code, PublicKey ours, PublicKey theirs)
            throws IOException {
        if (!(ours instanceof RSAPublicKey) || !(theirs instanceof RSAPublicKey)) {
            throw new IOException("La TV ha una chiave di un altro tipo");
        }
        RSAPublicKey client = (RSAPublicKey) ours;
        RSAPublicKey server = (RSAPublicKey) theirs;
        return secret(code, client.getModulus(), client.getPublicExponent(),
            server.getModulus(), server.getPublicExponent());
    }

    /**
     * L'impronta delle due chiavi e delle ultime quattro cifre del codice. Le prime due sono
     * l'inizio di quell'impronta: così ci si accorge qui di un errore nello scrivere, senza
     * mandare nulla. Null se il codice non torna.
     */
    static byte[] secret(String code, BigInteger... numbers) throws IOException {
        String plain = code.trim().toUpperCase(Locale.ROOT);
        if (!plain.matches("[0-9A-F]{6}")) {
            return null;
        }
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            for (BigInteger number : numbers) {
                byte[] data = number.toByteArray();
                // Lo zero davanti dice solo che il numero è positivo, e la TV non lo conta
                if (data[0] == 0) {
                    data = Arrays.copyOfRange(data, 1, data.length);
                }
                sha.update(data);
            }
            sha.update((byte) Integer.parseInt(plain.substring(2, 4), 16));
            sha.update((byte) Integer.parseInt(plain.substring(4), 16));
            byte[] secret = sha.digest();
            if ((secret[0] & 0xFF) != Integer.parseInt(plain.substring(0, 2), 16)) {
                return null;
            }
            return secret;
        } catch (GeneralSecurityException error) {
            throw new IOException(error);
        }
    }

    // ---------------------------------------------------------------- tasti

    @Override
    Reply press(RemoteKey key) throws IOException {
        Remote open = remote;
        if (open == null || !open.isOpen()) {
            throw new IOException("TV non collegata");
        }
        if (!CODES.containsKey(key)) {
            return Reply.REFUSED;
        }
        open.press(CODES.get(key));
        return Reply.SENT;
    }
}
