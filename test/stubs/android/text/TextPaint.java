// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.text;
import android.graphics.Paint;
public class TextPaint extends Paint {
    public TextPaint(int flags) { super(flags); }
}
