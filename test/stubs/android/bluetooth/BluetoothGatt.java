// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth;
import java.util.List;
import java.util.UUID;
public final class BluetoothGatt {
    public static final int GATT_SUCCESS = 0;
    public boolean discoverServices() { return false; }
    public List<BluetoothGattService> getServices() { return null; }
    public BluetoothGattService getService(UUID uuid) { return null; }
    public boolean setCharacteristicNotification(BluetoothGattCharacteristic characteristic, boolean enable) { return false; }
    public boolean writeCharacteristic(BluetoothGattCharacteristic characteristic) { return false; }
    public int writeCharacteristic(BluetoothGattCharacteristic characteristic, byte[] value, int writeType) { return 0; }
    public boolean writeDescriptor(BluetoothGattDescriptor descriptor) { return false; }
    public int writeDescriptor(BluetoothGattDescriptor descriptor, byte[] value) { return 0; }
    public void disconnect() { }
    public void close() { }
    public static final int GATT_INSUFFICIENT_AUTHENTICATION = 5;
    public static final int GATT_INSUFFICIENT_AUTHORIZATION = 8;
    public static final int GATT_INSUFFICIENT_ENCRYPTION = 15;
    public boolean readCharacteristic(BluetoothGattCharacteristic characteristic) { return false; }
    public boolean readDescriptor(BluetoothGattDescriptor descriptor) { return false; }
    public boolean requestMtu(int mtu) { return false; }
    public boolean connect() { return false; }
    public boolean requestConnectionPriority(int connectionPriority) { return false; }
    public static final int CONNECTION_PRIORITY_LOW_POWER = 2;
}
