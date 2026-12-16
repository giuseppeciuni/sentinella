// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.widget;
import android.content.Context;
public class ImageView extends android.view.View {
    public ImageView(Context context) { super(context); }
    public void setImageResource(int resId) { }
    public void setImageTintList(android.content.res.ColorStateList tint) { }
    public enum ScaleType { MATRIX, FIT_XY, FIT_START, FIT_CENTER, FIT_END, CENTER, CENTER_CROP, CENTER_INSIDE }
    public void setScaleType(ScaleType scaleType) { }
    public void setImageBitmap(android.graphics.Bitmap bm) { }
}
