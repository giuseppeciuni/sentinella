// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth;
public final class BluetoothClass implements android.os.Parcelable {
    public int getDeviceClass() { return 0; }
}
