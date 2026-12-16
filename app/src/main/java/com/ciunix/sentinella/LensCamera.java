package com.ciunix.sentinella;

import android.content.Context;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * La fotocamera posteriore e la torcia per «Cerca un obiettivo». Fa una di due cose per volta:
 * la ricerca dei riflessi (LensSearch) o lo sguardo da vicino con le foto (LensCloseUp).
 *
 * Tutto ciò che tocca la fotocamera gira su un thread solo, un'operazione alla volta. Dal thread
 * grafico si può avviare e fermare in qualunque ordine e quante volte si vuole: ogni avvio è un
 * uso a sé (LensJob), e gli avvisi che Android manda in ritardo restano legati al loro.
 */
class LensCamera {

    /** Perché la fotocamera non va, o non va più. */
    enum Problem {
        /** Non c'è una fotocamera posteriore. */
        NO_CAMERA,
        /** Non c'è la torcia: non si può cercare, guardare da vicino sì. */
        NO_TORCH,
        /** La usa un'altra app, o se l'è presa. */
        BUSY,
        /** La vieta chi amministra il telefono, o l'interruttore della privacy. */
        DISABLED,
        /** La torcia si è spenta da sola. */
        TORCH_LOST,
        /** Errore della fotocamera, oppure nessuna immagine. */
        BROKEN
    }

    /** Racconta come va. Sempre sul thread grafico, e mai più dopo stop(). */
    interface Watcher {
        /** È arrivata la prima immagine. */
        void onLive();

        /** Durante la ricerca: che cosa dice Glints dell'ultima immagine. */
        void onSight(Sight sight);

        /** La foto è nella cartella, con questo nome. */
        void onPhoto(String name);

        /** La foto non c'è. noRoom: è riuscita, ma non ho potuto scriverla. */
        void onPhotoFailed(boolean noRoom);

        /** Guardando da vicino la torcia si è spenta da sola; l'anteprima continua. */
        void onTorchLost();

        /** La fotocamera si è fermata ed è già chiusa. */
        void onProblem(Problem problem);

        /** Dopo BUSY: l'altra app l'ha lasciata. */
        void onFree();
    }

    /** Che cosa si vede adesso, per la pagina della ricerca. */
    static class Sight {
        Glints.Hint hint = Glints.Hint.STARTING;
        double progress = 0;
        List<Glints.Mark> marks = new ArrayList<Glints.Mark>();
        /** Riflessi confermati ma non segnati, perché sono troppi. */
        boolean more = false;
        /** Immagini tutte nere anche con la torcia accesa: il telefono blocca la fotocamera. */
        boolean blank = false;

        // Numeri per la grafica tecnica
        int width = 0;
        int height = 0;
        /** Immagini esaminate al secondo. */
        int rate = 0;
        double lit = 0;
        double dark = 0;
        double speed = 0;
        /** Distanza di messa a fuoco in metri; 0 se la fotocamera non la dichiara. */
        double focus = 0;
    }

    /** Una fotocamera bloccata non dà errori, tace. Aprirla la prima volta può essere lento. */
    private static final long OPEN_MS = 8000L;
    private static final long SILENCE_MS = 5000L;
    private static final long WATCH_MS = 1000L;

    private final Context context;
    final CameraManager manager;
    final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("sentinella-fotocamera");
    /** Thread della fotocamera. */
    final Handler camera;
    private LensSpecs specs = null;

    /** Uso in corso. Solo per il thread grafico. */
    private LensJob current = null;

    // Solo per il thread della fotocamera
    /** Chi ha chiesto di aprire la fotocamera e aspetta ancora la risposta. */
    private LensJob opening = null;
    /** Chi aprirà dopo quella risposta: due aperture insieme confondono certi telefoni. */
    private LensJob next = null;
    private boolean leaving = false;
    /** Ultima richiesta di accendere la torcia, da qualunque uso sia venuta. */
    long lastTorch = -LensJob.TORCH_GAP_MS;

    LensCamera(Context context) {
        this.context = context.getApplicationContext();
        manager = (CameraManager) this.context.getSystemService(Context.CAMERA_SERVICE);
        thread.start();
        camera = new Handler(thread.getLooper());
    }

    /** La fotocamera che userò; null se non c'è, o se per ora il telefono non risponde. */
    LensSpecs specs() {
        if (specs == null && manager != null) {
            specs = LensSpecs.find(manager, context.getResources().getDisplayMetrics());
        }
        return specs;
    }

    // ---------------------------------------------------------------- dal thread grafico

    /** Comincia la ricerca. Prima servono il permesso e specs(), con la torcia. */
    LensSearch search(GlintView view, boolean blinking, Watcher watcher) {
        LensSearch search = new LensSearch(this, view, blinking, watcher);
        start(search);
        return search;
    }

    /**
     * Comincia lo sguardo da vicino. Prima servono il permesso, specs() e una Surface che esiste
     * già e ha le misure di specs().preview. folder: dove mettere le foto.
     */
    LensCloseUp closeUp(Surface screen, File folder, float zoom, boolean torch,
                        Watcher watcher) {
        LensCloseUp closeUp = new LensCloseUp(this, screen, folder, zoom, torch, watcher);
        start(closeUp);
        return closeUp;
    }

    private void start(final LensJob job) {
        stop();
        current = job;
        camera.post(new Runnable() {
            @Override
            public void run() {
                if (opening == null) {
                    job.open();
                } else {
                    next = job;
                }
            }
        });
        main.postDelayed(watchdog, WATCH_MS);
    }

    /** Spegne la torcia e chiude la fotocamera. Anche più volte, e in qualunque momento. */
    void stop() {
        main.removeCallbacks(watchdog);
        if (current == null) {
            return;
        }
        final LensJob old = current;
        current = null;
        old.dropped = true;
        camera.post(new Runnable() {
            @Override
            public void run() {
                old.end();
                old.stopWaiting();
            }
        });
        old.awaitRelease();
    }

    /** Quando la pagina sparisce: la fotocamera finisce di chiudersi, poi il thread se ne va. */
    void release() {
        stop();
        camera.post(new Runnable() {
            @Override
            public void run() {
                leaving = true;
                leaveIfIdle();
            }
        });
    }

    /** Sta sul thread grafico perché quello della fotocamera può essere bloccato in Android. */
    private final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            final LensJob job = current;
            if (job == null || job.told) {
                return;
            }
            long limit = OPEN_MS;
            if (job.live) {
                limit = SILENCE_MS;
            }
            if (SystemClock.elapsedRealtime() - job.lastSign <= limit) {
                main.postDelayed(this, WATCH_MS);
                return;
            }
            camera.post(new Runnable() {
                @Override
                public void run() {
                    job.end();
                }
            });
            job.awaitRelease();
            job.told = true;
            job.watcher.onProblem(Problem.BROKEN);
        }
    };

    // ---------------------------------------------------------------- dal thread della fotocamera

    void asked(LensJob job) {
        opening = job;
    }

    /** Android ha risposto all'apertura: se intanto è stato chiesto altro, tocca a lui. */
    void answered(LensJob job) {
        if (opening != job) {
            return;
        }
        opening = null;
        LensJob after = next;
        next = null;
        if (after != null) {
            after.open();
        }
        leaveIfIdle();
    }

    /** Una fotocamera che si sta ancora aprendo va prima ricevuta, altrimenti resta accesa. */
    private void leaveIfIdle() {
        if (leaving && opening == null) {
            thread.quitSafely();
        }
    }
}
