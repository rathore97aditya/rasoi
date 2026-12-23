package app.rasoi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;

/** The few calls that need a newer Android than the hand build compiles against. */
final class Newer {
    private Newer() { }

    static void notify(Context c, int id, String title, String text, PendingIntent open) {
        NotificationManager manager = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        manager.createNotificationChannel(new NotificationChannel("soak", "Soak reminders",
                NotificationManager.IMPORTANCE_DEFAULT));
        manager.notify(id, new Notification.Builder(c, "soak")
                .setSmallIcon(R.drawable.ic_bowl)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build());
    }

    /** Asks the Home screen to add the widget; false where it cannot be asked. */
    static boolean pinWidget(Context c) {
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        return manager.isRequestPinAppWidgetSupported()
                && manager.requestPinAppWidget(new ComponentName(c, Widget.class), null, null);
    }

    /** True if notifications can actually be seen: allowed, and the reminder channel not switched off. */
    static boolean canNotify(Context c) {
        NotificationManager manager = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (!manager.areNotificationsEnabled()) return false;
        NotificationChannel channel = manager.getNotificationChannel("soak");
        return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }
}
