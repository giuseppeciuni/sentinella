package com.ciunix.sentinella;

import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.Range;
import android.util.Rational;
import android.util.Size;
import android.util.SizeF;
import android.view.SurfaceHolder;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * La fotocamera posteriore: che cosa dichiara di saper fare e che cosa ne uso. Le richieste sono
 * le stesse su tutti i telefoni; qui si scelgono le misure e si scopre che cosa manca. Ogni dato
 * può non esserci: allora vale la scelta più prudente.
 */
class LensSpecs {

    /** Ampiezza di ripresa consueta di un telefono, per chi non dichiara la sua. */
    static final double USUAL_DEGREES = 65;
    /** Al posto del modo di messa a fuoco: l'obiettivo è fisso, non c'è nulla da regolare. */
    static final int FIXED_FOCUS = -1;

    /** Misura cercata per i grigi: da mezzo metro un obiettivo di 1 mm vale ancora 3 punti. */
    private static final int SEARCH_WIDTH = 1920;
    private static final int SEARCH_HEIGHT = 1440;
    /** Il 4:3 usa tutto il sensore, ma non vale la perdita di troppi punti. */
    private static final int OTHER_SHAPE_COST = 300;
    /** Durata di un fotogramma a 30 al secondo, con un margine per gli arrotondamenti. */
    private static final long FRAME_NS = 34000000L;
    private static final int RATE = 30;
    private static final double DARKER_STOPS = -2;
    private static final double FOUR_THIRDS = 4.0 / 3.0;
    private static final long PHOTO_PIXELS = 8500000L;
    private static final int[] FOCUS_MODES = {
        CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
        CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO,
        CameraMetadata.CONTROL_AF_MODE_AUTO
    };
    /** Telefoni Xiaomi che dopo una foto lasciano la torcia spenta (difetto noto a Google). */
    private static final Set<String> TORCH_DROPPERS = new HashSet<String>(Arrays.asList(
        "mi a1", "mi a2", "mi a2 lite", "redmi 4x", "redmi 5a", "redmi note 5",
        "redmi note 5 pro", "redmi note 6 pro", "redmi 6 pro"));

    final String id;
    final boolean torch;
    /** Vero se dopo una foto la torcia va spenta e riaccesa, altrimenti resta spenta. */
    final boolean dropsTorch;
    /** Misure nel verso del sensore, cioè coricate: i grigi della ricerca, l'anteprima, la foto. */
    final Size search;
    final Size preview;
    final Size photo;
    /** Gradi inquadrati dalle immagini della ricerca, nel senso della larghezza. */
    final double degrees;
    /** Immagini al secondo, possibilmente 30 fisse; null se non si può scegliere. */
    final Range<Integer> rate;
    /** Correzione che scurisce le immagini di due stop, nei passi di questa fotocamera. */
    final int darker;
    final int focusMode;
    final boolean locksFocus;
    final boolean locksExposure;
    final boolean locksWhite;
    /** Vero se la distanza di messa a fuoco è in diottrie, e non in una scala tutta sua. */
    final boolean knowsDistance;
    final float maxZoom;
    private final int orientation;
    private final Rect array;

    private LensSpecs(String id, CameraCharacteristics facts, StreamConfigurationMap map,
                      DisplayMetrics screen) {
        this.id = id;
        torch = hasTorch(facts);
        dropsTorch = TORCH_DROPPERS.contains(Build.MODEL.toLowerCase(Locale.ROOT));
        search = searchSize(map);
        preview = previewSize(map.getOutputSizes(SurfaceHolder.class), screen);
        photo = photoSize(map.getOutputSizes(ImageFormat.JPEG), preview);
        array = facts.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        degrees = degrees(facts, array, search);
        rate = rate(facts.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES));
        darker = darker(facts.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE),
            facts.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP));
        focusMode = focusMode(facts.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES));
        Float nearest = facts.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
        locksFocus = focusMode != FIXED_FOCUS && (nearest == null || nearest > 0);
        locksExposure = isTrue(facts.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE));
        locksWhite = isTrue(facts.get(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE));
        Integer scale = facts.get(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION);
        knowsDistance = scale != null
            && scale != CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_UNCALIBRATED;
        Float zoom = facts.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
        if (zoom == null || array == null) {
            zoom = 1f;
        }
        maxZoom = zoom;
        Integer turned = facts.get(CameraCharacteristics.SENSOR_ORIENTATION);
        if (turned == null) {
            turned = 90;
        }
        orientation = turned;
    }

    /**
     * La prima fotocamera posteriore con la torcia, che è quella principale; in mancanza, la
     * prima posteriore. Null se non ce n'è, o se il telefono non risponde.
     */
    static LensSpecs find(CameraManager manager, DisplayMetrics screen) {
        LensSpecs unlit = null;
        try {
            for (String id : manager.getCameraIdList()) {
                LensSpecs specs = read(manager, id, screen);
                if (specs != null && specs.torch) {
                    return specs;
                }
                if (unlit == null) {
                    unlit = specs;
                }
            }
        } catch (CameraAccessException ignored) {
            // Il servizio della fotocamera non risponde: vale ciò che ho letto fin qui
        } catch (RuntimeException ignored) {
            // Lo stesso, su qualche telefono
        }
        return unlit;
    }

    /** Null se non è una fotocamera posteriore che dà immagini. */
    private static LensSpecs read(CameraManager manager, String id, DisplayMetrics screen) {
        try {
            CameraCharacteristics facts = manager.getCameraCharacteristics(id);
            Integer facing = facts.get(CameraCharacteristics.LENS_FACING);
            StreamConfigurationMap map =
                facts.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (facing == null || facing != CameraMetadata.LENS_FACING_BACK || map == null) {
                return null;
            }
            LensSpecs specs = new LensSpecs(id, facts, map, screen);
            if (specs.search == null || specs.preview == null || specs.photo == null) {
                // Sensori di profondità e simili: non danno immagini da guardare
                return null;
            }
            return specs;
        } catch (CameraAccessException error) {
            return null;
        } catch (RuntimeException error) {
            return null;
        }
    }

    private static boolean hasTorch(CameraCharacteristics facts) {
        try {
            return isTrue(facts.get(CameraCharacteristics.FLASH_INFO_AVAILABLE));
        } catch (RuntimeException error) {
            // Succede sui telefoni Spreadtrum senza flash
            return false;
        }
    }

    private static boolean isTrue(Boolean value) {
        return value != null && value;
    }

    // ---------------------------------------------------------------- misure

    /** La più vicina a quella cercata, fra quelle che reggono 30 immagini al secondo. */
    private static Size searchSize(StreamConfigurationMap map) {
        Size[] sizes = map.getOutputSizes(ImageFormat.YUV_420_888);
        if (sizes == null) {
            return null;
        }
        Size best = null;
        boolean bestFast = false;
        for (Size size : sizes) {
            // Durata 0: non dichiarata. Le misure lente servono solo se non ce ne sono altre
            boolean fast =
                map.getOutputMinFrameDuration(ImageFormat.YUV_420_888, size) <= FRAME_NS;
            boolean closer = best != null && fast == bestFast && cost(size) < cost(best);
            if (best == null || closer || (fast && !bestFast)) {
                best = size;
                bestFast = fast;
            }
        }
        return best;
    }

    /** Quanto una misura è lontana da quella cercata per i grigi. */
    static int cost(Size size) {
        int cost = Math.abs(size.getWidth() - SEARCH_WIDTH)
            + Math.abs(size.getHeight() - SEARCH_HEIGHT);
        if (!isShaped(size, FOUR_THIRDS)) {
            cost = cost + OTHER_SHAPE_COST;
        }
        return cost;
    }

    /** Insieme alla foto Android garantisce solo anteprime entro lo schermo ed entro 1080 righe. */
    private static Size previewSize(Size[] sizes, DisplayMetrics screen) {
        // Qualche telefono dichiara uno schermo minuscolo: sotto il VGA non gli credo
        int longest = Math.max(640, Math.max(screen.widthPixels, screen.heightPixels));
        int shortest = Math.max(480, Math.min(screen.widthPixels, screen.heightPixels));
        int width = Math.min(1920, longest);
        int height = Math.min(1080, shortest);
        Size size = largest(sizes, width, height, PHOTO_PIXELS, FOUR_THIRDS);
        if (size == null) {
            size = largest(sizes, width, height, PHOTO_PIXELS, 0);
        }
        return size;
    }

    /** Della stessa forma dell'anteprima: nella foto c'è ciò che si vede sullo schermo. */
    private static Size photoSize(Size[] sizes, Size preview) {
        if (preview == null) {
            return null;
        }
        Size size = largest(sizes, Integer.MAX_VALUE, Integer.MAX_VALUE, PHOTO_PIXELS,
            shape(preview));
        if (size == null) {
            size = largest(sizes, Integer.MAX_VALUE, Integer.MAX_VALUE, PHOTO_PIXELS, 0);
        }
        return size;
    }

    /** La più grande entro i limiti e di quella forma; shape 0: di qualunque forma. */
    private static Size largest(Size[] sizes, int width, int height, long pixels, double shape) {
        Size best = null;
        if (sizes != null) {
            for (Size size : sizes) {
                boolean fits = size.getWidth() <= width && size.getHeight() <= height
                    && area(size) <= pixels && (shape == 0 || isShaped(size, shape));
                if (fits && (best == null || area(size) > area(best))) {
                    best = size;
                }
            }
        }
        return best;
    }

    private static long area(Size size) {
        return (long) size.getWidth() * size.getHeight();
    }

    private static double shape(Size size) {
        return size.getWidth() / (double) size.getHeight();
    }

    private static boolean isShaped(Size size, double shape) {
        return Math.abs(shape(size) / shape - 1) < 0.02;
    }

    // ---------------------------------------------------------------- esposizione e fuoco

    /** 30 fisse; altrimenti fino a 30 con il minimo più alto; altrimenti ciò che più somiglia. */
    static Range<Integer> rate(Range<Integer>[] rates) {
        Range<Integer> best = null;
        int bestCost = Integer.MAX_VALUE;
        if (rates != null) {
            for (Range<Integer> rate : rates) {
                int cost = Math.abs(rate.getUpper() - RATE) * 100
                    + rate.getUpper() - rate.getLower();
                if (cost < bestCost) {
                    best = rate;
                    bestCost = cost;
                }
            }
        }
        return best;
    }

    private static int darker(Range<Integer> allowed, Rational step) {
        if (allowed == null || step == null || step.doubleValue() <= 0) {
            return 0;
        }
        return allowed.clamp((int) Math.round(DARKER_STOPS / step.doubleValue()));
    }

    private static int focusMode(int[] modes) {
        if (modes != null) {
            for (int wanted : FOCUS_MODES) {
                for (int mode : modes) {
                    if (mode == wanted) {
                        return wanted;
                    }
                }
            }
        }
        return FIXED_FOCUS;
    }

    // ---------------------------------------------------------------- geometria

    private static double degrees(CameraCharacteristics facts, Rect array, Size image) {
        float[] focals = facts.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        SizeF sensor = facts.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
        Size pixels = facts.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
        if (focals == null || focals.length == 0 || sensor == null || pixels == null
                || array == null || image == null) {
            return USUAL_DEGREES;
        }
        // Le misure fisiche valgono per tutto il sensore, anche per i bordi che non si usano
        double width = sensor.getWidth() * (double) array.width() / pixels.getWidth();
        return degrees(focals[0], width, array.width() / (double) array.height(), shape(image));
    }

    /**
     * Gradi inquadrati nel senso della larghezza. Un'immagine più larga del sensore ne usa tutta
     * la larghezza; una più stretta la taglia ai lati. Un risultato assurdo vale come ignoto.
     */
    static double degrees(double focal, double width, double sensorShape, double imageShape) {
        double used = width * Math.min(1, imageShape / sensorShape);
        double degrees = 2 * Math.toDegrees(Math.atan(used / (2 * focal)));
        if (degrees >= 30 && degrees <= 120) {
            return degrees;
        }
        return USUAL_DEGREES;
    }

    /**
     * Di quanti gradi, in senso orario, va girata l'immagine del sensore perché sullo schermo sia
     * dritta. screenDegrees: quanto è girato lo schermo, da Display.getRotation().
     */
    static int turn(int orientation, int screenDegrees) {
        return (orientation - screenDegrees + 360) % 360;
    }

    int turn(int screenDegrees) {
        return turn(orientation, screenDegrees);
    }

    /** Lo stesso per una foto; phoneDegrees: come si tiene il telefono, in senso orario. */
    int photoTurn(int phoneDegrees) {
        return (orientation + (phoneDegrees + 45) / 90 * 90) % 360;
    }

    /** La parte centrale del sensore: usare solo quella ingrandisce. */
    Rect crop(float zoom) {
        int width = Math.round(array.width() / zoom);
        int height = Math.round(array.height() / zoom);
        int left = (array.width() - width) / 2;
        int top = (array.height() - height) / 2;
        return new Rect(left, top, left + width, top + height);
    }
}
