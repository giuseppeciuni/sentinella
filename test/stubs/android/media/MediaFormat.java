// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.media;
import java.nio.ByteBuffer;
public final class MediaFormat {
    public static final String KEY_WIDTH = "width";
    public static final String KEY_HEIGHT = "height";
    public static final String KEY_CROP_LEFT = "crop-left";
    public static final String KEY_CROP_RIGHT = "crop-right";
    public static final String KEY_CROP_TOP = "crop-top";
    public static final String KEY_CROP_BOTTOM = "crop-bottom";
    public static final String KEY_MAX_INPUT_SIZE = "max-input-size";
    public static final String KEY_PRIORITY = "priority";
    public static final String KEY_LOW_LATENCY = "low-latency";
    public static final String KEY_SAMPLE_RATE = "sample-rate";
    public static final String KEY_CHANNEL_COUNT = "channel-count";
    public static MediaFormat createVideoFormat(String mime, int width, int height) { return null; }
    public static MediaFormat createAudioFormat(String mime, int sampleRate, int channelCount) { return null; }
    public boolean containsKey(String name) { return false; }
    public int getInteger(String name) { return 0; }
    public void setInteger(String name, int value) { }
    public void setByteBuffer(String name, ByteBuffer bytes) { }
}
