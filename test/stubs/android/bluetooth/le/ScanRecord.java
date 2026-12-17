// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth.le;
import android.os.ParcelUuid;
import java.util.List;
import java.util.Map;
public final class ScanRecord {
    public android.util.SparseArray<byte[]> getManufacturerSpecificData() { return null; }
    public byte[] getManufacturerSpecificData(int manufacturerId) { return null; }
    public Map<ParcelUuid, byte[]> getServiceData() { return null; }
    public List<ParcelUuid> getServiceUuids() { return null; }
    public String getDeviceName() { return null; }
    public byte[] getBytes() { return null; }
}
