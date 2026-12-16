// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.view;
import android.view.View;
public abstract class Window {
    public abstract View getDecorView();
    public abstract void setStatusBarColor(int color);
    public void addFlags(int flags) { }
    public void clearFlags(int flags) { }
    public abstract void setNavigationBarColor(int color);
}
