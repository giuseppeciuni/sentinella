// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth.le;
import java.util.List;
public final class BluetoothLeScanner {
    public void startScan(List<ScanFilter> filters, ScanSettings settings, ScanCallback callback) { }
    public void stopScan(ScanCallback callback) { }
    public static final String EXTRA_LIST_SCAN_RESULT = "android.bluetooth.le.extra.LIST_SCAN_RESULT";
    public static final String EXTRA_ERROR_CODE = "android.bluetooth.le.extra.ERROR_CODE";
    public static final String EXTRA_CALLBACK_TYPE = "android.bluetooth.le.extra.CALLBACK_TYPE";
    public int startScan(List<ScanFilter> filters, ScanSettings settings, android.app.PendingIntent callbackIntent) { return 0; }
    public void stopScan(android.app.PendingIntent callbackIntent) { }
}
