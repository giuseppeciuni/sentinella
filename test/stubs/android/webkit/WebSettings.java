// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.webkit;
public abstract class WebSettings {
    public static final int LOAD_NO_CACHE = 2;
    public abstract void setSupportZoom(boolean support);
    public abstract void setBuiltInZoomControls(boolean enabled);
    public abstract void setDisplayZoomControls(boolean enabled);
    public abstract void setAllowFileAccess(boolean allow);
    public abstract void setAllowContentAccess(boolean allow);
    public abstract void setLoadWithOverviewMode(boolean overview);
    public abstract void setUseWideViewPort(boolean use);
    public abstract void setJavaScriptEnabled(boolean flag);
    public abstract void setDomStorageEnabled(boolean flag);
    public abstract void setGeolocationEnabled(boolean flag);
    public abstract void setUserAgentString(String ua);
    public abstract String getUserAgentString();
    public abstract void setCacheMode(int mode);
}
