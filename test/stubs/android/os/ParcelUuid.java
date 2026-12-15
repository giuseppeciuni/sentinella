// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.os;
import java.util.UUID;
public final class ParcelUuid {
    public ParcelUuid(UUID uuid) { }
    public UUID getUuid() { return null; }
}
