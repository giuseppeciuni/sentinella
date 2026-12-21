// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.graphics;
public final class Rect {
    public int left;
    public int top;
    public Rect() { }
    public Rect(int left, int top, int right, int bottom) { }
    public void set(int left, int top, int right, int bottom) { }
    public final int width() { return 0; }
    public final int height() { return 0; }
}
