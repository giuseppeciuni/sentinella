// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.graphics;
import java.io.OutputStream;
public class YuvImage {
    public YuvImage(byte[] yuv, int format, int width, int height, int[] strides) { }
    public boolean compressToJpeg(Rect rectangle, int quality, OutputStream stream) { return false; }
}
