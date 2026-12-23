package app.rasoi;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.view.View;
import android.widget.RemoteViews;
import app.rasoi.core.Dates;
import app.rasoi.core.Glance;
import app.rasoi.core.Store;
import java.io.File;
import java.util.Calendar;

/** The Home screen widget. It reads the saved data; it never writes it. */
public class Widget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        draw(context, manager, ids);
    }

    /** After the plan changes, and as meals pass. */
    static void refresh(Context c) {
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        if (manager == null) return;
        int[] ids = manager.getAppWidgetIds(new ComponentName(c, Widget.class));
        if (ids.length > 0) draw(c, manager, ids);
    }

    private static void draw(Context c, AppWidgetManager manager, int[] ids) {
        RemoteViews views = new RemoteViews(c.getPackageName(), R.layout.widget);
        try {
            Store store = new Store();
            File file = new File(c.getFilesDir(), "rasoi.json");
            if (file.exists()) store.load(Files.read(file));
            Glance glance = Glance.of(store, Dates.today(), Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
            views.setTextViewText(R.id.widget_when, glance.when);
            views.setTextViewText(R.id.widget_dishes, glance.dishes);
            views.setTextViewText(R.id.widget_soak, glance.soak);
            views.setViewVisibility(R.id.widget_soak, glance.soak.isEmpty() ? View.GONE : View.VISIBLE);
        } catch (Exception e) {
            Log.e("Rasoi", "Widget failed", e);
            views.setTextViewText(R.id.widget_when, "Rasoi");
            views.setTextViewText(R.id.widget_dishes, "Tap to open");
        }
        views.setOnClickPendingIntent(R.id.widget, PendingIntent.getActivity(c, 2,
                new Intent(c, MainActivity.class).setAction(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        manager.updateAppWidget(ids, views);
    }
}
