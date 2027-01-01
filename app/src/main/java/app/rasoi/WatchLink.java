package app.rasoi;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Log;
import app.rasoi.core.Dates;
import app.rasoi.core.Store;
import app.rasoi.core.SyncClient;
import app.rasoi.core.Wrist;
import app.rasoi.core.WristView;
import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.DataClient;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.DataItemBuffer;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.Wearable;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

/**
 * The phone's end of the watch: tells the watch what is planned and to buy, and takes its taps.
 * A phone with no watch does all this too, and nothing comes of it.
 */
final class WatchLink {
    private WatchLink() { }

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    /** How many answered taps are remembered, so one that comes round again is left alone. */
    private static final int REMEMBERED = 100;

    /** After a change on this phone. */
    static void push(Context context) {
        final Context c = context.getApplicationContext();
        WORK.execute(new Runnable() {
            public void run() { send(c, false); }
        });
    }

    /** Takes in any taps made on the watch while the app was not looking. */
    static void catchUp(Context context) {
        final Context c = context.getApplicationContext();
        WORK.execute(new Runnable() {
            public void run() { collect(c); }
        });
    }

    /** Sends the summary if it changed, or anyway when the watch asks. Not on the main thread. */
    static synchronized void send(Context c, boolean anyway) {
        try {
            File file = new File(c.getFilesDir(), "rasoi.json");
            if (!file.exists()) return;
            Store store = new Store();
            store.load(Files.read(file));
            String json = Wrist.snapshot(store, Dates.today(),
                    Calendar.getInstance().get(Calendar.HOUR_OF_DAY)).toString();
            SharedPreferences p = c.getSharedPreferences("watch", Context.MODE_PRIVATE);
            if (!anyway && json.equals(p.getString("sent", ""))) return;
            PutDataMapRequest r = PutDataMapRequest.create(WristView.STATE);
            r.getDataMap().putString("json", json);
            r.getDataMap().putLong("at", System.currentTimeMillis());
            Tasks.await(Wearable.getDataClient(c).putDataItem(r.asPutDataRequest().setUrgent()),
                    15, TimeUnit.SECONDS);
            p.edit().putString("sent", json).apply();
        } catch (Exception e) {
            // Most often a phone with no watch app installed at all.
            Log.d("Rasoi", "Nothing sent to a watch: " + e.getMessage());
        }
    }

    /** Applies the watch's waiting taps. Returns true if there were any. Not on the main thread. */
    static synchronized boolean collect(Context c) {
        try {
            DataClient data = Wearable.getDataClient(c);
            final List<JSONObject> taps = new ArrayList<JSONObject>();
            final List<Uri> answered = new ArrayList<Uri>();
            DataItemBuffer items = Tasks.await(data.getDataItems(
                    new Uri.Builder().scheme("wear").path(WristView.ACTION).build(), DataClient.FILTER_PREFIX),
                    15, TimeUnit.SECONDS);
            try {
                for (DataItem item : items) {
                    taps.add(new JSONObject(DataMapItem.fromDataItem(item).getDataMap().getString("json")));
                    answered.add(item.getUri());
                }
            } finally {
                items.release();
            }
            if (taps.isEmpty()) return false;
            Collections.sort(taps, new Comparator<JSONObject>() {
                public int compare(JSONObject a, JSONObject b) {
                    return Long.compare(a.optLong("at"), b.optLong("at"));
                }
            });
            SharedPreferences p = c.getSharedPreferences("watch", Context.MODE_PRIVATE);
            final List<String> done = new ArrayList<String>(Arrays.asList(p.getString("done", "").split(",")));
            boolean applied = MainActivity.outside(c, new MainActivity.Change() {
                public boolean to(Store store) throws Exception {
                    boolean changed = false;
                    for (JSONObject tap : taps) {
                        if (!done.contains(tap.optString("id_of_tap"))) changed |= Wrist.apply(store, tap);
                    }
                    return changed;
                }
            });
            if (!applied) return false;
            for (JSONObject tap : taps) done.add(tap.optString("id_of_tap"));
            while (done.size() > REMEMBERED) done.remove(0);
            StringBuilder kept = new StringBuilder();
            for (String id : done) kept.append(kept.length() > 0 ? "," : "").append(id);
            p.edit().putString("done", kept.toString()).apply();
            // The new summary goes first, so the watch never shows the item coming back.
            send(c, true);
            for (Uri uri : answered) Tasks.await(data.deleteDataItems(uri), 15, TimeUnit.SECONDS);
            return true;
        } catch (Exception e) {
            Log.d("Rasoi", "No taps from a watch: " + e.getMessage());
            return false;
        }
    }

    /** The same sync the app does, for when the watch asks or ticks something with the app closed. */
    static void sync(Context c) {
        SharedPreferences p = c.getSharedPreferences("rasoi", Context.MODE_PRIVATE);
        final String url = p.getString("url", ""), key = p.getString("key", "");
        if (url.isEmpty() || key.isEmpty()) return;
        try {
            final String[] body = new String[1], answer = new String[1];
            MainActivity.outside(c, new MainActivity.Change() {
                public boolean to(Store store) throws Exception {
                    body[0] = SyncClient.request(store, key, Dates.weekStart(Dates.today()));
                    return false;
                }
            });
            if (body[0] == null) return;
            answer[0] = SyncClient.post(url, body[0]);
            MainActivity.outside(c, new MainActivity.Change() {
                public boolean to(Store store) throws Exception {
                    return SyncClient.apply(store, answer[0]) > 0;
                }
            });
        } catch (Exception e) {
            Log.w("Rasoi", "No sync for the watch: " + e.getMessage());
        }
    }
}
