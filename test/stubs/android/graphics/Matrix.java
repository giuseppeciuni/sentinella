// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.graphics;
public class Matrix {
    public void setScale(float sx, float sy) { }
    public boolean postRotate(float degrees) { return false; }
    public boolean setPolyToPoly(float[] src, int srcIndex, float[] dst, int dstIndex, int pointCount) { return false; }
    public void set(Matrix src) { }
    public boolean postScale(float sx, float sy, float px, float py) { return false; }
    public boolean postTranslate(float dx, float dy) { return false; }
    public Matrix(Matrix src) { }
    public Matrix() { }
}
