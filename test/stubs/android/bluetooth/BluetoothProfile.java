// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth;
public interface BluetoothProfile {
    public static final int STATE_DISCONNECTED = 0;
    public static final int STATE_CONNECTED = 2;
}
