// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.view;
import android.content.Context;
public class ViewConfiguration {
    public static ViewConfiguration get(Context context) { return null; }
    public int getScaledTouchSlop() { return 0; }
}
