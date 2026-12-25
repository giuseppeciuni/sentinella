// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.app;
public class TimePickerDialog extends AlertDialog {
    public interface OnTimeSetListener {
        void onTimeSet(android.widget.TimePicker view, int hourOfDay, int minute);
    }
    public TimePickerDialog(android.content.Context context, OnTimeSetListener listener, int hourOfDay, int minute, boolean is24HourView) { }
}
