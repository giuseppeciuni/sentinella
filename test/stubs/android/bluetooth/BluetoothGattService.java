// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth;
import java.util.UUID;
public class BluetoothGattService {
    public UUID getUuid() { return null; }
    public BluetoothGattCharacteristic getCharacteristic(UUID uuid) { return null; }
    public java.util.List<BluetoothGattCharacteristic> getCharacteristics() { return null; }
}
