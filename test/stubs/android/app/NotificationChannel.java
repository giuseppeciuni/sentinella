// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.app;
public final class NotificationChannel {
    public NotificationChannel(String id, CharSequence name, int importance) { }
    public void setDescription(String description) { }
    public void setSound(android.net.Uri sound, android.media.AudioAttributes audioAttributes) { }
}
