// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.net.wifi;
public final class MloLink {
    public android.net.MacAddress getApMacAddress() { return null; }
    public int getBand() { return 0; }
    public int getChannel() { return 0; }
    public int getLinkId() { return 0; }
}
