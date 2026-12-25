// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth;
public interface BluetoothProfile {
    public static final int STATE_DISCONNECTED = 0;
    public static final int STATE_CONNECTED = 2;
    public static final int HEADSET = 1;
    public static final int A2DP = 2;
    public static final int GATT = 7;
    public static final int HID_DEVICE = 19;
    public static final int STATE_CONNECTING = 1;
    java.util.List<BluetoothDevice> getConnectedDevices();
    public interface ServiceListener {
        void onServiceConnected(int profile, BluetoothProfile proxy);
        void onServiceDisconnected(int profile);
    }
}
