package app.rasoi;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.rasoi.core.Cooking;
import app.rasoi.core.Dates;
import app.rasoi.core.Household;
import app.rasoi.core.Leftovers;
import app.rasoi.core.NextMeal;
import app.rasoi.core.Nutrition;
import app.rasoi.core.PlanEntry;
import app.rasoi.core.Recipe;
import app.rasoi.core.Seed;
import app.rasoi.core.Soak;
import app.rasoi.core.Suggester;
import app.rasoi.core.Videos;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Today open with each meal's main course and sides; the other days one line each. */
final class WeekScreen {
    private static final String[] MEALS = {"B", "L", "D"};
    /** A snack belongs to a day, not to one of its meals, so it is never the next meal. */
    private static final String SNACK = "S";
    static final String[] MEAL_NAMES = {"Breakfast", "Lunch", "Dinner"};

    private final MainActivity app;
    private final Ui ui;
    private final MealNotes notes;

    WeekScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
        this.notes = new MealNotes(app);
    }

    void draw(LinearLayout page) {
        List<PlanEntry> plan = app.store.plan(app.week, Dates.plusDays(app.week, 6));
        String open = openDay();
        header(page);
        if (TargetsScreen.shown(app) && app.week.equals(Dates.weekStart(Dates.today()))) {
            page.addView(new TargetsScreen(app).weekCard(), spaced(10));
        }
        LinearLayout days = page;
        if (app.wide()) {
            // Unfolded: the open day on the left, the week beside it.
            LinearLayout pair = ui.row();
            pair.setGravity(Gravity.TOP);
            pair.setBaselineAligned(false);
            LinearLayout left = ui.column();
            days = ui.column();
            if (!open.isEmpty()) left.addView(dayOpen(open, plan), spaced(10));
            LinearLayout.LayoutParams lp = Ui.weight();
            lp.setMargins(0, 0, ui.dp(10), 0);
            pair.addView(left, lp);
            LinearLayout.LayoutParams rp = Ui.weight();
            rp.setMargins(ui.dp(10), 0, 0, 0);
            pair.addView(days, rp);
            page.addView(pair, Ui.match());
        }
        for (int i = 0; i < 7; i++) {
            String date = Dates.plusDays(app.week, i);
            boolean isOpen = date.equals(open) && !app.wide();
            days.addView(isOpen ? dayOpen(date, plan) : dayClosed(date, plan, date.equals(open)), spaced(10));
        }
        planButtons(page);
    }

    /** The day shown in full: the one tapped, else today. "none" after it has been folded away. */
    private String openDay() {
        String end = Dates.plusDays(app.week, 6), today = Dates.today();
        if (app.day.equals("none")) return "";
        if (app.day.compareTo(app.week) >= 0 && app.day.compareTo(end) <= 0) return app.day;
        if (app.focusDate.compareTo(app.week) >= 0 && app.focusDate.compareTo(end) <= 0) return app.focusDate;
        return today.compareTo(app.week) >= 0 && today.compareTo(end) <= 0 ? today : "";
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
            public void onClick(View v) { show(Dates.weekStart(Dates.today())); }
        });
        row.addView(words, Ui.weight());
        TextView help = ui.medium("?", 18, Ui.TEXT);
        help.setGravity(Gravity.CENTER);
        help.setBackground(ui.pressable(ui.fill(Ui.CARD, 22), 22));
        help.setContentDescription("tour of the app");
        help.setFocusable(true);
        help.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { Tour.menu(app); }
        });
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44));
        hp.setMargins(0, 0, ui.dp(8), 0);
        row.addView(help, hp);
        row.addView(ui.iconButton(R.drawable.ic_previous, "previous week", new View.OnClickListener() {
            public void onClick(View v) { show(Dates.plusDays(app.week, -7)); }
        }));
        View next = ui.iconButton(R.drawable.ic_next, "next week", new View.OnClickListener() {
            public void onClick(View v) { show(Dates.plusDays(app.week, 7)); }
        });
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        np.setMargins(ui.dp(8), 0, 0, 0);
        next.setTag("t-next");
        row.addView(next, np);
        row.setTag("t-weekhead");
        page.addView(row, Ui.match());
    }

    private void show(String week) {
        app.week = week;
        app.day = "";
        app.open(0);
    }

    private void unfold(String date) {
        app.day = date;
        app.redraw();
    }

    /** One line for a day: its main dishes. Tap to open it. */
    private View dayClosed(final String date, List<PlanEntry> plan, boolean marked) {
        boolean today = date.equals(Dates.today());
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(60));
        row.setPadding(ui.dp(14), ui.dp(8), ui.dp(12), ui.dp(8));
        GradientDrawable back = ui.fill(marked ? Ui.TINT : Ui.CARD, 18);
        if (today && !marked) back.setStroke(ui.dp(1), Ui.PRIMARY);
        row.setBackground(ui.pressable(back, 18));

        LinearLayout when = ui.column();
        when.addView(ui.text(Dates.label(date, "EEE"), 12, today ? Ui.PRIMARY : Ui.MUTED));
        when.addView(ui.medium(Dates.label(date, "d"), 18, today ? Ui.PRIMARY : Ui.TEXT));
        row.addView(when, new LinearLayout.LayoutParams(ui.dp(46), LinearLayout.LayoutParams.WRAP_CONTENT));

        StringBuilder line = new StringBuilder();
        for (String meal : MEALS) {
            List<PlanEntry> dishes = in(plan, date, meal);
            String first = "";
            for (PlanEntry e : mains(dishes)) {
                first = name(e, recipe(e));
                break;
            }
            if (first.isEmpty() && !dishes.isEmpty()) first = name(dishes.get(0), recipe(dishes.get(0)));
            if (!first.isEmpty()) line.append(line.length() == 0 ? "" : "  ·  ").append(first);
        }
        for (PlanEntry e : in(plan, date, SNACK)) {
            line.append(line.length() == 0 ? "" : "  ·  ").append(name(e, recipe(e)));
        }
        TextView summary = ui.text(line.length() == 0 ? "Nothing planned" : line.toString(), 14,
                line.length() == 0 ? Ui.MUTED : Ui.TEXT);
        summary.setMaxLines(1);
        summary.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(summary, Ui.weight());
        View noted = notes.mark(date, Dates.label(date, "EEEE d MMMM"), "B", "L", "D", SNACK);
        if (noted != null) row.addView(noted, size(36));
        row.addView(ui.icon(R.drawable.ic_expand, Ui.MUTED), new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        row.setContentDescription("open " + Dates.label(date, "EEEE d MMMM") + ": " + summary.getText());
        row.setFocusable(true);
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { unfold(date); }
        });
        row.setTag("t-day");
        return row;
    }

    /** The open day: each planned meal with its main course and sides; empty meals in one quiet line. */
    private View dayOpen(final String date, List<PlanEntry> plan) {
        LinearLayout card = ui.column();
        card.setTag("t-today");
        card.setBackground(ui.fill(Ui.CARD, 24));
        card.setPadding(ui.dp(14), ui.dp(10), ui.dp(10), ui.dp(12));

        String today = Dates.today();
        String when = date.equals(today) ? "Today" : date.equals(Dates.plusDays(today, 1)) ? "Tomorrow"
                : date.equals(Dates.plusDays(today, -1)) ? "Yesterday" : Dates.label(date, "EEEE");
        LinearLayout head = ui.row();
        head.addView(ui.medium(when, 22, Ui.TEXT));
        TextView exact = ui.text(Dates.label(date, "EEE, d MMM"), 13, Ui.MUTED);
        exact.setPadding(ui.dp(10), ui.dp(4), 0, 0);
        head.addView(exact, Ui.weight());
        if (!app.wide()) {
            head.addView(ui.icon(R.drawable.ic_collapse, Ui.MUTED),
                    new LinearLayout.LayoutParams(ui.dp(32), ui.dp(44)));
            head.setContentDescription("fold away " + when);
            head.setFocusable(true);
            head.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { unfold("none"); }
            });
        }
        card.addView(head, Ui.match());
        soak(card, date);

        if (date.equals(app.focusDate)) {
            nextMealFirst(card, date, plan);
            return card;
        }
        List<Integer> empty = new ArrayList<Integer>();
        for (int m = 0; m < MEALS.length; m++) {
            List<PlanEntry> dishes = in(plan, date, MEALS[m]);
            if (dishes.isEmpty() && !notes.has(date, MEALS[m])) empty.add(m);
            else {
                LinearLayout block = ui.column();
                block.setTag("t-meal-" + MEALS[m]);
                meal(block, date, m, dishes);
                card.addView(block, Ui.match());
            }
        }

        boolean snacked = !in(plan, date, SNACK).isEmpty() || notes.has(date, SNACK);
        if (snacked) snacks(card, date, plan);
        if (!empty.isEmpty() || !snacked) {
            LinearLayout add = ui.row();
            for (final int m : empty) {
                final String meal = MEALS[m], slot = slot(date, m);
                TextView chip = chip("+ " + MEAL_NAMES[m], new View.OnClickListener() {
                    public void onClick(View v) { pickDish(date, meal, slot); }
                });
                chip.setContentDescription("add " + slot);
                add.addView(chip, beside());
            }
            if (!snacked) add.addView(snackChip(date), beside());
            HorizontalScrollView fit = new HorizontalScrollView(app);
            fit.setHorizontalScrollBarEnabled(false);
            fit.addView(add);
            card.addView(fit, spaced(12));
        }
        return card;
    }

    /** What to put in water this evening, for a meal in the next day or two. */
    private void soak(LinearLayout card, String date) {
        if (date.compareTo(Dates.today()) < 0) return;
        List<Soak.Need> needs = Soak.on(app.store, date);
        if (needs.isEmpty()) return;
        LinearLayout note = ui.column();
        note.setBackground(ui.fill(Ui.TINT, 14));
        note.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        note.addView(ui.medium((date.equals(Dates.today()) ? "Tonight: soak " : "That evening: soak ")
                + Soak.list(needs), 14, Ui.ON_TINT));
        note.addView(ui.text(Soak.detail(needs), 13, Ui.ON_TINT));
        card.addView(note, spaced(8));
    }

    /** Only the next meal is unfolded; the day's other meals wait in one line each. */
    private void nextMealFirst(LinearLayout card, String date, List<PlanEntry> plan) {
        for (int m = 0; m < MEALS.length; m++) {
            List<PlanEntry> dishes = in(plan, date, MEALS[m]);
            if (app.openMeals.contains(date + "|" + MEALS[m])) {
                LinearLayout block = ui.column();
                block.setTag("t-meal-" + MEALS[m]);
                meal(block, date, m, dishes);
                card.addView(block, Ui.match());
            } else {
                card.addView(drawer(date, MEALS[m], MEAL_NAMES[m], dishes, plan), spaced(8));
            }
        }
        if (in(plan, date, SNACK).isEmpty() && !notes.has(date, SNACK)) {
            LinearLayout add = ui.row();
            add.addView(snackChip(date), beside());
            card.addView(add, spaced(10));
        } else {
            snacks(card, date, plan);
        }
    }

    private LinearLayout.LayoutParams beside() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, 0, ui.dp(8), 0);
        return p;
    }

    private View snackChip(final String date) {
        TextView chip = chip("+ Snack", new View.OnClickListener() {
            public void onClick(View v) { pickDish(date, SNACK, snackSlot(date)); }
        });
        chip.setContentDescription("add " + snackSlot(date));
        chip.setTag("t-snack");
        return chip;
    }

    private static String snackSlot(String date) {
        return Dates.label(date, "EEE") + " snack";
    }

    /** The day's snacks: folded to a line on the day of the next meal until tapped. */
    private void snacks(LinearLayout card, final String date, List<PlanEntry> plan) {
        final List<PlanEntry> dishes = in(plan, date, SNACK);
        if (date.equals(app.focusDate) && !app.openMeals.contains(date + "|" + SNACK)) {
            card.addView(drawer(date, SNACK, "Snacks", dishes, plan), spaced(8));
            return;
        }
        LinearLayout head = ui.row();
        title(head, date, SNACK, "Snacks", snackSlot(date));
        if (dishes.size() > 1) head.addView(bin("snacks", dishes, "Snacks removed"), size(40));
        head.addView(plus(snackSlot(date), date, SNACK), size(40));
        card.addView(head, spaced(8));
        for (PlanEntry e : dishes) card.addView(dishRow(date, e, true), spaced(2));
        card.addView(notes.line(date, SNACK, snackSlot(date)), wrapped());
    }

    private LinearLayout.LayoutParams wrapped() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams size(int dp) {
        return new LinearLayout.LayoutParams(ui.dp(dp), ui.dp(dp));
    }

    private View plus(final String slot, final String date, final String meal) {
        ImageView plus = ui.icon(R.drawable.ic_add, Ui.PRIMARY);
        plus.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
        plus.setBackground(ui.pressable(ui.fill(Ui.CARD, 20), 20));
        plus.setContentDescription("add to " + slot);
        plus.setTag("t-plus");
        plus.setFocusable(true);
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickDish(date, meal, slot); }
        });
        return plus;
    }

    /** A quiet bin. It removes from this day only, and offers Undo instead of asking first. */
    private View bin(String what, final List<PlanEntry> entries, final String said) {
        ImageView bin = ui.icon(R.drawable.ic_delete, Ui.MUTED);
        bin.setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9));
        bin.setBackground(ui.pressable(ui.fill(Ui.CARD, 20), 20));
        bin.setContentDescription("remove " + what);
        bin.setTag("t-bin");
        bin.setFocusable(true);
        bin.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { remove(new ArrayList<PlanEntry>(entries), said); }
        });
        return bin;
    }

    /** Takes dishes off the plan. To buy and the other phone follow; the recipes stay. */
    private void remove(final List<PlanEntry> dishes, String said) {
        final List<PlanEntry> entries = new ArrayList<PlanEntry>(dishes);
        List<PlanEntry> leftovers = Leftovers.removedWith(app.store, dishes);
        entries.addAll(leftovers);
        if (!leftovers.isEmpty()) said = said.replace(" removed", " and leftovers removed");
        for (PlanEntry e : entries) app.store.delete(e.id);
        app.changed();
        app.offerUndo(said, new Runnable() {
            public void run() {
                try {
                    for (PlanEntry e : entries) app.store.savePlan(e);
                } catch (org.json.JSONException e) {
                    throw new IllegalStateException(e);
                }
                app.changed();
            }
        });
    }

    /** The name of a meal or of the snacks; on the day of the next meal a tap folds it away again. */
    private void title(LinearLayout head, final String date, final String meal, String label, String slot) {
        TextView title = ui.medium(label, 13, Ui.PRIMARY);
        if (!date.equals(app.focusDate)) {
            head.addView(title, Ui.weight());
            return;
        }
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setMinHeight(ui.dp(40));
        title.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_collapse, 0);
        title.setCompoundDrawableTintList(ColorStateList.valueOf(Ui.MUTED));
        title.setContentDescription("fold away " + slot);
        title.setFocusable(true);
        title.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                app.openMeals.remove(date + "|" + meal);
                app.redraw();
            }
        });
        head.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        head.addView(new View(app), new LinearLayout.LayoutParams(0, 1, 1f));
    }

    private View drawer(final String date, final String code, String label, List<PlanEntry> dishes,
            List<PlanEntry> plan) {
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(52));
        row.setPadding(ui.dp(12), ui.dp(6), ui.dp(8), ui.dp(6));
        row.setBackground(ui.pressable(ui.fill(Ui.BACKGROUND, 14), 14));
        TextView name = ui.medium(label, 13, Ui.PRIMARY);
        name.setMinWidth(ui.dp(76));
        row.addView(name);

        StringBuilder line = new StringBuilder();
        List<PlanEntry> ordered = mains(dishes);
        for (PlanEntry e : dishes) if (e.isSide(recipe(e))) ordered.add(e);
        for (PlanEntry e : ordered) line.append(line.length() == 0 ? "" : ", ").append(name(e, recipe(e)));
        if (Household.NOBODY.equals(Household.eaters(app.store, date, code))) {
            line.setLength(0);
            line.append("Eating out");
        }
        TextView summary = ui.text(line.length() == 0 ? "Nothing planned" : line.toString(), 14,
                line.length() == 0 ? Ui.MUTED : Ui.TEXT);
        summary.setMaxLines(1);
        summary.setEllipsize(TextUtils.TruncateAt.END);
        summary.setPadding(0, 0, ui.dp(6), 0);
        row.addView(summary, Ui.weight());
        View noted = notes.mark(date, Dates.label(date, "EEE") + " " + label.toLowerCase(java.util.Locale.US), code);
        if (noted != null) row.addView(noted, size(36));
        if (NextMeal.cooked(app.store, plan, code)) {
            row.addView(ui.icon(R.drawable.ic_check, Ui.PRIMARY),
                    new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        }
        row.addView(ui.icon(R.drawable.ic_expand, Ui.MUTED), new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        row.setContentDescription("show " + label + ": " + summary.getText());
        row.setFocusable(true);
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                app.openMeals.add(date + "|" + code);
                app.redraw();
            }
        });
        row.setTag("t-drawer");
        return row;
    }

    private void meal(LinearLayout card, final String date, int m, List<PlanEntry> dishes) {
        final String meal = MEALS[m], slot = slot(date, m);
        LinearLayout head = ui.row();
        title(head, date, meal, MEAL_NAMES[m], slot);
        final List<Household.Person> people = Household.people(app.store);
        final String eaters = people.isEmpty() ? "" : Household.eaters(app.store, date, meal);
        String mood = "";
        if (!people.isEmpty()) {
            String label = eaters.equals(Household.NOBODY) ? "Eating out" : "Both";
            for (Household.Person p : people) if (p.id.equals(eaters)) label = app.who(p) + " only";
            StringBuilder hunger = new StringBuilder();
            for (Household.Person p : people) {
                if (eaters.equals(Household.NOBODY) || !eaters.isEmpty() && !eaters.equals(p.id)) continue;
                int level = Household.hunger(app.store, date, meal, p.id);
                if (level == Household.USUAL) continue;
                hunger.append(hunger.length() == 0 ? "" : "  ·  ").append(app.who(p))
                        .append(level == Household.LIGHT ? " light" : " very hungry");
            }
            mood = hunger.toString();
            TextView who = ui.chip(label, false, new View.OnClickListener() {
                public void onClick(View v) { pickEaters(date, meal, slot, people); }
            });
            who.setContentDescription("who eats " + slot + ": " + label);
            who.setTag("t-who");
            head.addView(who);
        }
        if (dishes.size() > 1) {
            head.addView(bin(slot, dishes, MEAL_NAMES[m] + " removed"), size(40));
        }
        head.addView(plus(slot, date, meal), size(40));
        card.addView(head, spaced(8));
        if (!mood.isEmpty()) card.addView(ui.text(mood, 12, Ui.PRIMARY));
        if (dishes.isEmpty()) {
            TextView nothing = ui.text("Nothing planned yet. Tap + to add a dish.", 14, Ui.MUTED);
            nothing.setPadding(0, ui.dp(4), 0, ui.dp(4));
            card.addView(nothing);
        }

        List<PlanEntry> sides = new ArrayList<PlanEntry>();
        for (PlanEntry e : mains(dishes)) card.addView(dishRow(date, e, false), spaced(2));
        for (PlanEntry e : dishes) if (e.isSide(recipe(e))) sides.add(e);
        if (!sides.isEmpty()) {
            TextView label = ui.text("Sides", 12, Ui.MUTED);
            label.setPadding(0, ui.dp(4), 0, 0);
            card.addView(label);
            for (PlanEntry e : sides) card.addView(dishRow(date, e, true), spaced(2));
        }
        TextView more = ui.medium("+ Side", 13, Ui.MUTED);
        more.setGravity(Gravity.CENTER_VERTICAL);
        more.setMinHeight(ui.dp(36));
        more.setMinWidth(ui.dp(72));
        more.setContentDescription("add a side to " + slot);
        more.setFocusable(true);
        more.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickSide(date, meal, slot); }
        });
        LinearLayout under = ui.row();
        under.setGravity(Gravity.CENTER_VERTICAL);
        under.addView(more, beside());
        under.addView(notes.line(date, meal, slot));
        card.addView(under, wrapped());
    }

    /** The main course of a meal: the dal or sabzi first, then its rice or roti. */
    private List<PlanEntry> mains(List<PlanEntry> dishes) {
        List<PlanEntry> first = new ArrayList<PlanEntry>(), then = new ArrayList<PlanEntry>();
        for (PlanEntry e : dishes) {
            Recipe r = recipe(e);
            if (!e.isSide(r)) (r != null && r.side ? then : first).add(e);
        }
        first.addAll(then);
        return first;
    }

    /** Protein and calories of this phone's own plate, or of one serving where it has none. */
    private void facts(LinearLayout words, final PlanEntry entry, final Recipe recipe,
                       List<Household.Person> people, String eaters) {
        Nutrition.Result result = Nutrition.serving(recipe);
        for (Household.Person p : people) {
            if (p.id.equals(app.me()) && (eaters.isEmpty() || eaters.equals(p.id))) {
                result = Nutrition.portion(app.store, entry, p.id, recipe);
            }
        }
        if (!result.known()) return;
        // What the row has left beside the picture, the bin and the tick.
        int across = app.getResources().getConfiguration().screenWidthDp - (app.rail() ? 88 : 0);
        int card = app.wide() ? (Math.min(across, 1200) - 48) / 2 - 10 : across - 24;
        words.addView(NutritionViews.strip(app, result, card - 24 - 60 - 20 - 36 - 44, new View.OnClickListener() {
            public void onClick(View v) { nutrition(entry, recipe); }
        }));
    }

    /** Picture, name, and a circle to tick once it is cooked. Tap the row for everything else. */
    private View dishRow(String date, final PlanEntry entry, boolean small) {
        final boolean leftovers = entry.isLeftovers();
        final Recipe recipe = entry.onPlate().isEmpty() ? null : app.store.recipe(entry.onPlate());
        final String name = name(entry, recipe);
        final boolean cooked = Cooking.isCooked(app.store, entry.id);
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(small ? 48 : 68));
        row.setBackground(ui.pressable(ui.fill(Ui.CARD, 14), 14));
        row.addView(app.images.tile(leftovers && recipe != null ? recipe.name : name, small ? 10 : 14, recipe != null),
                new LinearLayout.LayoutParams(ui.dp(small ? 40 : 60), ui.dp(small ? 40 : 60)));
        LinearLayout words = ui.column();
        words.setPadding(ui.dp(12), 0, ui.dp(8), 0);
        words.addView(small ? ui.text(name, 14, Ui.TEXT) : ui.medium(name, 17, Ui.TEXT));
        List<Household.Person> people = Household.people(app.store);
        String eaters = people.isEmpty() ? "" : Household.eaters(app.store, entry.date, entry.meal);
        boolean cooking = !eaters.equals(Household.NOBODY);
        String extra = Leftovers.line(app.store, entry);
        if (!extra.isEmpty()) words.addView(ui.text(extra, 12, Ui.PRIMARY));
        if (leftovers) {
            // Already cooked, so there is no amount to cook.
        } else if (recipe != null && entry.servings != 2) {
            words.addView(ui.text("Serves " + entry.servings, 12, Ui.MUTED));
        } else if (recipe != null && !small && !people.isEmpty() && cooking) {
            String each = portions(entry, recipe, people, eaters);
            if (!each.isEmpty()) words.addView(ui.text(each, 12, Ui.MUTED));
        }
        if (recipe != null && !small) facts(words, entry, recipe, people, eaters);
        row.addView(words, Ui.weight());
        row.addView(bin(name, Collections.singletonList(entry), name + " removed"), size(36));
        // One tap for today and earlier; future meals can be marked from the dish menu.
        if ((recipe != null || leftovers) && (cooking || cooked) && date.compareTo(Dates.today()) <= 0) {
            row.addView(tick(entry, name, cooked), new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        }
        row.setFocusable(true);
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { dishMenu(entry, recipe, name); }
        });
        row.setTag("t-dish");
        return row;
    }

    private View tick(final PlanEntry entry, String name, final boolean cooked) {
        FrameLayout area = new FrameLayout(app);
        ImageView circle = ui.icon(R.drawable.ic_check, cooked ? Ui.ON_PRIMARY : Ui.OUTLINE);
        GradientDrawable back = ui.fill(cooked ? Ui.PRIMARY : Ui.CARD, 15);
        if (!cooked) back.setStroke(ui.dp(2), Ui.OUTLINE);
        circle.setBackground(back);
        circle.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        area.addView(circle, new FrameLayout.LayoutParams(ui.dp(30), ui.dp(30), Gravity.CENTER));
        String done = entry.isLeftovers() ? "eaten" : "cooked";
        area.setContentDescription(cooked ? name + " is " + done + ", tap to undo" : "mark " + name + " " + done);
        area.setTag("t-tick");
        area.setFocusable(true);
        area.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (cooked) undoCooked(entry);
                else cooked(entry);
            }
        });
        return area;
    }

    private void planButtons(LinearLayout page) {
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
        plans.setTag("t-plan");
        page.addView(plans, spaced(18));
    }

    private TextView chip(String label, View.OnClickListener click) {
        TextView t = ui.medium(label, 13, Ui.PRIMARY);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.dp(40));
        t.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6));
        GradientDrawable back = ui.fill(Ui.BACKGROUND, 20);
        back.setStroke(ui.dp(1), Ui.OUTLINE);
        t.setBackground(ui.pressable(back, 20));
        t.setFocusable(true);
        t.setOnClickListener(click);
        return t;
    }

    private Recipe recipe(PlanEntry e) {
        return e.recipeId.isEmpty() ? null : app.store.recipe(e.recipeId);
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
        app.openMeals.add(date + "|" + meal);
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

    /**
     * Search on top. Under it, everyday sides as one-tap chips and then every main course, this
     * meal's first; or, once something is typed, whatever matches from the whole recipe book.
     */
    void pickDish(final String date, final String meal, final String slot) {
        final Picker picker = new Picker(app, "Add to " + slot);
        final Sheet sheet = picker.sheet;
        final boolean snack = meal.equals(SNACK);
        // Breakfast dishes are the light ones, so they lead the list of snacks.
        String like = snack ? "B" : meal;
        final List<Recipe> suited = new ArrayList<Recipe>(), others = new ArrayList<Recipe>();
        final List<Recipe> staples = new ArrayList<Recipe>(), sides = new ArrayList<Recipe>();
        for (Recipe r : app.store.recipes()) {
            if (!r.side) (r.meals.contains(like) ? suited : others).add(r);
            else if (!r.underSides()) staples.add(r);
            else sides.add(r);
        }
        final Picker.Pick pick = picked(sheet, date, meal);
        final Picker.About about = about();
        picker.show(new Picker.Content() {
            public List<LazyList.Block> browse() {
                List<LazyList.Block> out = new ArrayList<LazyList.Block>();
                LinearLayout quick = ui.row();
                if (!snack) {
                    quick(quick, sheet, "★ Suggest", new Runnable() {
                        public void run() { suggestOne(date, meal, slot, System.currentTimeMillis()); }
                    });
                    quick(quick, sheet, "Eating out", new Runnable() {
                        public void run() { add(date, meal, "", "Eating out or ordering in"); }
                    });
                }
                quick(quick, sheet, "Type it", new Runnable() {
                    public void run() { typeDish(date, meal, false); }
                });
                quick.setTag("t-quick");
                out.add(Picker.just(quick));
                LinearLayout extras = ui.column();
                sideChips(extras, sheet, date, meal);
                extras.addView(ui.heading(snack ? "Light dishes" : "Main course"));
                if (!snack) chips(extras, sheet, date, meal, staples);
                out.add(Picker.just(extras));
                out.addAll(picker.rows(suited, about, pick));
                if (!others.isEmpty()) out.add(picker.heading("Other dishes"));
                out.addAll(picker.rows(others, about, pick));
                return out;
            }

            public List<LazyList.Block> results(Finder finder) {
                // Everything, so that nothing is out of reach; this meal's first among equals.
                List<Recipe> all = new ArrayList<Recipe>(suited);
                all.addAll(others);
                all.addAll(staples);
                all.addAll(sides);
                return found(picker, finder, all, date, meal, false, pick, about);
            }
        });
    }

    /** The matches, with a way to add the typed words themselves. */
    private List<LazyList.Block> found(final Picker picker, final Finder finder, List<Recipe> from,
            final String date, final String meal, final boolean side, Picker.Pick pick, Picker.About about) {
        List<LazyList.Block> out = new ArrayList<LazyList.Block>();
        final String typed = finder.query.trim();
        if (!typed.isEmpty()) {
            out.add(picker.button("+ Add \"" + typed + "\" as typed", new View.OnClickListener() {
                public void onClick(View v) {
                    picker.sheet.dialog.dismiss();
                    addTyped(date, meal, typed, side);
                }
            }));
        }
        List<Recipe> matching = finder.of(from);
        if (matching.isEmpty()) out.add(picker.note("No dish matches."));
        out.addAll(picker.rows(matching, about, pick));
        return out;
    }

    private Picker.Pick picked(final Sheet sheet, final String date, final String meal) {
        return new Picker.Pick() {
            public void picked(Recipe r) {
                sheet.dialog.dismiss();
                add(date, meal, r.id, "");
            }
        };
    }

    private Picker.About about() {
        return new Picker.About() {
            public String of(Recipe r) { return Finder.about(app.store, r); }
        };
    }

    private void pickSide(final String date, final String meal, String slot) {
        final Picker picker = new Picker(app, "Side for " + slot);
        final Sheet sheet = picker.sheet;
        final List<Recipe> sides = new ArrayList<Recipe>();
        for (Recipe r : app.store.recipes()) if (r.underSides()) sides.add(r);
        picker.show(new Picker.Content() {
            public List<LazyList.Block> browse() {
                LinearLayout all = ui.column();
                sideChips(all, sheet, date, meal);
                LinearLayout quick = ui.row();
                quick(quick, sheet, "Type a side", new Runnable() {
                    public void run() { typeDish(date, meal, true); }
                });
                LinearLayout.LayoutParams p = Ui.match();
                p.setMargins(0, ui.dp(10), 0, 0);
                all.addView(quick, p);
                List<LazyList.Block> out = new ArrayList<LazyList.Block>();
                out.add(Picker.just(all));
                return out;
            }

            public List<LazyList.Block> results(Finder finder) {
                return found(picker, finder, sides, date, meal, true, picked(sheet, date, meal), about());
            }
        });
    }

    /** The side dishes, the everyday ones first. */
    private void sideChips(LinearLayout into, Sheet sheet, String date, String meal) {
        List<Recipe> sides = new ArrayList<Recipe>(), rest = new ArrayList<Recipe>();
        for (String name : Seed.QUICK_SIDES) {
            for (Recipe r : app.store.recipes()) if (r.underSides() && r.name.equalsIgnoreCase(name)) sides.add(r);
        }
        for (Recipe r : app.store.recipes()) {
            boolean everyday = false;
            for (Recipe s : sides) everyday |= s.id.equals(r.id);
            if (r.underSides() && !everyday) rest.add(r);
        }
        sides.addAll(rest);
        if (sides.isEmpty()) return;
        into.addView(ui.heading(meal.equals(SNACK) ? "Quick" : "Sides"));
        chips(into, sheet, date, meal, sides);
        into.getChildAt(into.getChildCount() - 1).setTag("t-sides");
    }

    /** One tap on a name adds it to the meal. */
    private void chips(LinearLayout into, final Sheet sheet, final String date, final String meal,
            List<Recipe> list) {
        if (list.isEmpty()) return;
        List<View> cells = new ArrayList<View>();
        for (final Recipe r : list) {
            cells.add(chip("+ " + r.name, new View.OnClickListener() {
                public void onClick(View v) {
                    sheet.dialog.dismiss();
                    add(date, meal, r.id, "");
                }
            }));
        }
        into.addView(ui.grid(cells, app.sheetColumns(125)), Ui.match());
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
            for (Suggester.Pick p : picks) {
                Suggester.add(app.store, p);
                app.openMeals.add(p.date + "|" + p.meal);
            }
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
        app.changed();
    }

    private void typeDish(final String date, final String meal, final boolean side) {
        final EditText input = ui.input(side ? "e.g. Pickle, papad" : "e.g. Leftovers", "");
        input.setSingleLine();
        AlertDialog.Builder ask = new AlertDialog.Builder(app)
                .setTitle(side ? "Which side?" : meal.equals(SNACK) ? "What is the snack?" : "What is the meal?")
                .setView(input)
                .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { addTyped(date, meal, input.getText().toString(), side); }
                })
                .setNegativeButton("Cancel", null);
        if (!side && !meal.equals(SNACK)) {
            ask.setNeutralButton("Add as side", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) { addTyped(date, meal, input.getText().toString(), true); }
            });
        }
        ask.show();
    }

    private void addTyped(String date, String meal, String words, boolean side) {
        String s = words.trim();
        if (s.isEmpty()) return;
        PlanEntry p = new PlanEntry();
        p.date = date;
        p.meal = meal;
        p.title = s;
        p.side = side;
        save(p);
    }

    private void dishMenu(final PlanEntry entry, final Recipe recipe, final String name) {
        final boolean cooked = Cooking.isCooked(app.store, entry.id);
        final List<Household.Person> people = Household.people(app.store);
        boolean cooking = people.isEmpty()
                || !Household.eaters(app.store, entry.date, entry.meal).equals(Household.NOBODY);
        List<String> options = new ArrayList<String>();
        if (recipe != null) {
            options.add("View recipe");
            options.add(recipe.video.isEmpty() ? "Search YouTube" : "Watch video");
            if (!recipe.reel.isEmpty()) options.add("Watch reel");
            if (!recipe.pin.isEmpty()) options.add("View pin");
        }
        if (entry.isLeftovers()) {
            if (cooked) options.add("Undo eaten");
            else if (cooking) options.add("Ate it");
        } else if (recipe != null) {
            if (cooked) {
                options.add("Undo cooked");
            } else {
                if (cooking) options.add("Cooked it");
                options.add(people.isEmpty() ? "Change servings" : "Cooking for guests");
            }
        }
        final List<Leftovers.Slot> later = Leftovers.slots(app.store, entry, Dates.today());
        if (cooking && !later.isEmpty()) options.add("Eat leftovers later");
        if (recipe != null && !people.isEmpty() && !entry.isLeftovers()) options.add("Portions");
        if (recipe != null) options.add("Nutrition");
        options.add("Remove from this day");
        final String[] labels = options.toArray(new String[0]);
        new AlertDialog.Builder(app).setTitle(name)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String choice = labels[which];
                        if (choice.equals("View pin")) new RecipeScreen(app).previewPin(recipe);
                        else if (choice.equals("View recipe")) new RecipeScreen(app).view(recipe.id);
                        else if (choice.equals("Watch video")) new RecipeScreen(app).preview(recipe.name, recipe.video);
                        else if (choice.equals("Watch reel")) new RecipeScreen(app).previewReel(recipe);
                        else if (choice.equals("Search YouTube")) {
                            new RecipeScreen(app).open(Videos.search(recipe.name));
                        }
                        else if (choice.equals("Cooked it") || choice.equals("Ate it")) cooked(entry);
                        else if (choice.startsWith("Eat leftovers")) leftovers(entry, name, later);
                        else if (choice.startsWith("Undo")) undoCooked(entry);
                        else if (choice.startsWith("Change") || choice.startsWith("Cooking for")) servings(entry);
                        else if (choice.equals("Portions")) portionSheet(entry, recipe, people);
                        else if (choice.equals("Nutrition")) nutrition(entry, recipe);
                        else remove(Collections.singletonList(entry), name + " removed");
                    }
                }).show();
    }

    /** Which later meal the extra is for. Nothing is bought or taken off At home for it. */
    private void leftovers(final PlanEntry entry, String name, final List<Leftovers.Slot> later) {
        String today = Dates.today();
        String[] labels = new String[later.size()];
        for (int i = 0; i < labels.length; i++) {
            Leftovers.Slot s = later.get(i);
            String when = s.date.equals(today) ? "Today" : s.date.equals(Dates.plusDays(today, 1)) ? "Tomorrow"
                    : Dates.label(s.date, "EEE, d MMM");
            labels[i] = when + ", " + MEAL_NAMES["BLD".indexOf(s.meal)].toLowerCase(Locale.ENGLISH)
                    + (s.planned.isEmpty() ? "" : "\nPlanned: " + s.planned);
        }
        new AlertDialog.Builder(app).setTitle(name + ": eat leftovers on")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        Leftovers.Slot s = later.get(which);
                        final PlanEntry added;
                        try {
                            added = Leftovers.add(app.store, entry, s.date, s.meal);
                        } catch (org.json.JSONException e) {
                            throw new IllegalStateException(e);
                        }
                        app.openMeals.add(s.date + "|" + s.meal);
                        app.changed();
                        app.offerUndo("Leftovers added to " + slot(s.date, "BLD".indexOf(s.meal)), new Runnable() {
                            public void run() {
                                app.store.delete(added.id);
                                app.changed();
                            }
                        });
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void nutrition(PlanEntry entry, Recipe recipe) {
        int meal = java.util.Arrays.asList(MEALS).indexOf(entry.meal);
        app.message(recipe.name + ", estimate", Nutrition.report(app.store, entry, recipe,
                meal < 0 ? "the snacks" : MEAL_NAMES[meal].toLowerCase(Locale.US), app.me()));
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
        section(body, "Taken from At home", result.taken);
        section(body, "Not taken off, no stock recorded", result.notInStock);
        section(body, "Check by hand, units differ", result.checkByHand);
        if (body.length() == 0) {
            app.toast(entry.isLeftovers() ? "Marked as eaten" : "Marked as cooked");
            return;
        }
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
        String title = Household.people(app.store).isEmpty() ? "How many servings?"
                : "Servings (2 goes back to your portions)";
        new AlertDialog.Builder(app).setTitle(title)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        entry.servings = which + 1;
                        save(entry);
                    }
                }).show();
    }

    /** "You 3 · Asha 2 rotis" for those eating; a rough dish only names who takes less or more. */
    private String portions(PlanEntry entry, Recipe recipe, List<Household.Person> people, String eaters) {
        StringBuilder s = new StringBuilder();
        double last = 0;
        for (Household.Person p : people) {
            if (!eaters.isEmpty() && !eaters.equals(p.id)) continue;
            last = Household.plate(app.store, entry, p.id, recipe);
            if (Household.unit(recipe) == Household.ROUGH && last == 1) continue;
            s.append(s.length() == 0 ? "" : "  ·  ").append(app.who(p)).append(' ')
                    .append(Household.say(last, recipe));
        }
        String unit = Household.unitWord(last, recipe);
        // Two people share one plural unit at the end of the line.
        if (eaters.isEmpty() && Household.unit(recipe) != Household.ROUGH) unit = Household.unitWord(2, recipe);
        return unit.isEmpty() ? s.toString() : s.append(' ').append(unit).toString();
    }

    /** For each of you: usual (nothing to tap), light, very hungry, or eating out. */
    void pickEaters(final String date, final String meal, String slot,
                            final List<Household.Person> people) {
        final Sheet sheet = new Sheet(app, slot);
        final LinearLayout box = ui.column();
        box.setTag("t-eaters");
        sheet.body.addView(box, Ui.match());
        drawPlates(box, date, meal, people);
        TextView note = ui.text("Light is three quarters of your usual, very hungry is a quarter more.",
                13, Ui.MUTED);
        note.setPadding(ui.dp(6), ui.dp(12), ui.dp(6), 0);
        sheet.body.addView(note);
        sheet.footer.addView(ui.button("Done", true, new View.OnClickListener() {
            public void onClick(View v) { sheet.dialog.dismiss(); }
        }), Ui.match());
        sheet.dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface d) { app.changed(); }
        });
        sheet.show();
    }

    private void drawPlates(final LinearLayout box, final String date, final String meal,
                            final List<Household.Person> people) {
        box.removeAllViews();
        final String eaters = Household.eaters(app.store, date, meal);
        String[] labels = {"Usual", "Light", "Very hungry", "Eating out"};
        final int[] levels = {Household.USUAL, Household.LIGHT, Household.HUNGRY, 0};
        for (final Household.Person p : people) {
            final boolean out = eaters.equals(Household.NOBODY) || !eaters.isEmpty() && !eaters.equals(p.id);
            box.addView(ui.heading(app.who(p).equals("You") ? "You (" + p.name + ")" : p.name));
            int level = Household.hunger(app.store, date, meal, p.id);
            List<View> cells = new ArrayList<View>();
            for (int i = 0; i < labels.length; i++) {
                final int choice = i;
                boolean on = i == 3 ? out : !out && level == levels[i];
                TextView chip = ui.chip(labels[i], on, new View.OnClickListener() {
                    public void onClick(View v) {
                        setPlates(date, meal, people, p, choice == 3, levels[choice]);
                        drawPlates(box, date, meal, people);
                    }
                });
                chip.setContentDescription(p.name + " " + labels[i]);
                cells.add(chip);
            }
            box.addView(ui.grid(cells, 2), Ui.match());
        }
    }

    private void setPlates(String date, String meal, List<Household.Person> people, Household.Person who,
                           boolean out, int level) {
        String eaters = Household.eaters(app.store, date, meal);
        List<String> in = new ArrayList<String>();
        for (Household.Person p : people) {
            boolean eats = eaters.isEmpty() || eaters.equals(p.id);
            if (p.id.equals(who.id)) eats = !out;
            if (eats) in.add(p.id);
        }
        try {
            Household.setEaters(app.store, date, meal,
                    in.size() == people.size() ? "" : in.isEmpty() ? Household.NOBODY : in.get(0));
            if (!out) Household.setHunger(app.store, date, meal, who.id, level);
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Both of you side by side, saved for this dish, with the total below. */
    void portionSheet(final PlanEntry entry, final Recipe recipe,
                              final List<Household.Person> people) {
        final Sheet sheet = new Sheet(app, recipe.name);
        final boolean[] changed = {false};
        String one = Household.cooks(1, recipe);
        String unit = Household.unitWord(1, recipe);
        String note = Household.unit(recipe) == Household.ROUGH ? "Same"
                : "1 " + unit;
        TextView about = ui.text((one.isEmpty() ? "" : note + " is about " + one + ". ")
                + "A change is saved for this dish. For someone light or very hungry it is for this meal only.", 13, Ui.MUTED);
        about.setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(8));
        sheet.body.addView(about);
        final LinearLayout both = ui.column();
        both.setTag("t-portions");
        sheet.body.addView(both, Ui.match());
        drawPortions(both, entry, recipe, people, changed);
        sheet.footer.addView(ui.button("Done", true, new View.OnClickListener() {
            public void onClick(View v) {
                // A new portion replaces a number of servings chosen for guests.
                if (changed[0] && entry.servings != 2) {
                    entry.servings = 2;
                    save(entry);
                }
                sheet.dialog.dismiss();
            }
        }), Ui.match());
        sheet.dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface d) { app.changed(); }
        });
        sheet.show();
    }

    private void drawPortions(final LinearLayout box, final PlanEntry entry, final Recipe recipe,
                              final List<Household.Person> people, final boolean[] changed) {
        box.removeAllViews();
        int unit = Household.unit(recipe);
        LinearLayout columns = ui.row();
        columns.setGravity(Gravity.TOP);
        columns.setBaselineAligned(false);
        double total = 0;
        for (final Household.Person p : people) {
            final double now = Household.plate(app.store, entry, p.id, recipe);
            total += Household.servings(app.store, entry, p.id, recipe) * Household.perServing(recipe);
            LinearLayout column = ui.column();
            column.setBackground(ui.fill(Ui.CARD, 18));
            column.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(12));
            TextView name = ui.medium(app.who(p).equals("You") ? "You (" + p.name + ")" : p.name, 15, Ui.TEXT);
            name.setGravity(Gravity.CENTER);
            name.setSingleLine();
            name.setEllipsize(TextUtils.TruncateAt.END);
            column.addView(name, Ui.match());
            int level = Household.hunger(app.store, entry.date, entry.meal, p.id);
            if (level != Household.USUAL) {
                TextView how = ui.text(level == Household.LIGHT ? "Light today" : "Very hungry", 12, Ui.PRIMARY);
                how.setGravity(Gravity.CENTER);
                column.addView(how, Ui.match());
            }
            if (unit == Household.ROUGH) {
                for (int i = 0; i < Household.ROUGH_AMOUNTS.length; i++) {
                    final double amount = Household.ROUGH_AMOUNTS[i];
                    String label = Household.ROUGH_NAMES[i];
                    TextView chip = ui.chip(Character.toUpperCase(label.charAt(0)) + label.substring(1),
                            Math.abs(now - amount) < 1e-6, new View.OnClickListener() {
                                public void onClick(View v) {
                                    setPortion(box, entry, recipe, people, changed, p, amount);
                                }
                            });
                    chip.setContentDescription(p.name + " " + label);
                    column.addView(chip, spaced(8));
                }
            } else {
                final double step = unit == Household.COUNT ? 1 : 0.5;
                final double most = unit == Household.COUNT ? 15 : 6;
                TextView number = ui.medium(Household.say(now, recipe), 34, Ui.TEXT);
                number.setGravity(Gravity.CENTER);
                column.addView(number, spaced(6));
                TextView word = ui.text(Household.unitWord(now, recipe), 13, Ui.MUTED);
                word.setGravity(Gravity.CENTER);
                column.addView(word, Ui.match());
                LinearLayout buttons = ui.row();
                buttons.setGravity(Gravity.CENTER);
                TextView less = ui.button("−", false, new View.OnClickListener() {
                    public void onClick(View v) {
                        setPortion(box, entry, recipe, people, changed, p, Math.max(0, now - step));
                    }
                });
                less.setContentDescription(p.name + " less");
                TextView more = ui.button("+", false, new View.OnClickListener() {
                    public void onClick(View v) {
                        setPortion(box, entry, recipe, people, changed, p, Math.min(most, now + step));
                    }
                });
                more.setContentDescription(p.name + " more");
                less.setTextSize(20);
                more.setTextSize(20);
                buttons.addView(less);
                LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                gap.setMargins(ui.dp(16), 0, 0, 0);
                buttons.addView(more, gap);
                column.addView(buttons, spaced(8));
            }
            LinearLayout.LayoutParams lp = Ui.weight();
            lp.setMargins(ui.dp(4), 0, ui.dp(4), 0);
            columns.addView(column, lp);
        }
        box.addView(columns, Ui.match());

        // Less, same and more do not add up to anything you would say, so their total is the ingredient.
        String cooks = Household.cooks(total, recipe);
        String sum = unit == Household.ROUGH ? "" : Household.say(total, recipe) + " "
                + Household.unitWord(total, recipe);
        if (!cooks.isEmpty()) sum += (sum.isEmpty() ? "" : ", ") + "about " + cooks;
        if (!sum.isEmpty()) {
            TextView t = ui.medium("Total: " + sum, 16, Ui.TEXT);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, ui.dp(16), 0, ui.dp(4));
            box.addView(t, Ui.match());
        }
    }

    private void setPortion(LinearLayout box, PlanEntry entry, Recipe recipe, List<Household.Person> people,
                            boolean[] changed, Household.Person p, double amount) {
        try {
            Household.setPlate(app.store, entry, p.id, recipe, amount);
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
        changed[0] = true;
        drawPortions(box, entry, recipe, people, changed);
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
