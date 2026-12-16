// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.webkit;
import android.net.http.SslError;
import android.os.Message;
public class WebViewClient {
    public static final int ERROR_FAILED_SSL_HANDSHAKE = -11;
    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return false; }
    public void onPageCommitVisible(WebView view, String url) { }
    public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) { return null; }
    public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) { }
    public void onFormResubmission(WebView view, Message dontResend, Message resend) { }
    public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) { }
    public void onReceivedHttpAuthRequest(WebView view, HttpAuthHandler handler, String host, String realm) { }
    public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) { return false; }
}
