// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.media;
public final class MediaCodecInfo {
    public String getName() { return ""; }
    public boolean isEncoder() { return false; }
    public boolean isAlias() { return false; }
    public String[] getSupportedTypes() { return null; }
    public CodecCapabilities getCapabilitiesForType(String type) { return null; }
    public static final class CodecCapabilities {
        public static final String FEATURE_LowLatency = "low-latency";
        public boolean isFeatureSupported(String name) { return false; }
    }
}
