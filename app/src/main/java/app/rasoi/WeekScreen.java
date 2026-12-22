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
import app.rasoi.core.Suggester;
import app.rasoi.core.Videos;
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

        TextView suggest = ui.button("Suggest meals for empty slots", true, new View.OnClickListener() {
            public void onClick(View v) { suggestWeek(System.currentTimeMillis()); }
        });
        LinearLayout.LayoutParams sp = Ui.match();
        sp.setMargins(0, ui.dp(8), 0, 0);
        page.addView(suggest, sp);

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
            header.addView(ui.button("+ Add", false, new View.OnClickListener() {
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
                TextView dish = ui.text(name + (detail.isEmpty() ? "" : "\n" + detail.substring(5)), 15,
                        cooked ? Ui.MUTED : Ui.TEXT);
                dish.setPadding(ui.dp(10), ui.dp(4), ui.dp(6), ui.dp(4));
                View.OnClickListener menu = new View.OnClickListener() {
                    public void onClick(View v) { dishMenu(entry, recipe, name); }
                };
                dish.setOnClickListener(menu);
                LinearLayout line = ui.row();
                line.setBackground(ui.fill(Ui.BACKGROUND, 12));
                line.setPadding(ui.dp(5), ui.dp(5), ui.dp(5), ui.dp(5));
                View picture = app.images.tile(name, 10, recipe != null);
                picture.setOnClickListener(menu);
                line.addView(picture, new LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)));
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

    /** Picture cards of dishes; the ones meant for this meal come first. */
    private void pickDish(final String date, final String meal, final String slot) {
        final Sheet sheet = new Sheet(app, "Add to " + slot);
        LinearLayout quick = ui.row();
        quick(quick, sheet, "★ Suggest", new Runnable() {
            public void run() { suggestOne(date, meal, slot, System.currentTimeMillis()); }
        });
        quick(quick, sheet, "Eating out", new Runnable() {
            public void run() { add(date, meal, "", "Eating out or ordering in"); }
        });
        quick(quick, sheet, "Type it", new Runnable() {
            public void run() { typeDish(date, meal); }
        });
        sheet.body.addView(quick, Ui.match());

        List<Recipe> suited = new ArrayList<Recipe>(), others = new ArrayList<Recipe>();
        for (Recipe r : app.store.recipes()) (r.meals.contains(meal) ? suited : others).add(r);
        dishes(sheet, date, meal, null, suited);
        dishes(sheet, date, meal, "Other dishes", others);
        sheet.show();
    }

    private void quick(LinearLayout row, final Sheet sheet, String label, final Runnable go) {
        LinearLayout.LayoutParams p = Ui.weight();
        p.setMargins(ui.dp(4), ui.dp(2), ui.dp(4), ui.dp(6));
        row.addView(ui.button(label, false, new View.OnClickListener() {
            public void onClick(View v) {
                sheet.dialog.dismiss();
                go.run();
            }
        }), p);
    }

    private void dishes(final Sheet sheet, final String date, final String meal, String title, List<Recipe> list) {
        if (list.isEmpty()) return;
        if (title != null) sheet.body.addView(ui.heading(title));
        List<View> cells = new ArrayList<View>();
        for (final Recipe r : list) {
            LinearLayout card = ui.column();
            card.setBackground(ui.fill(Ui.CARD, 14));
            card.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
            card.addView(app.images.tile(r.name, 14),
                    new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(96)));
            TextView name = ui.text(r.name, 13, Ui.TEXT);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setPadding(ui.dp(2), ui.dp(4), 0, ui.dp(4));
            card.addView(name);
            View.OnClickListener pick = new View.OnClickListener() {
                public void onClick(View v) {
                    sheet.dialog.dismiss();
                    add(date, meal, r.id, "");
                }
            };
            card.addView(ui.addPill(pick), Ui.match());
            card.setOnClickListener(pick);
            cells.add(card);
        }
        sheet.body.addView(ui.grid(cells, app.columns(170)), Ui.match());
    }

    /** "ADD +" on a recipe: which day of this week and which meal. */
    void plan(final Recipe r) {
        final String today = Dates.today();
        final String monday = Dates.weekStart(today);
        final List<String> dates = new ArrayList<String>();
        final List<String> meals = new ArrayList<String>();
        List<String> labels = new ArrayList<String>();
        // Today and the next six days, only the meals this dish suits.
        for (int day = 0; day < 7; day++) {
            String date = Dates.plusDays(today, day);
            for (int m = 0; m < MEALS.length; m++) {
                if (!r.meals.contains(MEALS[m])) continue;
                dates.add(date);
                meals.add(MEALS[m]);
                String when = day == 0 ? "Today" : day == 1 ? "Tomorrow" : Dates.label(date, "EEE, d MMM");
                labels.add(when + ", " + MEAL_NAMES[m].toLowerCase(java.util.Locale.ENGLISH));
            }
        }
        new AlertDialog.Builder(app).setTitle("Add " + r.name)
                .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        add(dates.get(which), meals.get(which), r.id, "");
                        app.toast("Added to " + Dates.label(dates.get(which), "EEEE"));
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void suggestOne(final String date, final String meal, final String slot, final long seed) {
        final List<Suggester.Pick> picks = Suggester.options(app.store, date, meal, Dates.today(), 3, seed);
        if (picks.isEmpty()) {
            app.toast("No vegetarian recipe is marked for this meal yet");
            return;
        }
        String[] labels = new String[picks.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = picks.get(i).dishes() + "\n" + picks.get(i).why();
        new AlertDialog.Builder(app).setTitle("Ideas for " + slot)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { addPicks(picks.subList(which, which + 1)); }
                })
                .setNeutralButton("Shuffle", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { suggestOne(date, meal, slot, seed + 1); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** Shows the whole proposal first; untick anything you do not want. */
    private void suggestWeek(final long seed) {
        int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        int firstMealToday = hour < 11 ? 0 : hour < 15 ? 1 : hour < 22 ? 2 : 3;
        final List<Suggester.Pick> picks =
                Suggester.week(app.store, app.week, Dates.today(), firstMealToday, seed);
        if (picks.isEmpty()) {
            app.toast("No empty slots left to fill in this week");
            return;
        }
        String[] labels = new String[picks.size()];
        final boolean[] ticked = new boolean[picks.size()];
        for (int i = 0; i < labels.length; i++) {
            Suggester.Pick p = picks.get(i);
            String meal = MEAL_NAMES["BLD".indexOf(p.meal)].toLowerCase(java.util.Locale.ENGLISH);
            labels[i] = Dates.label(p.date, "EEE") + " " + meal + ": " + p.dishes() + "\n" + p.why();
            ticked[i] = true;
        }
        new AlertDialog.Builder(app).setTitle("Suggested meals")
                .setMultiChoiceItems(labels, ticked, new DialogInterface.OnMultiChoiceClickListener() {
                    public void onClick(DialogInterface d, int which, boolean on) { ticked[which] = on; }
                })
                .setPositiveButton("Add to week", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        List<Suggester.Pick> chosen = new ArrayList<Suggester.Pick>();
                        for (int i = 0; i < ticked.length; i++) if (ticked[i]) chosen.add(picks.get(i));
                        addPicks(chosen);
                    }
                })
                .setNeutralButton("Shuffle", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { suggestWeek(seed + 1); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void addPicks(List<Suggester.Pick> picks) {
        if (picks.isEmpty()) return;
        try {
            for (Suggester.Pick p : picks) Suggester.add(app.store, p);
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
        app.changed();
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
        List<String> options = new ArrayList<String>();
        if (recipe != null) {
            options.add("View recipe");
            options.add(recipe.video.isEmpty() ? "Search YouTube" : "Watch video");
            if (!recipe.reel.isEmpty()) options.add("Watch reel");
            if (cooked) {
                options.add("Undo cooked");
            } else {
                options.add("Cooked it");
                options.add("Change servings");
            }
        }
        options.add("Remove from this meal");
        final String[] labels = options.toArray(new String[0]);
        new AlertDialog.Builder(app).setTitle(name)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String choice = labels[which];
                        if (choice.startsWith("View")) new RecipeScreen(app).view(recipe.id);
                        else if (choice.equals("Watch video")) new RecipeScreen(app).preview(recipe.name, recipe.video);
                        else if (choice.equals("Watch reel")) new RecipeScreen(app).previewReel(recipe.name, recipe.reel);
                        else if (choice.equals("Search YouTube")) {
                            new RecipeScreen(app).open(Videos.search(recipe.name));
                        }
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
