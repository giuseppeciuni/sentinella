// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.system;
import java.io.FileDescriptor;
public final class StructPollfd {
    public FileDescriptor fd;
    public short events;
}
