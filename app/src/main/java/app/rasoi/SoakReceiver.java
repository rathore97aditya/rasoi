package app.rasoi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;
import app.rasoi.core.Dates;
import app.rasoi.core.Soak;
import app.rasoi.core.Store;
import app.rasoi.core.SyncClient;
import java.io.File;
import java.util.List;

/** The evening alarm, and the restart of the phone, which forgets alarms. */
public class SoakReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        final Context c = context.getApplicationContext();
        if (!Reminders.ACTION.equals(intent.getAction())) {
            Reminders.schedule(c);
            return;
        }
        final String night = intent.getStringExtra("night");
        final PendingResult pending = goAsync();
        new Thread(new Runnable() {
            public void run() {
                try {
                    remind(c, night == null ? Dates.today() : night);
                } catch (Exception e) {
                    Log.e("Rasoi", "Reminder failed", e);
                } finally {
                    Reminders.schedule(c);
                    Widget.refresh(c);
                    pending.finish();
                }
            }
        }).start();
    }

    private static void remind(Context c, String night) throws Exception {
        // An alarm that arrives days late, after the phone was off, has nothing useful to say.
        if (!Reminders.on(c) || night.compareTo(Dates.plusDays(Dates.today(), -1)) < 0) return;
        final Store store = new Store();
        File file = new File(c.getFilesDir(), "rasoi.json");
        if (!file.exists()) return;
        store.load(Files.read(file));
        freshen(c, store);
        List<Soak.Need> needs = Soak.on(store, night);
        if (!needs.isEmpty()) Reminders.show(c, needs);
    }

    /**
     * Picks up what the other phone planned today. The answer is only looked at, not saved: the
     * app may be open and saving, and it syncs for itself.
     */
    private static void freshen(Context c, Store store) {
        SharedPreferences p = c.getSharedPreferences("rasoi", Context.MODE_PRIVATE);
        final String url = p.getString("url", ""), key = p.getString("key", "");
        if (url.isEmpty() || key.isEmpty()) return;
        try {
            final String body = SyncClient.request(store, key, Dates.weekStart(Dates.today()));
            final String[] answer = new String[1];
            Thread fetch = new Thread(new Runnable() {
                public void run() {
                    try {
                        answer[0] = SyncClient.post(url, body);
                    } catch (Exception e) {
                        Log.w("Rasoi", "No sync for the reminder: " + e.getMessage());
                    }
                }
            });
            fetch.setDaemon(true);
            fetch.start();
            // A broadcast is only given a little while.
            fetch.join(8000);
            if (answer[0] != null) SyncClient.apply(store, answer[0]);
        } catch (Exception e) {
            Log.w("Rasoi", "No sync for the reminder: " + e.getMessage());
        }
    }
}
