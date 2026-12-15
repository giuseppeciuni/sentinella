// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.net;
public class LinkAddress {
    public java.net.InetAddress getAddress() { return null; }
    public int getPrefixLength() { return 0; }
}
