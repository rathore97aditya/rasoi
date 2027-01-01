package app.rasoi.wear;

import androidx.wear.protolayout.ActionBuilders;
import androidx.wear.protolayout.ColorBuilders;
import androidx.wear.protolayout.DimensionBuilders;
import androidx.wear.protolayout.LayoutElementBuilders;
import androidx.wear.protolayout.ModifiersBuilders;
import androidx.wear.protolayout.ResourceBuilders;
import androidx.wear.protolayout.TimelineBuilders;
import androidx.wear.tiles.RequestBuilders;
import androidx.wear.tiles.TileBuilders;
import androidx.wear.tiles.TileService;
import app.rasoi.core.WristView;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.ListeningExecutorService;
import com.google.common.util.concurrent.MoreExecutors;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/** The card a swipe away from the watch face: the next meal and how much is left to buy. */
public class RasoiTile extends TileService {
    private static final ListeningExecutorService WORK =
            MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor());

    @Override
    protected ListenableFuture<TileBuilders.Tile> onTileRequest(RequestBuilders.TileRequest request) {
        return WORK.submit(new Callable<TileBuilders.Tile>() {
            public TileBuilders.Tile call() {
                return tile();
            }
        });
    }

    @Override
    protected ListenableFuture<ResourceBuilders.Resources> onTileResourcesRequest(
            RequestBuilders.ResourcesRequest request) {
        return Futures.immediateFuture(new ResourceBuilders.Resources.Builder().setVersion("1").build());
    }

    private TileBuilders.Tile tile() {
        String when = "Rasoi", dishes = "Open Rasoi on your phone once", under = "";
        try {
            Phone.Seen seen = Phone.read(this);
            Calendar c = Calendar.getInstance();
            SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            String today = day.format(c.getTime());
            int hour = c.get(Calendar.HOUR_OF_DAY);
            c.add(Calendar.DAY_OF_MONTH, 1);
            JSONObject next = seen.state == null ? null
                    : WristView.next(seen.state, today, day.format(c.getTime()), hour);
            if (next != null) {
                JSONObject meal = next.getJSONObject("meal");
                when = WristView.mealName(meal.getString("meal"))
                        + (next.getString("date").equals(today) ? " today" : " tomorrow");
                dishes = WristView.dishes(meal);
                int buy = seen.state.getJSONArray("buy").length();
                under = buy == 0 ? "" : buy + " to buy";
                JSONObject now = WristView.day(seen.state, today);
                if (hour >= 17 && now != null && now.has("soak")) under = "Soak " + now.getString("soak");
            }
        } catch (Exception e) {
            android.util.Log.w("Rasoi", "Tile failed", e);
        }

        LayoutElementBuilders.Column.Builder column = new LayoutElementBuilders.Column.Builder()
                .addContent(text(when, 13, 0xFFFFB59C, 1))
                .addContent(gap(6))
                .addContent(text(dishes, 16, 0xFFFFFFFF, 4));
        if (!under.isEmpty()) column.addContent(gap(8)).addContent(text(under, 12, 0xFFBBAAA4, 2));

        LayoutElementBuilders.Box box = new LayoutElementBuilders.Box.Builder()
                .setWidth(DimensionBuilders.expand())
                .setHeight(DimensionBuilders.expand())
                .setModifiers(new ModifiersBuilders.Modifiers.Builder()
                        .setClickable(new ModifiersBuilders.Clickable.Builder()
                                .setId("open")
                                .setOnClick(new ActionBuilders.LaunchAction.Builder()
                                        .setAndroidActivity(new ActionBuilders.AndroidActivity.Builder()
                                                .setPackageName(getPackageName())
                                                .setClassName(WatchActivity.class.getName())
                                                .build())
                                        .build())
                                .build())
                        .setPadding(new ModifiersBuilders.Padding.Builder()
                                .setStart(DimensionBuilders.dp(22))
                                .setEnd(DimensionBuilders.dp(22))
                                .build())
                        .build())
                .addContent(column.build())
                .build();

        return new TileBuilders.Tile.Builder()
                .setResourcesVersion("1")
                // Meals pass even when nothing changes on the phone.
                .setFreshnessIntervalMillis(30 * 60 * 1000L)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(box))
                .build();
    }

    private static LayoutElementBuilders.Text text(String words, int size, int colour, int lines) {
        return new LayoutElementBuilders.Text.Builder()
                .setText(words)
                .setMaxLines(lines)
                .setMultilineAlignment(LayoutElementBuilders.TEXT_ALIGN_CENTER)
                .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE_END)
                .setFontStyle(new LayoutElementBuilders.FontStyle.Builder()
                        .setSize(DimensionBuilders.sp(size))
                        .setColor(ColorBuilders.argb(colour))
                        .build())
                .build();
    }

    private static LayoutElementBuilders.Spacer gap(int height) {
        return new LayoutElementBuilders.Spacer.Builder().setHeight(DimensionBuilders.dp(height)).build();
    }
}
