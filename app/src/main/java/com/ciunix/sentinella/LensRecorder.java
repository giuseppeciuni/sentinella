package com.ciunix.sentinella;

import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Registra una prova (Trial) mentre la ricerca va avanti, per rifare girare il motore su un PC.
 * Mezzo secondo dopo l'inizio chiede a Glints di ripetere il confronto, e si ferma quando il
 * confronto finisce, o al più dopo cinque secondi.
 *
 * Il thread della fotocamera copia solo i grigi della parte centrale in un contenitore libero; un
 * thread a parte li comprime e li scrive nello zip. Se nessun contenitore è libero l'immagine si
 * salta e si annota: la ricerca non deve mai aspettare. La prova resta nella cache dell'app e
 * lascia il telefono solo se l'utente la condivide o la salva altrove.
 */
class LensRecorder {

    /** Sul thread grafico, e mai dopo cancel(). */
    interface Watcher {
        void onRecorded(File trial, int frames, int skipped);

        void onRecordFailed();
    }

    /** Parte centrale salvata: abbastanza per il motore, e lo zip resta piccolo. */
    private static final int MAX_WIDTH = 1280;
    private static final int MAX_HEIGHT = 960;
    private static final long BEFORE_NS = 500000000L;
    private static final long LONGEST_NS = 5000000000L;
    /** Lo zip resta sotto i 30 MB anche con le immagini ancora in coda. */
    private static final long BUDGET = 28L * 1024 * 1024;
    private static final int BUFFERS = 3;
    private static final int QUALITY = 95;
    /** Prove tenute nella cache, compresa quella nuova. */
    private static final int KEEP = 10;
    private static final String PREFIX = "prova-";
    static final String ZIP = ".zip";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Watcher watcher;
    private final Trial trial;
    private final File draft;
    private final File done;
    private final int frameWidth;
    private final int left;
    private final int top;
    private final int width;
    private final int height;
    private final BlockingQueue<byte[]> free = new ArrayBlockingQueue<byte[]>(BUFFERS);
    /** Immagini da scrivere: il contenitore e il suo nome; un nome vuoto chiude la prova. */
    private final BlockingQueue<Object[]> todo = new LinkedBlockingQueue<Object[]>();
    private volatile boolean cancelled = false;
    private volatile boolean broken = false;
    private volatile long written = 0;

    // Solo per il thread della fotocamera
    private long first = -1;
    private boolean asked = false;
    private boolean wasChecking = false;
    private boolean begun = false;
    private boolean over = false;

    /** trial: le risposte dell'utente; il resto lo scrivo io. Dal thread grafico. */
    LensRecorder(Context context, LensSpecs specs, Trial trial, Watcher watcher) {
        this.watcher = watcher;
        this.trial = trial;
        frameWidth = specs.search.getWidth();
        int frameHeight = specs.search.getHeight();
        // Misure pari: i JPEG dividono il colore a blocchi di due
        width = Math.min(frameWidth, MAX_WIDTH) & ~1;
        height = Math.min(frameHeight, MAX_HEIGHT) & ~1;
        left = (frameWidth - width) / 2;
        top = (frameHeight - height) / 2;
        trial.model = Build.MANUFACTURER + " " + Build.MODEL;
        trial.android = Build.VERSION.RELEASE;
        trial.width = width;
        trial.height = height;
        trial.degrees = Trial.narrower(specs.degrees, width, frameWidth);
        trial.orientation = specs.turn(0);
        trial.compensation = specs.darker;
        File folder = folder(context);
        String name = PREFIX + System.currentTimeMillis();
        draft = new File(folder, name + ".tmp");
        done = new File(folder, name + ZIP);
        for (int index = 0; index < BUFFERS; index++) {
            // Grigi seguiti da colore neutro: la forma che sa comprimere YuvImage
            byte[] buffer = new byte[width * height * 3 / 2];
            Arrays.fill(buffer, width * height, buffer.length, (byte) 128);
            free.add(buffer);
        }
        writer.start();
    }

    /** Dove stanno le prove: nella cache, che Android può anche svuotare da sé. */
    static File folder(Context context) {
        return new File(context.getCacheDir(), "prove");
    }

    /** Vero se il nome è quello di una prova: mai un percorso. */
    static boolean isTrial(String name) {
        return name.matches(PREFIX + "[0-9]{1,19}\\" + ZIP);
    }

    /** Ferma e cancella tutto, anche a metà. Dal thread grafico, anche più volte. */
    void cancel() {
        cancelled = true;
        writer.interrupt();
    }

    // ---------------------------------------------------------------- thread della fotocamera

    /**
     * Un'immagine appena esaminata. luma: i grigi interi, che si possono riusare appena torno;
     * torch: la torcia chiesta alla fotocamera; marks: i segni di Glints dopo questa immagine.
     */
    void offer(byte[] luma, long time, boolean torch, Glints glints, List<Glints.Mark> marks) {
        if (over || cancelled || broken) {
            return;
        }
        if (first < 0) {
            first = time;
        }
        long elapsed = time - first;
        if (!asked && elapsed >= BEFORE_NS) {
            asked = true;
            glints.again();
        }
        boolean checking = glints.checking();
        begun = begun || (asked && checking && !wasChecking);
        wasChecking = checking;
        String file = "-";
        byte[] buffer = null;
        if (written < BUDGET) {
            buffer = free.poll();
        }
        if (buffer == null) {
            trial.skipped = trial.skipped + 1;
        } else {
            for (int row = 0; row < height; row++) {
                System.arraycopy(luma, (top + row) * frameWidth + left, buffer, row * width,
                    width);
            }
            file = Trial.fileOf(trial.frames.size());
            todo.add(new Object[] {buffer, file});
        }
        trial.frames.add(new Trial.Frame(elapsed, file, torch, checking, glints.torch(),
            glints.visible(), glints.hint().name(), marks));
        if ((begun && !checking) || elapsed >= LONGEST_NS || written >= BUDGET) {
            over = true;
            todo.add(new Object[] {null, ""});
        }
    }

    // ---------------------------------------------------------------- thread della scrittura

    private final Thread writer = new Thread("sentinella-prova") {
        @Override
        public void run() {
            boolean ok = false;
            try {
                ok = record();
            } catch (IOException error) {
                broken = true;
            } catch (InterruptedException error) {
                // Annullata: cancelled è già vero
            }
            if (!ok || cancelled || !draft.renameTo(done)) {
                draft.delete();
                if (!cancelled) {
                    tell(false);
                }
                return;
            }
            prune();
            tell(true);
        }
    };

    /** Vero se la prova è completa. */
    private boolean record() throws IOException, InterruptedException {
        File folder = draft.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs()) {
            throw new IOException("Cartella non creata");
        }
        try (ZipOutputStream zip = new ZipOutputStream(
                new BufferedOutputStream(new FileOutputStream(draft)))) {
            // I JPEG sono già compressi: rifarlo costerebbe tempo e non darebbe nulla
            zip.setLevel(Deflater.NO_COMPRESSION);
            while (true) {
                Object[] job = todo.take();
                byte[] buffer = (byte[]) job[0];
                if (buffer == null || cancelled) {
                    break;
                }
                ZipEntry entry = new ZipEntry((String) job[1]);
                zip.putNextEntry(entry);
                YuvImage image = new YuvImage(buffer, ImageFormat.NV21, width, height, null);
                boolean compressed = image.compressToJpeg(new Rect(0, 0, width, height),
                    QUALITY, zip);
                zip.closeEntry();
                free.add(buffer);
                if (!compressed) {
                    throw new IOException("Immagine non compressa");
                }
                written = written + entry.getCompressedSize();
            }
            if (cancelled) {
                return false;
            }
            zip.setLevel(Deflater.DEFAULT_COMPRESSION);
            zip.putNextEntry(new ZipEntry(Trial.TEXT));
            OutputStreamWriter text = new OutputStreamWriter(zip, StandardCharsets.UTF_8);
            trial.write(text);
            zip.closeEntry();
        }
        return true;
    }

    /** Restano solo le ultime prove, e nessuna scritta a metà da una volta precedente. */
    private void prune() {
        File[] files = done.getParentFile().listFiles();
        if (files == null) {
            return;
        }
        Arrays.sort(files);
        int kept = 0;
        for (int index = files.length - 1; index >= 0; index--) {
            File file = files[index];
            boolean keep = isTrial(file.getName()) && kept < KEEP;
            if (keep) {
                kept = kept + 1;
            } else if (!file.equals(done)) {
                file.delete();
            }
        }
    }

    private void tell(final boolean ok) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (cancelled) {
                    // La pagina se n'è andata: una prova che nessuno vedrà non deve restare
                    done.delete();
                } else if (ok) {
                    watcher.onRecorded(done, trial.frames.size(), trial.skipped);
                } else {
                    watcher.onRecordFailed();
                }
            }
        });
    }
}
