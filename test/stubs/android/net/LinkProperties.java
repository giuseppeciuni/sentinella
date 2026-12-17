// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.net;
import java.util.List;
public final class LinkProperties {
    public List<LinkAddress> getLinkAddresses() { return null; }
    public List<RouteInfo> getRoutes() { return null; }
    public String getInterfaceName() { return null; }
    public List<java.net.InetAddress> getDnsServers() { return null; }
    public String getDomains() { return null; }
    public int getMtu() { return 0; }
    public java.net.Inet4Address getDhcpServerAddress() { return null; }
    public String getPrivateDnsServerName() { return null; }
    public boolean isPrivateDnsActive() { return false; }
}
