// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.net.wifi;
import java.util.List;
public class WifiManager {
    public WifiInfo getConnectionInfo() { return null; }
    public boolean startScan() { return false; }
    public List<ScanResult> getScanResults() { return null; }
    public boolean isScanThrottleEnabled() { return false; }
}
