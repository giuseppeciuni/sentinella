// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.location;
public class LocationManager {
    public static final String GPS_PROVIDER = "gps";
    public static final String NETWORK_PROVIDER = "network";
    public static final String FUSED_PROVIDER = "fused";
    public boolean isLocationEnabled() { return false; }
    public boolean isProviderEnabled(String provider) { return false; }
    public Location getLastKnownLocation(String provider) { return null; }
    public void getCurrentLocation(String provider, android.os.CancellationSignal signal,
        java.util.concurrent.Executor executor, java.util.function.Consumer<Location> consumer) { }
    @Deprecated
    public void requestSingleUpdate(String provider, LocationListener listener,
        android.os.Looper looper) { }
    public void removeUpdates(LocationListener listener) { }
}
