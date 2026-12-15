// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.net;
public class ConnectivityManager {
    public static class NetworkCallback {
        public void onAvailable(Network network) { }
        public void onLost(Network network) { }
        public void onLinkPropertiesChanged(Network network, LinkProperties linkProperties) { }
    }
    public Network[] getAllNetworks() { return null; }
    public NetworkCapabilities getNetworkCapabilities(Network network) { return null; }
    public LinkProperties getLinkProperties(Network network) { return null; }
    public boolean bindProcessToNetwork(Network network) { return false; }
    public void registerNetworkCallback(NetworkRequest request, NetworkCallback callback) { }
    public void unregisterNetworkCallback(NetworkCallback callback) { }
}
