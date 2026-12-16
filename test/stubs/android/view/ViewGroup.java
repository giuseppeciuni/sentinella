// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.view;
import android.content.Context;
public abstract class ViewGroup extends View {
    public static class LayoutParams {
        public static final int MATCH_PARENT = -1;
        public static final int WRAP_CONTENT = -2;
        public int width;
        public int height;
        public LayoutParams(int width, int height) { }
    }
    public static class MarginLayoutParams extends LayoutParams {
        public int leftMargin;
        public int topMargin;
        public int rightMargin;
        public int bottomMargin;
        public MarginLayoutParams(int width, int height) { super(width, height); }
        public void setMargins(int left, int top, int right, int bottom) { }
    }
    public ViewGroup(Context context) { super(context); }
    public void addView(View child) { }
    public void addView(View child, LayoutParams params) { }
    public void removeAllViews() { }
    public void setClipChildren(boolean clipChildren) { }
    public void addView(View child, int index, LayoutParams params) { }
    public void removeView(View view) { }
    public int indexOfChild(View child) { return 0; }
    public int getChildCount() { return 0; }
    public View getChildAt(int index) { return null; }
    public void removeViewAt(int value) { }
}
