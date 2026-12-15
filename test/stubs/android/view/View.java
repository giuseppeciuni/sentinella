// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.view;
import android.content.Context;
import android.graphics.drawable.Drawable;
public class View {
    public interface OnClickListener { void onClick(View v); }
    public View(Context context) { }
    public void setBackground(Drawable background) { }
    public void setBackgroundColor(int color) { }
    public void setPadding(int left, int top, int right, int bottom) { }
    public void setMinimumHeight(int minHeight) { }
    public void setClickable(boolean clickable) { }
    public void setFocusable(boolean focusable) { }
    public void setOnClickListener(OnClickListener l) { }
    public void setContentDescription(CharSequence contentDescription) { }
    public void setStateListAnimator(android.animation.StateListAnimator stateListAnimator) { }
    public void scrollTo(int x, int y) { }
}
