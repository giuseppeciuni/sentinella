// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.os;
import java.io.File;
import java.io.FileNotFoundException;
public class ParcelFileDescriptor {
    public static final int MODE_READ_ONLY = 268435456;
    public static ParcelFileDescriptor open(File file, int mode) throws FileNotFoundException { return null; }
}
