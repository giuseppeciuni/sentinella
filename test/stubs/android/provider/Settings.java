// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.provider;
public final class Settings {
    public static final String ACTION_APPLICATION_DETAILS_SETTINGS = "a";
    public static final String ACTION_LOCATION_SOURCE_SETTINGS = "b";
    public static final String ACTION_BLUETOOTH_SETTINGS = "c";
    public static final String ACTION_WIFI_SETTINGS = "d";
    public static final String ACTION_APP_NOTIFICATION_SETTINGS = "e";
    public static final String EXTRA_APP_PACKAGE = "f";
    public static final String ACTION_PRIVACY_SETTINGS = "android.settings.PRIVACY_SETTINGS";
    public static final String ACTION_NFC_SETTINGS = "android.settings.NFC_SETTINGS";
}
