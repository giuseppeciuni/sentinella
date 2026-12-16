// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.widget;
import android.content.Context;
import android.graphics.Typeface;
public class TextView extends android.view.View {
    public TextView(Context context) { super(context); }
    public final void setText(CharSequence text) { }
    public void setTextSize(int unit, float size) { }
    public void setTextColor(int color) { }
    public void setLineSpacing(float add, float mult) { }
    public void setTypeface(Typeface tf) { }
    public void setTextIsSelectable(boolean selectable) { }
    public void setAllCaps(boolean allCaps) { }
    public void setMinHeight(int minPixels) { }
    public CharSequence getText() { return null; }
    public void setGravity(int gravity) { }
    public void setMaxLines(int maxLines) { }
    public void setEllipsize(android.text.TextUtils.TruncateAt where) { }
    public void setIncludeFontPadding(boolean includepad) { }
    public final void setHint(CharSequence hint) { }
    public void setSingleLine(boolean singleLine) { }
    public void setInputType(int type) { }
    public final void setHintTextColor(int color) { }
    public void setImeOptions(int imeOptions) { }
    public void setError(CharSequence error) { }
    public void setTextSize(float size) { }
    public int getSelectionEnd() { return 0; }
    public int length() { return 0; }
    public void setFilters(android.text.InputFilter[] filters) { }
    public void addTextChangedListener(android.text.TextWatcher watcher) { }
    public void setMinLines(int minLines) { }
    public void setMinWidth(int value) { }
    public void setAutoSizeTextTypeUniformWithConfiguration(int min, int max, int step, int unit) { }
}
