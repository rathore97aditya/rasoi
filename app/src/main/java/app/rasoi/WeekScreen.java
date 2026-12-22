package app.rasoi;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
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
import java.util.Locale;

/** The chosen day's meals large, then all seven days small. Side by side on the unfolded screen. */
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
        List<PlanEntry> plan = app.store.plan(app.week, Dates.plusDays(app.week, 6));
        String day = shownDay();
        header(page);
        if (!app.wide()) {
            chosenDay(page, day, plan);
            wholeWeek(page, day, plan);
            return;
        }
        // Unfolded: the chosen day on the left, the whole week beside it.
        LinearLayout pair = ui.row();
        pair.setGravity(Gravity.TOP);
        pair.setBaselineAligned(false);
        LinearLayout left = ui.column(), right = ui.column();
        chosenDay(left, day, plan);
        wholeWeek(right, day, plan);
        LinearLayout.LayoutParams lp = Ui.weight();
        lp.setMargins(0, 0, ui.dp(10), 0);
        pair.addView(left, lp);
        LinearLayout.LayoutParams rp = Ui.weight();
        rp.setMargins(ui.dp(10), 0, 0, 0);
        pair.addView(right, rp);
        page.addView(pair, Ui.match());
    }

    /** The day picked on the strip, else today, else the Monday of a week that does not hold today. */
    private String shownDay() {
        String end = Dates.plusDays(app.week, 6), today = Dates.today();
        if (app.day.compareTo(app.week) >= 0 && app.day.compareTo(end) <= 0) return app.day;
        return today.compareTo(app.week) >= 0 && today.compareTo(end) <= 0 ? today : app.week;
    }

    private void header(LinearLayout page) {
        String thisWeek = Dates.weekStart(Dates.today());
        boolean current = app.week.equals(thisWeek);
        LinearLayout row = ui.row();
        LinearLayout words = ui.column();
        words.addView(ui.medium(current ? "This week"
                : app.week.equals(Dates.plusDays(thisWeek, 7)) ? "Next week"
                : app.week.equals(Dates.plusDays(thisWeek, -7)) ? "Last week" : "Another week", 26, Ui.TEXT));
        words.addView(ui.text(Dates.label(app.week, "d MMM") + " to "
                + Dates.label(Dates.plusDays(app.week, 6), "d MMM") + (current ? "" : "  ·  tap for this week"),
                13, Ui.MUTED));
        words.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { show(thisWeek(), ""); }
        });
        row.addView(words, Ui.weight());
        row.addView(ui.iconButton(R.drawable.ic_previous, "previous week", new View.OnClickListener() {
            public void onClick(View v) { show(Dates.plusDays(app.week, -7), ""); }
        }));
        View next = ui.iconButton(R.drawable.ic_next, "next week", new View.OnClickListener() {
            public void onClick(View v) { show(Dates.plusDays(app.week, 7), ""); }
        });
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        np.setMargins(ui.dp(8), 0, 0, 0);
        row.addView(next, np);
        page.addView(row, Ui.match());
    }

    private static String thisWeek() {
        return Dates.weekStart(Dates.today());
    }

    /** Another week or another day, drawn from the top. */
    private void show(String week, String day) {
        app.week = week;
        app.day = day;
        app.open(0);
    }

    private void chosenDay(LinearLayout into, final String day, List<PlanEntry> plan) {
        dayStrip(into, day, plan);
        String today = Dates.today();
        String when = day.equals(today) ? "Today" : day.equals(Dates.plusDays(today, 1)) ? "Tomorrow"
                : day.equals(Dates.plusDays(today, -1)) ? "Yesterday" : null;
        TextView title = ui.medium(when == null ? Dates.label(day, "EEEE, d MMMM")
                : when + ", " + Dates.label(day, "d MMMM"), 18, Ui.TEXT);
        title.setPadding(0, ui.dp(16), 0, ui.dp(2));
        into.addView(title);

        for (int m = 0; m < MEALS.length; m++) {
            List<PlanEntry> dishes = in(plan, day, MEALS[m]);
            if (dishes.isEmpty()) {
                into.addView(emptyMeal(day, m), spaced(10));
                continue;
            }
            for (PlanEntry dish : dishes) into.addView(mealCard(day, m, dish), spaced(10));
            into.addView(addAnother(day, m), spaced(6));
        }

        LinearLayout plans = ui.row();
        LinearLayout.LayoutParams a = Ui.weight();
        a.setMargins(0, 0, ui.dp(4), 0);
        plans.addView(ui.iconButton(R.drawable.ic_suggest, "Suggest meals", true, new View.OnClickListener() {
            public void onClick(View v) { suggestWeek(System.currentTimeMillis()); }
        }), a);
        LinearLayout.LayoutParams b = Ui.weight();
        b.setMargins(ui.dp(4), 0, 0, 0);
        plans.addView(ui.iconButton(R.drawable.ic_copy, "Copy last week", false, new View.OnClickListener() {
            public void onClick(View v) { copyLastWeek(); }
        }), b);
        into.addView(plans, spaced(16));
        TextView note = ui.text("Both fill only the empty meals of this week.", 12, Ui.MUTED);
        note.setGravity(Gravity.CENTER);
        into.addView(note, spaced(6));
    }

    /** Monday to Sunday. A dot marks the days that have something planned. */
    private void dayStrip(LinearLayout into, String chosen, List<PlanEntry> plan) {
        LinearLayout strip = ui.row();
        for (int i = 0; i < 7; i++) {
            final String date = Dates.plusDays(app.week, i);
            boolean on = date.equals(chosen), today = date.equals(Dates.today());
            boolean planned = false;
            for (PlanEntry e : plan) planned |= e.date.equals(date);
            LinearLayout cell = ui.column();
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, ui.dp(8), 0, ui.dp(6));
            GradientDrawable back = ui.fill(on ? Ui.PRIMARY : Ui.CARD, 20);
            if (today && !on) back.setStroke(ui.dp(1), Ui.PRIMARY);
            cell.setBackground(ui.pressable(back, 20));
            cell.addView(ui.text(Dates.label(date, "EEE"), 11, on ? Ui.ON_PRIMARY : Ui.MUTED));
            cell.addView(ui.medium(Dates.label(date, "d"), 17, on ? Ui.ON_PRIMARY : Ui.TEXT));
            View dot = new View(app);
            if (planned) dot.setBackground(ui.fill(on ? Ui.ON_PRIMARY : Ui.PRIMARY, 3));
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(ui.dp(5), ui.dp(5));
            dp.setMargins(0, ui.dp(3), 0, 0);
            cell.addView(dot, dp);
            cell.setContentDescription(Dates.label(date, "EEEE d MMMM") + (planned ? ", has meals" : ""));
            cell.setSelected(on);
            cell.setFocusable(true);
            cell.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    app.day = date;
                    app.redraw();
                }
            });
            LinearLayout.LayoutParams p = Ui.weight();
            p.setMargins(ui.dp(2), 0, ui.dp(2), 0);
            strip.addView(cell, p);
        }
        into.addView(strip, spaced(14));
    }

    /** Under a meal that has a dish: a meal can hold several, such as dal and rice. */
    private View addAnother(final String date, int m) {
        final String meal = MEALS[m], slot = slot(date, m);
        return ui.iconButton(R.drawable.ic_add, "Add another dish to " + MEAL_NAMES[m].toLowerCase(Locale.ENGLISH),
                false, new View.OnClickListener() {
                    public void onClick(View v) { pickDish(date, meal, slot); }
                });
    }

    /** A planned dish, large: the photo with the meal named on it, then the dish and what to do with it. */
    private View mealCard(final String date, int m, final PlanEntry entry) {
        final Recipe recipe = entry.recipeId.isEmpty() ? null : app.store.recipe(entry.recipeId);
        final String name = name(entry, recipe);
        final boolean cooked = Cooking.isCooked(app.store, entry.id);

        LinearLayout card = ui.column();
        card.setBackground(ui.pressable(ui.fill(Ui.CARD, 24), 24));
        card.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { dishMenu(entry, recipe, name); }
        });

        FrameLayout photo = new FrameLayout(app);
        photo.addView(app.images.tile(name, 18, recipe != null), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        TextView chip = ui.medium(MEAL_NAMES[m], 12, Ui.TEXT);
        chip.setBackground(ui.fill(Ui.BACKGROUND, 10));
        chip.setPadding(ui.dp(10), ui.dp(5), ui.dp(10), ui.dp(5));
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        cp.setMargins(ui.dp(10), ui.dp(10), 0, 0);
        photo.addView(chip, cp);
        card.addView(photo, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                ui.dp(app.wide() ? 200 : 164)));

        LinearLayout foot = ui.row();
        foot.setPadding(ui.dp(8), ui.dp(8), 0, 0);
        LinearLayout words = ui.column();
        words.addView(ui.medium(name, 18, Ui.TEXT));
        String detail = recipe == null ? "" : "Serves " + entry.servings;
        if (cooked) detail += (detail.isEmpty() ? "" : "  ·  ") + "Cooked";
        if (!detail.isEmpty()) words.addView(ui.text(detail, 13, Ui.MUTED));
        foot.addView(words, Ui.weight());
        // One tap for today and earlier; future meals can be marked from the dish menu.
        if (recipe != null && date.compareTo(Dates.today()) <= 0) {
            View action = ui.button(cooked ? "Undo" : "Cooked it", !cooked, new View.OnClickListener() {
                public void onClick(View v) {
                    if (cooked) undoCooked(entry);
                    else cooked(entry);
                }
            });
            foot.addView(action);
        } else {
            foot.addView(ui.iconButton(R.drawable.ic_more, "options for " + name, new View.OnClickListener() {
                public void onClick(View v) { dishMenu(entry, recipe, name); }
            }));
        }
        card.addView(foot, Ui.match());
        return card;
    }

    private View emptyMeal(final String date, int m) {
        final String meal = MEALS[m], slot = slot(date, m);
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(72));
        row.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        row.setBackground(ui.pressable(dashed(24), 24));
        ImageView plus = ui.icon(R.drawable.ic_add, Ui.ON_TINT);
        plus.setBackground(ui.fill(Ui.TINT, 20));
        row.addView(plus, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        LinearLayout words = ui.column();
        words.setPadding(ui.dp(14), 0, 0, 0);
        words.addView(ui.medium("Add " + MEAL_NAMES[m].toLowerCase(Locale.ENGLISH), 16, Ui.TEXT));
        words.addView(ui.text("Nothing planned", 13, Ui.MUTED));
        row.addView(words, Ui.weight());
        row.setFocusable(true);
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickDish(date, meal, slot); }
        });
        return row;
    }

    /** All seven days small: a thumbnail for each meal, a plus where there is none. */
    private void wholeWeek(LinearLayout into, String chosen, List<PlanEntry> plan) {
        into.addView(ui.heading("Week at a glance"));
        LinearLayout names = ui.row();
        names.addView(new View(app), new LinearLayout.LayoutParams(ui.dp(46), 1));
        for (String meal : MEAL_NAMES) {
            TextView t = ui.text(meal, 11, Ui.MUTED);
            t.setGravity(Gravity.CENTER);
            names.addView(t, Ui.weight());
        }
        into.addView(names, Ui.match());

        for (int i = 0; i < 7; i++) {
            final String date = Dates.plusDays(app.week, i);
            LinearLayout row = ui.row();
            row.setGravity(Gravity.TOP);
            row.setBaselineAligned(false);
            row.setBackground(ui.fill(date.equals(chosen) ? Ui.CARD : Ui.BACKGROUND, 16));
            row.setPadding(0, ui.dp(6), 0, ui.dp(6));

            LinearLayout when = ui.column();
            when.setGravity(Gravity.CENTER);
            when.addView(ui.text(Dates.label(date, "EEE"), 11, Ui.MUTED));
            when.addView(ui.medium(Dates.label(date, "d"), 17,
                    date.equals(Dates.today()) ? Ui.PRIMARY : Ui.TEXT));
            when.setContentDescription("show " + Dates.label(date, "EEEE d MMMM"));
            when.setFocusable(true);
            when.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { show(app.week, date); }
            });
            row.addView(when, new LinearLayout.LayoutParams(ui.dp(46), ui.dp(56)));

            for (int m = 0; m < MEALS.length; m++) {
                LinearLayout.LayoutParams p = Ui.weight();
                p.setMargins(ui.dp(3), 0, ui.dp(3), 0);
                row.addView(cell(date, m, in(plan, date, MEALS[m])), p);
            }
            into.addView(row, spaced(2));
        }
    }

    private View cell(final String date, int m, final List<PlanEntry> dishes) {
        final String meal = MEALS[m], slot = slot(date, m);
        LinearLayout cell = ui.column();
        cell.setFocusable(true);
        if (dishes.isEmpty()) {
            ImageView plus = ui.icon(R.drawable.ic_add, Ui.MUTED);
            plus.setBackground(dashed(12));
            plus.setPadding(0, ui.dp(18), 0, ui.dp(18));
            cell.addView(plus, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(56)));
            cell.setContentDescription("add " + slot);
            cell.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { pickDish(date, meal, slot); }
            });
            return cell;
        }
        final PlanEntry first = dishes.get(0);
        final Recipe recipe = first.recipeId.isEmpty() ? null : app.store.recipe(first.recipeId);
        final String name = name(first, recipe);
        cell.addView(app.images.tile(name, 12, recipe != null),
                new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(56)));
        TextView label = ui.text(dishes.size() > 1 ? "+" + (dishes.size() - 1) + "  " + name : name, 11, Ui.TEXT);
        label.setMaxLines(1);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.addView(label, Ui.match());
        cell.setContentDescription(slot + ", " + name);
        cell.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (dishes.size() > 1) show(app.week, date);
                else dishMenu(first, recipe, name);
            }
        });
        return cell;
    }

    private static List<PlanEntry> in(List<PlanEntry> plan, String date, String meal) {
        List<PlanEntry> out = new ArrayList<PlanEntry>();
        for (PlanEntry e : plan) if (e.date.equals(date) && e.meal.equals(meal)) out.add(e);
        return out;
    }

    private static String name(PlanEntry entry, Recipe recipe) {
        return entry.recipeId.isEmpty() ? entry.title : recipe == null ? "(deleted recipe)" : recipe.name;
    }

    private static String slot(String date, int m) {
        return Dates.label(date, "EEE") + " " + MEAL_NAMES[m].toLowerCase(Locale.ENGLISH);
    }

    private GradientDrawable dashed(int radiusDp) {
        GradientDrawable d = ui.fill(Ui.BACKGROUND, radiusDp);
        d.setStroke(ui.dp(1), Ui.OUTLINE, ui.dp(5), ui.dp(4));
        return d;
    }

    private LinearLayout.LayoutParams spaced(int topDp) {
        LinearLayout.LayoutParams p = Ui.match();
        p.setMargins(0, ui.dp(topDp), 0, 0);
        return p;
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
            name.setTypeface(Ui.MEDIUM);
            name.setLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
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
                        else if (choice.equals("Watch reel")) new RecipeScreen(app).previewReel(recipe);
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
