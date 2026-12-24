// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.app;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
public class Activity extends android.content.ContextWrapper {
    protected void onCreate(Bundle savedInstanceState) { }
    protected void onNewIntent(Intent intent) { }
    public void onConfigurationChanged(Configuration newConfig) { }
    protected void onStart() { }
    protected void onStop() { }
    protected void onRestart() { }
    public void onBackPressed() { }
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) { }
    public final void requestPermissions(String[] permissions, int requestCode) { }
    public boolean shouldShowRequestPermissionRationale(String permission) { return false; }
    public void setContentView(View view) { }
    public android.view.Window getWindow() { return null; }
    protected void onDestroy() { }
    public android.content.Intent getIntent() { return null; }
    public boolean isFinishing() { return false; }
    public void finish() { }
    public void setTitle(CharSequence title) { }
    public final void runOnUiThread(Runnable action) { }
    public void recreate() { }
    public final void setVolumeControlStream(int streamType) { }
    public void setRequestedOrientation(int requestedOrientation) { }
    public boolean isInMultiWindowMode() { return false; }
    protected void onSaveInstanceState(Bundle outState) { }
    protected void onActivityResult(int requestCode, int resultCode, Intent data) { }
    public void startActivityForResult(Intent intent, int requestCode) { }
    public static final int RESULT_OK = -1;
    protected void onPause() { }
    public final void setResult(int resultCode, Intent data) { }
    public boolean isDestroyed() { return false; }
    public boolean dispatchTouchEvent(android.view.MotionEvent event) { return false; }
}
