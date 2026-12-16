// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.hardware.camera2;
import android.graphics.Rect;
import android.util.Range;
import android.view.Surface;
public final class CaptureRequest extends CameraMetadata<CaptureRequest.Key<?>> {
    public static final class Key<T> { }
    public static final class Builder {
        public void addTarget(Surface outputTarget) { }
        public <T> void set(Key<T> key, T value) { }
        public CaptureRequest build() { return null; }
    }
    public static final Key<Integer> CONTROL_AE_EXPOSURE_COMPENSATION = null;
    public static final Key<Boolean> CONTROL_AE_LOCK = null;
    public static final Key<Integer> CONTROL_AE_MODE = null;
    public static final Key<Range<Integer>> CONTROL_AE_TARGET_FPS_RANGE = null;
    public static final Key<Integer> CONTROL_AF_MODE = null;
    public static final Key<Integer> CONTROL_AF_TRIGGER = null;
    public static final Key<Boolean> CONTROL_AWB_LOCK = null;
    public static final Key<Integer> CONTROL_VIDEO_STABILIZATION_MODE = null;
    public static final Key<Integer> FLASH_MODE = null;
    public static final Key<Integer> JPEG_ORIENTATION = null;
    public static final Key<Byte> JPEG_QUALITY = null;
    public static final Key<Rect> SCALER_CROP_REGION = null;
    public <T> T get(Key<T> key) { return null; }
}
