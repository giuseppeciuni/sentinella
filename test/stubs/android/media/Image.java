// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.media;
import java.nio.ByteBuffer;
public abstract class Image {
    public abstract static class Plane {
        public abstract int getRowStride();
        public abstract ByteBuffer getBuffer();
    }
    public abstract long getTimestamp();
    public abstract Plane[] getPlanes();
    public abstract void close();
}
