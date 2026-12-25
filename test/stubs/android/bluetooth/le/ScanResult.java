// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth.le;
public final class ScanResult implements android.os.Parcelable {
    public android.bluetooth.BluetoothDevice getDevice() { return null; }
    public ScanRecord getScanRecord() { return null; }
    public int getRssi() { return 0; }
    public long getTimestampNanos() { return 0; }
    public static final int DATA_TRUNCATED = 2;
    public static final int SID_NOT_PRESENT = 255;
    public static final int TX_POWER_NOT_PRESENT = 127;
    public boolean isLegacy() { return false; }
    public boolean isConnectable() { return false; }
    public int getPrimaryPhy() { return 0; }
    public int getSecondaryPhy() { return 0; }
    public int getAdvertisingSid() { return 0; }
    public int getTxPower() { return 0; }
    public int getPeriodicAdvertisingInterval() { return 0; }
    public int getDataStatus() { return 0; }
}
