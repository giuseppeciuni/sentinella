// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.view;
public final class Display {
    public static final int DEFAULT_DISPLAY = 0;
    public int getRotation() { return 0; }
}
