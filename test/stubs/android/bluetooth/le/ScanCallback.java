// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth.le;
import java.util.List;
public abstract class ScanCallback {
    public void onScanResult(int callbackType, ScanResult result) { }
    public void onBatchScanResults(List<ScanResult> results) { }
    public void onScanFailed(int errorCode) { }
}
