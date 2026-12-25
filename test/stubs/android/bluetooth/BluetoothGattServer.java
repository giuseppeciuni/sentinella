// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth;
public final class BluetoothGattServer {
    public boolean addService(BluetoothGattService service) { return false; }
    public boolean sendResponse(BluetoothDevice device, int requestId, int status, int offset, byte[] value) { return false; }
    public void close() { }
}
