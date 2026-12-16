// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.content;
import java.util.Set;
public interface SharedPreferences {
    boolean getBoolean(String key, boolean defValue);
    String getString(String key, String defValue);
    long getLong(String key, long defValue);
    Set<String> getStringSet(String key, Set<String> defValues);
    Editor edit();
    interface Editor {
        Editor putBoolean(String key, boolean value);
        Editor putString(String key, String value);
        Editor putLong(String key, long value);
        Editor putStringSet(String key, Set<String> values);
        Editor remove(String key);
        void apply();
    }
}
