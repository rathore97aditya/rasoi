package app.rasoi;

import app.rasoi.core.WristView;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.WearableListenerService;

/** Woken by the watch, even when Rasoi is closed. Both calls arrive off the main thread. */
public class WatchService extends WearableListenerService {
    @Override
    public void onDataChanged(DataEventBuffer events) {
        if (WatchLink.collect(this)) {
            WatchLink.sync(this);
            WatchLink.send(this, false);
        }
    }

    @Override
    public void onMessageReceived(MessageEvent message) {
        if (!WristView.REFRESH.equals(message.getPath())) return;
        WatchLink.collect(this);
        // What is here goes at once; what the other phone changed follows.
        WatchLink.send(this, true);
        WatchLink.sync(this);
        WatchLink.send(this, false);
    }
}
