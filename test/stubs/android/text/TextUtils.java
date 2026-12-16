// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.text;
public class TextUtils {
    public enum TruncateAt { START, MIDDLE, END, MARQUEE }
    public static CharSequence ellipsize(CharSequence text, TextPaint p, float avail, TruncateAt where) { return null; }
}
