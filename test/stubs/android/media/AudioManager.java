// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.media;
public class AudioManager {
    public static final int STREAM_MUSIC = 3;
    public static final int ADJUST_RAISE = 1;
    public static final int ADJUST_LOWER = -1;
    public static final int FLAG_SHOW_UI = 1;
    public static final int GET_DEVICES_OUTPUTS = 2;
    public AudioDeviceInfo[] getDevices(int flags) { return new AudioDeviceInfo[0]; }
    public void adjustStreamVolume(int streamType, int direction, int flags) { }
    public void dispatchMediaKeyEvent(android.view.KeyEvent keyEvent) { }
    public static final int AUDIOFOCUS_GAIN_TRANSIENT = 2;
    public static final int AUDIOFOCUS_LOSS = -1;
    public static final int AUDIOFOCUS_LOSS_TRANSIENT = -2;
    public static final int AUDIOFOCUS_REQUEST_GRANTED = 1;
    public interface OnAudioFocusChangeListener { void onAudioFocusChange(int focusChange); }
    public int requestAudioFocus(AudioFocusRequest focusRequest) { return 0; }
    public int abandonAudioFocusRequest(AudioFocusRequest focusRequest) { return 0; }
    public int getRingerMode() { return 0; }
    public static final int RINGER_MODE_NORMAL = 2;
    public int getMode() { return 0; }
    public static final int MODE_NORMAL = 0;
    public static final int STREAM_ALARM = 4;
    public int getStreamVolume(int streamType) { return 0; }
    public int getStreamMaxVolume(int streamType) { return 0; }
    public void setStreamVolume(int streamType, int index, int flags) { }
}
