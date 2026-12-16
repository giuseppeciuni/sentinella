// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.os;
public final class SystemClock {
    public static long elapsedRealtime() { return 0; }
    public static void sleep(long ms) { }
    public static long uptimeMillis() { return 0; }
}
