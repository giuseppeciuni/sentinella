// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.content.res;
import java.io.IOException;
import java.io.InputStream;
public final class AssetManager {
    public InputStream open(String fileName) throws IOException { return null; }
}
