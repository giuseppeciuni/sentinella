// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.os;
public class BaseBundle {
    public String getString(String key) { return null; }
    public void putString(String key, String value) { }
}
