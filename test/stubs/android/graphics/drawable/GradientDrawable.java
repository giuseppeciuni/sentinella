// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.graphics.drawable;
public class GradientDrawable extends Drawable {
    public void setColor(int argb) { }
    public void setCornerRadius(float radius) { }
    public void setStroke(int width, int color) { }
    public static final int OVAL = 1;
    public void setShape(int shape) { }
}
