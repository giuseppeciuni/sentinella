// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.view.inputmethod;
import android.os.IBinder;
public final class InputMethodManager {
    public boolean hideSoftInputFromWindow(IBinder windowToken, int flags) { return false; }
}
