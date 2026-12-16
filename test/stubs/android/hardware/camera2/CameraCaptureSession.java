// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.hardware.camera2;
import android.os.Handler;
import android.view.Surface;
public abstract class CameraCaptureSession {
    public abstract static class StateCallback {
        public abstract void onConfigured(CameraCaptureSession session);
        public abstract void onConfigureFailed(CameraCaptureSession session);
    }
    public abstract static class CaptureCallback {
        public void onCaptureCompleted(CameraCaptureSession session, CaptureRequest request, TotalCaptureResult result) { }
        public void onCaptureFailed(CameraCaptureSession session, CaptureRequest request, CaptureFailure failure) { }
        public void onCaptureBufferLost(CameraCaptureSession session, CaptureRequest request, Surface target, long frameNumber) { }
    }
    public abstract int capture(CaptureRequest request, CaptureCallback listener, Handler handler) throws CameraAccessException;
    public abstract int setRepeatingRequest(CaptureRequest request, CaptureCallback listener, Handler handler) throws CameraAccessException;
    public abstract void close();
}
