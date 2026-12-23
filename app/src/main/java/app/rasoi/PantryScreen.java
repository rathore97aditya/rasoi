package app.rasoi;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.rasoi.core.Basket;
import app.rasoi.core.Dates;
import app.rasoi.core.GroceryPlanner;
import app.rasoi.core.Ingredient;
import app.rasoi.core.IngredientParser;
import app.rasoi.core.Item;
import app.rasoi.core.Names;
import app.rasoi.core.Packs;
import app.rasoi.core.Shopping;
import app.rasoi.core.Units;
import app.rasoi.core.UseSoon;
import java.util.ArrayList;
import java.util.List;

/** The "At home" half of the Grocery tab: what is in the kitchen, by shop section. */
final class PantryScreen {
    private final MainActivity app;
    private final Ui ui;

    PantryScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    void draw(LinearLayout page) {
        useSoon(page);
        justTicked(page);
        List<Item> have = new ArrayList<Item>(), gone = new ArrayList<Item>();
        final List<Item> always = new ArrayList<Item>();
        for (Item item : app.store.pantry()) {
            if (item.staple) always.add(item);
            else (item.usedUp() ? gone : have).add(item);
        }

        if (have.isEmpty() && gone.isEmpty()) {
            TextView none = ui.text("Nothing counted yet. Tick something on To buy, or add it with the button "
                    + "below: type it, say it or share a bill.", 15, Ui.MUTED);
            none.setGravity(Gravity.CENTER);
            none.setPadding(ui.dp(16), ui.dp(40), ui.dp(16), ui.dp(16));
            page.addView(none, Ui.match());
        }
        for (String category : GroceryPlanner.CATEGORIES) {
            group(page, category, category, have);
        }
        group(page, "Run out", null, gone);

        if (!always.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (Item item : always) names.append(names.length() == 0 ? "" : ", ").append(item.ingredient.name);
            View row = ui.option("Always in stock  ·  " + always.size(), "", new View.OnClickListener() {
                public void onClick(View v) { pickAlways(always); }
            });
            ((LinearLayout) ((LinearLayout) row).getChildAt(0)).addView(oneLine(names.toString()));
            page.addView(row);
        }
    }

    /** Fresh things that have been here a while, and dishes that would use them. Often not there at all. */
    private void useSoon(LinearLayout page) {
        List<UseSoon.Flag> flags = UseSoon.flagged(app.store, System.currentTimeMillis());
        if (flags.isEmpty()) return;
        LinearLayout card = ui.section("Use soon");
        int shown = Math.min(3, flags.size());
        for (int n = 0; n < shown; n++) {
            final UseSoon.Flag f = flags.get(n);
            card.addView(soonRow(f.item.ingredient.name, f.age() + (f.tooOld() ? ", check it is still good" : ""),
                    new View.OnClickListener() {
                        public void onClick(View v) { edit(f.item); }
                    }));
        }
        if (flags.size() > shown) {
            card.addView(ui.text("and " + (flags.size() - shown) + " more", 12, Ui.MUTED));
        }
        List<UseSoon.Idea> ideas = UseSoon.recipes(app.store, flags, 3);
        if (!ideas.isEmpty()) {
            TextView label = ui.medium("Dishes that use them", 13, Ui.PRIMARY);
            label.setPadding(0, ui.dp(8), 0, ui.dp(2));
            card.addView(label);
        }
        for (final UseSoon.Idea idea : ideas) {
            card.addView(soonRow(idea.recipe.name, "uses " + TextUtils.join(", ", idea.uses),
                    new View.OnClickListener() {
                        public void onClick(View v) { new RecipeScreen(app).view(idea.recipe.id); }
                    }));
        }
        TextView note = ui.text("Days are estimates from when it was added. Look and smell before you cook.",
                11, Ui.MUTED);
        note.setPadding(0, ui.dp(6), 0, 0);
        card.addView(note);
        card.setTag("t-soon");
        page.addView(card);
    }

    private View soonRow(String name, String detail, View.OnClickListener click) {
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(48));
        row.setBackground(ui.pressable(ui.fill(Ui.CARD, 12), 12));
        row.addView(app.images.tile(name, 10), new LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)));
        LinearLayout words = ui.column();
        words.setPadding(ui.dp(12), ui.dp(4), ui.dp(8), ui.dp(4));
        words.addView(ui.text(name, 15, Ui.TEXT));
        words.addView(ui.text(detail, 12, Ui.MUTED));
        row.addView(words, Ui.weight());
        row.setFocusable(true);
        row.setOnClickListener(click);
        return row;
    }

    private TextView oneLine(String s) {
        TextView t = ui.text(s, 12, Ui.MUTED);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private void group(LinearLayout page, String label, String category, List<Item> items) {
        List<View> cells = new ArrayList<View>();
        for (Item item : items) {
            if (category != null && !GroceryPlanner.category(item.ingredient.name).equals(category)) continue;
            cells.add(card(item));
        }
        if (cells.isEmpty()) return;
        TextView name = ui.medium(label, 13, Ui.PRIMARY);
        name.setPadding(ui.dp(4), ui.dp(10), 0, ui.dp(2));
        page.addView(name);
        View grid = ui.grid(cells, app.columns(112));
        grid.setTag("t-home");
        page.addView(grid, Ui.match());
    }

    /** What was ticked on "To buy" lately, folded into one line until asked for. */
    private void justTicked(LinearLayout page) {
        List<Basket.Got> ticked = Basket.ticked(app.store, Dates.weekStart(Dates.today()));
        if (ticked.isEmpty()) return;
        LinearLayout card = ui.column();
        card.setBackground(ui.fill(Ui.CARD, 18));
        card.setPadding(ui.dp(16), 0, ui.dp(8), 0);
        LinearLayout head = ui.row();
        head.setMinimumHeight(ui.dp(52));
        head.addView(ui.medium("Ticked off lately  ·  " + ticked.size(), 14, Ui.TEXT), Ui.weight());
        head.addView(ui.icon(app.showTicked ? R.drawable.ic_collapse : R.drawable.ic_expand, Ui.MUTED),
                new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));
        head.setContentDescription("ticked off lately");
        head.setFocusable(true);
        head.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                app.showTicked = !app.showTicked;
                app.redraw();
            }
        });
        card.addView(head, Ui.match());
        if (app.showTicked) {
            for (final Basket.Got g : ticked) {
                LinearLayout row = ui.row();
                row.addView(ui.text(g.name + (g.amount.isEmpty() ? "" : "  ·  " + g.amount), 14, Ui.TEXT),
                        Ui.weight());
                TextView undo = ui.medium("Undo", 13, Ui.PRIMARY);
                undo.setGravity(Gravity.CENTER);
                undo.setMinHeight(ui.dp(44));
                undo.setMinWidth(ui.dp(64));
                undo.setContentDescription("untick " + g.name);
                undo.setFocusable(true);
                undo.setOnClickListener(new View.OnClickListener() {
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
                row.addView(undo);
                card.addView(row, Ui.match());
            }
        }
        LinearLayout.LayoutParams p = Ui.match();
        p.setMargins(0, 0, 0, ui.dp(4));
        card.setTag("t-ticked");
        page.addView(card, p);
    }

    /** A small picture card: tap it to correct the amount; "−" and "+" move it by one pack. */
    private View card(final Item item) {
        final Ingredient i = item.ingredient;
        LinearLayout card = ui.column();
        card.setBackground(ui.fill(Ui.CARD, 16));
        card.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        View picture = app.images.tile(i.name, 12);
        card.addView(picture, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(68)));
        TextView name = ui.text(i.name, 13, item.usedUp() ? Ui.MUTED : Ui.TEXT);
        name.setSingleLine();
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
        if (item.usedUp()) {
            card.addView(ui.addPill(new View.OnClickListener() {
                public void onClick(View v) { adjust(item, step); }
            }), Ui.match());
        } else {
            String amount = Units.number(i.qty) + (i.unit.isEmpty() ? "" : " " + i.unit);
            View amounts = ui.stepper(amount, new View.OnClickListener() {
                public void onClick(View v) { adjust(item, -step); }
            }, new View.OnClickListener() {
                public void onClick(View v) { adjust(item, step); }
            });
            amounts.setTag("t-step");
            card.addView(amounts, Ui.match());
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

    private void pickAlways(final List<Item> always) {
        String[] names = new String[always.size()];
        for (int i = 0; i < names.length; i++) names[i] = always.get(i).ingredient.name;
        new AlertDialog.Builder(app).setTitle("Always in stock")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { edit(always.get(which)); }
                })
                .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { alwaysInStock(); }
                })
                .setNegativeButton("Close", null).show();
    }

    /** Salt, oil, spices: never counted, never on the grocery list. */
    void alwaysInStock() {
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
