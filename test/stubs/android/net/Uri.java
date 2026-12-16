// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.net;
import java.util.List;
public abstract class Uri implements android.os.Parcelable {
    public static final class Builder {
        public Builder scheme(String scheme) { return this; }
        public Builder authority(String authority) { return this; }
        public Builder appendPath(String newSegment) { return this; }
        public Uri build() { return null; }
    }
    public static Uri fromParts(String scheme, String ssp, String fragment) { return null; }
    public static Uri parse(String uriString) { return null; }
    public static String encode(String s) { return s; }
    public static String encode(String s, String allow) { return s; }
    public abstract String getScheme();
    public abstract String getHost();
    public abstract List<String> getPathSegments();
    public abstract String getLastPathSegment();
}
