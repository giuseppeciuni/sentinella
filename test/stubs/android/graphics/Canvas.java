// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.graphics;
public class Canvas {
    public int save() { return 0; }
    public void restore() { }
    public final void rotate(float degrees, float px, float py) { }
    public void drawCircle(float cx, float cy, float radius, Paint paint) { }
    public void drawLine(float startX, float startY, float stopX, float stopY, Paint paint) { }
    public void drawPath(Path path, Paint paint) { }
    public void drawRect(float left, float top, float right, float bottom, Paint paint) { }
    public void drawRoundRect(float left, float top, float right, float bottom, float rx, float ry, Paint paint) { }
    public void drawText(String text, float x, float y, Paint paint) { }
    public void drawBitmap(Bitmap bitmap, Matrix matrix, Paint paint) { }
    public void drawBitmap(Bitmap bitmap, Rect src, Rect dst, Paint paint) { }
    public boolean clipPath(Path path) { return false; }
    public void drawColor(int color) { }
    public Canvas(Bitmap bitmap) { }
    public boolean clipRect(RectF rect) { return false; }
    public void drawRect(RectF rect, Paint paint) { }
    public void drawArc(android.graphics.RectF rectF, float number, float number2, boolean flag, android.graphics.Paint paint) { }
}
