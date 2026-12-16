// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.hardware.camera2;
public class CaptureResult extends CameraMetadata<CaptureResult.Key<?>> {
    public static final class Key<T> { }
    public static final Key<Integer> CONTROL_AF_STATE = null;
    public static final Key<Integer> FLASH_STATE = null;
    public static final Key<Float> LENS_FOCUS_DISTANCE = null;
    public <T> T get(Key<T> key) { return null; }
}
