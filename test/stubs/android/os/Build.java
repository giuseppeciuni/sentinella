// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.os;
public class Build {
    public static class VERSION {
        public static final int SDK_INT = Integer.parseInt("35");
        public static final String RELEASE = null;
    }
    public static final String MODEL = null;
    public static class VERSION_CODES {
        public static final int R = 30;
    }
    public static final String MANUFACTURER = null;
}
