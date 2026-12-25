// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.nfc;
public final class NfcAdapter {
    public static final int FLAG_READER_NFC_A = 1;
    public static final int FLAG_READER_NFC_B = 2;
    public static final int FLAG_READER_NFC_F = 4;
    public static final int FLAG_READER_NFC_V = 8;
    public interface ReaderCallback {
        void onTagDiscovered(Tag tag);
    }
    public static NfcAdapter getDefaultAdapter(android.content.Context context) { return null; }
    public boolean isEnabled() { return false; }
    public void enableReaderMode(android.app.Activity activity, ReaderCallback callback,
        int flags, android.os.Bundle extras) { }
    public void disableReaderMode(android.app.Activity activity) { }
}
