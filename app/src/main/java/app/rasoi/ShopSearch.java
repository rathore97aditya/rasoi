package app.rasoi;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import app.rasoi.core.Shops;
import java.util.ArrayList;
import java.util.List;

/** Opens a shop on its search for one item; adding it to the cart is done there. */
final class ShopSearch {
    private ShopSearch() { }

    private static List<Shops.Shop> picked(MainActivity app) {
        return Shops.picked(app.prefs.getString("shops", ""));
    }

    /** One picked shop opens at once; several are offered by name. */
    static void open(final MainActivity app, final List<String> list, final String item) {
        if (app.tour != null) return;
        final List<Shops.Shop> shops = picked(app);
        if (shops.size() == 1) {
            ShopWalk.start(app, shops.get(0), list, item);
            return;
        }
        String[] names = new String[shops.size()];
        for (int i = 0; i < names.length; i++) names[i] = shops.get(i).name;
        new AlertDialog.Builder(app).setTitle("Search for " + item)
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { ShopWalk.start(app, shops.get(which), list, item); }
                })
                .setNeutralButton("Choose shops", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { choose(app); }
                })
                .show();
    }

    static void choose(final MainActivity app) {
        List<Shops.Shop> now = picked(app);
        String[] names = new String[Shops.ALL.length];
        final boolean[] on = new boolean[Shops.ALL.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = Shops.ALL[i].name;
            on[i] = now.contains(Shops.ALL[i]);
        }
        new AlertDialog.Builder(app).setTitle("Shops to search")
                .setMultiChoiceItems(names, on, new DialogInterface.OnMultiChoiceClickListener() {
                    public void onClick(DialogInterface d, int which, boolean ticked) { on[which] = ticked; }
                })
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        List<String> ids = new ArrayList<String>();
                        for (int i = 0; i < on.length; i++) if (on[i]) ids.add(Shops.ALL[i].id);
                        if (ids.isEmpty()) {
                            app.toast("Kept as before: at least one shop is needed");
                            return;
                        }
                        app.prefs.edit().putString("shops", android.text.TextUtils.join(",", ids)).apply();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** The shop's app on the search, else the app as it opens, else the browser. */
    static void go(Activity app, Shops.Shop shop, String item) {
        // A shop's app may open on its front page; the name is then ready to paste.
        ClipboardManager clipboard = (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("item", item));
        toast(app, "Copied \"" + item + "\", paste it if the search is empty");
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(shop.appUrl(item)));
        for (String own : shop.apps) {
            try {
                app.startActivity(new Intent(view).setPackage(own));
                return;
            } catch (ActivityNotFoundException e) {
                // Not installed, or it does not take this link.
            }
        }
        for (String own : shop.apps) {
            Intent launch = app.getPackageManager().getLaunchIntentForPackage(own);
            if (launch != null) {
                app.startActivity(launch);
                return;
            }
        }
        try {
            app.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(shop.url(item)))
                    .addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException e) {
            toast(app, "No app can open " + shop.name);
        }
    }

    private static void toast(Activity app, String text) {
        android.widget.Toast.makeText(app, text, android.widget.Toast.LENGTH_SHORT).show();
    }
}
