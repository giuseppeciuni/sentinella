// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.view;
import android.content.Context;
public abstract class OrientationEventListener {
    public static final int ORIENTATION_UNKNOWN = -1;
    public OrientationEventListener(Context context) { }
    public void enable() { }
    public void disable() { }
    public abstract void onOrientationChanged(int orientation);
}
