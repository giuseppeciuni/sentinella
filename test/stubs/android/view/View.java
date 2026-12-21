// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.view;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
public class View {
    public static final int VISIBLE = 0;
    public static final int INVISIBLE = 4;
    public static final int GONE = 8;
    public static final int IMPORTANT_FOR_ACCESSIBILITY_NO = 2;
    public static final int IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS = 4;
    public static final int ACCESSIBILITY_LIVE_REGION_POLITE = 1;
    public static final int SYSTEM_UI_FLAG_LIGHT_STATUS_BAR = 8192;
    public static final int SYSTEM_UI_FLAG_LAYOUT_STABLE = 256;
    public static final int SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN = 1024;
    public static final int SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION = 512;
    public static final int SYSTEM_UI_FLAG_FULLSCREEN = 4;
    public static final int SYSTEM_UI_FLAG_HIDE_NAVIGATION = 2;
    public static final int SYSTEM_UI_FLAG_IMMERSIVE_STICKY = 4096;
    public interface OnClickListener { void onClick(View v); }
    public static class MeasureSpec {
        public static final int UNSPECIFIED = 0;
        public static final int EXACTLY = 1073741824;
        public static final int AT_MOST = -2147483648;
        public static int makeMeasureSpec(int size, int mode) { return 0; }
        public static int getMode(int measureSpec) { return 0; }
        public static int getSize(int measureSpec) { return 0; }
    }
    public View(Context context) { }
    public static int generateViewId() { return 0; }
    public static int resolveSize(int size, int measureSpec) { return 0; }
    public final Context getContext() { return null; }
    public final int getWidth() { return 0; }
    public final int getHeight() { return 0; }
    public android.os.IBinder getWindowToken() { return null; }
    public void setBackground(Drawable background) { }
    public void setBackgroundColor(int color) { }
    public void setPadding(int left, int top, int right, int bottom) { }
    public void setMinimumHeight(int minHeight) { }
    public void setMinimumWidth(int minWidth) { }
    public void setClickable(boolean clickable) { }
    public void setFocusable(boolean focusable) { }
    public void setSelected(boolean selected) { }
    public void setVisibility(int visibility) { }
    public int getVisibility() { return 0; }
    public final boolean requestFocus() { return false; }
    public void setAlpha(float alpha) { }
    public void setTranslationX(float translationX) { }
    public void setLayoutParams(ViewGroup.LayoutParams params) { }
    public void setOnClickListener(OnClickListener l) { }
    public void setContentDescription(CharSequence contentDescription) { }
    public void setImportantForAccessibility(int mode) { }
    public void setAccessibilityLiveRegion(int mode) { }
    public void setSystemUiVisibility(int visibility) { }
    public void setStateListAnimator(android.animation.StateListAnimator stateListAnimator) { }
    public ViewPropertyAnimator animate() { return null; }
    public void scrollTo(int x, int y) { }
    public void invalidate() { }
    public void postInvalidate() { }
    public void postInvalidateOnAnimation() { }
    public void requestLayout() { }
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) { }
    protected void onDraw(Canvas canvas) { }
    public boolean onTouchEvent(MotionEvent event) { return false; }
    protected final void setMeasuredDimension(int measuredWidth, int measuredHeight) { }
    public void setId(int id) { }
    public int getId() { return 0; }
    public void setLabelFor(int id) { }
    public void setRotation(float rotation) { }
    public void setHorizontalScrollBarEnabled(boolean horizontalScrollBarEnabled) { }
    public android.content.res.Resources getResources() { return null; }
    public static final int IMPORTANT_FOR_ACCESSIBILITY_AUTO = 0;
    public static final int IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS = 8;
    public void setImportantForAutofill(int mode) { }
    public static final int IMPORTANT_FOR_AUTOFILL_NO = 2;
    public interface OnFocusChangeListener { void onFocusChange(View v, boolean hasFocus); }
    public void setOnFocusChangeListener(OnFocusChangeListener l) { }
    public boolean hasFocus() { return false; }
    public boolean isShown() { return false; }
    public final ViewParent getParent() { return null; }
    public boolean post(Runnable action) { return false; }
    public void setKeepScreenOn(boolean keepScreenOn) { }
    public int getWindowVisibility() { return 0; }
    protected void onWindowVisibilityChanged(int visibility) { }
    public void setClipToOutline(boolean clipToOutline) { }
    public boolean requestRectangleOnScreen(android.graphics.Rect rectangle) { return false; }
    public void setEnabled(boolean enabled) { }
    public final void measure(int widthMeasureSpec, int heightMeasureSpec) { }
    public final int getMeasuredHeight() { return 0; }
    public ViewGroup.LayoutParams getLayoutParams() { return null; }
    public boolean performHapticFeedback(int feedbackConstant) { return false; }
    public int getLayoutDirection() { return 0; }
    public static final int LAYOUT_DIRECTION_RTL = 1;
    public void setBackgroundTintList(android.content.res.ColorStateList tint) { }
    public void setVerticalScrollBarEnabled(boolean flag) { }
    public boolean performClick() { return false; }
    public static final int SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR = 16;
    public void setAccessibilityHeading(boolean isHeading) { }
    public final int getScrollY() { return 0; }
    public float getAlpha() { return 1f; }
    public boolean isSelected() { return false; }
    public CharSequence getContentDescription() { return null; }
    public interface OnLayoutChangeListener {
        void onLayoutChange(View v, int left, int top, int right, int bottom, int oldLeft,
                            int oldTop, int oldRight, int oldBottom);
    }
    public void addOnLayoutChangeListener(OnLayoutChangeListener listener) { }
    public static final int IMPORTANT_FOR_ACCESSIBILITY_YES = 1;
    protected void onSizeChanged(int value, int value2, int value3, int value4) { }
    public void postInvalidateDelayed(long amount) { }
}
