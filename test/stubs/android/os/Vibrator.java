// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.os;

public abstract class Vibrator {
    public boolean hasVibrator() { return false; }
    public void cancel() { }
    public void vibrate(VibrationEffect effect, android.media.AudioAttributes attributes) { }
}
