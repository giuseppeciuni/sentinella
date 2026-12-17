// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.system;
import java.io.FileDescriptor;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketException;
public final class Os {
    public static int sendto(FileDescriptor fileDescriptor, byte[] data, int value, int value2, int value3, InetAddress inetAddress, int value4) throws ErrnoException, SocketException { return 0; }
    public static int poll(StructPollfd[] structPollfd, int value) throws ErrnoException { return 0; }
    public static int recvfrom(FileDescriptor fileDescriptor, byte[] data, int value, int value2, int value3, InetSocketAddress inetSocketAddress) throws ErrnoException, SocketException { return 0; }
    public static void close(FileDescriptor fileDescriptor) throws ErrnoException { }
    public static FileDescriptor socket(int value, int value2, int value3) throws ErrnoException { return null; }
}
