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

/** What is already at home. */
final class PantryScreen {
    private final MainActivity app;
    private final Ui ui;

    PantryScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    void draw(LinearLayout page) {
        page.addView(ui.heading("At home"));
        page.addView(ui.text("With an amount (2 kg atta), it is taken off the grocery list, and "
                + "\"Cooked it\" on the Week tab uses it up. Without one (salt), it counts as always in "
                + "stock. Add what you buy here: ticking the grocery list does not add it yet.",
                13, Ui.MUTED));

        LinearLayout row = ui.row();
        final EditText input = ui.input("e.g. 2 kg atta", app.pantryDraft);
        input.setSingleLine();
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        Ui.watch(input, new Ui.Text() {
            public void changed(String s) { app.pantryDraft = s; }
        });
        final Runnable add = new Runnable() {
            public void run() {
                if (save(null, app.pantryDraft)) {
                    app.pantryDraft = "";
                    app.hideKeyboard();
                    app.changed();
                }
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
