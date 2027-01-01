package app.rasoi.wear;

import androidx.wear.tiles.TileService;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.WearableListenerService;

public class WatchListener extends WearableListenerService {
    @Override
    public void onDataChanged(DataEventBuffer events) {
        TileService.getUpdater(this).requestUpdate(RasoiTile.class);
    }
}
