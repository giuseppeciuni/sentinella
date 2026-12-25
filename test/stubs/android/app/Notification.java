// Sagoma minima di una classe Android: serve solo a far controllare a javac
// la sintassi e i tipi dei file dell'app su un PC. Non entra nell'APK.
package android.app;
import android.content.Context;
public class Notification {
    public static final String CATEGORY_ALARM = "alarm";
    public static final int VISIBILITY_PRIVATE = 0;
    public abstract static class Style { }
    public static class BigTextStyle extends Style {
        public BigTextStyle() { }
        public BigTextStyle bigText(CharSequence text) { return this; }
    }
    public static class Builder {
        public Builder(Context context, String channelId) { }
        public Builder setSmallIcon(int icon) { return this; }
        public Builder setContentTitle(CharSequence title) { return this; }
        public Builder setContentText(CharSequence text) { return this; }
        public Builder setStyle(Style style) { return this; }
        public Builder setCategory(String category) { return this; }
        public Builder setVisibility(int visibility) { return this; }
        public Builder setContentIntent(PendingIntent intent) { return this; }
        public Builder setAutoCancel(boolean autoCancel) { return this; }
        public Builder setOngoing(boolean ongoing) { return this; }
        public Builder setOnlyAlertOnce(boolean onlyAlertOnce) { return this; }
        public Builder setDeleteIntent(PendingIntent intent) { return this; }
        public Builder addAction(Action action) { return this; }
        public Notification build() { return null; }
    }
    public static final String CATEGORY_REMINDER = "reminder";
    public static class Action {
        public static final class Builder {
            public Builder(android.graphics.drawable.Icon icon, CharSequence title, PendingIntent intent) { }
            public Action build() { return null; }
        }
    }
}
