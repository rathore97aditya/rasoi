package app.rasoi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import app.rasoi.core.Dates;
import app.rasoi.core.Store;
import app.rasoi.core.Wrist;
import app.rasoi.core.WristView;
import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.Wearable;
import java.io.File;
import org.json.JSONObject;

/** Test builds only: plays the watch ticking the first thing to buy. */
public class Probe extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        final Context c = context.getApplicationContext();
        final PendingResult pending = goAsync();
        new Thread(new Runnable() {
            public void run() {
                try {
                    Store store = new Store();
                    store.load(Files.read(new File(c.getFilesDir(), "rasoi.json")));
                    JSONObject state = Wrist.snapshot(store, Dates.today(), 9);
                    JSONObject first = state.getJSONArray("buy").getJSONObject(0);
                    JSONObject tap = new JSONObject().put("do", "buy").put("week", state.getString("week"))
                            .put("id_of_tap", "probe" + System.currentTimeMillis()).put("at", System.currentTimeMillis());
                    if (first.has("extra")) tap.put("extra", first.getString("extra"));
                    else tap.put("key", first.getString("key"));
                    Log.i("RasoiTest", "ticking " + first.getString("name") + ", to buy " + state.getJSONArray("buy").length()
                            + ", summary " + state.toString().length() + " chars");
                    PutDataMapRequest r = PutDataMapRequest.create(WristView.ACTION + "/probe");
                    r.getDataMap().putString("json", tap.toString());
                    r.getDataMap().putLong("at", System.currentTimeMillis());
                    Tasks.await(Wearable.getDataClient(c).putDataItem(r.asPutDataRequest().setUrgent()));
                    Log.i("RasoiTest", "tap left");
                    Thread.sleep(8000);
                    store = new Store();
                    store.load(Files.read(new File(c.getFilesDir(), "rasoi.json")));
                    Log.i("RasoiTest", "after, to buy " + Wrist.snapshot(store, Dates.today(), 9).getJSONArray("buy").length()
                            + ", answered " + c.getSharedPreferences("watch", 0).getString("done", "")
                            + ", summary sent " + c.getSharedPreferences("watch", 0).getString("sent", "").length());
                } catch (Exception e) {
                    Log.e("RasoiTest", "probe failed", e);
                }
                pending.finish();
            }
        }).start();
    }
}
