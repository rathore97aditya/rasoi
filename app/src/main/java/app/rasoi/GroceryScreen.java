package app.rasoi;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.KeyEvent;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.rasoi.core.Basket;
import app.rasoi.core.Dates;
import app.rasoi.core.GroceryPlanner;
import app.rasoi.core.Ingredient;
import app.rasoi.core.IngredientParser;
import app.rasoi.core.Item;
import app.rasoi.core.Packs;
import app.rasoi.core.Units;
import java.util.ArrayList;
import java.util.List;

/** One tab for shopping: "To buy" is what is missing, "At home" is what is in the kitchen. */
final class GroceryScreen {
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

        page.addView(ui.medium("Grocery", 26, Ui.TEXT));
        switcher(page, lines.size() + extras.size());
        if (app.atHome) {
            purpose(page, "What is in your kitchen. Cooking uses it up, and To buy counts what is here.");
            new PantryScreen(app).draw(page);
        } else {
            purpose(page, "What the week's meals still need, plus what you add. Tick it once bought "
                    + "and it moves to At home.");
            toBuy(page, lines, extras);
        }
    }

    private void purpose(LinearLayout page, String words) {
        TextView t = ui.text(words, 13, Ui.MUTED);
        t.setPadding(0, ui.dp(8), 0, ui.dp(4));
        page.addView(t);
    }

    /** The two views, side by side; the open one is filled. */
    private void switcher(LinearLayout page, int waiting) {
        LinearLayout row = ui.row();
        row.setBackground(ui.fill(Ui.CARD, 24));
        row.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        row.addView(view("To buy" + (waiting > 0 ? "  ·  " + waiting : ""), false), Ui.weight());
        row.addView(view("At home", true), Ui.weight());
        LinearLayout.LayoutParams p = Ui.match();
        p.setMargins(0, ui.dp(10), 0, 0);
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

    /** Which week's meals the list is for, styled like the Week tab's heading. */
    private void weekRow(LinearLayout page) {
        String thisWeek = Dates.weekStart(Dates.today());
        boolean current = app.week.equals(thisWeek);
        LinearLayout row = ui.row();
        LinearLayout words = ui.column();
        words.addView(ui.medium(current ? "This week"
                : app.week.equals(Dates.plusDays(thisWeek, 7)) ? "Next week"
                : app.week.equals(Dates.plusDays(thisWeek, -7)) ? "Last week" : "Another week", 18, Ui.TEXT));
        words.addView(ui.text(Dates.label(app.week, "d MMM") + " to "
                + Dates.label(Dates.plusDays(app.week, 6), "d MMM") + (current ? "" : "  ·  tap for this week"),
                13, Ui.MUTED));
        words.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { show(Dates.weekStart(Dates.today())); }
        });
        row.addView(words, Ui.weight());
        row.addView(ui.iconButton(R.drawable.ic_previous, "previous week", new View.OnClickListener() {
            public void onClick(View v) { show(Dates.plusDays(app.week, -7)); }
        }));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        np.setMargins(ui.dp(8), 0, 0, 0);
        row.addView(ui.iconButton(R.drawable.ic_next, "next week", new View.OnClickListener() {
            public void onClick(View v) { show(Dates.plusDays(app.week, 7)); }
        }), np);
        LinearLayout.LayoutParams p = Ui.match();
        p.setMargins(0, ui.dp(8), 0, ui.dp(4));
        page.addView(row, p);
    }

    private void show(String week) {
        app.week = week;
        app.open(MainActivity.GROCERY);
    }

    private void toBuy(LinearLayout page, List<GroceryPlanner.Line> lines, List<Item> extras) {
        weekRow(page);
        addRow(page);

        if (lines.isEmpty() && extras.isEmpty()) {
            TextView none = ui.text("Nothing to buy. Plan meals on the Week tab, or add an item above.",
                    15, Ui.MUTED);
            none.setPadding(0, ui.dp(16), 0, 0);
            page.addView(none);
            return;
        }

        LinearLayout first = ui.column();
        LinearLayout second = ui.column();
        int firstRows = 0, secondRows = 0;
        for (String category : GroceryPlanner.CATEGORIES) {
            LinearLayout card = ui.card();
            for (final GroceryPlanner.Line line : lines) {
                if (!line.category.equals(category)) continue;
                card.addView(line(line.name, line.need > 0 ? line.amount() : "", line.note, new Tick() {
                    public void run() throws org.json.JSONException {
                        Basket.tick(app.store, app.week, line);
                    }
                }, null));
            }
            for (final Item x : extras) {
                if (!GroceryPlanner.category(x.ingredient.name).equals(category)) continue;
                card.addView(line(x.ingredient.name, "", "added by hand", new Tick() {
                    public void run() throws org.json.JSONException {
                        Basket.tickExtra(app.store, x);
                    }
                }, amountStepper(x)));
            }
            if (card.getChildCount() == 0) continue;
            // On the wide screen, add to whichever column is shorter.
            boolean toSecond = app.wide() && secondRows < firstRows;
            LinearLayout column = toSecond ? second : first;
            column.addView(ui.heading(category));
            column.addView(card);
            if (toSecond) secondRows += card.getChildCount() + 1;
            else firstRows += card.getChildCount() + 1;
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

        LinearLayout.LayoutParams share = Ui.match();
        share.setMargins(0, ui.dp(8), 0, 0);
        page.addView(ui.button("Share list", true, new View.OnClickListener() {
            public void onClick(View v) {
                app.share("Grocery list", GroceryPlanner.shareText(app.store, app.week));
            }
        }), share);
    }

    private void addRow(LinearLayout page) {
        LinearLayout row = ui.row();
        final EditText input = ui.input("Add item, e.g. 2 kg atta", app.groceryDraft);
        input.setSingleLine();
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        Ui.watch(input, new Ui.Text() {
            public void changed(String s) { app.groceryDraft = s; }
        });
        final Runnable add = new Runnable() {
            public void run() {
                Ingredient i = IngredientParser.parse(app.groceryDraft);
                if (i == null) return;
                try {
                    app.store.saveExtra(null, i, false);
                } catch (org.json.JSONException e) {
                    throw new IllegalStateException(e);
                }
                app.groceryDraft = "";
                app.hideKeyboard();
                app.changed();
            }
        };
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int action, KeyEvent event) {
                add.run();
                return true;
            }
        });
        row.addView(input, Ui.weight());
        row.addView(ui.button("Add", true, new View.OnClickListener() {
            public void onClick(View v) { add.run(); }
        }));
        page.addView(row, Ui.match());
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

    /** Picture, name and amount, and a circle to tick once it is bought. */
    private View line(final String name, String amount, String note, final Tick tick, View stepper) {
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(60));
        LinearLayout.LayoutParams tile = new LinearLayout.LayoutParams(ui.dp(46), ui.dp(46));
        tile.setMargins(0, ui.dp(4), 0, ui.dp(4));
        row.addView(app.images.tile(name, 12), tile);
        LinearLayout words = ui.column();
        words.setPadding(ui.dp(12), ui.dp(4), ui.dp(8), ui.dp(4));
        TextView title = ui.medium(name, 16, Ui.TEXT);
        words.addView(title);
        if (!amount.isEmpty()) {
            TextView much = ui.text(amount, 13, Ui.TEXT);
            much.setTypeface(Typeface.DEFAULT_BOLD);
            words.addView(much);
        }
        if (!note.isEmpty()) words.addView(ui.text(note, 12, Ui.MUTED));
        row.addView(words, Ui.weight());
        if (stepper != null) {
            row.addView(stepper, new LinearLayout.LayoutParams(ui.dp(112), LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        FrameLayout area = new FrameLayout(app);
        ImageView circle = ui.icon(R.drawable.ic_check, Ui.OUTLINE);
        GradientDrawable back = ui.fill(Ui.CARD, 15);
        back.setStroke(ui.dp(2), Ui.OUTLINE);
        circle.setBackground(back);
        circle.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        area.addView(circle, new FrameLayout.LayoutParams(ui.dp(30), ui.dp(30), Gravity.CENTER));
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
        return row;
    }
}
