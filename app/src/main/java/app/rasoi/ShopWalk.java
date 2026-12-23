package app.rasoi;

import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import app.rasoi.core.Shops;
import app.rasoi.core.Walk;
import java.util.List;

/**
 * The Next button: after a search opens in a shop, a notification opens the next item's search,
 * so the list can be gone through without coming back to Rasoi.
 */
final class ShopWalk {
    static final String NEXT = "app.rasoi.NEXT", STOP = "app.rasoi.STOP_WALK";
    static final int ASK = 42;
    private static final int NOTE = 8;
    private static final String PERMISSION = "android.permission.POST_NOTIFICATIONS";

    /** A search waiting for the answer to Android's notification question. */
    private static Walk waiting;

    private ShopWalk() { }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("rasoi", Context.MODE_PRIVATE);
    }

    /** Opens the first search, asking once for notifications if the Next button needs them. */
    static void start(final MainActivity app, Shops.Shop shop, List<String> list, String item) {
        final Walk walk = Walk.from(shop.id, list, item);
        if (walk.more() && Build.VERSION.SDK_INT >= 33
                && app.checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED
                && !prefs(app).getBoolean("walkAsked", false)) {
            prefs(app).edit().putBoolean("walkAsked", true).apply();
            new AlertDialog.Builder(app).setTitle("Next item button")
                    .setMessage("Rasoi can put a Next button in your notifications, so the next item's search is "
                            + "one tap away without coming back here. Android will ask you to allow notifications.")
                    .setPositiveButton("Continue", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int which) {
                            waiting = walk;
                            app.requestPermissions(new String[] {PERMISSION}, ASK);
                        }
                    })
                    .setNegativeButton("Not now", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int which) { show(app, walk); }
                    })
                    .show();
            return;
        }
        show(app, walk);
    }

    static void answered(MainActivity app) {
        Walk walk = waiting;
        waiting = null;
        if (walk != null) show(app, walk);
    }

    private static Shops.Shop shop(String id) {
        for (Shops.Shop s : Shops.ALL) if (s.id.equals(id)) return s;
        return null;
    }

    /** Searches the walk's item and puts up the button for the one after it. */
    private static void show(android.app.Activity from, Walk walk) {
        Shops.Shop shop = shop(walk.shop);
        if (shop == null) return;
        prefs(from).edit().putString("walk", walk.save()).apply();
        if (walk.more()) {
            Newer.walk(from, NOTE, walk.title(), walk.text(shop.name), button(from, NEXT, walk.at),
                    button(from, STOP, walk.at));
        } else {
            clear(from);
        }
        ShopSearch.go(from, shop, walk.item());
    }

    private static PendingIntent button(Context c, String action, int at) {
        Intent i = new Intent(c, NextActivity.class).setAction(action).putExtra("at", at)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, 2, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void clear(Context c) {
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(NOTE);
    }

    /** A press on the notification. */
    static void press(NextActivity from, String action, int at) {
        Walk walk = Walk.load(prefs(from).getString("walk", null));
        if (STOP.equals(action) || walk == null) {
            clear(from);
            prefs(from).edit().remove("walk").apply();
            return;
        }
        // A second press on the same button must not jump two items.
        if (walk.at != at || !walk.more()) return;
        show(from, walk.next());
    }
}
