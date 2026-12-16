// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.os;
public class Process {
    public static final int THREAD_PRIORITY_AUDIO = -16;
    public static final int myPid() { return 0; }
    public static final void killProcess(int pid) { }
    public static final void setThreadPriority(int priority) { }
}
