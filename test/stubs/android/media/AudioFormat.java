// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.media;
public final class AudioFormat {
    public static final int ENCODING_PCM_16BIT = 2;
    public static final int CHANNEL_OUT_MONO = 4;
    public static final int CHANNEL_OUT_STEREO = 12;
    public static class Builder {
        public Builder() { }
        public Builder setEncoding(int encoding) { return this; }
        public Builder setSampleRate(int sampleRate) { return this; }
        public Builder setChannelMask(int channelMask) { return this; }
        public AudioFormat build() { return null; }
    }
}
