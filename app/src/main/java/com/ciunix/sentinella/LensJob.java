package com.ciunix.sentinella;

import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.media.ImageReader;
import android.os.Build;
import android.os.SystemClock;
import android.view.Surface;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Un uso della fotocamera, dall'apertura alla chiusura; si usa una volta sola. Qui c'è ciò che
 * ricerca e sguardo da vicino hanno in comune: aprire, configurare, mandare le richieste, capire
 * che cosa non va e chiudere nell'ordine giusto.
 * Dove non è scritto altro, i metodi girano sul thread della fotocamera.
 */
abstract class LensJob extends CameraDevice.StateCallback {

    /**
     * Fra due richieste di accendere la torcia passa almeno questo tempo, qualunque cosa chieda
     * Glints: oltre tre lampi al secondo la luce può provocare crisi epilettiche.
     */
    static final long TORCH_GAP_MS = 400L;
    /** Se risulta spenta per meno di così, può essere solo in ritardo. */
    private static final long TORCH_LOST_MS = 1500L;
    /** Attesa massima per la chiusura: di più, Android direbbe che l'app non risponde. */
    private static final long RELEASE_MS = 2000L;
    /** Fra un'app che lascia la fotocamera e un'altra che la prende passa un attimo. */
    private static final long FREE_MS = 1000L;

    final LensCamera host;
    final LensSpecs specs;
    final LensCamera.Watcher watcher;
    /** La pagina se n'è andata e non le arriva più nulla. Lo scrive solo il thread grafico. */
    volatile boolean dropped = false;
    /** Vero dopo onProblem, che è l'ultimo avviso. Solo per il thread grafico. */
    boolean told = false;
    /** Ultimo segno di vita, e se c'è mai stata un'immagine. */
    volatile long lastSign = SystemClock.elapsedRealtime();
    volatile boolean live = false;
    /** Si apre quando nessuno userà più le Surface. */
    final CountDownLatch released = new CountDownLatch(1);

    // Da qui in giù solo per il thread della fotocamera
    /** Vero quando è finito: ciò che arriva dopo non conta. */
    boolean over = false;
    CameraDevice device = null;
    CameraCaptureSession session = null;
    ImageReader reader = null;
    /** La richiesta che si ripete: si cambia e si rimanda. */
    CaptureRequest.Builder builder = null;
    /** Ciò che dice l'ultima richiesta mandata; sent falso: va rimandata comunque. */
    private boolean sent = false;
    boolean torchOn = false;
    private boolean holding = false;
    /** Da quando la torcia risulta spenta benché richiesta; 0 se va tutto bene. */
    private long torchOffSince = 0;
    /** Vero se questo telefono ha detto almeno una volta che la torcia è accesa. */
    private boolean tellsTorch = false;
    private CameraManager.AvailabilityCallback waiting = null;

    LensJob(LensCamera host, LensCamera.Watcher watcher) {
        this.host = host;
        this.specs = host.specs();
        this.watcher = watcher;
    }

    /** Vero se disegna su una Surface della pagina. Dal thread grafico. */
    abstract boolean usesScreen();

    /**
     * Se c'è un'anteprima aspetta che la fotocamera lasci la Surface, perché Android la distrugge
     * appena la pagina cambia. Dal thread grafico, dopo end().
     */
    void awaitRelease() {
        if (!usesScreen()) {
            return;
        }
        try {
            released.await(RELEASE_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        }
    }

    /** Crea il lettore e le richieste; restituisce le Surface della sessione. */
    abstract List<Surface> prepare() throws CameraAccessException;

    abstract boolean wantsTorch();

    /** Vero se esposizione, bianco e fuoco devono restare come sono. */
    abstract boolean wantsHold();

    /** Dati di un'immagine riuscita. */
    abstract void onResult(CaptureResult result);

    /** La torcia si è spenta da sola. */
    abstract void onTorchLost();

    // ---------------------------------------------------------------- apertura

    void open() {
        if (over) {
            return;
        }
        host.asked(this);
        try {
            host.manager.openCamera(specs.id, this, host.camera);
        } catch (CameraAccessException error) {
            // Per certi errori poi arriva anche onError: conta il primo dei due
            fail(problemOf(error));
            host.answered(this);
        } catch (RuntimeException error) {
            // Permesso tolto proprio adesso, o telefono in errore
            fail(LensCamera.Problem.BROKEN);
            host.answered(this);
        }
    }

    @Override
    public void onOpened(CameraDevice opened) {
        device = opened;
        if (over) {
            // Fermata mentre si apriva
            close();
        } else {
            configure();
        }
        host.answered(this);
    }

    // La forma nuova di createCaptureSession manca su Android 8: meglio una strada sola per tutti
    @SuppressWarnings("deprecation")
    private void configure() {
        try {
            device.createCaptureSession(prepare(), sessions, host.camera);
        } catch (CameraAccessException error) {
            fail(problemOf(error));
        } catch (RuntimeException error) {
            // Surface già distrutta, o misure rifiutate
            fail(LensCamera.Problem.BROKEN);
        }
    }

    private final CameraCaptureSession.StateCallback sessions =
        new CameraCaptureSession.StateCallback() {
            @Override
            public void onConfigured(CameraCaptureSession ready) {
                if (!over) {
                    session = ready;
                    update();
                }
            }

            @Override
            public void onConfigureFailed(CameraCaptureSession failed) {
                fail(LensCamera.Problem.BROKEN);
            }
        };

    // ---------------------------------------------------------------- chiusura e problemi

    @Override
    public void onDisconnected(CameraDevice lost) {
        device = lost;
        fail(LensCamera.Problem.BUSY);
        // Va chiusa comunque, anche se per me era già finita
        close();
        host.answered(this);
    }

    @Override
    public void onError(CameraDevice broken, int error) {
        device = broken;
        fail(problemOf(error));
        close();
        host.answered(this);
    }

    @Override
    public void onClosed(CameraDevice closed) {
        letGo();
    }

    /** Finisce qui. Anche più volte, e anche se la fotocamera non si è ancora aperta. */
    void end() {
        if (!over) {
            over = true;
            close();
        }
    }

    private void close() {
        if (device == null) {
            // Mai aperta, o non ancora: nessuno sta usando le Surface
            letGo();
            return;
        }
        if (session != null && Build.VERSION.SDK_INT < 28) {
            // Prima di Android 9, senza questo, la chiusura può bloccarsi
            try {
                session.close();
            } catch (RuntimeException ignored) {
                // Era già chiusa
            }
        }
        try {
            // Ferma tutto, torcia compresa. Niente abortCaptures(): blocca diversi telefoni.
            // Poi arriva onClosed, e solo allora le Surface sono libere davvero
            device.close();
        } catch (RuntimeException error) {
            letGo();
        }
    }

    private void letGo() {
        if (reader != null) {
            reader.close();
            reader = null;
        }
        released.countDown();
    }

    /** Si ferma da solo e lo racconta. Conta solo il primo problema. */
    void fail(final LensCamera.Problem problem) {
        if (over) {
            return;
        }
        end();
        if (problem == LensCamera.Problem.BUSY) {
            waiting = new FreeWatch();
            host.manager.registerAvailabilityCallback(waiting, host.camera);
        }
        host.main.post(new Notice() {
            @Override
            void deliver() {
                // La pagina dei problemi toglie l'anteprima: prima la fotocamera deve lasciarla
                awaitRelease();
                told = true;
                watcher.onProblem(problem);
            }
        });
    }

    private static LensCamera.Problem problemOf(CameraAccessException error) {
        switch (error.getReason()) {
            case CameraAccessException.CAMERA_IN_USE:
            case CameraAccessException.MAX_CAMERAS_IN_USE:
            case CameraAccessException.CAMERA_DISCONNECTED:
                return LensCamera.Problem.BUSY;
            case CameraAccessException.CAMERA_DISABLED:
                return LensCamera.Problem.DISABLED;
            default:
                return LensCamera.Problem.BROKEN;
        }
    }

    private static LensCamera.Problem problemOf(int error) {
        switch (error) {
            case ERROR_CAMERA_IN_USE:
            case ERROR_MAX_CAMERAS_IN_USE:
                return LensCamera.Problem.BUSY;
            case ERROR_CAMERA_DISABLED:
                return LensCamera.Problem.DISABLED;
            default:
                return LensCamera.Problem.BROKEN;
        }
    }

    /** Dopo stop(): nemmeno sapere che la fotocamera è libera interessa più. */
    void stopWaiting() {
        if (waiting != null) {
            host.manager.unregisterAvailabilityCallback(waiting);
            waiting = null;
        }
    }

    /**
     * Aspetta che l'altra app lasci la fotocamera. Appena registrato, Android racconta lo stato
     * di adesso, che può essere ancora quello di prima: conta solo un «libera» dopo un
     * «occupata», e solo se dura.
     */
    private class FreeWatch extends CameraManager.AvailabilityCallback {
        private boolean taken = false;

        private final Runnable free = new Runnable() {
            @Override
            public void run() {
                host.main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!dropped) {
                            watcher.onFree();
                        }
                    }
                });
            }
        };

        @Override
        public void onCameraUnavailable(String id) {
            if (id.equals(specs.id)) {
                taken = true;
                host.camera.removeCallbacks(free);
            }
        }

        @Override
        public void onCameraAvailable(String id) {
            if (id.equals(specs.id) && taken) {
                host.camera.postDelayed(free, FREE_MS);
            }
        }
    }

    /** Avviso per la pagina. Dopo stop() non arriva più, nemmeno se era già in coda. */
    abstract class Notice implements Runnable {
        abstract void deliver();

        @Override
        public void run() {
            if (!dropped && !told) {
                deliver();
            }
        }
    }

    // ---------------------------------------------------------------- richieste

    /** Ciò che vale per tutte le richieste, su tutti i telefoni. */
    void dress(CaptureRequest.Builder request) {
        // Con l'esposizione manuale i telefoni più vecchi ignorano la torcia
        request.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON);
        request.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
            CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF);
        if (specs.focusMode != LensSpecs.FIXED_FOCUS) {
            request.set(CaptureRequest.CONTROL_AF_MODE, specs.focusMode);
        }
    }

    /**
     * Porta torcia e blocchi a come servono adesso, mandando una richiesta nuova solo se qualcosa
     * è cambiato. Se è troppo presto per riaccendere la torcia, la riaccende appena si può.
     */
    void update() {
        if (over || session == null) {
            return;
        }
        host.camera.removeCallbacks(later);
        boolean torch = wantsTorch();
        boolean hold = wantsHold();
        long now = SystemClock.elapsedRealtime();
        long wait = torchWait(host.lastTorch, now);
        if (torch && !torchOn && wait > 0) {
            torch = false;
            host.camera.postDelayed(later, wait);
        }
        if (sent && torch == torchOn && hold == holding) {
            return;
        }
        if (torch && !torchOn) {
            host.lastTorch = now;
        }
        torchOn = torch;
        builder.set(CaptureRequest.FLASH_MODE, flashMode());
        if (hold != holding) {
            holding = hold;
            if (specs.locksExposure) {
                builder.set(CaptureRequest.CONTROL_AE_LOCK, hold);
            }
            if (specs.locksWhite) {
                builder.set(CaptureRequest.CONTROL_AWB_LOCK, hold);
            }
            holdFocus(hold);
        }
        sent = send(builder.build(), true, results);
    }

    private final Runnable later = new Runnable() {
        @Override
        public void run() {
            update();
        }
    };

    /** Rimanda la richiesta che si ripete, anche se torcia e blocchi sono quelli di prima. */
    void resend() {
        sent = false;
        update();
    }

    /** Quanto manca a quando si può riaccendere la torcia; 0 se si può già. */
    static long torchWait(long last, long now) {
        return Math.max(0, last + TORCH_GAP_MS - now);
    }

    int flashMode() {
        if (torchOn) {
            return CameraMetadata.FLASH_MODE_TORCH;
        }
        return CameraMetadata.FLASH_MODE_OFF;
    }

    /**
     * Ferma il fuoco dov'è, o lo lascia ripartire. Il comando va in una richiesta sola: se si
     * ripetesse, il fuoco ricomincerebbe da capo a ogni immagine.
     */
    void holdFocus(boolean hold) {
        if (!specs.locksFocus || over) {
            return;
        }
        int trigger = CameraMetadata.CONTROL_AF_TRIGGER_CANCEL;
        if (hold) {
            trigger = CameraMetadata.CONTROL_AF_TRIGGER_START;
        }
        builder.set(CaptureRequest.CONTROL_AF_TRIGGER, trigger);
        send(builder.build(), false, results);
        builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE);
    }

    /**
     * Manda una richiesta, una volta o a ripetizione. Falso se la fotocamera non c'è più: allora
     * è già tutto chiuso e raccontato.
     */
    boolean send(CaptureRequest request, boolean repeat,
                 CameraCaptureSession.CaptureCallback listener) {
        if (over) {
            return false;
        }
        try {
            if (repeat) {
                session.setRepeatingRequest(request, listener, host.camera);
            } else {
                session.capture(request, listener, host.camera);
            }
            return true;
        } catch (CameraAccessException error) {
            fail(problemOf(error));
        } catch (RuntimeException error) {
            fail(LensCamera.Problem.BROKEN);
        }
        return false;
    }

    // ---------------------------------------------------------------- risposte

    private final CameraCaptureSession.CaptureCallback results =
        new CameraCaptureSession.CaptureCallback() {
            @Override
            public void onCaptureCompleted(CameraCaptureSession from, CaptureRequest request,
                                           TotalCaptureResult result) {
                if (!over) {
                    watchTorch(request, result);
                    onResult(result);
                }
            }
        };

    /**
     * Android non avvisa se la torcia si spegne da sola, perché il telefono è caldo o la batteria
     * scarica. Lo si capisce dallo stato del flash, che però non tutti dichiarano bene: credo
     * allo «spenta» solo di chi prima ha detto «accesa».
     */
    private void watchTorch(CaptureRequest request, CaptureResult result) {
        Integer asked = request.get(CaptureRequest.FLASH_MODE);
        Integer state = result.get(CaptureResult.FLASH_STATE);
        boolean wanted = asked != null && asked == CameraMetadata.FLASH_MODE_TORCH;
        if (!wanted || state == null || state == CameraMetadata.FLASH_STATE_PARTIAL) {
            torchOffSince = 0;
        } else if (state == CameraMetadata.FLASH_STATE_FIRED) {
            tellsTorch = true;
            torchOffSince = 0;
        } else if (tellsTorch) {
            long now = SystemClock.elapsedRealtime();
            if (torchOffSince == 0) {
                torchOffSince = now;
            } else if (now - torchOffSince > TORCH_LOST_MS) {
                torchOffSince = 0;
                onTorchLost();
            }
        }
    }

    /** È arrivata un'immagine, o la prova che l'anteprima va avanti. */
    void sign() {
        lastSign = SystemClock.elapsedRealtime();
        if (!live) {
            live = true;
            host.main.post(new Notice() {
                @Override
                void deliver() {
                    watcher.onLive();
                }
            });
        }
    }
}
