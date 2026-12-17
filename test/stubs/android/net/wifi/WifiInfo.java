// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.net.wifi;
public class WifiInfo {
    public String getSSID() { return null; }
    public String getBSSID() { return null; }
    public int getRssi() { return 0; }
    public int getFrequency() { return 0; }
    public int getLinkSpeed() { return 0; }
    public int getTxLinkSpeedMbps() { return 0; }
    public int getRxLinkSpeedMbps() { return 0; }
    public int getMaxSupportedTxLinkSpeedMbps() { return 0; }
    public int getMaxSupportedRxLinkSpeedMbps() { return 0; }
    public int getWifiStandard() { return 0; }
    public int getCurrentSecurityType() { return 0; }
    public boolean getHiddenSSID() { return false; }
}
