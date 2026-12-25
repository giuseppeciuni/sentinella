// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.app;
public class AlarmManager {
    public static final int ELAPSED_REALTIME_WAKEUP = 2;
    public static final int RTC_WAKEUP = 0;
    public void setExactAndAllowWhileIdle(int type, long triggerAtMillis, PendingIntent operation) { }
    public void setAndAllowWhileIdle(int type, long triggerAtMillis, PendingIntent operation) { }
    public void cancel(PendingIntent operation) { }
}
