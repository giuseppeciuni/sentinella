// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.hardware.display;
import android.view.Display;
public final class DisplayManager {
    public Display getDisplay(int displayId) { return null; }
}
