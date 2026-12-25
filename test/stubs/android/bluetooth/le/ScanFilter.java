// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth.le;
import android.os.ParcelUuid;
public final class ScanFilter {
    public static final class Builder {
        public Builder setManufacturerData(int manufacturerId, byte[] data, byte[] mask) { return this; }
        public Builder setServiceData(ParcelUuid uuid, byte[] data) { return this; }
        public Builder setServiceUuid(ParcelUuid uuid) { return this; }
        public Builder setDeviceAddress(String deviceAddress) { return this; }
        public ScanFilter build() { return null; }
    }
}
