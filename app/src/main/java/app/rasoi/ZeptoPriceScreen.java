package app.rasoi;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import app.rasoi.core.Mcp;
import app.rasoi.core.ZeptoOrder;
import app.rasoi.core.ZeptoPrices;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;

/**
 * Zepto's price under each item of the list to buy. Read when the person asks, kept only until the
 * app is closed, and never synced: it depends on the address and changes through the day.
 */
final class ZeptoPriceScreen {
    private static final int MOST = 40;

    /** What the list needs of one item, in a base unit. */
    static final class Need {
        final double qty;
        final String unit;

        Need(double qty, String unit) {
            this.qty = qty;
            this.unit = unit;
        }
    }

    /** What Zepto last answered, for every screen drawn since. */
    private static final Map<String, List<ZeptoPrices.Offer>> found =
            new LinkedHashMap<String, List<ZeptoPrices.Offer>>();
    private static String where = "", when = "";

    private final MainActivity app;
    private final Ui ui;

    ZeptoPriceScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("rasoi", Context.MODE_PRIVATE);
    }

    private String chosen(String item) {
        return prefs(app).getString("zeptoPick." + item.toLowerCase(Locale.US), "");
    }

    private void choose(String item, String key) {
        prefs(app).edit().putString("zeptoPick." + item.toLowerCase(Locale.US), key).apply();
    }

    /** "-" as the choice means the person wants no price for it. */
    private ZeptoPrices.Quote quote(String item, Need need) {
        List<ZeptoPrices.Offer> offers = found.get(item);
        String chosen = chosen(item);
        if (offers == null || chosen.equals("-")) return null;
        return ZeptoPrices.pick(item, need.qty, need.unit, offers, chosen);
    }

    // ---- at the top of the list ----

    View header(final Map<String, Need> needs) {
        if (!ZeptoScreen.connected(app)) found.clear();
        if (found.isEmpty()) {
            TextView check = ui.button("Zepto prices", false, new View.OnClickListener() {
                public void onClick(View v) { check(needs); }
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            p.setMargins(0, 0, 0, ui.dp(10));
            check.setLayoutParams(p);
            return check;
        }
        double total = 0;
        int priced = 0, rough = 0, unchecked = 0;
        for (Map.Entry<String, Need> e : needs.entrySet()) {
            if (!found.containsKey(e.getKey())) {
                unchecked++;
                continue;
            }
            ZeptoPrices.Quote q = quote(e.getKey(), e.getValue());
            if (q == null) continue;
            total += q.cost();
            priced++;
            if (!q.sized) rough++;
        }
        LinearLayout card = ui.section("Zepto · " + where + " · " + when);
        card.addView(ui.medium(ZeptoOrder.rupees(total) + " for " + priced + " of " + needs.size() + " items",
                18, Ui.TEXT));
        String note = "Item prices only, without delivery or other fees. Check the product under each item.";
        if (rough > 0) note += " " + rough + " priced as one pack, as the size could not be compared.";
        if (unchecked > 0) note += " " + unchecked + " not checked yet.";
        card.addView(ui.text(note, 12, Ui.MUTED));
        LinearLayout row = ui.row();
        row.setPadding(0, ui.dp(8), 0, ui.dp(4));
        row.addView(ui.button("Refresh", false, new View.OnClickListener() {
            public void onClick(View v) { check(needs); }
        }));
        TextView other = ui.button("Change address", false, new View.OnClickListener() {
            public void onClick(View v) {
                prefs(app).edit().remove("zeptoPriceAddress").remove("zeptoPriceAddressName").apply();
                check(needs);
            }
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(ui.dp(8), 0, 0, 0);
        row.addView(other, p);
        card.addView(row);
        return card;
    }

    // ---- under one item ----

    /** Null until Zepto has been asked about this item. */
    View under(final String item, final Need need) {
        if (!found.containsKey(item)) return null;
        ZeptoPrices.Quote q = quote(item, need);
        String words;
        if (q == null) {
            words = found.get(item).isEmpty() ? "Zepto: nothing found"
                    : chosen(item).equals("-") ? "Zepto: left out · change" : "Zepto: no close match · choose";
        } else {
            words = "Zepto " + ZeptoOrder.rupees(q.cost()) + " · " + (q.packs > 1 ? q.packs + " × " : "")
                    + q.offer.describe() + (q.sized ? "" : " (1 pack)");
        }
        TextView t = ui.text(words, 12, Ui.PRIMARY);
        t.setPadding(0, ui.dp(2), 0, ui.dp(4));
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { options(item, need); }
        });
        return t;
    }

    /** Every product Zepto gave, the ones that look right first. */
    private void options(final String item, final Need need) {
        List<ZeptoPrices.Offer> all = found.get(item);
        if (all == null || all.isEmpty()) return;
        final List<ZeptoPrices.Offer> order = new ArrayList<ZeptoPrices.Offer>(ZeptoPrices.fitting(item, all));
        for (ZeptoPrices.Offer o : all) if (!order.contains(o)) order.add(o);
        String[] names = new String[order.size() + 1];
        for (int i = 0; i < order.size(); i++) {
            ZeptoPrices.Offer o = order.get(i);
            names[i] = o.describe() + " · " + ZeptoOrder.rupees(o.price) + (o.ad ? " · Ad" : "");
        }
        names[order.size()] = "None of these";
        new AlertDialog.Builder(app).setTitle(item)
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        choose(item, which == order.size() ? "-" : order.get(which).key());
                        app.redraw();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    // ---- asking Zepto ----

    private void check(final Map<String, Need> needs) {
        if (app.tour != null) {
            app.toast("Finish the tour first");
            return;
        }
        ZeptoScreen zepto = new ZeptoScreen(app);
        if (!ZeptoScreen.connected(app)) {
            app.toast("Sign in to Zepto first, then tap Zepto prices again");
            zepto.open();
            return;
        }
        String id = prefs(app).getString("zeptoPriceAddress", "");
        if (id.isEmpty()) askAddress(zepto, needs);
        else search(zepto, needs, id, prefs(app).getString("zeptoPriceAddressName", "Address"));
    }

    private void askAddress(final ZeptoScreen zepto, final Map<String, Need> needs) {
        zepto.ask("Reading your addresses...", new ZeptoScreen.Job<List<ZeptoOrder.Address>>() {
            public List<ZeptoOrder.Address> run(Mcp mcp, JSONArray tools) throws Exception {
                return ZeptoOrder.addresses(mcp, tools, null);
            }
        }, new ZeptoScreen.Then<List<ZeptoOrder.Address>>() {
            public void done(List<ZeptoOrder.Address> places) {
                if (places.isEmpty()) {
                    app.message("No address found", "Rasoi could not read a saved address from Zepto. Add one "
                            + "in the Zepto app first.");
                    return;
                }
                LinearLayout body = ui.column();
                body.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4));
                final AlertDialog[] shown = new AlertDialog[1];
                for (final ZeptoOrder.Address a : places) {
                    body.addView(ui.option(a.label, a.text, new View.OnClickListener() {
                        public void onClick(View v) {
                            shown[0].dismiss();
                            prefs(app).edit().putString("zeptoPriceAddress", a.id)
                                    .putString("zeptoPriceAddressName", a.label).apply();
                            search(zepto, needs, a.id, a.label);
                        }
                    }));
                }
                ScrollView scroll = new ScrollView(app);
                scroll.addView(body);
                shown[0] = new AlertDialog.Builder(app).setTitle("Prices for which address?").setView(scroll)
                        .setNegativeButton("Cancel", null).show();
            }
        });
    }

    private void search(ZeptoScreen zepto, Map<String, Need> needs, final String id, final String label) {
        final List<String> items = new ArrayList<String>(needs.keySet());
        while (items.size() > MOST) items.remove(items.size() - 1);
        final Context c = app.getApplicationContext();
        zepto.ask("Checking " + items.size() + " items at Zepto...",
                new ZeptoScreen.Job<Map<String, List<ZeptoPrices.Offer>>>() {
            public Map<String, List<ZeptoPrices.Offer>> run(Mcp mcp, JSONArray tools) throws Exception {
                try {
                    ZeptoOrder.choose(mcp, tools, new ZeptoOrder.Address(id, label, ""), null);
                } catch (Mcp.Refused e) {
                    throw e;
                } catch (IOException e) {
                    // The address may be gone from Zepto: ask again next time.
                    prefs(c).edit().remove("zeptoPriceAddress").apply();
                    throw e;
                }
                Map<String, List<ZeptoPrices.Offer>> out = new LinkedHashMap<String, List<ZeptoPrices.Offer>>();
                for (String item : items) {
                    try {
                        out.put(item, ZeptoPrices.search(mcp, item));
                    } catch (IOException e) {
                        // Show what was found before Zepto stopped answering.
                        if (out.isEmpty()) throw e;
                        break;
                    }
                }
                return out;
            }
        }, new ZeptoScreen.Then<Map<String, List<ZeptoPrices.Offer>>>() {
            public void done(Map<String, List<ZeptoPrices.Offer>> answers) {
                found.clear();
                found.putAll(answers);
                where = label;
                when = new SimpleDateFormat("d MMM, h:mm a", Locale.US).format(new Date());
                app.redraw();
            }
        });
    }
}
