package app.rasoi;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.rasoi.core.Basket;
import app.rasoi.core.Dates;
import app.rasoi.core.Ingredient;
import app.rasoi.core.IngredientParser;
import app.rasoi.core.Item;
import app.rasoi.core.Names;
import app.rasoi.core.Packs;
import app.rasoi.core.Shopping;
import app.rasoi.core.Units;
import java.util.ArrayList;
import java.util.List;

/** The "At home" half of the Grocery tab. */
final class PantryScreen {
    private final MainActivity app;
    private final Ui ui;

    PantryScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    void draw(LinearLayout page) {
        justTicked(page);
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
        way(ways, "🎤 Speak", new View.OnClickListener() {
            public void onClick(View v) { app.scan.speak(); }
        });
        way(ways, "📄 Invoice", new View.OnClickListener() {
            public void onClick(View v) { app.scan.pick(); }
        });
        if (ScanFlow.canTakePhoto()) {
            way(ways, "📷 Bill", new View.OnClickListener() {
                public void onClick(View v) { app.scan.takePhoto(); }
            });
        }
        page.addView(ways, Ui.match());
        page.addView(ui.text("Invoice takes a PDF or an order screenshot. You can also share either one "
                + "from Blinkit, Zepto or Amazon straight to Rasoi.", 13, Ui.MUTED));

        List<View> cells = new ArrayList<View>();
        List<View> gone = new ArrayList<View>();
        for (Item item : app.store.pantry()) (item.usedUp() ? gone : cells).add(card(item));
        page.addView(ui.heading("In the kitchen"));
        page.addView(ui.text("Tap a picture to correct or remove it.", 13, Ui.MUTED));
        if (!cells.isEmpty()) page.addView(ui.grid(cells, app.columns(128)), Ui.match());
        if (!gone.isEmpty()) {
            page.addView(ui.heading("Run out"));
            page.addView(ui.grid(gone, app.columns(128)), Ui.match());
        }
        LinearLayout.LayoutParams p = Ui.match();
        p.setMargins(0, ui.dp(10), 0, 0);
        page.addView(ui.button("Add something always in stock", false, new View.OnClickListener() {
            public void onClick(View v) { alwaysInStock(); }
        }), p);
    }

    /** What was ticked on "To buy" lately. Unticking sends it back. */
    private void justTicked(LinearLayout page) {
        List<Basket.Got> ticked = Basket.ticked(app.store, Dates.weekStart(Dates.today()));
        if (ticked.isEmpty()) return;
        page.addView(ui.heading("Just ticked"));
        LinearLayout card = ui.card();
        card.addView(ui.text("Untick to send it back to To buy.", 12, Ui.MUTED));
        for (final Basket.Got g : ticked) {
            final CheckBox box = new CheckBox(app);
            box.setText(g.name + (g.amount.isEmpty() ? "" : "  ·  " + g.amount));
            box.setTextSize(15);
            box.setTextColor(Ui.TEXT);
            box.setMinHeight(ui.dp(44));
            box.setPadding(ui.dp(8), ui.dp(4), 0, ui.dp(4));
            box.setChecked(true);
            box.setContentDescription("untick " + box.getText());
            box.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    try {
                        Basket.untick(app.store, g);
                    } catch (org.json.JSONException e) {
                        throw new IllegalStateException(e);
                    }
                    app.changed();
                    app.toast(g.name + " is back on To buy");
                }
            });
            card.addView(box, Ui.match());
        }
        page.addView(card);
    }

    /** A picture card: tap it to correct the amount; "−" and "+" move it by one pack. */
    private View card(final Item item) {
        final Ingredient i = item.ingredient;
        LinearLayout card = ui.column();
        card.setBackground(ui.fill(Ui.CARD, 14));
        card.setElevation(ui.dp(1));
        card.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        View picture = app.images.tile(i.name, 14);
        card.addView(picture, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(84)));
        TextView name = ui.text(i.name, 13, item.usedUp() ? Ui.MUTED : Ui.TEXT);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(ui.dp(2), ui.dp(4), 0, ui.dp(4));
        card.addView(name);
        View.OnClickListener open = new View.OnClickListener() {
            public void onClick(View v) { edit(item); }
        };
        picture.setOnClickListener(open);
        name.setOnClickListener(open);
        card.setOnClickListener(open);

        final double step = Packs.step(i.name, i.unit);
        if (item.staple) {
            TextView always = ui.text("always in stock", 12, Ui.MUTED);
            always.setGravity(Gravity.CENTER);
            always.setMinHeight(ui.dp(34));
            card.addView(always, Ui.match());
        } else if (item.usedUp()) {
            card.addView(ui.addPill(new View.OnClickListener() {
                public void onClick(View v) { adjust(item, step); }
            }), Ui.match());
        } else {
            String amount = Units.number(i.qty) + (i.unit.isEmpty() ? "" : " " + i.unit);
            card.addView(ui.stepper(amount, new View.OnClickListener() {
                public void onClick(View v) { adjust(item, -step); }
            }, new View.OnClickListener() {
                public void onClick(View v) { adjust(item, step); }
            }), Ui.match());
        }
        return card;
    }

    private void adjust(Item item, double delta) {
        try {
            Shopping.adjust(app.store, item, delta);
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
        app.changed();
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
                .setNeutralButton("Photo", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { app.changePhoto(item.ingredient.name); }
                })
                .setNegativeButton("Remove", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        app.store.delete(item.id);
                        app.changed();
                    }
                })
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (save(item.id, input.getText().toString())) app.changed();
                    }
                })
                .show();
    }
}
