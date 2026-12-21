// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.content;
public final class ContentValues {
    public void put(String key, String value) { }
    public void put(String key, Integer value) { }
    public void put(String key, Long value) { }
    public void put(String key, Float value) { }
    public void put(String key, Double value) { }
}
