// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.bluetooth.le;
public final class ScanSettings {
    public static final int SCAN_MODE_LOW_POWER = 0;
    public static final int SCAN_MODE_BALANCED = 1;
    public static final int SCAN_MODE_LOW_LATENCY = 2;
    public static final int CALLBACK_TYPE_ALL_MATCHES = 1;
    public static final int CALLBACK_TYPE_FIRST_MATCH = 2;
    public static final int CALLBACK_TYPE_MATCH_LOST = 4;
    public static final int MATCH_MODE_AGGRESSIVE = 1;
    public static final int MATCH_MODE_STICKY = 2;
    public static final int MATCH_NUM_ONE_ADVERTISEMENT = 1;
    public static final class Builder {
        public Builder setCallbackType(int callbackType) { return this; }
        public Builder setMatchMode(int matchMode) { return this; }
        public Builder setNumOfMatches(int numOfMatches) { return this; }
        public Builder setReportDelay(long reportDelayMillis) { return this; }
        public Builder setScanMode(int scanMode) { return this; }
        public ScanSettings build() { return null; }
    }
}
