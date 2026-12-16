// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.media;
import android.os.Handler;
public final class AudioFocusRequest {
    public static final class Builder {
        public Builder(int focusGain) { }
        public Builder setAudioAttributes(AudioAttributes attributes) { return this; }
        public Builder setOnAudioFocusChangeListener(
            AudioManager.OnAudioFocusChangeListener listener, Handler handler) { return this; }
        public AudioFocusRequest build() { return null; }
    }
}
