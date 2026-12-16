// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.net;
public abstract class Uri {
    public static Uri fromParts(String scheme, String ssp, String fragment) { return null; }
    public static Uri parse(String uriString) { return null; }
    public static String encode(String s) { return s; }
    public static String encode(String s, String allow) { return s; }
    public abstract String getScheme();
    public abstract String getHost();
}
