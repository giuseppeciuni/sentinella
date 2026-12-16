// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.hardware;
public abstract class SensorManager {
    public static final int SENSOR_DELAY_UI = 2;
    public Sensor getDefaultSensor(int type) { return null; }
    public boolean registerListener(SensorEventListener listener, Sensor sensor, int samplingPeriodUs) { return false; }
    public void unregisterListener(SensorEventListener listener) { }
    public static void getRotationMatrixFromVector(float[] R, float[] rotationVector) { }
    public static final int SENSOR_DELAY_GAME = 1;
}
