// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.graphics;
public class RectF {
    public void set(float left, float top, float right, float bottom) { }
    public RectF(float left, float top, float right, float bottom) { }
    public final float centerX() { return 0; }
    public final float centerY() { return 0; }
    public RectF() { }
    public float left;
    public float right;
    public static boolean intersects(android.graphics.RectF rectF, android.graphics.RectF rectF2) { return false; }
}
