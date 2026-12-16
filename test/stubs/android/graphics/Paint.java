// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.graphics;
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1;
    public static final int FILTER_BITMAP_FLAG = 2;
    public enum Style { FILL, STROKE, FILL_AND_STROKE }
    public enum Join { MITER, ROUND, BEVEL }
    public enum Align { LEFT, CENTER, RIGHT }
    public Paint(int flags) { }
    public void setColor(int color) { }
    public void setAlpha(int a) { }
    public void setStyle(Style style) { }
    public void setStrokeWidth(float width) { }
    public void setStrokeJoin(Join join) { }
    public PathEffect setPathEffect(PathEffect effect) { return null; }
    public Typeface setTypeface(Typeface typeface) { return null; }
    public void setTextSize(float textSize) { }
    public void setTextAlign(Align align) { }
    public float measureText(String text) { return 0; }
    public ColorFilter setColorFilter(ColorFilter filter) { return filter; }
    public float getTextSize() { return 0; }
    public android.graphics.Shader setShader(android.graphics.Shader shader) { return null; }
}
