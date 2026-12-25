// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.content;
import android.net.Uri;
import java.io.FileNotFoundException;
import java.io.OutputStream;
public abstract class ContentResolver {
    public final OutputStream openOutputStream(Uri uri, String mode) throws FileNotFoundException { return null; }
    public final java.io.InputStream openInputStream(Uri uri) throws FileNotFoundException { return null; }
    public final java.io.OutputStream openOutputStream(android.net.Uri uri) throws java.io.FileNotFoundException { return null; }
}
