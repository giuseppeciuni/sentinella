// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.webkit;
public class HttpAuthHandler extends android.os.Handler {
    public boolean useHttpAuthUsernamePassword() { return false; }
    public void cancel() { }
    public void proceed(String username, String password) { }
}
