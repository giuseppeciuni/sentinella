// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.content.pm;
public final class ShortcutInfo {
    public static class Builder {
        public Builder(android.content.Context context, String id) { }
        public Builder setShortLabel(CharSequence shortLabel) { return this; }
        public Builder setLongLabel(CharSequence longLabel) { return this; }
        public Builder setIcon(android.graphics.drawable.Icon icon) { return this; }
        public Builder setIntent(android.content.Intent intent) { return this; }
        public ShortcutInfo build() { return null; }
    }
}
