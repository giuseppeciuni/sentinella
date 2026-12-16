// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth.le;
public final class ScanResult {
    public android.bluetooth.BluetoothDevice getDevice() { return null; }
    public ScanRecord getScanRecord() { return null; }
    public int getRssi() { return 0; }
    public long getTimestampNanos() { return 0; }
}
