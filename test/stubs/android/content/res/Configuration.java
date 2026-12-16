// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.content.res;
import java.util.Locale;
public final class Configuration {
    public int screenWidthDp;
    public float fontScale;
    public static final int ORIENTATION_LANDSCAPE = 2;
    public int orientation;
    public Configuration() { }
    public Configuration(Configuration other) { }
    public void setLocale(Locale locale) { }
    public android.os.LocaleList getLocales() { return null; }
}
