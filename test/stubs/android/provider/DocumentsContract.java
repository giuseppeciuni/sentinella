// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.provider;
import android.content.ContentResolver;
import android.net.Uri;
import java.io.FileNotFoundException;
public final class DocumentsContract {
    public static boolean deleteDocument(ContentResolver content, Uri documentUri) throws FileNotFoundException { return false; }
}
