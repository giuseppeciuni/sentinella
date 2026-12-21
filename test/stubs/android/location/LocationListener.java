// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.location;
public interface LocationListener {
    void onLocationChanged(Location location);
    void onStatusChanged(String provider, int status, android.os.Bundle extras);
    void onProviderEnabled(String provider);
    void onProviderDisabled(String provider);
}
