package app.rasoi;

import android.graphics.Paint;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.KeyEvent;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.rasoi.core.GroceryPlanner;
import app.rasoi.core.Ingredient;
import app.rasoi.core.IngredientParser;
import app.rasoi.core.Item;
import app.rasoi.core.Packs;
import app.rasoi.core.Units;
import java.util.List;

/** What to buy for the week, by shop section. */
final class GroceryScreen {
    private final MainActivity app;
    private final Ui ui;

    GroceryScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    void draw(LinearLayout page) {
        app.weekSwitcher(page);
        List<GroceryPlanner.Line> lines = GroceryPlanner.build(app.store, app.week);
        List<Item> extras = app.store.extras();

        int left = 0, bought = 0;
        for (GroceryPlanner.Line l : lines) if (l.ticked) bought++; else left++;
        for (Item x : extras) if (x.done) bought++; else left++;
        page.addView(ui.heading(left + " to buy, " + bought + " bought"));

        addRow(page);

        if (lines.isEmpty() && extras.isEmpty()) {
            page.addView(ui.text("Nothing yet. Add meals on the Week tab and their ingredients show up here.",
                    15, Ui.MUTED));
            return;
        }

        LinearLayout first = ui.column();
        LinearLayout second = ui.column();
        int firstRows = 0, secondRows = 0;
        for (String category : GroceryPlanner.CATEGORIES) {
            LinearLayout card = ui.card();
            for (final GroceryPlanner.Line line : lines) {
                if (!line.category.equals(category)) continue;
                String label = line.name + (line.need > 0 ? "  ·  " + line.amount() : "");
                card.addView(check(line.name, label, line.ticked, line.note, new Toggle() {
                    public void set(boolean on) throws org.json.JSONException {
                        app.store.setBought(app.week, line.key, line.tickQty, on);
                    }
                }, null));
            }
            for (final Item x : extras) {
                if (!GroceryPlanner.category(x.ingredient.name).equals(category)) continue;
                card.addView(check(x.ingredient.name, IngredientParser.format(x.ingredient), x.done,
                        "added by hand", new Toggle() {
                    public void set(boolean on) throws org.json.JSONException {
                        app.store.saveExtra(x.id, x.ingredient, on);
                    }
                }, x.done ? null : amountStepper(x)));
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
            columns.setGravity(android.view.Gravity.TOP);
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

        LinearLayout actions = ui.row();
        LinearLayout.LayoutParams a = Ui.weight();
        a.setMargins(0, ui.dp(8), ui.dp(5), 0);
        actions.addView(ui.button("Share list", true, new View.OnClickListener() {
            public void onClick(View v) {
                app.share("Grocery list", GroceryPlanner.shareText(app.store, app.week));
            }
        }), a);
        LinearLayout.LayoutParams b = Ui.weight();
        b.setMargins(ui.dp(5), ui.dp(8), 0, 0);
        actions.addView(ui.button("Clear bought extras", false, new View.OnClickListener() {
            public void onClick(View v) {
                for (Item x : app.store.extras()) if (x.done) app.store.delete(x.id);
                app.changed();
            }
        }), b);
        page.addView(actions, Ui.match());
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

    private interface Toggle {
        void set(boolean on) throws org.json.JSONException;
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
                app.store.saveExtra(x.id, new Ingredient(x.ingredient.name, qty, x.ingredient.unit), x.done);
            }
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
        app.changed();
    }

    private View check(String name, String label, boolean ticked, String note, final Toggle toggle,
                       View stepper) {
        LinearLayout row = ui.row();
        final CheckBox box = new CheckBox(app);
        box.setText(label);
        box.setTextSize(16);
        box.setTextColor(ticked ? Ui.MUTED : Ui.TEXT);
        box.setPadding(ui.dp(8), ui.dp(8), 0, ui.dp(8));
        box.setMinHeight(ui.dp(44));
        if (ticked) box.setPaintFlags(box.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        box.setChecked(ticked);
        box.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    toggle.set(box.isChecked());
                } catch (org.json.JSONException e) {
                    throw new IllegalStateException(e);
                }
                app.changed();
            }
        });
        LinearLayout column = ui.column();
        column.addView(box, Ui.match());
        if (!note.isEmpty()) {
            TextView t = ui.text(note, 12, Ui.MUTED);
            t.setPadding(ui.dp(40), 0, 0, ui.dp(4));
            column.addView(t);
        }
        LinearLayout.LayoutParams tile = new LinearLayout.LayoutParams(ui.dp(46), ui.dp(46));
        tile.setMargins(0, ui.dp(4), ui.dp(6), ui.dp(4));
        row.addView(app.images.tile(name, 10), tile);
        row.addView(column, Ui.weight());
        if (stepper != null) {
            row.addView(stepper, new LinearLayout.LayoutParams(ui.dp(112), LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        return row;
    }
}
