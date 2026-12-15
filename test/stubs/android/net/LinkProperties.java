// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.net;
import java.util.List;
public final class LinkProperties {
    public List<LinkAddress> getLinkAddresses() { return null; }
    public List<RouteInfo> getRoutes() { return null; }
}
