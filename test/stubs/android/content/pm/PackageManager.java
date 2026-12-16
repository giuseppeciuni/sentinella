// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.content.pm;
public abstract class PackageManager {
    public static final int PERMISSION_GRANTED = 0;
    public static class NameNotFoundException extends Exception {
        private static final long serialVersionUID = 1L;
    }
    public abstract PackageInfo getPackageInfo(String packageName, int flags)
        throws NameNotFoundException;
}
