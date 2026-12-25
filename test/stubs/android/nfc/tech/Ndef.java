// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.nfc.tech;
public final class Ndef {
    public static Ndef get(android.nfc.Tag tag) { return null; }
    public android.nfc.NdefMessage getCachedNdefMessage() { return null; }
}
