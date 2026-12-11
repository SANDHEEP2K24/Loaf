package app.loaf.bread;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

/** Shows a notification when a bake timer (or a mid-step reminder) is due. */
public class AlarmReceiver extends BroadcastReceiver {
    static final String CHANNEL = "bake_timers";
    static final String ACTION = "app.loaf.bread.TIMER.";

    @Override
    public void onReceive(Context c, Intent i) {
        int id = i.getIntExtra("id", 0);
        String title = i.getStringExtra("title");
        String text = i.getStringExtra("text");
        // The page shows its own alert (sound + banner) while Loaf is on screen.
        if (MainActivity.foreground) return;
        if (Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        ensureChannel(c);
        Intent open = new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent tap = PendingIntent.getActivity(c, id, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_loaf)
                .setColor(0xFFB5651D)
                .setContentTitle(title == null ? "Loaf" : title)
                .setContentText(text == null ? "" : text)
                .setStyle(new Notification.BigTextStyle().bigText(text == null ? "" : text))
                .setCategory(Notification.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(tap)
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true)
                .build();
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null) nm.notify(id, n);
    }

    static void ensureChannel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Bake timers", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Alerts when a baking step's timer ends, plus preheat and foil reminders");
        ch.enableVibration(true);
        ch.setVibrationPattern(new long[] {0, 400, 200, 400, 200, 700});
        ch.enableLights(true);
        ch.setLightColor(0xFFB5651D);
        nm.createNotificationChannel(ch);
    }

    private static PendingIntent pending(Context c, int id, String title, String text, int extraFlags) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(ACTION + id);
        if (title != null) {
            i.putExtra("id", id).putExtra("title", title).putExtra("text", text);
        }
        return PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_IMMUTABLE | extraFlags);
    }

    static void schedule(Context c, int id, long at, String title, String text) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) return;
        PendingIntent pi = pending(c, id, title, text, PendingIntent.FLAG_UPDATE_CURRENT);
        boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
        try {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    static void cancel(Context c, int id) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = pending(c, id, null, null, PendingIntent.FLAG_NO_CREATE);
        if (pi != null) {
            if (am != null) am.cancel(pi);
            pi.cancel();
        }
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(id);
    }
}
