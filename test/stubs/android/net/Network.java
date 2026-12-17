// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.net;
import java.io.IOException;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;
import java.net.URLConnection;
public class Network {
    public InetAddress getByName(String host) throws java.net.UnknownHostException { return null; }
    public void bindSocket(Socket socket) throws IOException { }
    public void bindSocket(DatagramSocket socket) throws IOException { }
    public URLConnection openConnection(URL url) throws IOException { return null; }
    public void bindSocket(java.io.FileDescriptor fileDescriptor) throws java.io.IOException { }
}
