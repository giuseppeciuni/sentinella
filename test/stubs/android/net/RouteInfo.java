// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.net;
public final class RouteInfo {
    public boolean isDefaultRoute() { return false; }
    public java.net.InetAddress getGateway() { return null; }
}
