package app.rasoi.wear;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import app.rasoi.core.WristView;
import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.Wearable;
import java.io.File;
import java.nio.file.Files;

/** Test builds only: leaves a made-up summary where the phone's would arrive. */
public class Seeder extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        final Context c = context.getApplicationContext();
        final PendingResult pending = goAsync();
        new Thread(new Runnable() {
            public void run() {
                try {
                    String json = new String(Files.readAllBytes(new File(c.getFilesDir(), "state.json").toPath()), "UTF-8");
                    PutDataMapRequest r = PutDataMapRequest.create(WristView.STATE);
                    r.getDataMap().putString("json", json);
                    r.getDataMap().putLong("at", System.currentTimeMillis());
                    Tasks.await(Wearable.getDataClient(c).putDataItem(r.asPutDataRequest().setUrgent()));
                    Log.i("RasoiTest", "seeded " + json.length());
                } catch (Exception e) {
                    Log.e("RasoiTest", "seed failed", e);
                }
                pending.finish();
            }
        }).start();
    }
}
