package com.ciunix.sentinella;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.view.Surface;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Mostra dal vivo il video di una telecamera propria: riceve i fotogrammi da Rtsp, li fa
 * decodificare ad Android e li disegna appena pronti, senza accumulare ritardo.
 * Prende il posto del lettore di Android, che per l'RTSP non va bene: apre le connessioni in un
 * processo di sistema, quindi fuori dal Wi-Fi scelto dall'app, sbaglia le password con caratteri
 * speciali e non legge l'audio G.711.
 *
 * Lavorano tre thread: uno riceve, uno decodifica il video, uno suona l'audio quando è acceso.
 * Una telecamera può riavviarsi o perdere il Wi-Fi: se il video si era già visto mi ricollego da
 * solo. Se invece rifiuta le credenziali mi fermo e basta: nessun secondo tentativo.
 * Ogni lettore si usa una volta sola: per ripartire si chiama stop() e se ne crea un altro.
 */
class CameraPlayer {

    /** Racconta come va. Sempre sul thread grafico, e mai più dopo stop(). */
    interface Watcher {
        /** Mi collego. again: il video c'era, si è interrotto e sto riprovando da solo. */
        void onConnecting(boolean again);

        /** È comparso un fotogramma nuovo: ciò che si vede è in diretta, anche dopo un blocco. */
        void onLive();

        /** L'immagine è ferma da qualche secondo: non va più spacciata per una diretta. */
        void onFrozen();

        /** Proporzioni con cui mostrare il video, già corrette per ritaglio e forma dei pixel. */
        void onSize(int width, int height);

        /** Vero se la telecamera manda un audio che so riprodurre. */
        void onAudio(boolean available);

        /** L'audio è muto senza che l'utente l'abbia chiesto: serve a un'altra app. */
        void onMuted();

        /** Il video non parte o non riprende. Il lettore è fermo e la Surface è già libera. */
        void onFailed(Rtsp.Problem problem, String detail);
    }

    /** Senza un fotogramma nuovo per questo tempo l'immagine non è più una diretta. */
    private static final long FROZEN_MS = 3000L;
    /** Attese prima di ricollegarsi: una telecamera che si riavvia ci mette anche mezzo minuto. */
    private static final long[] RETRY_MS = {1000L, 2000L, 4000L, 8000L, 15000L, 15000L};
    /** Dopo tanto video buono, un'interruzione non c'entra con quelle di prima. */
    private static final long GOOD_MS = 20000L;
    /** Attesa massima in stop(): di più, Android direbbe che l'app non risponde. */
    private static final long STOP_MS = 1000L;

    /** Arretrato oltre il quale il telefono non sta dietro: meglio saltare che restare indietro. */
    private static final long BACKLOG_US = 2000000L;
    /** Lo stesso limite in fotogrammi, se la telecamera scrive tempi senza senso. */
    private static final int BACKLOG_UNITS = 120;
    private static final int MAX_ERRORS = 3;
    /** Un decodificatore che accetta tutto e non mostra nulla è rotto come uno che dà errore. */
    private static final long BLIND_MS = 5000L;
    private static final int BLIND_UNITS = 60;
    /** Un decodificatore che per tanto tempo non accetta altro è bloccato. */
    private static final long STUCK_MS = 2000L;
    private static final int MIN_INPUT = 512 * 1024;
    private static final long CODEC_WAIT_US = 10000L;
    private static final long IDLE_MS = 100L;

    /** Audio che può aspettare in coda: oltre, si scarta il più vecchio per restare in diretta. */
    private static final long SOUND_BACKLOG_US = 400000L;
    private static final int SOUND_BACKLOG_UNITS = 50;
    private static final int SOUND_BUFFER_MS = 200;

    private static final long MEASURE_MS = 2000L;

    private enum Phase { CONNECTING, LIVE, FROZEN }

    /** Un fotogramma, o un pezzo di audio, in attesa di essere decodificato. */
    private static class Unit {
        final byte[] data;
        final long timeUs;
        final boolean key;
        /** Collegamento da cui arriva. */
        final int attempt;

        Unit(byte[] data, long timeUs, boolean key, int attempt) {
            this.data = data;
            this.timeUs = timeUs;
            this.key = key;
            this.attempt = attempt;
        }
    }

    /** Avviso per la schermata. Dopo stop() non arriva più, nemmeno se era già in coda. */
    private abstract class Notice implements Runnable {
        abstract void deliver();

        @Override
        public void run() {
            if (!stopped && !told) {
                deliver();
            }
        }
    }

    private final Context context;
    private final Rtsp.Address address;
    private final Login login;
    private final Watcher watcher;
    private final Handler main = new Handler(Looper.getMainLooper());

    private volatile boolean stopped = false;
    /** Perché il lettore si è fermato da solo; null finché lavora. */
    private volatile Rtsp.Failure failure = null;

    // Solo per il thread grafico
    private Thread screen = null;
    private AudioFocusRequest focus = null;
    /** Vero dopo onFailed, che è l'ultimo avviso. */
    private boolean told = false;

    /** Protegge ciò che i thread si passano, cioè tutti i campi da qui in giù. */
    private final Object lock = new Object();
    private final ArrayDeque<Unit> queue = new ArrayDeque<Unit>();
    /** Formato arrivato e non ancora adottato da chi decodifica. */
    private Rtsp.Video newVideo = null;
    /** Audio del collegamento attuale, null se non c'è. */
    private Rtsp.Audio audio = null;
    private Rtsp session = null;
    private Sound sound = null;
    private boolean soundWanted = false;
    /** Vero se i fotogrammi vanno scartati fino al prossimo fotogramma chiave. */
    private boolean waitKey = true;
    private int attempt = 0;
    private Phase phase = Phase.CONNECTING;
    /** Vero se il video si è visto almeno una volta: solo allora ha senso ricollegarsi. */
    private boolean seen = false;
    /** Vero se questo collegamento ha dato abbastanza video buono. */
    private boolean healthy = false;
    private long liveSince = 0;
    private long lastFrame = 0;

    // Numeri per la grafica tecnica
    private String codec = "";
    private int width = 0;
    private int height = 0;
    private long measuredSince = 0;
    private long bytes = 0;
    private int frames = 0;
    private int framesPerSecond = 0;
    private long bitsPerSecond = 0;

    CameraPlayer(Context context, Rtsp.Address address, Login login, Watcher watcher) {
        this.context = context.getApplicationContext();
        this.address = address;
        this.login = login;
        this.watcher = watcher;
    }

    // ---------------------------------------------------------------- comandi

    /** Si collega e mostra il video. Una volta sola, dal thread grafico. */
    void start(Surface surface) {
        if (stopped || screen != null) {
            return;
        }
        tellConnecting(false);
        screen = new Thread(new Screen(surface), "sentinella-video");
        screen.start();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    receive();
                } catch (RuntimeException error) {
                    // Errore imprevisto: meglio dirlo che chiudere l'app
                    finish(Rtsp.Problem.LOST, String.valueOf(error));
                }
            }
        }, "sentinella-rtsp").start();
    }

    /**
     * Ferma tutto. Dal thread grafico, anche più volte. Aspetta che il decodificatore lasci la
     * Surface, perché Android la distrugge subito dopo; la rete invece si chiude per conto suo.
     */
    void stop() {
        Rtsp open;
        synchronized (lock) {
            if (stopped) {
                return;
            }
            stopped = true;
            queue.clear();
            open = session;
            lock.notifyAll();
        }
        hush();
        if (open != null) {
            open.stop();
        }
        if (screen != null) {
            try {
                screen.join(STOP_MS);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Accende o spegne l'audio. Si parte muti: vicino alla telecamera l'audio fischierebbe. */
    void setMuted(boolean muted) {
        if (isOver()) {
            return;
        }
        if (muted) {
            hush();
        } else if (focus == null) {
            if (takeFocus()) {
                synchronized (lock) {
                    soundWanted = true;
                    startSound();
                }
            } else {
                // Per esempio durante una telefonata
                tell(new Notice() {
                    @Override
                    void deliver() {
                        watcher.onMuted();
                    }
                });
            }
        }
    }

    /** Formato, misura e velocità del video, per la grafica tecnica. Vuoto se non si sanno. */
    String summary() {
        synchronized (lock) {
            StringBuilder text = new StringBuilder(codec);
            if (width > 0 && height > 0) {
                text.append(" · ").append(width).append('×').append(height);
            }
            if (phase == Phase.LIVE && framesPerSecond > 0) {
                text.append(" · ").append(framesPerSecond).append(" fps · ");
                if (bitsPerSecond >= 1000000L) {
                    text.append(String.format(Locale.getDefault(), "%.1f Mbit/s",
                        bitsPerSecond / 1000000.0));
                } else {
                    text.append(bitsPerSecond / 1000L).append(" kbit/s");
                }
            }
            return text.toString();
        }
    }

    // ---------------------------------------------------------------- stato e avvisi

    /** Vero se il lettore è stato fermato o si è fermato da solo. */
    private boolean isOver() {
        return stopped || failure != null;
    }

    private void tell(Notice notice) {
        main.post(notice);
    }

    private void tellConnecting(final boolean again) {
        tell(new Notice() {
            @Override
            void deliver() {
                watcher.onConnecting(again);
            }
        });
    }

    private void tellAudio(final boolean available) {
        tell(new Notice() {
            @Override
            void deliver() {
                watcher.onAudio(available);
            }
        });
    }

    /**
     * Si ferma da solo e ricorda perché. A dirlo alla schermata pensa il thread del video, dopo
     * aver lasciato la Surface: chi riceve onFailed la può riusare subito.
     */
    private void finish(Rtsp.Problem problem, String detail) {
        Rtsp open;
        synchronized (lock) {
            if (isOver()) {
                return;
            }
            failure = new Rtsp.Failure(problem, detail);
            queue.clear();
            open = session;
            lock.notifyAll();
        }
        if (open != null) {
            open.stop();
        }
    }

    /** Aspetta sul lock, che chi chiama deve già avere. Si sveglia prima se succede qualcosa. */
    private void sleep(long milliseconds) {
        try {
            lock.wait(milliseconds);
        } catch (InterruptedException ignored) {
            // Nessuno interrompe questi thread: chi chiama ricontrolla e va avanti
        }
    }

    // ---------------------------------------------------------------- rete

    /** Rete da usare per un collegamento, null senza Wi-Fi. A parte, per i collaudi. */
    Link link() {
        return Inspector.wifiLink(context);
    }

    /** Prepara un collegamento. A parte, per i collaudi. */
    Rtsp open(Link link) {
        return new Rtsp(link, address, login);
    }

    /** Si collega, e si ricollega finché ne vale la pena. */
    private void receive() {
        int tries = 0;
        while (!isOver()) {
            Rtsp.Failure problem = connect();
            boolean retry;
            synchronized (lock) {
                if (isOver()) {
                    return;
                }
                if (healthy) {
                    tries = 0;
                }
                retry = seen && tries < RETRY_MS.length && isTemporary(problem.problem);
                if (retry) {
                    startOver();
                }
            }
            if (!retry) {
                finish(problem.problem, problem.detail);
                return;
            }
            pause(RETRY_MS[tries]);
            tries = tries + 1;
        }
    }

    /**
     * Vero se il problema può passare da solo. Un rifiuto delle credenziali no: ripeterle
     * sarebbe un secondo tentativo, e dopo pochi errori molte telecamere si bloccano.
     */
    private static boolean isTemporary(Rtsp.Problem problem) {
        return problem == Rtsp.Problem.LOST || problem == Rtsp.Problem.SILENT
            || problem == Rtsp.Problem.REFUSED || problem == Rtsp.Problem.BUSY
            || problem == Rtsp.Problem.NO_WIFI;
    }

    /** Un collegamento, dall'inizio alla fine. Restituisce perché è finito. */
    private Rtsp.Failure connect() {
        try {
            // La rete va chiesta ogni volta: dopo un'interruzione può essere un'altra
            Link link = link();
            if (link == null) {
                return new Rtsp.Failure(Rtsp.Problem.NO_WIFI, "");
            }
            Rtsp fresh = open(link);
            int number;
            synchronized (lock) {
                if (isOver()) {
                    return new Rtsp.Failure(Rtsp.Problem.LOST, "");
                }
                session = fresh;
                number = attempt;
            }
            fresh.play(new Reception(fresh, number));
            return new Rtsp.Failure(Rtsp.Problem.LOST, "");
        } catch (Rtsp.Failure problem) {
            return problem;
        } catch (RuntimeException error) {
            // Una risposta imprevista della telecamera non deve chiudere l'app
            return new Rtsp.Failure(Rtsp.Problem.LOST, String.valueOf(error));
        } finally {
            synchronized (lock) {
                session = null;
            }
        }
    }

    /** Dimentica il collegamento caduto. Va chiamato con il lock. */
    private void startOver() {
        attempt = attempt + 1;
        queue.clear();
        newVideo = null;
        audio = null;
        stopSound();
        waitKey = true;
        healthy = false;
        if (phase != Phase.CONNECTING) {
            // Detto subito, prima dell'attesa: l'ultima immagine è ancora sullo schermo
            phase = Phase.CONNECTING;
            tellConnecting(true);
        }
    }

    /** Aspetta prima di riprovare, ma si sveglia subito se il lettore viene fermato. */
    private void pause(long milliseconds) {
        long end = SystemClock.elapsedRealtime() + milliseconds;
        synchronized (lock) {
            long left = milliseconds;
            while (!isOver() && left > 0) {
                sleep(left);
                left = end - SystemClock.elapsedRealtime();
            }
        }
    }

    /** Mette in coda ciò che arriva da un collegamento, finché è quello attuale. */
    private class Reception implements Rtsp.Listener {
        private final Rtsp source;
        private final int number;

        Reception(Rtsp source, int number) {
            this.source = source;
            this.number = number;
        }

        /** Falso se ciò che arriva non interessa più. Va chiamato con il lock. */
        private boolean isCurrent() {
            if (isOver()) {
                // Fermato proprio mentre si collegava: non deve restare aperto
                source.stop();
                return false;
            }
            return number == attempt;
        }

        @Override
        public void onVideoFormat(Rtsp.Video video) {
            synchronized (lock) {
                if (isCurrent()) {
                    // I fotogrammi in coda hanno ancora il formato di prima
                    queue.clear();
                    waitKey = true;
                    newVideo = video;
                    lock.notifyAll();
                }
            }
        }

        @Override
        public void onAudioFormat(Rtsp.Audio format) {
            synchronized (lock) {
                if (isCurrent()) {
                    audio = format;
                    startSound();
                    tellAudio(true);
                }
            }
        }

        @Override
        public void onVideo(byte[] unit, long timeUs, boolean key) {
            synchronized (lock) {
                if (!isCurrent()) {
                    return;
                }
                bytes = bytes + unit.length;
                Unit oldest = queue.peek();
                boolean late = oldest != null && (timeUs - oldest.timeUs > BACKLOG_US
                    || queue.size() >= BACKLOG_UNITS);
                if (late) {
                    queue.clear();
                    waitKey = true;
                }
                if (key) {
                    waitKey = false;
                }
                if (!waitKey) {
                    queue.add(new Unit(unit, timeUs, key, number));
                    lock.notifyAll();
                }
            }
        }

        @Override
        public void onAudio(byte[] data, long timeUs) {
            synchronized (lock) {
                // Da muto i dati si buttano: non serve preparare nulla
                if (isCurrent() && sound != null) {
                    sound.add(new Unit(data, timeUs, true, number));
                }
            }
        }
    }

    // ---------------------------------------------------------------- video

    /** Decodifica i fotogrammi e li disegna. È l'unico a toccare la Surface. */
    private class Screen implements Runnable {
        private final Surface surface;
        private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        /** Decodificatori che si sono rotti prima di mostrare qualcosa di questo video. */
        private final Set<String> broken = new HashSet<String>();
        private Rtsp.Video video = null;
        private MediaCodec decoder = null;
        private String decoderName = "";
        /** Vero mentre chiedo ad Android un decodificatore qualunque per questo formato. */
        private boolean lastResort = false;
        /** Collegamento da cui viene l'ultimo fotogramma dato al decodificatore. */
        private int number = 0;
        /** Errori di fila, senza un fotogramma mostrato nel mezzo. */
        private int errors = 0;
        /** Fotogrammi dati a questo decodificatore e restituiti da lui. */
        private int given = 0;
        private int returned = 0;
        private long openedAt = 0;
        private int lastWidth = 0;
        private int lastHeight = 0;

        Screen(Surface surface) {
            this.surface = surface;
        }

        @Override
        public void run() {
            try {
                while (!isOver()) {
                    step();
                }
            } catch (RuntimeException error) {
                // Errore imprevisto: meglio dirlo che chiudere l'app
                finish(Rtsp.Problem.LOST, String.valueOf(error));
            } finally {
                close();
                final Rtsp.Failure reason = failure;
                if (reason != null) {
                    tell(new Notice() {
                        @Override
                        void deliver() {
                            told = true;
                            hush();
                            watcher.onFailed(reason.problem, reason.detail);
                        }
                    });
                }
            }
        }

        private void step() {
            Unit unit = null;
            boolean changed = false;
            synchronized (lock) {
                // Se il decodificatore ha ancora fotogrammi in mano aspetto quelli, più sotto
                boolean idle = newVideo == null && queue.isEmpty() && given <= returned;
                if (idle && !isOver()) {
                    sleep(IDLE_MS);
                }
                if (newVideo != null) {
                    video = newVideo;
                    newVideo = null;
                    changed = true;
                } else {
                    unit = queue.poll();
                }
            }
            try {
                if (changed) {
                    adopt();
                }
                if (unit != null) {
                    give(unit);
                }
                if (decoder != null) {
                    long wait = 0;
                    if (unit == null) {
                        wait = CODEC_WAIT_US;
                    }
                    show(wait);
                }
            } catch (IOException error) {
                recover();
            } catch (RuntimeException error) {
                // Decodificatore in errore, formato rifiutato o Surface sparita
                recover();
            }
            check();
        }

        /** Formato nuovo: il decodificatore di prima non serve più. */
        private void adopt() {
            close();
            broken.clear();
            errors = 0;
            synchronized (lock) {
                codec = video.codec;
            }
            // Già adesso, così la schermata ha le proporzioni giuste dal primo fotogramma
            resize(video.width, video.height);
        }

        private void give(Unit unit) throws IOException {
            if (decoder == null) {
                if (!unit.key) {
                    return;
                }
                open();
            }
            long now = SystemClock.elapsedRealtime();
            if (returned == 0 && given >= BLIND_UNITS && now - openedAt > BLIND_MS) {
                throw new IllegalStateException("Nessuna immagine dal decodificatore");
            }
            int index = decoder.dequeueInputBuffer(CODEC_WAIT_US);
            while (index < 0) {
                if (isOver()) {
                    return;
                }
                if (SystemClock.elapsedRealtime() - now > STUCK_MS) {
                    throw new IllegalStateException("Decodificatore bloccato");
                }
                // Spesso si libera un posto solo quando ritiro ciò che è pronto
                show(0);
                index = decoder.dequeueInputBuffer(CODEC_WAIT_US);
            }
            // Se non ci sta, l'eccezione fa ripartire da un altro decodificatore
            decoder.getInputBuffer(index).put(unit.data);
            decoder.queueInputBuffer(index, 0, unit.data.length, unit.timeUs, 0);
            given = given + 1;
            number = unit.attempt;
        }

        /** Disegna tutto ciò che è pronto; aspetta il primo al massimo quanto indicato. */
        private void show(long waitUs) {
            int index = decoder.dequeueOutputBuffer(info, waitUs);
            while (index != MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    readSize(decoder.getOutputFormat());
                } else if (index >= 0) {
                    returned = returned + 1;
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) == 0) {
                        // L'ora di adesso vuol dire «subito»: se più fotogrammi sono pronti
                        // insieme, Android salta i vecchi invece di accumulare ritardo
                        decoder.releaseOutputBuffer(index, System.nanoTime());
                        appeared();
                    } else {
                        decoder.releaseOutputBuffer(index, false);
                    }
                }
                index = decoder.dequeueOutputBuffer(info, 0);
            }
        }

        private void appeared() {
            errors = 0;
            long now = SystemClock.elapsedRealtime();
            synchronized (lock) {
                if (isOver() || number != attempt) {
                    // Ultimo resto di un collegamento caduto: non è una diretta
                    return;
                }
                if (phase == Phase.CONNECTING) {
                    measuredSince = now;
                    frames = 0;
                    bytes = 0;
                    framesPerSecond = 0;
                    if (audio == null) {
                        tellAudio(false);
                    }
                }
                if (phase != Phase.LIVE) {
                    phase = Phase.LIVE;
                    liveSince = now;
                    tell(new Notice() {
                        @Override
                        void deliver() {
                            watcher.onLive();
                        }
                    });
                }
                seen = true;
                healthy = healthy || now - liveSince >= GOOD_MS;
                lastFrame = now;
                frames = frames + 1;
            }
        }

        /** Si accorge che l'immagine è ferma e aggiorna i numeri. */
        private void check() {
            long now = SystemClock.elapsedRealtime();
            synchronized (lock) {
                if (phase == Phase.LIVE && now - lastFrame >= FROZEN_MS) {
                    phase = Phase.FROZEN;
                    tell(new Notice() {
                        @Override
                        void deliver() {
                            watcher.onFrozen();
                        }
                    });
                }
                long elapsed = now - measuredSince;
                if (elapsed >= MEASURE_MS) {
                    framesPerSecond = Math.round(frames * 1000.0f / elapsed);
                    bitsPerSecond = bytes * 8000L / elapsed;
                    measuredSince = now;
                    frames = 0;
                    bytes = 0;
                }
            }
        }

        // ------------------------------------------------------------ decodificatore

        private void open() throws IOException {
            int across = video.width;
            int down = video.height;
            if (across <= 0 || down <= 0) {
                // Misura ignota: il decodificatore la trova comunque nel video
                across = 1920;
                down = 1080;
            }
            MediaFormat format = MediaFormat.createVideoFormat(video.mime, across, down);
            decoderName = choose(format);
            lastResort = decoderName.isEmpty();
            if (lastResort) {
                decoder = MediaCodec.createDecoderByType(video.mime);
            } else {
                decoder = MediaCodec.createByCodecName(decoderName);
            }
            lastResort = false;
            for (int index = 0; index < video.setup.length; index++) {
                format.setByteBuffer("csd-" + index, ByteBuffer.wrap(video.setup[index]));
            }
            // Un fotogramma chiave può essere enorme: metà dell'immagine non compressa basta
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,
                Math.max(MIN_INPUT, across * down * 3 / 4));
            // 0: in tempo reale, quindi prima di chi decodifica senza fretta
            format.setInteger(MediaFormat.KEY_PRIORITY, 0);
            if (hasLowLatency()) {
                format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
            }
            decoder.configure(format, surface, null, 0);
            decoder.start();
            openedAt = SystemClock.elapsedRealtime();
        }

        /**
         * Nome del decodificatore da usare: il più adatto fra quelli che non si sono già rotti
         * con questo video. Vuoto se l'elenco non ne ha: allora si lascia scegliere ad Android.
         */
        private String choose(MediaFormat format) {
            MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
            String best = list.findDecoderForFormat(format);
            if (best != null && !broken.contains(best)) {
                return best;
            }
            for (MediaCodecInfo candidate : list.getCodecInfos()) {
                // Un alias è lo stesso decodificatore con un altro nome
                boolean alias = Build.VERSION.SDK_INT >= 29 && candidate.isAlias();
                if (!candidate.isEncoder() && !alias && !broken.contains(candidate.getName())
                        && reads(candidate, video.mime)) {
                    return candidate.getName();
                }
            }
            return "";
        }

        private boolean reads(MediaCodecInfo candidate, String mime) {
            for (String type : candidate.getSupportedTypes()) {
                if (type.equalsIgnoreCase(mime)) {
                    return true;
                }
            }
            return false;
        }

        private boolean hasLowLatency() {
            if (Build.VERSION.SDK_INT < 30) {
                return false;
            }
            try {
                return decoder.getCodecInfo().getCapabilitiesForType(video.mime)
                    .isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency);
            } catch (RuntimeException error) {
                // Non si sa: meglio non chiederla
                return false;
            }
        }

        /** Dopo un errore si riparte dal prossimo fotogramma chiave, con un altro se serve. */
        private void recover() {
            boolean none = lastResort;
            if (returned == 0 && !decoderName.isEmpty()) {
                broken.add(decoderName);
            }
            close();
            synchronized (lock) {
                queue.clear();
                waitKey = true;
            }
            if (!surface.isValid()) {
                // La schermata se ne sta andando, non è colpa del video: fra poco arriva stop()
                return;
            }
            errors = errors + 1;
            if (none || errors >= MAX_ERRORS) {
                String detail = video.codec;
                if (video.width > 0 && video.height > 0) {
                    detail = detail + " " + video.width + "×" + video.height;
                }
                finish(Rtsp.Problem.UNSUPPORTED, detail);
            }
        }

        private void close() {
            MediaCodec old = decoder;
            decoder = null;
            lastResort = false;
            given = 0;
            returned = 0;
            if (old != null) {
                try {
                    old.release();
                } catch (RuntimeException ignored) {
                    // Era già rotto: non c'è altro da liberare
                }
            }
        }

        // ------------------------------------------------------------ misure

        /**
         * Il decodificatore lavora a blocchi: 1080 righe diventano 1088, e il ritaglio dice quale
         * parte è immagine. Se non lo dichiara valgono le misure scritte nel video.
         */
        private void readSize(MediaFormat format) {
            boolean cropped = format.containsKey(MediaFormat.KEY_CROP_LEFT)
                && format.containsKey(MediaFormat.KEY_CROP_RIGHT)
                && format.containsKey(MediaFormat.KEY_CROP_TOP)
                && format.containsKey(MediaFormat.KEY_CROP_BOTTOM);
            if (cropped) {
                resize(format.getInteger(MediaFormat.KEY_CROP_RIGHT) + 1
                    - format.getInteger(MediaFormat.KEY_CROP_LEFT),
                    format.getInteger(MediaFormat.KEY_CROP_BOTTOM) + 1
                    - format.getInteger(MediaFormat.KEY_CROP_TOP));
            } else if (video.width <= 0 || video.height <= 0) {
                resize(format.getInteger(MediaFormat.KEY_WIDTH),
                    format.getInteger(MediaFormat.KEY_HEIGHT));
            }
        }

        /** Comunica le proporzioni, se sono cambiate. I pixel possono non essere quadrati. */
        private void resize(int across, int down) {
            if (across <= 0 || down <= 0) {
                return;
            }
            synchronized (lock) {
                width = across;
                height = down;
            }
            final int shownWidth = across * Math.max(1, video.pixelWidth);
            final int shownHeight = down * Math.max(1, video.pixelHeight);
            if (shownWidth == lastWidth && shownHeight == lastHeight) {
                return;
            }
            lastWidth = shownWidth;
            lastHeight = shownHeight;
            tell(new Notice() {
                @Override
                void deliver() {
                    watcher.onSize(shownWidth, shownHeight);
                }
            });
        }
    }

    // ---------------------------------------------------------------- audio

    private static AudioAttributes attributes() {
        return new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build();
    }

    private AudioManager audioManager() {
        return (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    }

    /**
     * Chiede alle altre app di fare silenzio, e a fine ascolto riprendono da sole. Non basta che
     * abbassino il volume: si sta cercando di sentire che cosa succede in una stanza.
     */
    private boolean takeFocus() {
        AudioManager manager = audioManager();
        if (manager == null) {
            return false;
        }
        AudioFocusRequest request =
            new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attributes())
                .setOnAudioFocusChangeListener(focusListener, main)
                .build();
        if (manager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            return false;
        }
        focus = request;
        return true;
    }

    private final AudioManager.OnAudioFocusChangeListener focusListener =
        new AudioManager.OnAudioFocusChangeListener() {
            @Override
            public void onAudioFocusChange(int change) {
                boolean lost = change == AudioManager.AUDIOFOCUS_LOSS
                    || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT;
                if (lost && !stopped && focus != null) {
                    hush();
                    watcher.onMuted();
                }
            }
        };

    /** Spegne l'audio e ridà il suono alle altre app. Solo dal thread grafico. */
    private void hush() {
        synchronized (lock) {
            soundWanted = false;
            stopSound();
        }
        if (focus != null) {
            audioManager().abandonAudioFocusRequest(focus);
            focus = null;
        }
    }

    /** Fa partire l'audio se è acceso e se il formato si conosce già. Va chiamato con il lock. */
    private void startSound() {
        if (soundWanted && audio != null && sound == null && !isOver()) {
            sound = new Sound(audio);
            new Thread(sound, "sentinella-audio").start();
        }
    }

    /** Va chiamato con il lock. */
    private void stopSound() {
        if (sound != null) {
            sound.close();
            sound = null;
        }
    }

    /** Suona l'audio su un thread suo, così un intoppo non rallenta il video. */
    private class Sound implements Runnable {
        private final Rtsp.Audio format;
        private final ArrayDeque<Unit> waiting = new ArrayDeque<Unit>();
        private volatile boolean closed = false;
        private AudioTrack track = null;
        private int trackRate = 0;
        private int trackChannels = 0;

        Sound(Rtsp.Audio format) {
            this.format = format;
        }

        void add(Unit unit) {
            synchronized (waiting) {
                waiting.add(unit);
                while (waiting.size() > SOUND_BACKLOG_UNITS
                        || unit.timeUs - waiting.peek().timeUs > SOUND_BACKLOG_US) {
                    waiting.poll();
                }
                waiting.notifyAll();
            }
        }

        void close() {
            synchronized (waiting) {
                closed = true;
                waiting.clear();
                waiting.notifyAll();
            }
        }

        private boolean isOpen() {
            return !closed && !isOver();
        }

        /** Il prossimo pezzo, oppure null se per un po' non arriva nulla. */
        private Unit take() {
            synchronized (waiting) {
                if (waiting.isEmpty() && !closed) {
                    try {
                        waiting.wait(IDLE_MS);
                    } catch (InterruptedException ignored) {
                        // Nessuno interrompe questo thread: chi chiama ricontrolla
                    }
                }
                return waiting.poll();
            }
        }

        @Override
        public void run() {
            boolean broken = false;
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
                if (format.mime.isEmpty()) {
                    playSamples();
                } else {
                    playCompressed();
                }
            } catch (IOException error) {
                broken = true;
            } catch (RuntimeException error) {
                broken = true;
            } finally {
                dropTrack();
            }
            if (broken) {
                giveUp();
            }
        }

        /** Audio che il telefono non sa suonare: il video va avanti senza. */
        private void giveUp() {
            final Sound self = this;
            tell(new Notice() {
                @Override
                void deliver() {
                    boolean current;
                    synchronized (lock) {
                        current = sound == self;
                        if (current) {
                            audio = null;
                        }
                    }
                    if (current) {
                        hush();
                        watcher.onAudio(false);
                    }
                }
            });
        }

        /** Campioni già pronti, come quelli del G.711. */
        private void playSamples() {
            while (isOpen()) {
                Unit unit = take();
                if (unit != null) {
                    write(ByteBuffer.wrap(unit.data), unit.data.length, format.rate,
                        format.channels);
                }
            }
        }

        private void playCompressed() throws IOException {
            MediaCodec decoder = MediaCodec.createDecoderByType(format.mime);
            try {
                MediaFormat wanted = MediaFormat.createAudioFormat(format.mime, format.rate,
                    format.channels);
                if (format.setup.length > 0) {
                    wanted.setByteBuffer("csd-0", ByteBuffer.wrap(format.setup));
                }
                decoder.configure(wanted, null, null, 0);
                decoder.start();
                while (isOpen()) {
                    Unit unit = take();
                    if (unit != null) {
                        give(decoder, unit);
                        hear(decoder);
                    }
                }
            } finally {
                decoder.release();
            }
        }

        private void give(MediaCodec decoder, Unit unit) {
            int index = decoder.dequeueInputBuffer(CODEC_WAIT_US);
            if (index >= 0) {
                decoder.getInputBuffer(index).put(unit.data);
                decoder.queueInputBuffer(index, 0, unit.data.length, unit.timeUs, 0);
            }
        }

        private void hear(MediaCodec decoder) {
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int index = decoder.dequeueOutputBuffer(info, CODEC_WAIT_US);
            while (index != MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (index >= 0) {
                    // La frequenza vera la sa solo il decodificatore: certi AAC la raddoppiano
                    MediaFormat real = decoder.getOutputFormat();
                    write(decoder.getOutputBuffer(index), info.size,
                        real.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                        real.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                    decoder.releaseOutputBuffer(index, false);
                }
                index = decoder.dequeueOutputBuffer(info, 0);
            }
        }

        private void write(ByteBuffer samples, int size, int rate, int channels) {
            if (size == 0 || !isOpen()) {
                return;
            }
            if (track == null || rate != trackRate || channels != trackChannels) {
                dropTrack();
                openTrack(rate, channels);
            }
            if (track.write(samples, size, AudioTrack.WRITE_BLOCKING) < 0) {
                throw new IllegalStateException("Uscita audio non più valida");
            }
        }

        private void openTrack(int rate, int channels) {
            int mask = AudioFormat.CHANNEL_OUT_MONO;
            if (channels == 2) {
                mask = AudioFormat.CHANNEL_OUT_STEREO;
            } else if (channels != 1) {
                throw new IllegalArgumentException("Canali audio: " + channels);
            }
            int minimum = AudioTrack.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT);
            int wanted = rate * channels * 2 * SOUND_BUFFER_MS / 1000;
            track = new AudioTrack.Builder()
                .setAudioAttributes(attributes())
                .setAudioFormat(new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(mask)
                    .build())
                .setBufferSizeInBytes(Math.max(minimum, wanted))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();
            trackRate = rate;
            trackChannels = channels;
            track.play();
        }

        private void dropTrack() {
            if (track != null) {
                track.release();
                track = null;
            }
        }
    }
}
