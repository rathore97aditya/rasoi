package app.rasoi.wear;

import android.content.Context;
import android.net.Uri;
import android.util.Log;
import app.rasoi.core.WristView;
import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.DataClient;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.DataItemBuffer;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.Wearable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

/**
 * Everything that passes between watch and phone. The summary and the watch's taps are kept by
 * the watch's system, so both still arrive after a spell apart. Never call from the main thread.
 */
final class Phone {
    private Phone() { }

    /** What to draw. */
    static final class Seen {
        /** The phone's summary with unanswered taps applied, or null if none has arrived. */
        JSONObject state;
        /** When the phone made it, in milliseconds. */
        long at;
        /** Taps the phone has not answered yet. */
        final List<JSONObject> waiting = new ArrayList<JSONObject>();
    }

    private static Uri path(String path) {
        return new Uri.Builder().scheme("wear").path(path).build();
    }

    static Seen read(Context c) {
        Seen seen = new Seen();
        DataClient data = Wearable.getDataClient(c);
        try {
            JSONObject told = null;
            DataItemBuffer items = Tasks.await(data.getDataItems(path(WristView.STATE), DataClient.FILTER_LITERAL),
                    10, TimeUnit.SECONDS);
            try {
                for (DataItem item : items) {
                    long at = DataMapItem.fromDataItem(item).getDataMap().getLong("at");
                    if (at < seen.at) continue;
                    seen.at = at;
                    told = new JSONObject(DataMapItem.fromDataItem(item).getDataMap().getString("json"));
                }
            } finally {
                items.release();
            }
            items = Tasks.await(data.getDataItems(path(WristView.ACTION), DataClient.FILTER_PREFIX),
                    10, TimeUnit.SECONDS);
            try {
                for (DataItem item : items) {
                    JSONObject a = new JSONObject(DataMapItem.fromDataItem(item).getDataMap().getString("json"));
                    seen.waiting.add(a.put("uri", item.getUri().toString()));
                }
            } finally {
                items.release();
            }
            Collections.sort(seen.waiting, new Comparator<JSONObject>() {
                public int compare(JSONObject a, JSONObject b) {
                    return Long.compare(a.optLong("at"), b.optLong("at"));
                }
            });
            if (told != null) seen.state = WristView.overlay(told, seen.waiting);
        } catch (Exception e) {
            Log.w("Rasoi", "Could not read what the phone sent", e);
        }
        return seen;
    }

    /** Leaves a tap for the phone. */
    static void send(Context c, JSONObject action) {
        try {
            String id = UUID.randomUUID().toString();
            long now = System.currentTimeMillis();
            action.put("id_of_tap", id).put("at", now);
            PutDataMapRequest r = PutDataMapRequest.create(WristView.ACTION + "/" + id);
            r.getDataMap().putString("json", action.toString());
            r.getDataMap().putLong("at", now);
            Tasks.await(Wearable.getDataClient(c).putDataItem(r.asPutDataRequest().setUrgent()),
                    10, TimeUnit.SECONDS);
        } catch (Exception e) {
            Log.w("Rasoi", "Could not keep the tap", e);
        }
    }

    /** Takes back a tap the phone has not answered. */
    static void cancel(Context c, String uri) {
        try {
            Tasks.await(Wearable.getDataClient(c).deleteDataItems(Uri.parse(uri)), 10, TimeUnit.SECONDS);
        } catch (Exception e) {
            Log.w("Rasoi", "Could not take the tap back", e);
        }
    }

    /** Asks the phone to sync and send the latest. False if no phone is in reach. */
    static boolean refresh(Context c) {
        try {
            List<Node> nodes = Tasks.await(Wearable.getNodeClient(c).getConnectedNodes(), 10, TimeUnit.SECONDS);
            for (Node node : nodes) {
                Tasks.await(Wearable.getMessageClient(c).sendMessage(node.getId(), WristView.REFRESH, new byte[0]),
                        10, TimeUnit.SECONDS);
            }
            return !nodes.isEmpty();
        } catch (Exception e) {
            Log.w("Rasoi", "Could not reach the phone", e);
            return false;
        }
    }
}
