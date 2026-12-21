package app.rasoi;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.rasoi.core.Cooking;
import app.rasoi.core.Dates;
import app.rasoi.core.PlanEntry;
import app.rasoi.core.Recipe;
import java.util.ArrayList;
import java.util.List;

/** Seven days, three meals each. Two columns on the unfolded screen. */
final class WeekScreen {
    private static final String[] MEALS = {"B", "L", "D"};
    static final String[] MEAL_NAMES = {"Breakfast", "Lunch", "Dinner"};

    private final MainActivity app;
    private final Ui ui;

    WeekScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    void draw(LinearLayout page) {
        app.weekSwitcher(page);
        List<PlanEntry> plan = app.store.plan(app.week, Dates.plusDays(app.week, 6));

        TextView copy = ui.button("Fill empty slots from last week", false, new View.OnClickListener() {
            public void onClick(View v) { copyLastWeek(); }
        });
        LinearLayout.LayoutParams p = Ui.match();
        p.setMargins(0, ui.dp(8), 0, ui.dp(10));
        page.addView(copy, p);

        LinearLayout pair = null;
        for (int day = 0; day < 7; day++) {
            LinearLayout card = dayCard(Dates.plusDays(app.week, day), plan);
            if (!app.wide()) {
                page.addView(card);
                continue;
            }
            if (day % 2 == 0) {
                pair = ui.row();
                pair.setGravity(android.view.Gravity.TOP);
                page.addView(pair, Ui.match());
            }
            LinearLayout.LayoutParams half = Ui.weight();
            half.setMargins(day % 2 == 0 ? 0 : ui.dp(5), 0, day % 2 == 0 ? ui.dp(5) : 0, ui.dp(10));
            pair.addView(card, half);
        }
        if (app.wide()) pair.addView(new View(app), Ui.weight()); // keeps Sunday half width
    }

    private LinearLayout dayCard(final String date, List<PlanEntry> plan) {
        LinearLayout card = ui.card();
        boolean today = date.equals(Dates.today());
        TextView title = ui.text(Dates.label(date, "EEEE, d MMM") + (today ? "  (today)" : ""), 16,
                today ? Ui.PRIMARY : Ui.TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(title);

        for (int m = 0; m < MEALS.length; m++) {
            final String meal = MEALS[m];
            final String slot = Dates.label(date, "EEE") + " " + MEAL_NAMES[m].toLowerCase(java.util.Locale.ENGLISH);
            LinearLayout header = ui.row();
            header.addView(ui.text(MEAL_NAMES[m], 13, Ui.MUTED), Ui.weight());
            header.addView(ui.button("+", false, new View.OnClickListener() {
                public void onClick(View v) { pickDish(date, meal, slot); }
            }));
            LinearLayout.LayoutParams hp = Ui.match();
            hp.setMargins(0, ui.dp(6), 0, 0);
            card.addView(header, hp);

            for (final PlanEntry entry : plan) {
                if (!entry.date.equals(date) || !entry.meal.equals(meal)) continue;
                final Recipe recipe = entry.recipeId.isEmpty() ? null : app.store.recipe(entry.recipeId);
                final String name = entry.recipeId.isEmpty() ? entry.title
                        : recipe == null ? "(deleted recipe)" : recipe.name;
                final boolean cooked = Cooking.isCooked(app.store, entry.id);
                String detail = recipe == null ? "" : "  ·  serves " + entry.servings;
                if (cooked) detail += "  ·  ✓ cooked";
                TextView dish = ui.text(name + detail, 15, cooked ? Ui.MUTED : Ui.TEXT);
                dish.setPadding(ui.dp(10), ui.dp(9), ui.dp(10), ui.dp(9));
                dish.setBackground(ui.fill(Ui.BACKGROUND, 8));
                dish.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { dishMenu(entry, recipe, name); }
                });
                LinearLayout line = ui.row();
                line.addView(dish, Ui.weight());
                // One tap for today and earlier; future meals can be marked from the dish menu.
                if (recipe != null && date.compareTo(Dates.today()) <= 0) {
                    View action = ui.button(cooked ? "Undo" : "Cooked it", false, new View.OnClickListener() {
                        public void onClick(View v) {
                            if (cooked) undoCooked(entry);
                            else cooked(entry);
                        }
                    });
                    LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    ap.setMargins(ui.dp(6), 0, 0, 0);
                    line.addView(action, ap);
                }
                LinearLayout.LayoutParams dp = Ui.match();
                dp.setMargins(0, ui.dp(3), 0, 0);
                card.addView(line, dp);
            }
        }
        return card;
    }

    private void add(String date, String meal, String recipeId, String title) {
        PlanEntry p = new PlanEntry();
        p.date = date;
        p.meal = meal;
        p.recipeId = recipeId;
        p.title = title;
        save(p);
    }

    private void save(PlanEntry p) {
        try {
            app.store.savePlan(p);
            app.changed();
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Recipes meant for this meal come first. */
    private void pickDish(final String date, final String meal, String slot) {
        final List<Recipe> choices = new ArrayList<Recipe>();
        List<Recipe> others = new ArrayList<Recipe>();
        for (Recipe r : app.store.recipes()) (r.meals.contains(meal) ? choices : others).add(r);
        final int suited = choices.size();
        choices.addAll(others);
        final String[] labels = new String[choices.size() + 2];
        labels[0] = "Eating out or ordering in";
        labels[1] = "Something else (type it)";
        for (int i = 0; i < choices.size(); i++) {
            labels[i + 2] = choices.get(i).name + (i >= suited ? "  (other meal)" : "");
        }
        new AlertDialog.Builder(app).setTitle(slot)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) add(date, meal, "", "Eating out or ordering in");
                        else if (which == 1) typeDish(date, meal);
                        else add(date, meal, choices.get(which - 2).id, "");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void typeDish(final String date, final String meal) {
        final EditText input = ui.input("e.g. Leftovers", "");
        input.setSingleLine();
        new AlertDialog.Builder(app).setTitle("What is the meal?").setView(input)
                .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String s = input.getText().toString().trim();
                        if (!s.isEmpty()) add(date, meal, "", s);
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void dishMenu(final PlanEntry entry, final Recipe recipe, String name) {
        final boolean cooked = Cooking.isCooked(app.store, entry.id);
        final String[] labels = recipe == null ? new String[] {"Remove from this meal"}
                : cooked ? new String[] {"View recipe", "Undo cooked", "Remove from this meal"}
                : new String[] {"View recipe", "Cooked it", "Change servings", "Remove from this meal"};
        new AlertDialog.Builder(app).setTitle(name)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String choice = labels[which];
                        if (choice.startsWith("View")) new RecipeScreen(app).view(recipe.id);
                        else if (choice.equals("Cooked it")) cooked(entry);
                        else if (choice.startsWith("Undo")) undoCooked(entry);
                        else if (choice.startsWith("Change")) servings(entry);
                        else {
                            app.store.delete(entry.id);
                            app.changed();
                        }
                    }
                }).show();
    }

    private void cooked(final PlanEntry entry) {
        Cooking.Result result;
        try {
            result = Cooking.cook(app.store, entry);
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
        app.changed();
        StringBuilder body = new StringBuilder();
        section(body, "Taken off your pantry", result.taken);
        section(body, "Not taken off, no stock recorded", result.notInStock);
        section(body, "Check by hand, units differ", result.checkByHand);
        if (body.length() == 0) body.append("Nothing to take off: only items that are always in stock.");
        new AlertDialog.Builder(app).setTitle("Cooked").setMessage(body.toString().trim())
                .setPositiveButton("OK", null)
                .setNegativeButton("Undo", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { undoCooked(entry); }
                })
                .show();
    }

    private static void section(StringBuilder body, String title, List<String> lines) {
        if (lines.isEmpty()) return;
        body.append(title).append('\n');
        for (String line : lines) body.append("• ").append(line).append('\n');
        body.append('\n');
    }

    private void undoCooked(PlanEntry entry) {
        Cooking.undo(app.store, entry.id);
        app.changed();
    }

    private void servings(final PlanEntry entry) {
        String[] labels = new String[8];
        for (int i = 0; i < labels.length; i++) labels[i] = String.valueOf(i + 1);
        new AlertDialog.Builder(app).setTitle("How many servings?")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        entry.servings = which + 1;
                        save(entry);
                    }
                }).show();
    }

    private void copyLastWeek() {
        try {
            int added = app.store.copyWeek(Dates.plusDays(app.week, -7), app.week);
            if (added == 0) {
                app.toast("Nothing to copy into this week");
            } else {
                app.changed();
                app.toast("Added " + added + (added == 1 ? " dish" : " dishes"));
            }
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
