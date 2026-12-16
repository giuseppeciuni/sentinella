package com.ciunix.sentinella;

import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.media.Image;
import android.media.ImageReader;
import android.os.SystemClock;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * La ricerca dei riflessi. Un solo flusso di immagini grigie: Glints le esamina e dice quando
 * accendere e spegnere la torcia, GlintView mostra quelle illuminate. Nessun'altra anteprima,
 * così cerchi e immagine combaciano e quelle buie non arrivano mai sullo schermo.
 */
class LensSearch extends LensJob implements ImageReader.OnImageAvailableListener {

    private static final int IMAGES = 3;
    private static final long SECOND_NS = 1000000000L;
    /** Con la torcia accesa da meno di così un'immagine nera può essere solo in ritardo. */
    private static final long BLANK_MS = 1000L;
    /** Punti guardati per capire se un'immagine è tutta uguale. */
    private static final int BLANK_POINTS = 1000;

    private final GlintView view;
    private final boolean blinking;
    private final int width;
    private final int height;
    private Glints glints = null;
    private byte[] luma = null;
    private ByteBuffer pixels = null;
    private long lastTime = Long.MIN_VALUE;
    private double focus = 0;
    /** Vero finché la pagina non ha ricevuto l'ultimo racconto: intanto non ne mando altri. */
    private volatile boolean telling = false;
    /** Prova in registrazione; null se non c'è. La cambia il thread grafico. */
    private volatile LensRecorder recorder = null;

    // Immagini esaminate nell'ultimo secondo
    private long countedSince = 0;
    private int counted = 0;
    private int rate = 0;

    LensSearch(LensCamera host, GlintView view, boolean blinking, LensCamera.Watcher watcher) {
        super(host, watcher);
        this.view = view;
        this.blinking = blinking;
        width = specs.search.getWidth();
        height = specs.search.getHeight();
    }

    /** Ripete il confronto nel punto in cui ci si trova. Dal thread grafico. */
    void again() {
        host.camera.post(new Runnable() {
            @Override
            public void run() {
                if (glints != null) {
                    glints.again();
                }
            }
        });
    }

    /** Da adesso ogni immagine esaminata va anche a recorder; null per smettere. */
    void record(LensRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    boolean usesScreen() {
        return false;
    }

    @Override
    List<Surface> prepare() throws CameraAccessException {
        glints = new Glints(width, height, specs.degrees, blinking);
        luma = new byte[width * height];
        pixels = ByteBuffer.wrap(luma);
        reader = ImageReader.newInstance(width, height, ImageFormat.YUV_420_888, IMAGES);
        reader.setOnImageAvailableListener(this, host.camera);
        builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
        builder.addTarget(reader.getSurface());
        dress(builder);
        // Scura: così i riflessi spiccano e le superfici lucide non abbagliano
        builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, specs.darker);
        if (specs.rate != null) {
            builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, specs.rate);
        }
        return Collections.singletonList(reader.getSurface());
    }

    @Override
    boolean wantsTorch() {
        return glints.torch();
    }

    @Override
    boolean wantsHold() {
        return glints.checking();
    }

    @Override
    void onTorchLost() {
        fail(LensCamera.Problem.TORCH_LOST);
    }

    @Override
    void onResult(CaptureResult result) {
        Float distance = result.get(CaptureResult.LENS_FOCUS_DISTANCE);
        focus = 0;
        if (specs.knowsDistance && distance != null && distance > 0) {
            focus = 1.0 / distance;
        }
    }

    // ---------------------------------------------------------------- immagini

    @Override
    public void onImageAvailable(ImageReader source) {
        // Anche a lavoro finito l'immagine va presa e restituita subito
        if (!take(source) || over) {
            return;
        }
        try {
            examine();
        } catch (RuntimeException error) {
            // Errore imprevisto: meglio dirlo che chiudere l'app
            fail(LensCamera.Problem.BROKEN);
        }
    }

    /** Copia i grigi dell'immagine più recente e la restituisce subito alla fotocamera. */
    private boolean take(ImageReader source) {
        Image image = null;
        try {
            // Se sono rimasto indietro le altre si perdono: in coda sarebbero già vecchie
            image = source.acquireLatestImage();
            if (image == null || image.getTimestamp() <= lastTime) {
                return false;
            }
            Image.Plane greys = image.getPlanes()[0];
            copyRows(greys.getBuffer(), greys.getRowStride(), width, height, luma);
            lastTime = image.getTimestamp();
            return true;
        } catch (RuntimeException error) {
            // Un'immagine rovinata si salta; se lo sono tutte, LensCamera si accorge del silenzio
            return false;
        } finally {
            if (image != null) {
                image.close();
            }
        }
    }

    /** In fondo a ogni riga la fotocamera può lasciare spazio vuoto: si copia riga per riga. */
    static void copyRows(ByteBuffer from, int stride, int width, int height, byte[] to) {
        for (int row = 0; row < height; row++) {
            from.position(row * stride);
            from.get(to, row * width, width);
        }
    }

    private void examine() {
        glints.add(luma, lastTime);
        // Prima la torcia: ogni attimo di ritardo allunga il confronto
        update();
        sign();
        count();
        List<Glints.Mark> marks = new ArrayList<Glints.Mark>(glints.marks());
        LensRecorder taping = recorder;
        if (taping != null) {
            taping.offer(luma, lastTime, torchOn, glints, marks);
        }
        if (glints.visible()) {
            view.offer(pixels, width, height, marks);
        }
        if (!telling) {
            tell(marks);
        }
    }

    private void count() {
        if (countedSince == 0) {
            countedSince = lastTime;
        }
        long elapsed = lastTime - countedSince;
        if (elapsed >= SECOND_NS) {
            rate = (int) Math.round(counted * (double) SECOND_NS / elapsed);
            countedSince = lastTime;
            counted = 0;
        }
        counted = counted + 1;
    }

    private void tell(List<Glints.Mark> marks) {
        final LensCamera.Sight sight = new LensCamera.Sight();
        sight.hint = glints.hint();
        sight.more = glints.hasMore();
        sight.progress = glints.progress();
        sight.marks = marks;
        // Mentre la torcia è spenta una stanza buia è nera davvero: conta solo la luce ferma
        sight.blank = torchOn && SystemClock.elapsedRealtime() - host.lastTorch > BLANK_MS
            && isBlank(luma);
        sight.width = width;
        sight.height = height;
        sight.rate = rate;
        sight.lit = glints.lit();
        sight.dark = glints.dark();
        sight.speed = glints.speed();
        sight.focus = focus;
        telling = true;
        host.main.post(new Notice() {
            @Override
            void deliver() {
                telling = false;
                watcher.onSight(sight);
            }
        });
    }

    /** Vero se l'immagine è di un solo grigio. Una vera non lo è mai: anche il nero ha grana. */
    static boolean isBlank(byte[] luma) {
        int step = luma.length / BLANK_POINTS + 1;
        for (int at = 0; at < luma.length; at = at + step) {
            if (luma[at] != luma[0]) {
                return false;
            }
        }
        return true;
    }
}
