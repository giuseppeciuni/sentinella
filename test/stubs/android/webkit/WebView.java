// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.webkit;
import android.content.Context;
public class WebView extends android.widget.AbsoluteLayout {
    public WebView(Context context) { super(context); }
    public WebSettings getSettings() { return null; }
    public void setWebViewClient(WebViewClient client) { }
    public void setWebChromeClient(WebChromeClient client) { }
    public void loadUrl(String url) { }
    public void evaluateJavascript(String script, ValueCallback<String> resultCallback) { }
    public void reload() { }
    public boolean canGoBack() { return false; }
    public void goBack() { }
    public String getUrl() { return null; }
    public void onPause() { }
    public void onResume() { }
    public void clearCache(boolean includeDiskFiles) { }
    public void clearHistory() { }
    public void clearSslPreferences() { }
    public void destroy() { }
}
