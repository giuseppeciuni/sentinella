// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.content;
import android.net.Uri;
public class ClipData {
    public static class Item {
        public Item(Uri uri) { }
    }
    public static ClipData newRawUri(CharSequence label, Uri uri) { return null; }
    public void addItem(Item item) { }
    public static ClipData newPlainText(CharSequence label, CharSequence text) { return null; }
    public ClipDescription getDescription() { return null; }
}
