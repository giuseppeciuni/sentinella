// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.app;
import android.content.Intent;
import android.os.IBinder;
public abstract class Service extends android.content.ContextWrapper {
    public static final int START_STICKY = 1;
    public static final int START_NOT_STICKY = 2;
    public void onCreate() { }
    public int onStartCommand(Intent intent, int flags, int startId) { return 0; }
    public abstract IBinder onBind(Intent intent);
    public void onDestroy() { }
    public final void startForeground(int id, Notification notification) { }
    public final void stopSelf() { }
    public final void stopForeground(boolean removeNotification) { }
}
