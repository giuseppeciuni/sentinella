// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.content;
public class Intent {
    public static final int FLAG_ACTIVITY_NEW_TASK = 0x10000000;
    public static final int FLAG_ACTIVITY_SINGLE_TOP = 0x20000000;
    public static final int FLAG_ACTIVITY_CLEAR_TOP = 0x04000000;
    public Intent() { }
    public Intent(String action) { }
    public Intent(Context packageContext, Class<?> cls) { }
    public Intent setFlags(int flags) { return this; }
    public Intent setData(android.net.Uri data) { return this; }
    public Intent putExtra(String name, String value) { return this; }
    public String getStringExtra(String name) { return null; }
    public Intent putExtra(String name, int value) { return this; }
    public int getIntExtra(String name, int defaultValue) { return 0; }
    public static final String ACTION_VIEW = "android.intent.action.VIEW";
    public Intent(String action, android.net.Uri uri) { }
    public Intent addFlags(int flags) { return this; }
}
