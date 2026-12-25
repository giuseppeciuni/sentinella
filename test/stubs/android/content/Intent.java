// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.content;
public class Intent {
    public static final int FLAG_ACTIVITY_NEW_TASK = 0x10000000;
    public static final int FLAG_ACTIVITY_SINGLE_TOP = 0x20000000;
    public static final int FLAG_ACTIVITY_CLEAR_TOP = 0x04000000;
    public static final int FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY = 0x00100000;
    public int getFlags() { return 0; }
    public Intent() { }
    public Intent(String action) { }
    public Intent(Context packageContext, Class<?> cls) { }
    public Intent setFlags(int flags) { return this; }
    public Intent setData(android.net.Uri data) { return this; }
    public Intent putExtra(String name, String value) { return this; }
    public String getStringExtra(String name) { return null; }
    public Intent putExtra(String name, int value) { return this; }
    public int getIntExtra(String name, int defaultValue) { return 0; }
    public Intent putExtra(String name, long value) { return this; }
    public long getLongExtra(String name, long defaultValue) { return defaultValue; }
    public short getShortExtra(String name, short defaultValue) { return defaultValue; }
    public static final String ACTION_VIEW = "android.intent.action.VIEW";
    public Intent(String action, android.net.Uri uri) { }
    public Intent addFlags(int flags) { return this; }
    public java.util.ArrayList<String> getStringArrayListExtra(String name) { return null; }
    public static final String ACTION_SEND = "android.intent.action.SEND";
    public static final String EXTRA_STREAM = "android.intent.extra.STREAM";
    public static final String ACTION_SEND_MULTIPLE = "android.intent.action.SEND_MULTIPLE";
    public Intent setType(String type) { return this; }
    public static final String EXTRA_SUBJECT = "android.intent.extra.SUBJECT";
    public static final int FLAG_GRANT_READ_URI_PERMISSION = 1;
    public static Intent createChooser(Intent target, CharSequence title) { return null; }
    public static final String ACTION_CREATE_DOCUMENT = "android.intent.action.CREATE_DOCUMENT";
    public static final String ACTION_OPEN_DOCUMENT = "android.intent.action.OPEN_DOCUMENT";
    public static final String CATEGORY_OPENABLE = "android.intent.category.OPENABLE";
    public static final String EXTRA_TITLE = "android.intent.extra.TITLE";
    public android.net.Uri getData() { return null; }
    public Intent putExtra(String name, boolean value) { return this; }
    public Intent putExtra(String name, android.os.Parcelable value) { return this; }
    public Intent setAction(String action) { return this; }
    public Intent putParcelableArrayListExtra(String name, java.util.ArrayList<? extends android.os.Parcelable> value) { return this; }
    public void setClipData(ClipData clip) { }
    public Intent addCategory(String category) { return this; }
    public boolean getBooleanExtra(String name, boolean defaultValue) { return defaultValue; }
    public Intent putStringArrayListExtra(String name, java.util.ArrayList<String> value) { return this; }
    public String getAction() { return null; }
    @Deprecated
    public <T extends android.os.Parcelable> T getParcelableExtra(String name) { return null; }
    public <T> T getParcelableExtra(String name, Class<T> clazz) { return null; }
    public <T extends android.os.Parcelable> java.util.ArrayList<T> getParcelableArrayListExtra(String name) { return null; }
    public <T> java.util.ArrayList<T> getParcelableArrayListExtra(String name, Class<? extends T> clazz) { return null; }
}
