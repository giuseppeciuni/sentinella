// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.util;
public class TypedValue {
    public static final int COMPLEX_UNIT_DIP = 1;
    public static final int COMPLEX_UNIT_SP = 2;
    public static float applyDimension(int unit, float value, DisplayMetrics metrics) { return 0; }
}
