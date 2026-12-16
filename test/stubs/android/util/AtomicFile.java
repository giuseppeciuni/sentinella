// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.util;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
public class AtomicFile {
    public AtomicFile(File baseName) { }
    public FileOutputStream startWrite() throws IOException { return null; }
    public void finishWrite(FileOutputStream str) { }
    public void failWrite(FileOutputStream str) { }
    public byte[] readFully() throws IOException { return null; }
}
