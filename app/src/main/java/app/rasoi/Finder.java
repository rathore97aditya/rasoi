package app.rasoi;

import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.rasoi.core.Find;
import app.rasoi.core.Recipe;
import app.rasoi.core.Store;
import app.rasoi.core.Tags;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The search box and filter chips that stay at the top of every list of recipes, and what they let
 * through. The same on the Recipes tab and wherever a recipe is picked.
 */
final class Finder {
    private final MainActivity app;
    private final Ui ui;
    /** The box and the chips, to be put above the list. */
    final LinearLayout view;
    private final LinearLayout chips;
    private final boolean meals;
    private final Runnable changed;
    String query;
    /** "", "B", "L" or "D". */
    String meal;
    /** Bits: 1 healthier, 2 easy, 4 tasty. */
    int tags;

    /**
     * {@code meals} adds the chips for the three meals. {@code beside}, if not null, sits at the
     * right of the box.
     */
    Finder(MainActivity app, String hint, boolean meals, String query, String meal, int tags, View beside,
            final Runnable changed) {
        this.app = app;
        this.ui = app.ui;
        this.meals = meals;
        this.query = query;
        this.meal = meal;
        this.tags = tags;
        this.changed = changed;
        view = ui.column();

        LinearLayout line = ui.row();
        FrameLayout box = new FrameLayout(app);
        final EditText input = ui.search(hint, query);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setPadding(ui.dp(18), ui.dp(10), ui.dp(48), ui.dp(10));
        input.setMinHeight(ui.dp(48));
        input.setTag("search");
        box.addView(input, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
        final TextView clear = ui.text("✕", 16, Ui.MUTED);
        clear.setGravity(Gravity.CENTER);
        clear.setContentDescription("clear search");
        clear.setFocusable(true);
        clear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { input.setText(""); }
        });
        box.addView(clear, new FrameLayout.LayoutParams(ui.dp(48), ui.dp(48),
                Gravity.END | Gravity.CENTER_VERTICAL));
        line.addView(box, Ui.weight());
        if (beside != null) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48));
            p.setMargins(ui.dp(8), 0, 0, 0);
            line.addView(beside, p);
        }
        view.addView(line, Ui.match());
        Ui.watch(input, new Ui.Text() {
            public void changed(String s) {
                Finder.this.query = s;
                clear.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
                changed.run();
            }
        });
        // The search key on the keyboard just puts the keyboard away: results are already showing.
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int action, KeyEvent event) {
                InputMethodManager keys = (InputMethodManager) Finder.this.app.getSystemService(
                        android.content.Context.INPUT_METHOD_SERVICE);
                keys.hideSoftInputFromWindow(v.getWindowToken(), 0);
                v.clearFocus();
                return true;
            }
        });

        chips = ui.row();
        HorizontalScrollView across = new HorizontalScrollView(app);
        across.setHorizontalScrollBarEnabled(false);
        across.addView(chips);
        chips.setTag("t-chips");
        LinearLayout.LayoutParams p = Ui.match();
        p.setMargins(0, ui.dp(8), 0, 0);
        view.addView(across, p);
        chips();
    }

    private void chips() {
        chips.removeAllViews();
        if (meals) {
            String[] codes = {"", "B", "L", "D"};
            for (int i = 0; i < codes.length; i++) {
                final String code = codes[i];
                chip(i == 0 ? "All" : WeekScreen.MEAL_NAMES[i - 1], meal.equals(code), new Runnable() {
                    public void run() { meal = code; }
                });
            }
        }
        String[] labels = {"Healthier", "Easy", "Tasty"};
        for (int i = 0; i < labels.length; i++) {
            final int bit = 1 << i;
            chip(labels[i], (tags & bit) != 0, new Runnable() {
                public void run() { tags ^= bit; }
            });
        }
    }

    private void chip(String label, boolean on, final Runnable set) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, 0, ui.dp(8), 0);
        chips.addView(ui.chip(label, on, new View.OnClickListener() {
            public void onClick(View v) {
                set.run();
                chips();
                changed.run();
            }
        }), p);
    }

    /** Whether anything narrows the list. */
    boolean on() {
        return !query.trim().isEmpty() || tags != 0 || !meal.isEmpty();
    }

    /** What gets through: with words typed, closest first; else with a tag chosen, strongest first. */
    List<Recipe> of(List<Recipe> all) {
        Store store = app.store;
        List<Recipe> out = new ArrayList<Recipe>();
        final Map<Recipe, Double> strength = new HashMap<Recipe, Double>();
        for (Recipe r : all) {
            if (!meal.isEmpty() && !r.meals.contains(meal)) continue;
            double total = 0;
            if ((tags & 1) != 0) {
                int health = Tags.health(r);
                if (health < Tags.GOOD) continue;
                total += health;
            }
            if ((tags & 2) != 0) {
                int ease = Tags.ease(store, r).score;
                if (ease < Tags.GOOD) continue;
                total += ease;
            }
            if ((tags & 4) != 0) {
                double taste = Tags.taste(store, r);
                if (taste < Tags.GOOD) continue;
                total += taste;
            }
            strength.put(r, total);
            out.add(r);
        }
        if (tags != 0) {
            Collections.sort(out, new Comparator<Recipe>() {
                public int compare(Recipe a, Recipe b) {
                    return Double.compare(strength.get(b), strength.get(a));
                }
            });
        }
        if (query.trim().isEmpty()) return out;
        Map<Recipe, String> words = new HashMap<Recipe, String>();
        for (Recipe r : out) words.put(r, Tags.words(store, r));
        return Find.search(out, query, words);
    }

    /** A recipe on one line: its picture, name and particulars, and a button at the end if wanted. */
    static View row(final MainActivity app, final Recipe r, String about, String action,
            View.OnClickListener open, View.OnClickListener act) {
        Ui ui = app.ui;
        LinearLayout row = ui.row();
        row.setBackground(ui.pressable(ui.fill(Ui.CARD, 14), 14));
        row.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        row.addView(app.images.whole(r.name, 10), new LinearLayout.LayoutParams(ui.dp(72), ui.dp(56)));
        LinearLayout words = ui.column();
        words.setPadding(ui.dp(10), 0, ui.dp(6), 0);
        TextView name = ui.medium(r.name, 15, Ui.TEXT);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(name);
        TextView more = ui.text(about, 12, Ui.MUTED);
        more.setSingleLine();
        more.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(more);
        row.addView(words, Ui.weight());
        if (action != null) {
            TextView button = ui.medium(action, 20, Ui.ON_TINT);
            button.setGravity(Gravity.CENTER);
            button.setBackground(ui.pressable(ui.fill(Ui.TINT, 20), 20));
            button.setContentDescription("add " + r.name);
            button.setFocusable(true);
            button.setOnClickListener(act);
            row.addView(button, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        }
        row.setFocusable(true);
        row.setContentDescription("open " + r.name);
        row.setOnClickListener(open);
        return row;
    }

    /** "★ 4 · 35 min · Lunch, Dinner". */
    static String about(Store store, Recipe r) {
        String stars = Tags.stars(store, r);
        StringBuilder meals = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            if (!r.meals.contains("BLD".substring(i, i + 1))) continue;
            if (meals.length() > 0) meals.append(", ");
            meals.append(WeekScreen.MEAL_NAMES[i]);
        }
        return (stars.isEmpty() ? "" : stars + "  ·  ") + Tags.ease(store, r).minutes + " min  ·  " + meals;
    }
}
