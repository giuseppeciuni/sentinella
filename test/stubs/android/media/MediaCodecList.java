// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.media;
public final class MediaCodecList {
    public static final int REGULAR_CODECS = 0;
    public MediaCodecList(int kind) { }
    public MediaCodecInfo[] getCodecInfos() { return null; }
    public String findDecoderForFormat(MediaFormat format) { return null; }
}
