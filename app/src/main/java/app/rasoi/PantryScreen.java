package app.rasoi;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.rasoi.core.Ingredient;
import app.rasoi.core.IngredientParser;
import app.rasoi.core.Item;
import app.rasoi.core.Names;
import app.rasoi.core.Shopping;
import java.util.List;

/** What is already at home. */
final class PantryScreen {
    private final MainActivity app;
    private final Ui ui;

    PantryScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    void draw(LinearLayout page) {
        page.addView(ui.heading("Add what you bought"));
        LinearLayout row = ui.row();
        final EditText input = ui.input("e.g. 2 kg aloo, 1 kg tamatar", app.pantryDraft);
        input.setSingleLine();
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        Ui.watch(input, new Ui.Text() {
            public void changed(String s) { app.pantryDraft = s; }
        });
        final Runnable add = new Runnable() {
            public void run() {
                List<Ingredient> items = Shopping.parseList(app.pantryDraft, Shopping.known(app.store));
                if (items.isEmpty()) return;
                app.pantryDraft = "";
                app.hideKeyboard();
                if (items.size() == 1) app.scan.add(items);
                else app.scan.review(items, "Untick or correct anything that is wrong.");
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

        LinearLayout ways = ui.row();
        way(ways, "Speak", new View.OnClickListener() {
            public void onClick(View v) { app.scan.speak(); }
        });
        way(ways, "Screenshot or PDF", new View.OnClickListener() {
            public void onClick(View v) { app.scan.pick(); }
        });
        if (ScanFlow.canTakePhoto()) {
            way(ways, "Photo of bill", new View.OnClickListener() {
                public void onClick(View v) { app.scan.takePhoto(); }
            });
        }
        page.addView(ways, Ui.match());
        page.addView(ui.text("You can also share order screenshots or invoice PDFs from Blinkit, Zepto or "
                + "Amazon straight to Rasoi.", 13, Ui.MUTED));

        page.addView(ui.heading("At home"));
        page.addView(ui.text("Amounts here are taken off the grocery list, and \"Cooked it\" uses them up. "
                + "Tap an item to correct it. Ticking the grocery list does not add stock.", 13, Ui.MUTED));
        page.addView(ui.button("Add something always in stock", false, new View.OnClickListener() {
            public void onClick(View v) { alwaysInStock(); }
        }), Ui.match());

        LinearLayout card = ui.card();
        for (final Item item : app.store.pantry()) {
            LinearLayout line = ui.row();
            Ingredient i = item.ingredient;
            String suffix = item.staple ? "  ·  always in stock" : item.usedUp() ? "  ·  used up" : "";
            TextView text = ui.text(IngredientParser.format(i) + suffix, 16,
                    item.usedUp() ? Ui.MUTED : Ui.TEXT);
            text.setPadding(0, ui.dp(10), 0, ui.dp(10));
            text.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { edit(item); }
            });
            line.addView(text, Ui.weight());
            line.addView(ui.button("✕", false, new View.OnClickListener() {
                public void onClick(View v) {
                    app.store.delete(item.id);
                    app.changed();
                }
            }));
            card.addView(line, Ui.match());
        }
        if (card.getChildCount() > 0) page.addView(card);
    }

    private void way(LinearLayout row, String label, View.OnClickListener click) {
        LinearLayout.LayoutParams p = Ui.weight();
        p.setMargins(ui.dp(3), ui.dp(6), ui.dp(3), ui.dp(6));
        row.addView(ui.button(label, false, click), p);
    }

    /** Salt, oil, spices: never counted, never on the grocery list. */
    private void alwaysInStock() {
        final EditText input = ui.input("e.g. garam masala", "");
        input.setSingleLine();
        new AlertDialog.Builder(app).setTitle("Always in stock").setView(input)
                .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String name = input.getText().toString().trim();
                        if (name.isEmpty()) return;
                        try {
                            app.store.savePantry(null, new Ingredient(
                                    Names.canonical(name, Shopping.known(app.store)), 0, ""));
                        } catch (org.json.JSONException e) {
                            throw new IllegalStateException(e);
                        }
                        app.changed();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private boolean save(String id, String text) {
        Ingredient i = IngredientParser.parse(text);
        if (i == null) return false;
        try {
            app.store.savePantry(id, i);
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
        return true;
    }

    private void edit(final Item item) {
        // A used-up item starts empty: saving its bare name would mean "always in stock".
        final EditText input = ui.input("e.g. 2 kg " + item.ingredient.name,
                item.usedUp() ? "" : IngredientParser.format(item.ingredient));
        input.setSingleLine();
        new AlertDialog.Builder(app).setTitle("How much is at home?").setView(input)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (save(item.id, input.getText().toString())) app.changed();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }
}
