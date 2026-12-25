// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.app;
import android.content.Context;
import android.content.Intent;
public final class PendingIntent {
    public static final int FLAG_UPDATE_CURRENT = 1 << 27;
    public static final int FLAG_IMMUTABLE = 1 << 26;
    public static PendingIntent getBroadcast(Context context, int requestCode, Intent intent, int flags) { return null; }
    public static PendingIntent getForegroundService(Context context, int requestCode, Intent intent, int flags) { return null; }
    public static PendingIntent getActivity(Context context, int requestCode, Intent intent, int flags) { return null; }
    public static PendingIntent getService(android.content.Context context, int requestCode, android.content.Intent intent, int flags) { return null; }
}
