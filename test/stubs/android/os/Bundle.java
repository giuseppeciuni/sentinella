// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.os;
public final class Bundle extends BaseBundle {
    public void putStringArrayList(String key, java.util.ArrayList<String> value) { }
    public java.util.ArrayList<String> getStringArrayList(String key) { return null; }
}
