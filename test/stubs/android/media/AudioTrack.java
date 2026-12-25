// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.media;
import java.nio.ByteBuffer;
public class AudioTrack {
    public static final int MODE_STREAM = 1;
    public static final int WRITE_BLOCKING = 0;
    public static int getMinBufferSize(int sampleRate, int channelConfig, int audioFormat) { return 0; }
    public void play() { }
    public void release() { }
    public int write(ByteBuffer audioData, int sizeInBytes, int writeMode) { return 0; }
    public static class Builder {
        public Builder() { }
        public Builder setAudioAttributes(AudioAttributes attributes) { return this; }
        public Builder setAudioFormat(AudioFormat format) { return this; }
        public Builder setBufferSizeInBytes(int bufferSizeInBytes) { return this; }
        public Builder setTransferMode(int mode) { return this; }
        public AudioTrack build() { return null; }
    }
    public int getPlayState() { return 0; }
    public static final int PLAYSTATE_STOPPED = 1;
    public void stop() throws IllegalStateException { }
    public int getState() { return 0; }
    public static final int STATE_INITIALIZED = 1;
    public int reloadStaticData() { return 0; }
    public static final int SUCCESS = 0;
    public static final int MODE_STATIC = 0;
    public static final int STATE_UNINITIALIZED = 0;
    public int write(short[] audioData, int offsetInShorts, int sizeInShorts) { return 0; }
    public int setLoopPoints(int startInFrames, int endInFrames, int loopCount) { return 0; }
}
