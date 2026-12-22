package app.rasoi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

/**
 * Keeps Rasoi awake while a shop's sign-in page is open in the browser. Android puts a background
 * app to sleep within seconds, and then the page cannot hand the answer back and just keeps loading.
 * It runs only for the sign-in; Android ends this kind of service after about three minutes anyway.
 */
public final class SignInService extends Service {
    private static final String CHANNEL = "signin";

    static void start(Context c) {
        try {
            c.startForegroundService(new Intent(c, SignInService.class));
        } catch (Exception ignored) {
            // Without it the person switches back to Rasoi to finish.
        }
    }

    static void stop(Context c) {
        c.stopService(new Intent(c, SignInService.class));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Signing in",
                NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_sync)
                .setContentTitle("Waiting for the sign-in page")
                .build();
        startForeground(41, n);
        return START_NOT_STICKY;
    }

    /** Android's time limit for this kind of service. */
    @Override
    public void onTimeout(int startId) {
        stopSelf();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
