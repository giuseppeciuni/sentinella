// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.util;
public class SparseArray<E> {
    public int size() { return 0; }
    public int keyAt(int index) { return 0; }
}
