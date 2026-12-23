package app.rasoi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.drawable.Icon;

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

    /** The shopping walk's note, with Next and Stop. It pops over the shop, without a sound. */
    static void walk(Context c, int id, String title, String text, PendingIntent next, PendingIntent stop) {
        NotificationManager manager = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel channel = new NotificationChannel("shop", "Next item while shopping",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setSound(null, null);
        manager.createNotificationChannel(channel);
        Icon icon = Icon.createWithResource(c, R.drawable.ic_search);
        manager.notify(id, new Notification.Builder(c, "shop")
                .setSmallIcon(R.drawable.ic_bowl)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(next)
                .addAction(new Notification.Action.Builder(icon, "Next", next).build())
                .addAction(new Notification.Action.Builder(icon, "Stop", stop).build())
                .setTimeoutAfter(30 * 60 * 1000L)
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
