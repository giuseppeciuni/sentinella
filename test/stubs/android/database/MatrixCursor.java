// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.database;
public class MatrixCursor implements Cursor {
    public MatrixCursor(String[] columnNames, int initialCapacity) { }
    public void addRow(Iterable<?> columnValues) { }
    public boolean moveToFirst() { return false; }
    public boolean moveToNext() { return false; }
    public String getString(int column) { return null; }
    public int getInt(int column) { return 0; }
    public long getLong(int column) { return 0L; }
    public float getFloat(int column) { return 0f; }
    public double getDouble(int column) { return 0; }
    public void close() { }
}
