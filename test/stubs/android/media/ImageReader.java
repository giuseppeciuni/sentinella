// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.media;
import android.os.Handler;
import android.view.Surface;
public class ImageReader {
    public interface OnImageAvailableListener { void onImageAvailable(ImageReader reader); }
    public static ImageReader newInstance(int width, int height, int format, int maxImages) { return null; }
    public Surface getSurface() { return null; }
    public Image acquireLatestImage() { return null; }
    public Image acquireNextImage() { return null; }
    public void setOnImageAvailableListener(OnImageAvailableListener listener, Handler handler) { }
    public void close() { }
}
