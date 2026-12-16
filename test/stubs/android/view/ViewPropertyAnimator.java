// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.view;
public class ViewPropertyAnimator {
    public ViewPropertyAnimator translationX(float value) { return this; }
    public ViewPropertyAnimator alpha(float value) { return this; }
    public ViewPropertyAnimator setDuration(long duration) { return this; }
    public ViewPropertyAnimator withEndAction(Runnable runnable) { return this; }
    public void start() { }
}
