// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.content;
public class ContextWrapper extends Context {
    public Context getApplicationContext() { return null; }
    public Object getSystemService(String name) { return null; }
    public SharedPreferences getSharedPreferences(String name, int mode) { return null; }
    public int checkSelfPermission(String permission) { return 0; }
    public ComponentName startForegroundService(Intent service) { return null; }
    public ComponentName startService(Intent service) { return null; }
    public boolean stopService(Intent service) { return false; }
    public void startActivity(Intent intent) { }
    public String getPackageName() { return null; }
    public android.content.res.Resources getResources() { return null; }
}
