// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.app;
public class NotificationManager {
    public static final int IMPORTANCE_HIGH = 4;
    public static final int IMPORTANCE_LOW = 2;
    public void createNotificationChannel(NotificationChannel channel) { }
    public void notify(int id, Notification notification) { }
    public void cancel(int id) { }
    public boolean areNotificationsEnabled() { return true; }
    public static final int IMPORTANCE_DEFAULT = 3;
    public static final int IMPORTANCE_MIN = 1;
}
