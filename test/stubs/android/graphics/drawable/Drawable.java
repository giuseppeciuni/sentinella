// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.graphics.drawable;
import android.graphics.Canvas;
public abstract class Drawable {
    public void setBounds(int left, int top, int right, int bottom) { }
    public void setAlpha(int alpha) { }
    public void draw(Canvas canvas) { }
    public void setTint(int tintColor) { }
    public Drawable mutate() { return this; }
}
