// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth;
public final class BluetoothHidDevice implements BluetoothProfile {
    public static final byte SUBCLASS1_COMBO = (byte) 0xC0;
    public static final byte REPORT_TYPE_INPUT = 1;
    public static final byte ERROR_RSP_UNSUPPORTED_REQ = 3;
    public java.util.List<BluetoothDevice> getConnectedDevices() { return null; }
    public boolean registerApp(BluetoothHidDeviceAppSdpSettings sdp,
            BluetoothHidDeviceAppQosSettings inQos, BluetoothHidDeviceAppQosSettings outQos,
            java.util.concurrent.Executor executor, Callback callback) { return false; }
    public boolean unregisterApp() { return false; }
    public boolean sendReport(BluetoothDevice device, int id, byte[] data) { return false; }
    public boolean replyReport(BluetoothDevice device, byte type, byte id, byte[] data) { return false; }
    public boolean reportError(BluetoothDevice device, byte error) { return false; }
    public boolean connect(BluetoothDevice device) { return false; }
    public boolean disconnect(BluetoothDevice device) { return false; }
    public abstract static class Callback {
        public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean registered) { }
        public void onConnectionStateChanged(BluetoothDevice device, int state) { }
        public void onGetReport(BluetoothDevice device, byte type, byte id, int bufferSize) { }
        public void onSetReport(BluetoothDevice device, byte type, byte id, byte[] data) { }
        public void onVirtualCableUnplug(BluetoothDevice device) { }
    }
}
