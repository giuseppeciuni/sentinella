// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.location;
public class Location {
    public boolean hasAccuracy() { return false; }
    public float getAccuracy() { return 0f; }
    public double getLatitude() { return 0; }
    public double getLongitude() { return 0; }
    public long getTime() { return 0L; }
    public String getProvider() { return null; }
}
