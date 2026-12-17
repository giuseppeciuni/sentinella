// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.widget;
import android.content.Context;
import android.content.res.ColorStateList;
import android.util.AttributeSet;
public class ProgressBar extends android.view.View {
    public ProgressBar(Context context) { super(context); }
    public ProgressBar(Context context, AttributeSet attrs, int defStyleAttr) { super(context); }
    public void setMax(int max) { }
    public void setProgress(int progress) { }
    public void setProgress(int progress, boolean animate) { }
    public void setProgressTintList(ColorStateList tint) { }
    public void setIndeterminateTintList(ColorStateList tint) { }
}
