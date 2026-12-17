// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth;
import java.io.IOException;
public final class BluetoothSocket implements java.io.Closeable {
    public void connect() throws IOException { }
    public java.io.InputStream getInputStream() throws IOException { return null; }
    public java.io.OutputStream getOutputStream() throws IOException { return null; }
    public void close() throws IOException { }
}
