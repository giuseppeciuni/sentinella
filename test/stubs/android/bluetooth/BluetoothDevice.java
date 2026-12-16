// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth;
public final class BluetoothDevice {
    public String getAddress() { return null; }
    public static final int TRANSPORT_LE = 2;
    public BluetoothGatt connectGatt(android.content.Context context, boolean autoConnect, BluetoothGattCallback callback, int transport) { return null; }
}
