package com.ciunix.sentinella;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.ZonedDateTime;

/**
 * Prepara, in un thread a parte, il PDF di un controllo chiuso: riduce le foto, calcola
 * l'impronta degli originali e, se l'utente ha scelto dove salvarlo, lo copia lì.
 * Il file prende il suo nome solo quando è completo: uno a metà non si può condividere.
 */
class Report {

    private static final int SIDE_PX = 1600;
    private static final int QUALITY = 80;

    /** Riceve sul thread grafico l'avanzamento e, una volta sola, la fine. */
    interface Watcher {
        void onProgress(int photo, int total);

        void onReady(File pdf);

        void onFailed();
    }

    private final Context context;
    private final RoomStore store;
    private final RoomCheck check;
    private final Uri target;
    private final Watcher watcher;
    private final Lang lang;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean stopped = false;

    /** target: il documento scelto dall'utente, oppure null se il PDF serve per condividerlo. */
    Report(Context context, RoomCheck check, Uri target, Watcher watcher) {
        this.context = context.getApplicationContext();
        this.store = new RoomStore(this.context);
        // Una copia: la schermata può continuare a usare il suo
        this.check = RoomCheck.parse(check.started, check.serialize());
        this.target = target;
        this.watcher = watcher;
        this.lang = Locales.lang(context);
    }

    void start() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                prepare();
            }
        }, "sentinella-resoconto").start();
    }

    /** Da qui in poi chi ascolta non riceve più nulla. */
    void stop() {
        stopped = true;
    }

    private void prepare() {
        File pdf = null;
        try {
            File whole = write();
            if (target != null) {
                copy(whole);
            }
            pdf = whole;
        } catch (IOException ignored) {
            // Memoria piena, interrotto, o il posto scelto non si raggiunge più
        } catch (RuntimeException ignored) {
            // L'app che custodisce il posto scelto può rispondere con qualunque errore
        } catch (OutOfMemoryError ignored) {
            // Una foto troppo grande per la memoria rimasta
        }
        if (pdf == null && target != null) {
            discard();
        }
        final File ready = pdf;
        main.post(new Runnable() {
            @Override
            public void run() {
                if (stopped) {
                    return;
                }
                if (ready == null) {
                    watcher.onFailed();
                } else {
                    watcher.onReady(ready);
                }
            }
        });
    }

    // ---------------------------------------------------------------- documento

    private File write() throws IOException {
        File pdf = store.report(check);
        File draft = new File(pdf.getPath() + ".parte");
        pdf.getParentFile().mkdirs();
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(draft))) {
            Pdf document = new Pdf(out, check.reportTitle(lang), lang, ZonedDateTime.now());
            int total = check.photos().size();
            int photo = 0;
            for (Pdf.Block block : check.report(lang)) {
                if (stopped) {
                    throw new IOException("Interrotto");
                }
                if (block.kind == Pdf.Kind.PHOTO) {
                    photo = photo + 1;
                    tell(photo, total);
                    addPhoto(document, block);
                } else {
                    document.add(block);
                }
            }
            document.finish();
        } catch (IOException error) {
            draft.delete();
            throw error;
        }
        if (!draft.renameTo(pdf)) {
            throw new IOException("Cartella sparita");
        }
        return pdf;
    }

    private void tell(final int photo, final int total) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (!stopped) {
                    watcher.onProgress(photo, total);
                }
            }
        });
    }

    private void addPhoto(Pdf document, Pdf.Block block) throws IOException {
        File file = store.photo(check, block.value);
        Bitmap bitmap = upright(file, SIDE_PX);
        if (bitmap == null) {
            document.add(new Pdf.Block(Pdf.Kind.TEXT, block.text + lang.pick(
                ": il file non si legge più.", ": the file can no longer be read."), ""));
            return;
        }
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, jpeg);
        bitmap.recycle();
        document.addPhoto(jpeg.toByteArray(), block.text, "SHA-256 " + fingerprint(file));
    }

    private static String fingerprint(File file) throws IOException {
        StringBuilder text = new StringBuilder();
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (byte half : digest.digest(Files.readAllBytes(file.toPath()))) {
                text.append(Character.forDigit(half >> 4 & 15, 16));
                text.append(Character.forDigit(half & 15, 16));
            }
        } catch (NoSuchAlgorithmException error) {
            throw new IOException(error);
        }
        return text.toString();
    }

    // ---------------------------------------------------------------- foto

    /** La foto diritta, con il lato lungo di side punti al massimo; null se non si legge. */
    static Bitmap upright(File file, int side) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        int longest = Math.max(options.outWidth, options.outHeight);
        if (longest <= 0) {
            return null;
        }
        // La lettura stessa può dividere per 2, 4, 8: la foto intera non entra mai in memoria
        options.inJustDecodeBounds = false;
        options.inSampleSize = Integer.highestOneBit(Math.max(1, longest / side));
        Bitmap read = BitmapFactory.decodeFile(file.getPath(), options);
        if (read == null) {
            return null;
        }
        float scale = Math.min(1f, (float) side / Math.max(read.getWidth(), read.getHeight()));
        Matrix matrix = new Matrix();
        matrix.setScale(scale, scale);
        matrix.postRotate(tilt(file));
        Bitmap right = Bitmap.createBitmap(read, 0, 0, read.getWidth(), read.getHeight(), matrix,
            true);
        if (right != read) {
            read.recycle();
        }
        return right;
    }

    /** Di quanti gradi va girata: molti telefoni salvano la foto di lato e lo scrivono a parte. */
    private static int tilt(File file) {
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try {
            orientation = new ExifInterface(file.getPath()).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, orientation);
        } catch (IOException ignored) {
            // Senza questa indicazione la foto resta com'è
        }
        if (orientation == ExifInterface.ORIENTATION_ROTATE_90) {
            return 90;
        }
        if (orientation == ExifInterface.ORIENTATION_ROTATE_180) {
            return 180;
        }
        if (orientation == ExifInterface.ORIENTATION_ROTATE_270) {
            return 270;
        }
        return 0;
    }

    // ---------------------------------------------------------------- documento scelto dall'utente

    private void copy(File pdf) throws IOException {
        // "wt": se l'utente sovrascrive un file più lungo non deve restarne la coda
        try (OutputStream out = context.getContentResolver().openOutputStream(target, "wt")) {
            if (out == null) {
                throw new IOException("Documento non disponibile");
            }
            Files.copy(pdf.toPath(), out);
        }
    }

    /** Android ha già creato il documento: se non lo si riempie resterebbe un file vuoto. */
    private void discard() {
        try {
            DocumentsContract.deleteDocument(context.getContentResolver(), target);
        } catch (IOException ignored) {
            // Non c'è più
        } catch (RuntimeException ignored) {
            // Non tutti i posti permettono di eliminare
        }
    }
}
