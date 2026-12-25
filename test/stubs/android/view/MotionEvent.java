// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.view;
public final class MotionEvent {
    public static final int ACTION_DOWN = 0;
    public static final int ACTION_UP = 1;
    public final int getActionMasked() { return 0; }
    public static final int ACTION_MOVE = 2;
    public static final int ACTION_CANCEL = 3;
    public static final int ACTION_POINTER_DOWN = 5;
    public static final int ACTION_POINTER_UP = 6;
    public final int getPointerCount() { return 1; }
    public final long getEventTime() { return 0L; }
    public final float getX() { return 0; }
    public final float getY() { return 0; }
    public final int getAction() { return 0; }
}
