// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.hardware.camera2;
import android.os.Handler;
public final class CameraManager {
    public abstract static class AvailabilityCallback {
        public void onCameraAvailable(String cameraId) { }
        public void onCameraUnavailable(String cameraId) { }
    }
    public String[] getCameraIdList() throws CameraAccessException { return null; }
    public CameraCharacteristics getCameraCharacteristics(String cameraId) throws CameraAccessException { return null; }
    public void openCamera(String cameraId, CameraDevice.StateCallback callback, Handler handler) throws CameraAccessException { }
    public void registerAvailabilityCallback(AvailabilityCallback callback, Handler handler) { }
    public void unregisterAvailabilityCallback(AvailabilityCallback callback) { }
}
