// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.util;
public final class Range<T extends Comparable<? super T>> {
    public T getLower() { return null; }
    public T getUpper() { return null; }
    public T clamp(T value) { return value; }
}
