// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.content;
public abstract class Context {
    public static final int MODE_PRIVATE = 0;
    public static final String VIBRATOR_SERVICE = "vibrator";
    public static final String NOTIFICATION_SERVICE = "notification";
    public static final String CONNECTIVITY_SERVICE = "connectivity";
    public static final String WIFI_SERVICE = "wifi";
    public static final String BLUETOOTH_SERVICE = "bluetooth";
    public static final String LOCATION_SERVICE = "location";
    public static final String POWER_SERVICE = "power";
    public static final String SENSOR_SERVICE = "sensor";
    public static final String ALARM_SERVICE = "alarm";
    public static final String SHORTCUT_SERVICE = "shortcut";
    public static final String ACCESSIBILITY_SERVICE = "accessibility";
    public static final String AUDIO_SERVICE = "audio";
    public static final String INPUT_METHOD_SERVICE = "input_method";
    public abstract Context getApplicationContext();
    public abstract Object getSystemService(String name);
    public abstract SharedPreferences getSharedPreferences(String name, int mode);
    public abstract int checkSelfPermission(String permission);
    public abstract ComponentName startForegroundService(Intent service);
    public abstract ComponentName startService(Intent service);
    public abstract boolean stopService(Intent service);
    public abstract void startActivity(Intent intent);
    public abstract String getPackageName();
    public abstract android.content.pm.PackageManager getPackageManager();
    public String getString(int resId) { return ""; }
    public String getString(int resId, Object... formatArgs) { return ""; }
    public abstract android.content.res.Resources getResources();
    public Context createConfigurationContext(android.content.res.Configuration config) { return this; }
    public abstract android.content.res.AssetManager getAssets();
    public abstract java.io.File getFilesDir();
    public final android.graphics.drawable.Drawable getDrawable(int id) { return null; }
    public abstract java.io.File getCacheDir();
    public abstract ContentResolver getContentResolver();
    public static final String CAMERA_SERVICE = "camera";
    public static final String DISPLAY_SERVICE = "display";
    public final CharSequence getText(int resId) { return null; }
    public static final String CLIPBOARD_SERVICE = "clipboard";
    public Intent registerReceiver(BroadcastReceiver receiver, IntentFilter filter) { return null; }
    public void unregisterReceiver(BroadcastReceiver receiver) { }
}
