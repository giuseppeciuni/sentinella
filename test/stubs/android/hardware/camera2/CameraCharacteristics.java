// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.hardware.camera2;
import android.graphics.Rect;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.util.Range;
import android.util.Rational;
import android.util.Size;
import android.util.SizeF;
public final class CameraCharacteristics extends CameraMetadata<CameraCharacteristics.Key<?>> {
    public static final class Key<T> { }
    public static final Key<Range<Integer>[]> CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES = null;
    public static final Key<Range<Integer>> CONTROL_AE_COMPENSATION_RANGE = null;
    public static final Key<Rational> CONTROL_AE_COMPENSATION_STEP = null;
    public static final Key<int[]> CONTROL_AF_AVAILABLE_MODES = null;
    public static final Key<Boolean> CONTROL_AE_LOCK_AVAILABLE = null;
    public static final Key<Boolean> CONTROL_AWB_LOCK_AVAILABLE = null;
    public static final Key<Boolean> FLASH_INFO_AVAILABLE = null;
    public static final Key<float[]> LENS_INFO_AVAILABLE_FOCAL_LENGTHS = null;
    public static final Key<Float> LENS_INFO_MINIMUM_FOCUS_DISTANCE = null;
    public static final Key<Integer> LENS_INFO_FOCUS_DISTANCE_CALIBRATION = null;
    public static final Key<Integer> LENS_FACING = null;
    public static final Key<Float> SCALER_AVAILABLE_MAX_DIGITAL_ZOOM = null;
    public static final Key<StreamConfigurationMap> SCALER_STREAM_CONFIGURATION_MAP = null;
    public static final Key<Rect> SENSOR_INFO_ACTIVE_ARRAY_SIZE = null;
    public static final Key<SizeF> SENSOR_INFO_PHYSICAL_SIZE = null;
    public static final Key<Size> SENSOR_INFO_PIXEL_ARRAY_SIZE = null;
    public static final Key<Integer> SENSOR_ORIENTATION = null;
    public <T> T get(Key<T> key) { return null; }
}
