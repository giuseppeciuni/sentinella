// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.graphics;
import java.io.OutputStream;
public final class Bitmap {
    public enum CompressFormat { JPEG, PNG, WEBP, WEBP_LOSSY, WEBP_LOSSLESS }
    public enum Config { ALPHA_8, RGB_565, ARGB_4444, ARGB_8888, RGBA_F16, HARDWARE, RGBA_1010102 }
    public static Bitmap createBitmap(int width, int height, Config config) { return null; }
    public static Bitmap createBitmap(Bitmap source, int x, int y, int width, int height, Matrix m, boolean filter) { return null; }
    public final int getWidth() { return 0; }
    public final int getHeight() { return 0; }
    public boolean compress(CompressFormat format, int quality, OutputStream stream) { return false; }
    public void recycle() { }
    public void copyPixelsFromBuffer(java.nio.Buffer src) { }
    public Bitmap copy(Config config, boolean isMutable) { return null; }
    public void setPixels(int[] pixels, int offset, int stride, int x, int y, int width,
        int height) { }
}
