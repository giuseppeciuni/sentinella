// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.hardware.camera2.params;
import android.util.Size;
public final class StreamConfigurationMap {
    public <T> Size[] getOutputSizes(Class<T> klass) { return null; }
    public Size[] getOutputSizes(int format) { return null; }
    public long getOutputMinFrameDuration(int format, Size size) { return 0; }
}
