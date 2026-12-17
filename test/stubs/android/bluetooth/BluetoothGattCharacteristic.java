// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth;
import java.util.UUID;
public class BluetoothGattCharacteristic {
    public static final int PROPERTY_INDICATE = 32;
    public static final int WRITE_TYPE_DEFAULT = 2;
    public UUID getUuid() { return null; }
    public int getProperties() { return 0; }
    public void setWriteType(int writeType) { }
    public BluetoothGattDescriptor getDescriptor(UUID uuid) { return null; }
    public byte[] getValue() { return null; }
    public boolean setValue(byte[] value) { return false; }
    public static final int PROPERTY_READ = 2;
    public static final int WRITE_TYPE_NO_RESPONSE = 1;
    public BluetoothGattService getService() { return null; }
}
