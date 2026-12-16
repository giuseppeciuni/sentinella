// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.media;
import android.view.Surface;
import java.io.IOException;
import java.nio.ByteBuffer;
public final class MediaCodec {
    public static final int BUFFER_FLAG_END_OF_STREAM = 4;
    public static final int INFO_TRY_AGAIN_LATER = -1;
    public static final int INFO_OUTPUT_FORMAT_CHANGED = -2;
    public static final class BufferInfo {
        public int offset;
        public int size;
        public long presentationTimeUs;
        public int flags;
    }
    public static MediaCodec createDecoderByType(String type) throws IOException { return null; }
    public static MediaCodec createByCodecName(String name) throws IOException { return null; }
    public void configure(MediaFormat format, Surface surface, MediaCrypto crypto, int flags) { }
    public void start() { }
    public void release() { }
    public MediaCodecInfo getCodecInfo() { return null; }
    public int dequeueInputBuffer(long timeoutUs) { return 0; }
    public ByteBuffer getInputBuffer(int index) { return null; }
    public void queueInputBuffer(int index, int offset, int size, long presentationTimeUs, int flags) { }
    public int dequeueOutputBuffer(BufferInfo info, long timeoutUs) { return 0; }
    public ByteBuffer getOutputBuffer(int index) { return null; }
    public MediaFormat getOutputFormat() { return null; }
    public void releaseOutputBuffer(int index, boolean render) { }
    public void releaseOutputBuffer(int index, long renderTimestampNs) { }
}
