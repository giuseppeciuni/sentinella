// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.app;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
public class Activity extends android.content.ContextWrapper {
    protected void onCreate(Bundle savedInstanceState) { }
    protected void onNewIntent(Intent intent) { }
    protected void onStart() { }
    protected void onStop() { }
    public void onBackPressed() { }
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) { }
    public final void requestPermissions(String[] permissions, int requestCode) { }
    public boolean shouldShowRequestPermissionRationale(String permission) { return false; }
    public void setContentView(View view) { }
}
