// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.view.accessibility;
public final class AccessibilityManager {
    public boolean isTouchExplorationEnabled() { return false; }
}
