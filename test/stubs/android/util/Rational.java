// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.util;
public final class Rational extends Number {
    private static final long serialVersionUID = 1L;
    public double doubleValue() { return 0; }
    public float floatValue() { return 0; }
    public int intValue() { return 0; }
    public long longValue() { return 0; }
}
