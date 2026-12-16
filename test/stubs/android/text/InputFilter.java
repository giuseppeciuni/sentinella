// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.text;
public interface InputFilter {
    class LengthFilter implements InputFilter {
        public LengthFilter(int max) { }
    }
}
