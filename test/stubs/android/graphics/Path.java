// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.graphics;
public class Path {
    public void reset() { }
    public void moveTo(float x, float y) { }
    public void lineTo(float x, float y) { }
    public void quadTo(float x1, float y1, float x2, float y2) { }
    public void arcTo(RectF oval, float startAngle, float sweepAngle, boolean forceMoveTo) { }
    public void arcTo(RectF oval, float startAngle, float sweepAngle) { }
    public void close() { }
    public void addCircle(float x, float y, float radius, Direction dir) { }
    public enum Direction { CW, CCW }
}
