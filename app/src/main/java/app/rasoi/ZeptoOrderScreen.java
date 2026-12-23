package app.rasoi;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import app.rasoi.core.Dates;
import app.rasoi.core.Mcp;
import app.rasoi.core.Zepto;
import app.rasoi.core.ZeptoOrder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.json.JSONArray;

/**
 * A Zepto order from the list to buy: address, products, way of paying, then Zepto's own total.
 * Nothing is ordered until the last button, and that is pressed once per order: after a press with
 * no clear answer, no further order can be made until the person has looked at Zepto.
 */
final class ZeptoOrderScreen {
    private static final int MOST = 40;
    private static final String PENDING = "zorderPending";

    /** An order is on its way; outlives the screen, so that it cannot be sent twice. */
    private static boolean placing;

    private final MainActivity app;
    private final Ui ui;
    private final ZeptoScreen zepto;
    private final Handler handler = new Handler();
    private final Map<String, String> layouts = new LinkedHashMap<String, String>();
    private final Map<String, String> amounts;

    private final ZeptoOrder.Notes notes = new ZeptoOrder.Notes() {
        public void answered(String tool, String layout) {
            synchronized (layouts) { layouts.put(tool, layout); }
        }
    };

    /** The items to buy, in list order, each with the amount the week needs (may be empty). */
    ZeptoOrderScreen(MainActivity app, Map<String, String> amounts) {
        this.app = app;
        this.ui = app.ui;
        this.zepto = new ZeptoScreen(app);
        this.amounts = amounts;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("rasoi", Context.MODE_PRIVATE);
    }

    void start() {
        if (app.tour != null) {
            app.toast("Finish the tour first");
            return;
        }
        if (!ZeptoScreen.connected(app)) {
            app.toast("Sign in to Zepto first, then choose Order again");
            zepto.open();
            return;
        }
        if (placing) {
            app.message("Order on its way", "Rasoi is still waiting for Zepto's answer to your order.");
            return;
        }
        if (!prefs(app).getString(PENDING, "").isEmpty()) {
            unsure("The last order try did not get a clear answer.");
            return;
        }
        if (amounts.isEmpty()) {
            app.message("Nothing to order", "The list to buy is empty.");
            return;
        }
        addresses();
    }

    private void addresses() {
        zepto.ask("Reading your addresses...", new ZeptoScreen.Job<List<ZeptoOrder.Address>>() {
            public List<ZeptoOrder.Address> run(Mcp mcp, JSONArray tools) throws Exception {
                return ZeptoOrder.addresses(mcp, tools, notes);
            }
        }, new ZeptoScreen.Then<List<ZeptoOrder.Address>>() {
            public void done(final List<ZeptoOrder.Address> found) {
                keepLayouts();
                if (found.isEmpty()) {
                    app.message("No address found", "Rasoi could not read a saved address from Zepto. Add one "
                            + "in the Zepto app, or tell Claude if you already have one.");
                    return;
                }
                LinearLayout body = body();
                final AlertDialog[] shown = new AlertDialog[1];
                for (final ZeptoOrder.Address a : found) {
                    body.addView(ui.option(a.label, a.text, new View.OnClickListener() {
                        public void onClick(View v) {
                            shown[0].dismiss();
                            search(a);
                        }
                    }));
                }
                shown[0] = dialog("Deliver to", body).setNegativeButton("Cancel", null).show();
            }
        });
    }

    private void search(final ZeptoOrder.Address to) {
        final List<String> items = new ArrayList<String>(amounts.keySet());
        while (items.size() > MOST) items.remove(items.size() - 1);
        zepto.ask("Finding " + items.size() + " items at Zepto...", new ZeptoScreen.Job<List<ZeptoOrder.Match>>() {
            public List<ZeptoOrder.Match> run(Mcp mcp, JSONArray tools) throws Exception {
                ZeptoOrder.choose(mcp, tools, to, notes);
                return ZeptoOrder.search(mcp, tools, items, notes);
            }
        }, new ZeptoScreen.Then<List<ZeptoOrder.Match>>() {
            public void done(List<ZeptoOrder.Match> matches) {
                keepLayouts();
                review(to, matches);
            }
        });
    }

    // ---- what to buy ----

    private void review(final ZeptoOrder.Address to, final List<ZeptoOrder.Match> matches) {
        boolean any = false;
        for (ZeptoOrder.Match m : matches) any |= !m.products.isEmpty();
        if (!any) {
            app.message("No products found", "Rasoi could not read any product from Zepto's answers. A note of "
                    + "their layout is on your sync sheet: tell Claude.");
            return;
        }
        final LinearLayout body = body();
        fillReview(body, matches);
        final AlertDialog shown = dialog("Check the products", body).setNegativeButton("Cancel", null)
                .setPositiveButton("Continue", null).show();
        shown.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                for (ZeptoOrder.Match m : matches) {
                    if (m.wanted()) {
                        shown.dismiss();
                        cart(to, matches);
                        return;
                    }
                }
                app.toast("Pick at least one item");
            }
        });
    }

    private void fillReview(final LinearLayout body, final List<ZeptoOrder.Match> matches) {
        body.removeAllViews();
        body.addView(ui.text("One pack each to start. Tap a product to change it.", 13, Ui.MUTED));
        // For a small order: clear the lot, then tap the few to keep.
        boolean some = false;
        for (ZeptoOrder.Match m : matches) some |= m.wanted();
        final boolean any = some;
        body.addView(ui.button(any ? "Leave all out" : "Put all back", false, new View.OnClickListener() {
            public void onClick(View v) {
                for (ZeptoOrder.Match m : matches) m.packs = any ? 0 : 1;
                fillReview(body, matches);
            }
        }), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        List<String> missing = new ArrayList<String>();
        for (final ZeptoOrder.Match m : matches) {
            if (m.products.isEmpty()) {
                missing.add(m.query);
                continue;
            }
            String need = amounts.get(m.query);
            String title = m.query + (need == null || need.isEmpty() ? "" : " · you need " + need);
            body.addView(ui.option(title, m.packs == 0 ? "Left out" : m.product().describe(),
                    new View.OnClickListener() {
                        public void onClick(View v) { change(body, matches, m); }
                    }));
            if (m.packs > 0) {
                body.addView(ui.stepper(m.packs + (m.packs == 1 ? " pack" : " packs"), new View.OnClickListener() {
                    public void onClick(View v) {
                        m.packs--;
                        fillReview(body, matches);
                    }
                }, new View.OnClickListener() {
                    public void onClick(View v) {
                        if (m.packs < 10) m.packs++;
                        fillReview(body, matches);
                    }
                }), new LinearLayout.LayoutParams(ui.dp(120), LinearLayout.LayoutParams.WRAP_CONTENT));
            }
        }
        if (!missing.isEmpty()) {
            body.addView(ui.text("Not found at Zepto: " + android.text.TextUtils.join(", ", missing), 13, Ui.MUTED));
        }
        int left = amounts.size() - matches.size();
        if (left > 0) body.addView(ui.text(left + " more items are left for another order.", 13, Ui.MUTED));
    }

    private void change(final LinearLayout body, final List<ZeptoOrder.Match> matches, final ZeptoOrder.Match m) {
        String[] names = new String[m.products.size() + 1];
        for (int i = 0; i < m.products.size(); i++) names[i] = m.products.get(i).describe();
        names[names.length - 1] = "Leave " + m.query + " out";
        new AlertDialog.Builder(app).setTitle(m.query).setItems(names, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                if (which == m.products.size()) {
                    m.packs = 0;
                } else {
                    m.pick = which;
                    if (m.packs == 0) m.packs = 1;
                }
                fillReview(body, matches);
            }
        }).show();
    }

    // ---- paying ----

    private String device() {
        String id = prefs(app).getString("zeptoDevice", "");
        if (id.isEmpty()) {
            id = UUID.randomUUID().toString();
            prefs(app).edit().putString("zeptoDevice", id).apply();
        }
        return id;
    }

    private void cart(final ZeptoOrder.Address to, final List<ZeptoOrder.Match> matches) {
        final String device = device();
        zepto.ask("Filling the cart...", new ZeptoScreen.Job<ZeptoOrder.Payments>() {
            public ZeptoOrder.Payments run(Mcp mcp, JSONArray tools) throws Exception {
                ZeptoOrder.choose(mcp, tools, to, notes);
                ZeptoOrder.fill(mcp, tools, device, matches, notes);
                return ZeptoOrder.payments(mcp, tools, notes);
            }
        }, new ZeptoScreen.Then<ZeptoOrder.Payments>() {
            public void done(ZeptoOrder.Payments ways) {
                keepLayouts();
                pay(to, matches, ways);
            }
        });
    }

    private void pay(final ZeptoOrder.Address to, final List<ZeptoOrder.Match> matches, ZeptoOrder.Payments ways) {
        LinearLayout body = body();
        final AlertDialog[] shown = new AlertDialog[1];
        for (final String way : ways.offered) {
            body.addView(ui.option(name(way), ZeptoOrder.COD.equals(way) ? "Pay when it arrives"
                    : "Zepto gives a payment page after you place the order", new View.OnClickListener() {
                        public void onClick(View v) {
                            shown[0].dismiss();
                            total(to, matches, way);
                        }
                    }));
        }
        if (!ways.text.isEmpty()) body.addView(ui.text("Zepto says:\n" + ways.text, 12, Ui.MUTED));
        shown[0] = dialog(ways.offered.isEmpty() ? "No way to pay here" : "How to pay", body)
                .setNegativeButton("Cancel", null).show();
    }

    private static String name(String way) {
        return ZeptoOrder.COD.equals(way) ? "Cash on delivery" : "Pay online";
    }

    private void total(final ZeptoOrder.Address to, final List<ZeptoOrder.Match> matches, final String way) {
        zepto.ask("Getting the total...", new ZeptoScreen.Job<ZeptoOrder.Preview>() {
            public ZeptoOrder.Preview run(Mcp mcp, JSONArray tools) throws Exception {
                ZeptoOrder.choose(mcp, tools, to, notes);
                return ZeptoOrder.preview(mcp, tools, way, to, notes);
            }
        }, new ZeptoScreen.Then<ZeptoOrder.Preview>() {
            public void done(ZeptoOrder.Preview preview) {
                keepLayouts();
                confirm(to, matches, way, preview);
            }
        });
    }

    // ---- the order ----

    private void confirm(final ZeptoOrder.Address to, List<ZeptoOrder.Match> matches, final String way,
            final ZeptoOrder.Preview preview) {
        final boolean known = preview.total > 0;
        LinearLayout body = body();
        for (ZeptoOrder.Match m : matches) {
            if (!m.wanted()) continue;
            ZeptoOrder.Product p = m.product();
            String detail = m.packs + (m.packs == 1 ? " pack" : " packs");
            if (!p.pack.isEmpty()) detail = p.pack + " · " + detail;
            if (p.price >= 0 && m.packs > 1) detail += " × " + ZeptoOrder.rupees(p.price);
            body.addView(line(p.name, detail, p.price < 0 ? "" : ZeptoOrder.rupees(p.price * m.packs)));
        }
        body.addView(rule());
        String toPay = known ? ZeptoOrder.rupees(preview.total) : "";
        summary(body, preview.text, toPay);
        if (known) {
            LinearLayout pay = ui.row();
            pay.setBackground(ui.fill(Ui.TINT, 14));
            pay.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
            pay.addView(ui.medium("To pay", 18, Ui.ON_TINT), Ui.weight());
            pay.addView(ui.medium(toPay, 20, Ui.ON_TINT));
            LinearLayout.LayoutParams p = Ui.match();
            p.setMargins(0, ui.dp(10), 0, ui.dp(6));
            body.addView(pay, p);
        } else {
            body.addView(note("Rasoi could not read the total, so it will not place this order. Order in the "
                    + "Zepto app instead, and tell Claude.", 14, Ui.TEXT));
        }
        body.addView(line("Deliver to: " + to.label, to.text, ""));
        body.addView(line("Payment: " + name(way), "", ""));
        if (known) body.addView(note("Rasoi cannot cancel an order once placed.", 13, Ui.TEXT));
        AlertDialog.Builder b = dialog(known ? "Place this order?" : "No total", body)
                .setNegativeButton(known ? "Cancel" : "Close", null);
        if (known) {
            final String about = ZeptoOrder.rupees(preview.total) + " to " + to.label;
            b.setPositiveButton("Place order · " + ZeptoOrder.rupees(preview.total),
                    new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int which) { place(to, way, about); }
                    });
        }
        b.show();
    }

    private void place(final ZeptoOrder.Address to, final String way, final String about) {
        if (placing || !prefs(app).getString(PENDING, "").isEmpty()) return;
        // Written before anything is sent: if the phone dies now, the next try still asks first.
        if (!prefs(app).edit().putString(PENDING, Dates.today() + ", " + about).commit()) return;
        placing = true;
        final Context c = app.getApplicationContext();
        ProgressBar spinner = new ProgressBar(app);
        spinner.setPadding(0, ui.dp(16), 0, ui.dp(8));
        final AlertDialog wait = new AlertDialog.Builder(app).setTitle("Placing your order...").setView(spinner)
                .setCancelable(false).show();
        new Thread(new Runnable() {
            public void run() {
                ZeptoOrder.Placed placed = null;
                String problem = null;
                try {
                    // Not through ask(): that one tries again after renewing the sign-in.
                    placed = zepto.once(new ZeptoScreen.Job<ZeptoOrder.Placed>() {
                        public ZeptoOrder.Placed run(Mcp mcp, JSONArray tools) throws Exception {
                            ZeptoOrder.choose(mcp, tools, to, null);
                            return ZeptoOrder.place(mcp, tools, way, to, notes);
                        }
                    });
                    prefs(c).edit().remove(PENDING).commit();
                } catch (Exception e) {
                    Log.w("Rasoi", "Order not confirmed", e);
                    problem = e instanceof ZeptoOrder.NotPlaced ? "Zepto said: " + e.getMessage()
                            : "The connection to Zepto failed before a clear answer came.";
                }
                final ZeptoOrder.Placed done = placed;
                final String failed = problem;
                handler.post(new Runnable() {
                    public void run() {
                        placing = false;
                        if (app.isFinishing() || app.isDestroyed()) return;
                        wait.dismiss();
                        keepLayouts();
                        if (done == null) unsure(failed);
                        else placed(done);
                    }
                });
            }
        }).start();
    }

    private void placed(final ZeptoOrder.Placed done) {
        LinearLayout body = body();
        body.addView(line("Order " + done.orderId, "", ""));
        body.addView(rule());
        summary(body, done.text, "");
        body.addView(note("When it arrives, bring it into At home from Zepto orders. To change or cancel it, use "
                + "the Zepto app or Zepto's support.", 14, Ui.TEXT));
        AlertDialog.Builder b = dialog(done.payLink.isEmpty() ? "Order placed" : "Order placed: pay now", body)
                .setNegativeButton("Close", null);
        if (!done.payLink.isEmpty()) {
            b.setPositiveButton("Open payment page", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    try {
                        app.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(done.payLink)));
                    } catch (Exception e) {
                        app.message("Could not open it", done.payLink);
                    }
                }
            });
        }
        b.setCancelable(false).show();
    }

    /** After a try with no clear answer: look first, and only the person can clear it. */
    private void unsure(String why) {
        new AlertDialog.Builder(app).setTitle("Check Zepto before ordering again")
                .setMessage(why + "\n\nTry: " + prefs(app).getString(PENDING, "") + ". The order may or may not "
                        + "have gone through. Look in the Zepto app or at your recent orders.")
                .setPositiveButton("Show recent orders", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { recent(); }
                })
                .setNeutralButton("There is no order", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        app.confirm("No such order in Zepto?", "Yes, none", new Runnable() {
                            public void run() {
                                prefs(app).edit().remove(PENDING).apply();
                                app.toast("Cleared. You can order again");
                            }
                        });
                    }
                })
                .setNegativeButton("Close", null).show();
    }

    private void recent() {
        zepto.ask("Reading your recent orders...", new ZeptoScreen.Job<List<Zepto.Order>>() {
            public List<Zepto.Order> run(Mcp mcp, JSONArray tools) throws Exception {
                return Zepto.orders(mcp, tools);
            }
        }, new ZeptoScreen.Then<List<Zepto.Order>>() {
            public void done(List<Zepto.Order> orders) {
                StringBuilder s = new StringBuilder();
                for (int i = 0; i < orders.size() && i < 6; i++) s.append(orders.get(i).label).append("\n\n");
                if (s.length() == 0) s.append("Rasoi could not read any orders. Look in the Zepto app.");
                app.message("Recent Zepto orders", s.toString().trim());
            }
        });
    }

    // ---- small helpers ----

    /** What it is with a quiet line under it, and an amount on the right; either may be empty. */
    private LinearLayout line(String title, String detail, String amount) {
        LinearLayout row = ui.row();
        row.setGravity(Gravity.TOP);
        row.setPadding(0, ui.dp(6), 0, ui.dp(6));
        LinearLayout words = ui.column();
        words.addView(ui.medium(title, 14, Ui.TEXT));
        if (!detail.isEmpty()) words.addView(ui.text(detail, 12, Ui.MUTED));
        row.addView(words, Ui.weight());
        if (!amount.isEmpty()) row.addView(amount(amount, Ui.TEXT));
        return row;
    }

    private TextView amount(String amount, int color) {
        TextView t = ui.medium(amount, 14, color);
        t.setPadding(ui.dp(12), 0, 0, 0);
        return t;
    }

    private View rule() {
        View v = new View(app);
        v.setBackgroundColor(Ui.OUTLINE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                Math.max(1, ui.dp(1)));
        p.setMargins(0, ui.dp(6), 0, ui.dp(6));
        v.setLayoutParams(p);
        return v;
    }

    private TextView note(String words, int sp, int color) {
        TextView t = ui.text(words, sp, color);
        t.setPadding(0, ui.dp(6), 0, ui.dp(6));
        return t;
    }

    /** Zepto's bill lines, then all else it said; its own "To pay" is left to the large one, if the same. */
    private void summary(LinearLayout body, String text, String toPay) {
        ZeptoOrder.Bill bill = ZeptoOrder.bill(text);
        for (String[] b : bill.lines) {
            if (b[0].equalsIgnoreCase("To pay") && b[1].replace(",", "").equals(toPay)) continue;
            LinearLayout row = ui.row();
            row.setPadding(0, ui.dp(3), 0, ui.dp(3));
            row.addView(ui.text(b[0], 14, Ui.MUTED), Ui.weight());
            row.addView(amount(b[1], Ui.TEXT));
            body.addView(row);
        }
        if (!bill.rest.isEmpty()) {
            body.addView(note("Zepto says:\n" + android.text.TextUtils.join("\n", bill.rest), 12, Ui.MUTED));
        }
    }

    private LinearLayout body() {
        LinearLayout body = ui.column();
        body.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4));
        return body;
    }

    private AlertDialog.Builder dialog(String title, LinearLayout body) {
        ScrollView scroll = new ScrollView(app);
        scroll.addView(body);
        return new AlertDialog.Builder(app).setTitle(title).setView(scroll);
    }

    /** What Zepto's answers looked like (no contents) goes to the sync sheet. */
    private void keepLayouts() {
        synchronized (layouts) {
            if (layouts.isEmpty()) return;
            try {
                for (Map.Entry<String, String> e : layouts.entrySet()) {
                    ZeptoOrder.note(app.store, e.getKey(), e.getValue());
                }
            } catch (org.json.JSONException e) {
                throw new IllegalStateException(e);
            }
            layouts.clear();
        }
        app.changed();
    }
}
