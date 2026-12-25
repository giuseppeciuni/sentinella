// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth;
public final class BluetoothManager {
    public BluetoothAdapter getAdapter() { return null; }
    public java.util.List<BluetoothDevice> getConnectedDevices(int profile) { return null; }
    public BluetoothGattServer openGattServer(android.content.Context context, BluetoothGattServerCallback callback) { return null; }
}
