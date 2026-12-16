package com.ciunix.sentinella;

import android.graphics.BitmapFactory;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureFailure;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.media.Image;
import android.media.ImageReader;
import android.view.Surface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;

/**
 * Lo sguardo da vicino: anteprima sullo schermo, torcia fissa, ingrandimento e foto. Le foto sono
 * l'unica cosa che la ricerca ottica scrive, e solo quando l'utente tocca il pulsante.
 */
class LensCloseUp extends LensJob implements ImageReader.OnImageAvailableListener {

    private static final int IMAGES = 2;
    private static final byte QUALITY = 92;
    /** Il fuoco di solito è questione di un istante: oltre, la foto si fa com'è. */
    private static final long FOCUS_MS = 1500L;
    /** Oltre, la foto non arriverà più. */
    private static final long PHOTO_MS = 6000L;

    private final Surface screen;
    private final File folder;
    private float zoom;
    private boolean torch;
    /** Vero nell'attimo in cui la torcia va spenta per poterla riaccendere. */
    private boolean resting = false;
    /** Vero dopo una foto: se la torcia si spegne adesso è colpa sua, non del calore. */
    private boolean justShot = false;
    private CaptureRequest.Builder photo = null;
    /** Numero dello scatto, e a che punto è. */
    private int shot = 0;
    private boolean shooting = false;
    private boolean focusing = false;

    LensCloseUp(LensCamera host, Surface screen, File folder, float zoom, boolean torch,
                LensCamera.Watcher watcher) {
        super(host, watcher);
        this.screen = screen;
        this.folder = folder;
        this.zoom = zoom;
        this.torch = torch && specs.torch;
    }

    // ---------------------------------------------------------------- dal thread grafico

    void setTorch(final boolean on) {
        host.camera.post(new Runnable() {
            @Override
            public void run() {
                torch = on;
                resting = false;
                update();
            }
        });
    }

    /** Da 1 a specs().maxZoom. */
    void setZoom(final float value) {
        host.camera.post(new Runnable() {
            @Override
            public void run() {
                zoom = value;
                if (photo != null) {
                    enlarge(builder);
                    enlarge(photo);
                    resend();
                }
            }
        });
    }

    /**
     * Scatta. phoneDegrees: come si tiene il telefono, in senso orario. Dopo onLive, e una foto
     * per volta: risponde sempre con onPhoto o onPhotoFailed, salvo che la pagina se ne vada.
     */
    void takePhoto(final int phoneDegrees) {
        host.camera.post(new Runnable() {
            @Override
            public void run() {
                if (!over && session != null && !shooting) {
                    aim(phoneDegrees);
                }
            }
        });
    }

    @Override
    boolean usesScreen() {
        return true;
    }

    // ---------------------------------------------------------------- anteprima

    @Override
    List<Surface> prepare() throws CameraAccessException {
        reader = ImageReader.newInstance(specs.photo.getWidth(), specs.photo.getHeight(),
            ImageFormat.JPEG, IMAGES);
        reader.setOnImageAvailableListener(this, host.camera);
        builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
        builder.addTarget(screen);
        dress(builder);
        enlarge(builder);
        photo = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
        photo.addTarget(reader.getSurface());
        dress(photo);
        enlarge(photo);
        photo.set(CaptureRequest.JPEG_QUALITY, QUALITY);
        return Arrays.asList(screen, reader.getSurface());
    }

    private void enlarge(CaptureRequest.Builder request) {
        if (specs.maxZoom > 1) {
            request.set(CaptureRequest.SCALER_CROP_REGION, specs.crop(zoom));
        }
    }

    @Override
    boolean wantsTorch() {
        return torch && !resting;
    }

    @Override
    boolean wantsHold() {
        return false;
    }

    @Override
    void onTorchLost() {
        if (justShot) {
            justShot = false;
            relight();
            return;
        }
        // Spenta anche nella richiesta: se l'utente la riaccende ne parte una nuova
        torch = false;
        update();
        host.main.post(new Notice() {
            @Override
            void deliver() {
                watcher.onTorchLost();
            }
        });
    }

    /** Chiedere «accesa» a chi crede di esserlo già non serve: prima va spenta. */
    private void relight() {
        resting = true;
        update();
        host.camera.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (resting) {
                    resting = false;
                    update();
                }
            }
        }, TORCH_GAP_MS);
    }

    @Override
    void onResult(CaptureResult result) {
        sign();
        Integer state = result.get(CaptureResult.CONTROL_AF_STATE);
        boolean locked = state == null
            || state == CameraMetadata.CONTROL_AF_STATE_FOCUSED_LOCKED
            || state == CameraMetadata.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED;
        if (focusing && locked) {
            shoot();
        }
    }

    // ---------------------------------------------------------------- foto

    /** Prima ferma il fuoco: una foto presa mentre l'obiettivo si muove viene sfocata. */
    private void aim(int phoneDegrees) {
        shooting = true;
        shot = shot + 1;
        final int number = shot;
        photo.set(CaptureRequest.JPEG_ORIENTATION, specs.photoTurn(phoneDegrees));
        host.camera.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (number == shot) {
                    miss(false);
                }
            }
        }, PHOTO_MS);
        if (!specs.locksFocus) {
            shoot();
            return;
        }
        focusing = true;
        holdFocus(true);
        host.camera.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (number == shot && focusing) {
                    shoot();
                }
            }
        }, FOCUS_MS);
    }

    private void shoot() {
        focusing = false;
        photo.set(CaptureRequest.FLASH_MODE, flashMode());
        send(photo.build(), false, photoResults);
    }

    private final CameraCaptureSession.CaptureCallback photoResults =
        new CameraCaptureSession.CaptureCallback() {
            @Override
            public void onCaptureFailed(CameraCaptureSession from, CaptureRequest request,
                                        CaptureFailure failure) {
                miss(false);
            }

            @Override
            public void onCaptureBufferLost(CameraCaptureSession from, CaptureRequest request,
                                            Surface target, long number) {
                miss(false);
            }
        };

    @Override
    public void onImageAvailable(ImageReader source) {
        byte[] jpeg = take(source);
        if (over || !shooting) {
            // Arrivata quando avevo già detto che non era riuscita
            return;
        }
        int start = startOf(jpeg);
        if (start < 0) {
            miss(false);
            return;
        }
        final String name;
        try {
            name = save(jpeg, start, folder);
        } catch (IOException error) {
            miss(true);
            return;
        }
        finishShot();
        host.main.post(new Runnable() {
            @Override
            public void run() {
                if (dropped) {
                    // Nessuno saprebbe che c'è: una foto dimenticata non deve restare
                    new File(folder, name).delete();
                } else {
                    watcher.onPhoto(name);
                }
            }
        });
    }

    /** Vuoto se l'immagine non si può leggere. */
    private static byte[] take(ImageReader source) {
        Image image = null;
        try {
            image = source.acquireNextImage();
            if (image == null) {
                return new byte[0];
            }
            ByteBuffer data = image.getPlanes()[0].getBuffer();
            byte[] jpeg = new byte[data.remaining()];
            data.get(jpeg);
            return jpeg;
        } catch (RuntimeException error) {
            return new byte[0];
        } finally {
            if (image != null) {
                image.close();
            }
        }
    }

    private void miss(final boolean noRoom) {
        if (over || !shooting) {
            return;
        }
        finishShot();
        host.main.post(new Notice() {
            @Override
            void deliver() {
                watcher.onPhotoFailed(noRoom);
            }
        });
    }

    private void finishShot() {
        shooting = false;
        focusing = false;
        justShot = true;
        holdFocus(false);
        if (torchOn && specs.dropsTorch) {
            relight();
        }
    }

    /**
     * Dove comincia il JPEG dentro ciò che dà la fotocamera; -1 se non si può leggere. Certi
     * Samsung (A24, S10e, S10+) ci mettono davanti dati estranei, con un falso inizio.
     */
    static int startOf(byte[] data) {
        for (int at = 0; at + 1 < data.length; at++) {
            if ((data[at] & 0xFF) == 0xFF && (data[at + 1] & 0xFF) == 0xD8) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, at, data.length - at, options);
                if (options.outWidth > 0) {
                    return at;
                }
            }
        }
        return -1;
    }

    /** Scrive la foto con un nome provvisorio e poi la rinomina: una a metà non si vede mai. */
    static String save(byte[] jpeg, int start, File folder) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) {
            throw new IOException("Cartella non creata");
        }
        String name = "foto-" + System.currentTimeMillis();
        File draft = new File(folder, name + ".tmp");
        try {
            try (FileOutputStream out = new FileOutputStream(draft)) {
                out.write(jpeg, start, jpeg.length - start);
                out.getFD().sync();
            }
            if (!draft.renameTo(new File(folder, name + ".jpg"))) {
                throw new IOException("Foto non rinominata");
            }
        } finally {
            // Dopo il cambio di nome non esiste più; dopo un errore non deve restare
            draft.delete();
        }
        return name + ".jpg";
    }
}
