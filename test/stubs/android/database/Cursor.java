// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.database;
public interface Cursor {
    boolean moveToFirst();
    boolean moveToNext();
    String getString(int column);
    int getInt(int column);
    long getLong(int column);
    float getFloat(int column);
    double getDouble(int column);
    void close();
}
