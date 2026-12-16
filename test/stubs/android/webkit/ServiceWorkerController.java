// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.webkit;
public abstract class ServiceWorkerController {
    public static ServiceWorkerController getInstance() { return null; }
    public abstract ServiceWorkerWebSettings getServiceWorkerWebSettings();
}
