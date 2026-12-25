// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.media;

public final class AudioDeviceInfo {
    public static final int TYPE_BLUETOOTH_A2DP = 8;
    public int getType() { return 0; }
    public String getAddress() { return ""; }
}
