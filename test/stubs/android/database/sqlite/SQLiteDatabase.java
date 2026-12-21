// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.database.sqlite;
import android.content.ContentValues;
import android.database.Cursor;
public final class SQLiteDatabase {
    public boolean isReadOnly() { return false; }
    public void execSQL(String sql) { }
    public void execSQL(String sql, Object[] args) { }
    public Cursor rawQuery(String sql, String[] args) { return null; }
    public long insert(String table, String nullColumnHack, ContentValues values) { return 0L; }
    public int update(String table, ContentValues values, String where, String[] args) {
        return 0;
    }
    public int delete(String table, String where, String[] args) { return 0; }
    public void beginTransaction() { }
    public void setTransactionSuccessful() { }
    public void endTransaction() { }
    public interface CursorFactory { }
}
