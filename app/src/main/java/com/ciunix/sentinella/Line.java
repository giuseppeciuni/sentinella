package com.ciunix.sentinella;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLSocket;

/**
 * Una connessione che resta aperta con una TV della rete di casa. Un thread suo, sentinella-tv,
 * si collega, saluta e ascolta; chi comanda spedisce e, se gli serve una risposta, la aspetta per
 * un tempo dato. Così una TV che tace, o che manda un byte alla volta, non tiene fermo nessuno.
 * Ogni protocollo è una sottoclasse: greet() saluta, next() legge un messaggio.
 *
 * Una linea si apre una volta sola: per ricollegarsi se ne fa un'altra.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
abstract class Line {

    /** Il messaggio più lungo che si legge: è il massimo di Cast, gli altri ne usano meno. */
    static final int MAX_MESSAGE = 64 * 1024;

    private static final int CONNECT_MS = 3000;
    /** Ogni quanto chi ascolta si sveglia, se non arriva nulla. */
    private static final int TICK_MS = 5000;
    /** Dopo tanto silenzio si chiede alla TV se c'è ancora; dopo il doppio è caduta. */
    private static final int SILENCE_MS = 10000;
    private static final int WRITE_MS = 3000;
    /** Chi manda più di così in dieci secondi non è un telecomando. */
    private static final int FLOOD_BYTES = 1024 * 1024;
    private static final int FLOOD_MS = 10000;

    final Dialect.Target target;
    final int port;
    final boolean secure;
    private final KeyManager[] own;

    // Solo chi ascolta
    private final byte[] buffer = new byte[8192];
    private int at = 0;
    private int filled = 0;
    private InputStream input = null;
    private long floodSince = 0;
    private int flood = 0;

    private final ReentrantLock writing = new ReentrantLock();
    /** Da quando qualcuno sta spedendo, zero se nessuno. */
    private volatile long writeSince = 0;
    /** La connessione com'è, sotto l'eventuale cifratura. */
    private volatile Socket plain = null;
    private volatile Socket socket = null;
    private volatile String print = "";

    // Con il lucchetto di questa linea
    private boolean ready = false;
    private boolean ended = false;
    private Exception cause = null;

    /** own: il nostro certificato, null se la TV non lo chiede. */
    Line(Dialect.Target target, int port, boolean secure, KeyManager[] own) {
        this.target = target;
        this.port = port;
        this.secure = secure;
        this.own = own;
    }

    /** Il saluto, appena collegati. Dal thread che ascolta. */
    abstract void greet() throws IOException;

    /** Legge un messaggio intero e ne tiene conto. Dal thread che ascolta. */
    abstract void next() throws IOException;

    /** La TV tace da un po': le si chiede se c'è ancora, se il protocollo ha un modo. */
    void beat() throws IOException {
    }

    // ---------------------------------------------------------------- apertura e chiusura

    /** L'istante in cui finisce il tempo dato, per awaitNews(). */
    static long deadline(int timeoutMs) {
        return System.nanoTime() + timeoutMs * 1000000L;
    }

    /** Quanto manca a quell'istante, in millisecondi; zero se è passato. */
    static int left(long end) {
        return (int) Math.max(0, (end - System.nanoTime()) / 1000000L);
    }

    /** Si collega e saluta, entro il tempo dato. Se non riesce la linea è chiusa. */
    final void open(final int timeoutMs) throws IOException {
        long end = deadline(timeoutMs);
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                listen(timeoutMs);
            }
        }, "sentinella-tv");
        thread.setDaemon(true);
        thread.start();
        try {
            synchronized (this) {
                while (!ready) {
                    if (!awaitNews(end)) {
                        throw new SocketTimeoutException("La TV non risponde");
                    }
                }
            }
        } catch (IOException error) {
            close();
            throw error;
        }
    }

    /** Vero se la porta era aperta, anche se poi non ci si è capiti. */
    final boolean isReached() {
        return plain != null;
    }

    final synchronized boolean isOpen() {
        return ready && !ended;
    }

    /** Impronta del certificato della TV; vuota senza cifratura. */
    final String print() {
        return print;
    }

    /** Da qualunque thread, anche quello dell'interfaccia: chi aspettava ha subito un errore. */
    final void close() {
        end(null);
        // Chiudere la cifratura vuol dire spedire un saluto, e Android lo vieta al thread
        // dell'interfaccia. Si chiude ciò che sta sotto; il resto lo fa chi ascolta
        Socket under = plain;
        if (under != null) {
            try {
                under.close();
            } catch (IOException ignored) {
                // Era già caduta
            }
        }
    }

    private synchronized void end(Exception why) {
        if (!ended) {
            ended = true;
            cause = why;
        }
        notifyAll();
    }

    private void listen(int timeoutMs) {
        try {
            connect(timeoutMs);
            greet();
            synchronized (this) {
                ready = true;
                notifyAll();
            }
            while (true) {
                next();
            }
        } catch (IOException | RuntimeException error) {
            end(error);
        }
        close();
        Socket over = socket;
        if (over != null) {
            try {
                over.close();
            } catch (IOException | RuntimeException ignored) {
                // Serve solo a liberare la memoria della cifratura
            }
        }
    }

    private void connect(int timeoutMs) throws IOException {
        Socket under = target.link.tcp(target.host, port, Math.min(timeoutMs, CONNECT_MS));
        plain = under;
        synchronized (this) {
            // Chi ha chiuso mentre ci si collegava non ha trovato nulla da chiudere
            if (ended) {
                under.close();
                throw new IOException("Linea chiusa");
            }
        }
        // I messaggi sono corti, e un tasto non deve aspettare il prossimo
        under.setTcpNoDelay(true);
        Socket over = under;
        if (secure) {
            SSLSocket cipher = Tls.over(under, target.host, port, own, timeoutMs);
            print = Tls.print(cipher);
            over = cipher;
        }
        over.setSoTimeout(TICK_MS);
        input = over.getInputStream();
        socket = over;
    }

    // ---------------------------------------------------------------- attesa

    /**
     * Aspetta la prossima novità da chi ascolta, che la annuncia con notifyAll(). Si chiama con
     * il lucchetto di questa linea, in un ciclo che guarda se è arrivato ciò che serve: false
     * quando il tempo è finito, un errore se la linea è caduta.
     */
    final synchronized boolean awaitNews(long end) throws IOException {
        if (ended) {
            throw new IOException("Collegamento con la TV caduto", cause);
        }
        int left = left(end);
        if (left == 0) {
            return false;
        }
        try {
            wait(left);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        }
        return true;
    }

    // ---------------------------------------------------------------- lettura

    /** Il prossimo byte, da 0 a 255. Solo dal thread che ascolta. */
    final int read() throws IOException {
        while (at == filled) {
            fill();
        }
        int value = buffer[at] & 0xFF;
        at = at + 1;
        return value;
    }

    /** I prossimi byte, tutti quelli chiesti. Solo dal thread che ascolta. */
    final byte[] read(long length) throws IOException {
        if (length < 0 || length > MAX_MESSAGE) {
            throw new IOException("Messaggio troppo lungo");
        }
        byte[] data = new byte[(int) length];
        int done = 0;
        while (done < data.length) {
            while (at == filled) {
                fill();
            }
            int block = Math.min(data.length - done, filled - at);
            System.arraycopy(buffer, at, data, done, block);
            at = at + block;
            done = done + block;
        }
        return data;
    }

    private void fill() throws IOException {
        long since = System.nanoTime();
        boolean asked = false;
        int count = 0;
        // Android può rendere zero byte: erano messaggi della cifratura, non della TV
        while (count == 0) {
            long writer = writeSince;
            if (writer != 0 && System.nanoTime() - writer > WRITE_MS * 1000000L) {
                throw new IOException("La TV non legge più");
            }
            try {
                count = input.read(buffer, 0, buffer.length);
            } catch (SocketTimeoutException silence) {
                long quietMs = (System.nanoTime() - since) / 1000000L;
                if (quietMs >= 2 * SILENCE_MS) {
                    throw silence;
                }
                if (quietMs >= SILENCE_MS && !asked) {
                    asked = true;
                    beat();
                }
            }
        }
        if (count < 0) {
            throw new EOFException("La TV ha chiuso");
        }
        at = 0;
        filled = count;
        if (System.nanoTime() - floodSince > FLOOD_MS * 1000000L) {
            floodSince = System.nanoTime();
            flood = 0;
        }
        flood = flood + count;
        if (flood > FLOOD_BYTES) {
            throw new IOException("Troppi messaggi");
        }
    }

    // ---------------------------------------------------------------- scrittura

    /** Spedisce tutto in un colpo, una volta sola: due thread non mescolano i loro messaggi. */
    final void write(byte[] data) throws IOException {
        Socket to = socket;
        if (to == null) {
            throw new IOException("Linea non aperta");
        }
        boolean mine;
        try {
            mine = writing.tryLock(WRITE_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        }
        if (!mine) {
            // Un altro è fermo da secondi a spedire: solo chiudendo lo si libera
            close();
            throw new SocketTimeoutException("La TV non legge più");
        }
        try {
            writeSince = System.nanoTime();
            to.getOutputStream().write(data);
            to.getOutputStream().flush();
        } finally {
            writeSince = 0;
            writing.unlock();
        }
    }

    // ---------------------------------------------------------------- linee di un telecomando

    /**
     * Le linee aperte di un telecomando. Si chiudono da qualunque thread, anche mentre un altro
     * si sta collegando: nessuna resta aperta, e dopo close() non se ne aprono più.
     */
    static class Group {
        private final List<Line> lines = new ArrayList<Line>();
        private boolean closed = false;

        /** Apre una linea e la tiene fra quelle da chiudere. */
        void open(Line line, int timeoutMs) throws IOException {
            synchronized (this) {
                if (closed) {
                    throw new IOException("Telecomando chiuso");
                }
                lines.add(line);
            }
            line.open(timeoutMs);
        }

        /** Chiude le linee di adesso: ci si può ricollegare. */
        synchronized void drop() {
            for (Line line : lines) {
                line.close();
            }
            lines.clear();
        }

        /** Chiude per sempre. */
        synchronized void close() {
            closed = true;
            drop();
        }
    }
}
