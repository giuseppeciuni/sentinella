// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.os;
public class Handler {
    public Handler() { }
    public Handler(Looper looper) { }
    public final boolean post(Runnable r) { return true; }
    public final boolean postDelayed(Runnable r, long delayMillis) { return true; }
    public final void removeCallbacks(Runnable r) { }
    public final void removeCallbacksAndMessages(Object token) { }
    public final Looper getLooper() { return null; }
}
