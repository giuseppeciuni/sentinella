// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth.le;
import java.util.List;
public final class BluetoothLeScanner {
    public void startScan(List<ScanFilter> filters, ScanSettings settings, ScanCallback callback) { }
    public void stopScan(ScanCallback callback) { }
}
