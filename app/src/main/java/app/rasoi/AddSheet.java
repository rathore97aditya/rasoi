package app.rasoi;

import android.graphics.Typeface;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.rasoi.core.GroceryPlanner;
import app.rasoi.core.Ingredient;
import app.rasoi.core.IngredientParser;
import app.rasoi.core.Item;
import app.rasoi.core.Names;
import app.rasoi.core.Packs;
import app.rasoi.core.Photos;
import app.rasoi.core.Shopping;
import app.rasoi.core.Units;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Picture cards with "ADD +", for putting things on the grocery list or into the pantry. */
final class AddSheet {
    private final MainActivity app;
    private final Ui ui;
    private final boolean pantry;
    private Sheet sheet;
    private LinearLayout results;
    private TextView confirm;
    /** Name to the number of packs chosen, in the order picked. */
    private final Map<String, Integer> chosen = new LinkedHashMap<String, Integer>();
    private final List<String> names = new ArrayList<String>();

    AddSheet(MainActivity app, boolean pantry) {
        this.app = app;
        this.ui = app.ui;
        this.pantry = pantry;
    }

    void show() {
        List<String> seen = new ArrayList<String>();
        for (String name : Names.all(Shopping.known(app.store))) {
            String key = Photos.key(name);
            if (key.isEmpty() || seen.contains(key)) continue;
            seen.add(key);
            names.add(name);
        }
        sheet = new Sheet(app, pantry ? "Add to At home" : "Add to To buy");

        final EditText search = ui.search(pantry ? "Search, or type 2 kg aloo, 1 kg atta" : "Search, or type 2 kg atta", "");
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        LinearLayout.LayoutParams sp = Ui.match();
        sp.setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(6));
        sheet.body.addView(search, sp);
        Ui.watch(search, new Ui.Text() {
            public void changed(String s) { fill(s); }
        });

        if (pantry) {
            LinearLayout ways = ui.row();
            way(ways, "🎤 Speak", new Runnable() {
                public void run() { app.scan.speak(); }
            });
            way(ways, "📄 Invoice", new Runnable() {
                public void run() { app.scan.pick(); }
            });
            if (ScanFlow.canTakePhoto()) {
                way(ways, "📷 Bill", new Runnable() {
                    public void run() { app.scan.takePhoto(); }
                });
            }
            ways.setTag("t-ways");
            sheet.body.addView(ways, Ui.match());
            TextView share = ui.text("Or share a Blinkit, Zepto or Amazon invoice straight to Rasoi.",
                    12, Ui.MUTED);
            share.setPadding(ui.dp(6), ui.dp(4), 0, 0);
            sheet.body.addView(share);
            sheet.body.addView(ui.option("Zepto orders", "Bring in what you already bought",
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            sheet.dialog.dismiss();
                            new ZeptoScreen(app).open();
                        }
                    }));
        }

        results = ui.column();
        sheet.body.addView(results, Ui.match());

        confirm = ui.button("", true, new View.OnClickListener() {
            public void onClick(View v) { commit(); }
        });
        sheet.footer.addView(confirm, Ui.match());
        count();
        fill("");
        sheet.show();
    }

    private void way(LinearLayout row, String label, final Runnable go) {
        LinearLayout.LayoutParams p = Ui.weight();
        p.setMargins(ui.dp(4), ui.dp(2), ui.dp(4), ui.dp(2));
        row.addView(ui.button(label, false, new View.OnClickListener() {
            public void onClick(View v) {
                sheet.dialog.dismiss();
                go.run();
            }
        }), p);
    }

    private void fill(String search) {
        results.removeAllViews();
        String wanted = search.trim().toLowerCase(Locale.US);
        int columns = app.columns(124);
        boolean exact = false;
        // Something with an amount or a comma is a list to add as it is, not a search.
        if (wanted.matches(".*[0-9,].*")) {
            typed(wanted);
            return;
        }
        if (!wanted.isEmpty()) {
            List<View> cells = new ArrayList<View>();
            for (String name : names) {
                if (!name.toLowerCase(Locale.US).contains(wanted)
                        && !Names.canonical(wanted, names).equals(name)) continue;
                exact |= name.equalsIgnoreCase(wanted) || Names.canonical(wanted, names).equals(name);
                cells.add(card(name));
            }
            if (!exact) cells.add(card(wanted, false));
            results.addView(ui.grid(cells, columns), Ui.match());
            return;
        }
        List<View> picked = new ArrayList<View>();
        for (String name : chosen.keySet()) if (!names.contains(name)) picked.add(card(name, false));
        if (!picked.isEmpty()) results.addView(ui.grid(picked, columns), Ui.match());
        for (String category : GroceryPlanner.CATEGORIES) {
            List<View> cells = new ArrayList<View>();
            for (String name : names) if (GroceryPlanner.category(name).equals(category)) cells.add(card(name));
            if (cells.isEmpty()) continue;
            TextView heading = ui.heading(category);
            heading.setPadding(ui.dp(6), ui.dp(12), 0, ui.dp(2));
            results.addView(heading);
            results.addView(ui.grid(cells, columns), Ui.match());
        }
    }

    private void typed(String words) {
        final List<Ingredient> items = Shopping.parseList(words, Shopping.known(app.store));
        if (items.isEmpty()) return;
        StringBuilder label = new StringBuilder("Add ");
        for (Ingredient i : items) {
            label.append(label.length() == 4 ? "" : ", ").append(IngredientParser.format(i));
        }
        LinearLayout.LayoutParams p = Ui.match();
        p.setMargins(ui.dp(4), ui.dp(8), ui.dp(4), 0);
        results.addView(ui.button(label.toString(), true, new View.OnClickListener() {
            public void onClick(View v) {
                sheet.dialog.dismiss();
                List<Ingredient> all = picks();
                all.addAll(items);
                take(all);
            }
        }), p);
    }

    private View card(String name) {
        return card(name, true);
    }

    private View card(final String name, boolean photo) {
        LinearLayout card = ui.column();
        card.setBackground(ui.fill(Ui.CARD, 14));
        card.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        card.addView(app.images.tile(name, 14, photo),
                new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(84)));
        TextView title = ui.text(name, 13, Ui.TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(ui.dp(2), ui.dp(4), 0, 0);
        card.addView(title);
        Ingredient pack = Packs.pack(name);
        TextView size = ui.text(amount(pack.qty, pack.unit), 12, Ui.MUTED);
        size.setPadding(ui.dp(2), 0, 0, ui.dp(4));
        card.addView(size);
        FrameLayout control = new FrameLayout(app);
        card.addView(control, Ui.match());
        control(control, name);
        return card;
    }

    private static String amount(double qty, String unit) {
        return Units.number(qty) + (unit.isEmpty() ? "" : " " + unit);
    }

    /** "ADD +" until it is picked, then "− amount +". Only this card is redrawn. */
    private void control(final FrameLayout slot, final String name) {
        slot.removeAllViews();
        Integer n = chosen.get(name);
        if (n == null) {
            slot.addView(ui.addPill(new View.OnClickListener() {
                public void onClick(View v) { set(slot, name, 1); }
            }));
            return;
        }
        final int count = n;
        Ingredient pack = Packs.pack(name);
        slot.addView(ui.stepper(amount(pack.qty * count, pack.unit), new View.OnClickListener() {
            public void onClick(View v) { set(slot, name, count - 1); }
        }, new View.OnClickListener() {
            public void onClick(View v) { set(slot, name, count + 1); }
        }));
    }

    private void set(FrameLayout slot, String name, int n) {
        if (n <= 0) chosen.remove(name);
        else chosen.put(name, n);
        control(slot, name);
        count();
    }

    private void count() {
        int n = chosen.size();
        confirm.setText(n == 0 ? "Nothing picked yet" : "Add " + n + (n == 1 ? " item" : " items"));
        confirm.setEnabled(n > 0);
        confirm.setAlpha(n > 0 ? 1f : 0.45f);
    }

    /** What was picked with "ADD +". */
    private List<Ingredient> picks() {
        List<Ingredient> items = new ArrayList<Ingredient>();
        for (Map.Entry<String, Integer> e : chosen.entrySet()) {
            Ingredient pack = Packs.pack(e.getKey());
            items.add(new Ingredient(e.getKey(), pack.qty * e.getValue(), pack.unit));
        }
        return items;
    }

    private void commit() {
        sheet.dialog.dismiss();
        take(picks());
    }

    private void take(List<Ingredient> items) {
        if (pantry) {
            // A typed list is shown first, so a misread line can be put right.
            if (items.size() > 1) app.scan.review(items, "Untick or correct anything that is wrong.");
            else app.scan.add(items);
            return;
        }
        try {
            for (Ingredient i : items) addExtra(i);
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
        app.changed();
        app.toast("Added to the list: " + (items.size() == 1 ? IngredientParser.format(items.get(0))
                : items.size() + " items"));
    }

    /** Adds to a line already waiting on the list instead of making a second one. */
    private void addExtra(Ingredient i) throws org.json.JSONException {
        for (Item x : app.store.extras()) {
            if (x.done || !Photos.key(x.ingredient.name).equals(Photos.key(i.name))
                    || !x.ingredient.unit.equals(i.unit)) continue;
            app.store.saveExtra(x.id, new Ingredient(x.ingredient.name, x.ingredient.qty + i.qty, i.unit), false);
            return;
        }
        app.store.saveExtra(null, i, false);
    }
}
