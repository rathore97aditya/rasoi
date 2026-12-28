package app.rasoi;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.rasoi.core.Basket;
import app.rasoi.core.Dates;
import app.rasoi.core.GroceryPlanner;
import app.rasoi.core.Staples;
import app.rasoi.core.Ingredient;
import app.rasoi.core.Item;
import app.rasoi.core.Packs;
import app.rasoi.core.Units;
import java.util.ArrayList;
import java.util.List;

/** One tab for shopping: "To buy" is what is missing, "At home" is what is in the kitchen. */
final class GroceryScreen {
    /** The list to buy as it was last drawn: item and amount. */
    private final java.util.Map<String, String> toOrder = new java.util.LinkedHashMap<String, String>();

    private final MainActivity app;
    private final Ui ui;

    GroceryScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    void draw(LinearLayout page) {
        List<GroceryPlanner.Line> lines = new ArrayList<GroceryPlanner.Line>();
        for (GroceryPlanner.Line l : GroceryPlanner.build(app.store, app.week)) if (!l.ticked) lines.add(l);
        List<Item> extras = new ArrayList<Item>();
        for (Item x : app.store.extras()) if (!x.done) extras.add(x);

        page.addView(header(), Ui.match());
        switcher(page, lines.size() + extras.size());
        if (app.atHome) new PantryScreen(app).draw(page);
        else toBuy(page, lines, extras);
    }

    private View header() {
        if (app.atHome) {
            return ui.header("Grocery", ui.text("What is in your kitchen", 13, Ui.MUTED),
                    ui.more(new String[] {"Add something always in stock"}, new Ui.Picked() {
                        public void pick(int index) { new PantryScreen(app).alwaysInStock(); }
                    }));
        }
        String thisWeek = Dates.weekStart(Dates.today());
        String which = app.week.equals(thisWeek) ? "This week"
                : app.week.equals(Dates.plusDays(thisWeek, 7)) ? "Next week"
                : app.week.equals(Dates.plusDays(thisWeek, -7)) ? "Last week" : "Week";
        TextView under = ui.text(which + "  ·  " + Dates.label(app.week, "d MMM") + " to "
                + Dates.label(Dates.plusDays(app.week, 6), "d MMM"), 13, Ui.MUTED);
        under.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { show(Dates.weekStart(Dates.today())); }
        });
        View share = ui.more(new String[] {"Share list", "Shops to search", "Order on Zepto (trial)"},
                new Ui.Picked() {
            public void pick(int index) {
                if (index == 2) new ZeptoOrderScreen(app, toOrder).start();
                else if (index == 1) ShopSearch.choose(app);
                else app.share("Grocery list", GroceryPlanner.shareText(app.store, app.week));
            }
        });
        share.setTag("t-more");
        return ui.header("Grocery", under,
                ui.iconButton(R.drawable.ic_previous, "previous week", new View.OnClickListener() {
                    public void onClick(View v) { show(Dates.plusDays(app.week, -7)); }
                }),
                ui.iconButton(R.drawable.ic_next, "next week", new View.OnClickListener() {
                    public void onClick(View v) { show(Dates.plusDays(app.week, 7)); }
                }),
                share);
    }

    /** The two views, side by side; the open one is filled. */
    private void switcher(LinearLayout page, int waiting) {
        LinearLayout row = ui.row();
        row.setBackground(ui.fill(Ui.CARD, 24));
        row.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        row.addView(view("To buy" + (waiting > 0 ? "  ·  " + waiting : ""), false), Ui.weight());
        View home = view("At home", true);
        home.setTag("t-athome");
        row.addView(home, Ui.weight());
        LinearLayout.LayoutParams p = Ui.match();
        p.setMargins(0, ui.dp(8), 0, ui.dp(12));
        row.setTag("t-switch");
        page.addView(row, p);
    }

    private View view(String label, final boolean atHome) {
        boolean on = app.atHome == atHome;
        TextView t = ui.medium(label, 14, on ? Ui.ON_PRIMARY : Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.dp(40));
        t.setBackground(ui.pressable(ui.fill(on ? Ui.PRIMARY : Ui.CARD, 20), 20));
        t.setSelected(on);
        t.setFocusable(true);
        t.setContentDescription(atHome ? "show at home" : "show to buy");
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                app.atHome = atHome;
                app.open(MainActivity.GROCERY);
            }
        });
        return t;
    }

    private void show(String week) {
        app.week = week;
        app.open(MainActivity.GROCERY);
    }

    private void toBuy(LinearLayout page, List<GroceryPlanner.Line> lines, List<Item> extras) {
        if (lines.isEmpty() && extras.isEmpty()) {
            TextView none = ui.text("Nothing to buy for these meals.", 15, Ui.MUTED);
            none.setGravity(Gravity.CENTER);
            none.setPadding(0, ui.dp(48), 0, ui.dp(16));
            page.addView(none, Ui.match());
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            p.gravity = Gravity.CENTER_HORIZONTAL;
            page.addView(ui.button("Plan meals", false, new View.OnClickListener() {
                public void onClick(View v) { app.open(0); }
            }), p);
            basics(page);
            return;
        }

        TextView hint = ui.text("Tap an item to search for it in a shop. Next is then in your notifications.", 12, Ui.MUTED);
        hint.setPadding(ui.dp(4), 0, 0, ui.dp(8));
        page.addView(hint);

        // The same, with amounts, for a Zepto order.
        toOrder.clear();
        for (String category : GroceryPlanner.CATEGORIES) {
            for (GroceryPlanner.Line line : lines) {
                if (line.category.equals(category)) toOrder.put(line.name, line.amount());
            }
            for (Item x : extras) {
                if (GroceryPlanner.category(x.ingredient.name).equals(category)) {
                    toOrder.put(x.ingredient.name, Units.number(x.ingredient.qty <= 0 ? 1 : x.ingredient.qty)
                            + (x.ingredient.unit.isEmpty() ? "" : " " + x.ingredient.unit));
                }
            }
        }

        // The same in base units, for Zepto's prices.
        final java.util.Map<String, ZeptoPriceScreen.Need> needs =
                new java.util.LinkedHashMap<String, ZeptoPriceScreen.Need>();
        for (GroceryPlanner.Line line : lines) {
            needs.put(line.name, new ZeptoPriceScreen.Need(line.buy, line.buyUnit));
        }
        for (Item x : extras) {
            Ingredient i = x.ingredient;
            double qty = Units.toBase(i.qty, i.unit);
            String unit = Units.base(i.unit);
            ZeptoPriceScreen.Need already = needs.get(i.name);
            if (already != null) {
                // Added on top of what the meals need: price the two together.
                if (!already.unit.equals(unit)) continue;
                qty += already.qty;
            }
            needs.put(i.name, new ZeptoPriceScreen.Need(qty, unit));
        }
        ZeptoPriceScreen zepto = new ZeptoPriceScreen(app);
        page.addView(zepto.header(needs));

        // In the order shown, for the shopping walk's Next button.
        final List<String> order = new ArrayList<String>();
        for (String category : GroceryPlanner.CATEGORIES) {
            for (GroceryPlanner.Line line : lines) if (line.category.equals(category)) order.add(line.name);
            for (Item x : extras) {
                if (GroceryPlanner.category(x.ingredient.name).equals(category)) order.add(x.ingredient.name);
            }
        }

        LinearLayout first = ui.column();
        LinearLayout second = ui.column();
        int firstRows = 0, secondRows = 0;
        for (String category : GroceryPlanner.CATEGORIES) {
            LinearLayout card = ui.section(category);
            for (final GroceryPlanner.Line line : lines) {
                if (!line.category.equals(category)) continue;
                card.addView(line(order, line.name, line.amount(), line.note, new Tick() {
                    public void run() throws org.json.JSONException {
                        Basket.tick(app.store, app.week, line);
                    }
                }, null, zepto.under(line.name, needs.get(line.name))));
            }
            for (final Item x : extras) {
                if (!GroceryPlanner.category(x.ingredient.name).equals(category)) continue;
                card.addView(line(order, x.ingredient.name, "", "", new Tick() {
                    public void run() throws org.json.JSONException {
                        Basket.tickExtra(app.store, x);
                    }
                }, amountStepper(x), zepto.under(x.ingredient.name, needs.get(x.ingredient.name))));
            }
            int rows = card.getChildCount() - 1; // the label is not a row
            if (rows == 0) continue;
            // On the wide screen, add to whichever column is shorter.
            boolean toSecond = app.wide() && secondRows < firstRows;
            (toSecond ? second : first).addView(card);
            if (toSecond) secondRows += rows + 1;
            else firstRows += rows + 1;
        }
        if (app.wide()) {
            LinearLayout columns = ui.row();
            columns.setGravity(Gravity.TOP);
            LinearLayout.LayoutParams a = Ui.weight();
            a.setMargins(0, 0, ui.dp(6), 0);
            LinearLayout.LayoutParams b = Ui.weight();
            b.setMargins(ui.dp(6), 0, 0, 0);
            columns.addView(first, a);
            columns.addView(second, b);
            page.addView(columns, Ui.match());
        } else {
            page.addView(first, Ui.match());
        }
        basics(page);
    }

    private static boolean basicsOpen;

    /** Salt, oil and spices this week's dishes use: taken to be at home until marked low. */
    private void basics(final LinearLayout page) {
        List<String> names = GroceryPlanner.assumed(app.store, app.week);
        if (names.isEmpty()) return;
        LinearLayout card = ui.section("Salt, oil & spices");
        TextView open = ui.text(names.size() + " taken to be at home  " + (basicsOpen ? "▴" : "▾"), 13, Ui.MUTED);
        open.setPadding(0, ui.dp(6), 0, ui.dp(6));
        open.setMinimumHeight(ui.dp(40));
        open.setGravity(Gravity.CENTER_VERTICAL);
        open.setFocusable(true);
        open.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                basicsOpen = !basicsOpen;
                app.redraw();
            }
        });
        card.addView(open);
        if (basicsOpen) {
            for (final String name : names) {
                LinearLayout row = ui.row();
                row.setMinimumHeight(ui.dp(48));
                row.addView(ui.text(name, 15, Ui.TEXT), Ui.weight());
                TextView low = ui.button("Running low", false, new View.OnClickListener() {
                    public void onClick(View v) { markLow(name, true); }
                });
                low.setContentDescription(name + " is running low");
                row.addView(low, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
                card.addView(row);
            }
        }
        page.addView(card);
    }

    private void markLow(String name, boolean low) {
        try {
            Staples.set(app.store, name, low);
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
        app.changed();
    }

    /** "−" below one pack takes the item off the list. */
    private View amountStepper(final Item x) {
        final Ingredient i = x.ingredient;
        final double step = Packs.step(i.name, i.unit);
        String amount = Units.number(i.qty <= 0 ? 1 : i.qty) + (i.unit.isEmpty() ? "" : " " + i.unit);
        return ui.stepper(amount, new View.OnClickListener() {
            public void onClick(View v) { change(x, (i.qty <= 0 ? 1 : i.qty) - step); }
        }, new View.OnClickListener() {
            public void onClick(View v) { change(x, (i.qty <= 0 ? 1 : i.qty) + step); }
        });
    }

    private void change(Item x, double qty) {
        try {
            if (qty <= 1e-6) {
                app.store.delete(x.id);
            } else {
                app.store.saveExtra(x.id, new Ingredient(x.ingredient.name, qty, x.ingredient.unit), false);
            }
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
        app.changed();
    }

    private interface Tick {
        void run() throws org.json.JSONException;
    }

    /** Picture, name, amount, and a circle to tick once it is bought. */
    private View line(final List<String> order, final String name, String amount, String note, final Tick tick, View stepper,
            View price) {
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(52));
        row.addView(app.images.tile(name, 10), new LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)));
        LinearLayout words = ui.column();
        words.setPadding(ui.dp(12), ui.dp(4), ui.dp(8), ui.dp(4));
        TextView title = ui.text(name, 15, Ui.TEXT);
        android.graphics.drawable.Drawable look = app.getDrawable(R.drawable.ic_search).mutate();
        look.setTint(Ui.MUTED);
        title.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, look, null);
        title.setCompoundDrawablePadding(ui.dp(5));
        // Only as wide as the name, so the magnifier sits beside it.
        words.addView(title, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        if (note.equals("running low")) {
            TextView undo = ui.text("running low · undo", 11, Ui.PRIMARY);
            undo.setPadding(0, ui.dp(2), 0, ui.dp(4));
            undo.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { markLow(name, false); }
            });
            words.addView(undo);
        } else if (!note.isEmpty()) {
            words.addView(ui.text(note, 11, Ui.MUTED));
        }
        if (price != null) words.addView(price);
        words.setBackground(ui.pressable(ui.fill(Ui.CARD, 12), 12));
        words.setContentDescription("search shops for " + name);
        words.setFocusable(true);
        View.OnClickListener search = new View.OnClickListener() {
            public void onClick(View v) { ShopSearch.open(app, order, name); }
        };
        words.setOnClickListener(search);
        row.getChildAt(0).setOnClickListener(search);
        row.addView(words, Ui.weight());
        if (stepper != null) {
            row.addView(stepper, new LinearLayout.LayoutParams(ui.dp(108), LinearLayout.LayoutParams.WRAP_CONTENT));
        } else if (!amount.isEmpty()) {
            TextView much = ui.medium(amount, 14, Ui.TEXT);
            much.setPadding(0, 0, ui.dp(4), 0);
            row.addView(much);
        }

        FrameLayout area = new FrameLayout(app);
        ImageView circle = ui.icon(R.drawable.ic_check, Ui.OUTLINE);
        GradientDrawable back = ui.fill(Ui.CARD, 14);
        back.setStroke(ui.dp(2), Ui.OUTLINE);
        circle.setBackground(back);
        circle.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        area.addView(circle, new FrameLayout.LayoutParams(ui.dp(28), ui.dp(28), Gravity.CENTER));
        area.setContentDescription("mark " + name + " bought");
        area.setFocusable(true);
        area.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    tick.run();
                } catch (org.json.JSONException e) {
                    throw new IllegalStateException(e);
                }
                app.changed();
                app.toast(name + " moved to At home");
            }
        });
        row.addView(area, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(48)));
        row.setTag("t-buy");
        return row;
    }
}
