// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.database;
public class MatrixCursor implements Cursor {
    public MatrixCursor(String[] columnNames, int initialCapacity) { }
    public void addRow(Iterable<?> columnValues) { }
}
