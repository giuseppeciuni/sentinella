// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.net.wifi;
public final class ScanResult {
    public String SSID;
    public String BSSID;
    public String capabilities;
    public int level;
    public int frequency;
    public long timestamp;
    public int centerFreq0;
    public int channelWidth;
    public int centerFreq1;
    public CharSequence operatorFriendlyName;
    public CharSequence venueName;
    public boolean is80211mcResponder() { return false; }
    public boolean isPasspointNetwork() { return false; }
    public int getWifiStandard() { return 0; }
    public java.util.List<InformationElement> getInformationElements() { return null; }
    public android.net.MacAddress getApMldMacAddress() { return null; }
    public int getApMloLinkId() { return 0; }
    public java.util.List<MloLink> getAffiliatedMloLinks() { return null; }
    public static class InformationElement {
        public int getId() { return 0; }
        public int getIdExt() { return 0; }
        public java.nio.ByteBuffer getBytes() { return null; }
    }
}
