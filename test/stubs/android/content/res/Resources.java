// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.content.res;
public class Resources {
    public static Resources getSystem() { return null; }
    public android.util.DisplayMetrics getDisplayMetrics() { return null; }
    public Configuration getConfiguration() { return null; }
}
