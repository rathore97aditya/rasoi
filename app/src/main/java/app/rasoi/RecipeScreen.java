package app.rasoi;

import android.app.AlertDialog;
import android.text.InputFilter;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import app.rasoi.core.AtHome;
import app.rasoi.core.Item;
import app.rasoi.core.Nutrition;
import app.rasoi.core.Ingredient;
import app.rasoi.core.IngredientParser;
import app.rasoi.core.Household;
import app.rasoi.core.Recipe;
import app.rasoi.core.Tags;
import app.rasoi.core.Videos;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The recipe book: list, read, add, edit, delete. */
final class RecipeScreen {
    private final MainActivity app;
    private final Ui ui;
    /** The dishes that match, how many of them have a card so far, and the rows they sit in. */
    private final List<Recipe> matching = new ArrayList<Recipe>();
    private int built, columns;
    private LinearLayout rows;

    RecipeScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    private static String meals(Recipe r) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            if (!r.meals.contains("BLD".substring(i, i + 1))) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(WeekScreen.MEAL_NAMES[i]);
        }
        return sb.toString();
    }

    void add() {
        edit(new Recipe());
    }

    void draw(LinearLayout page) {
        final List<Recipe> all = app.store.recipes();
        page.addView(ui.header("Recipes", ui.text(all.size() + " saved", 13, Ui.MUTED)), Ui.match());

        final LinearLayout results = ui.column();
        EditText search = ui.search("Search dishes or ingredients", app.recipeSearch);
        LinearLayout.LayoutParams sp = Ui.match();
        sp.setMargins(0, ui.dp(8), 0, ui.dp(8));
        LinearLayout finding = ui.column();
        finding.setTag("t-search");
        finding.addView(search, sp);
        page.addView(finding, Ui.match());
        Ui.watch(search, new Ui.Text() {
            public void changed(String s) {
                app.recipeSearch = s;
                list(results, all);
            }
        });

        LinearLayout chips = ui.row();
        String[] meals = {"", "B", "L", "D"};
        for (int i = 0; i < meals.length; i++) {
            final String meal = meals[i];
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            p.setMargins(0, 0, ui.dp(8), 0);
            chips.addView(ui.chip(i == 0 ? "All" : WeekScreen.MEAL_NAMES[i - 1], app.recipeMeal.equals(meal),
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            app.recipeMeal = meal;
                            app.redraw();
                        }
                    }), p);
        }
        chips.setTag("t-chips");
        finding.addView(chips, Ui.match());

        LinearLayout tags = ui.row();
        String[] labels = {"Healthier", "Easy", "Tasty"};
        for (int i = 0; i < labels.length; i++) {
            final int bit = 1 << i;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            p.setMargins(0, ui.dp(8), ui.dp(8), 0);
            tags.setGravity(Gravity.TOP); // centred, a chip with a top margin only is cut off below
            tags.addView(ui.chip(labels[i], (app.recipeTags & bit) != 0, new View.OnClickListener() {
                public void onClick(View v) {
                    app.recipeTags ^= bit;
                    app.redraw();
                }
            }), p);
        }
        finding.addView(tags, Ui.match());

        LinearLayout.LayoutParams rp = Ui.match();
        rp.setMargins(0, ui.dp(8), 0, 0);
        page.addView(results, rp);
        buildAsScrolled(results);
        list(results, all);
    }

    private void list(LinearLayout results, List<Recipe> all) {
        results.removeAllViews();
        matching.clear();
        built = 0;
        String wanted = app.recipeSearch.trim().toLowerCase(Locale.US);
        final Map<Recipe, Double> best = new HashMap<Recipe, Double>();
        for (Recipe r : all) {
            if (!app.recipeMeal.isEmpty() && !r.meals.contains(app.recipeMeal)) continue;
            if (!wanted.isEmpty()) {
                StringBuilder words = new StringBuilder(r.name);
                for (Ingredient i : r.ingredients) words.append(' ').append(i.name);
                if (!words.toString().toLowerCase(Locale.US).contains(wanted)
                        && !Tags.words(app.store, r).contains(wanted)) continue;
            }
            if (app.recipeTags != 0) {
                double total = 0;
                if ((app.recipeTags & 1) != 0) {
                    int health = Tags.health(r);
                    if (health < Tags.GOOD) continue;
                    total += health;
                }
                if ((app.recipeTags & 2) != 0) {
                    int ease = Tags.ease(app.store, r).score;
                    if (ease < Tags.GOOD) continue;
                    total += ease;
                }
                if ((app.recipeTags & 4) != 0) {
                    double taste = Tags.taste(app.store, r);
                    if (taste < Tags.GOOD) continue;
                    total += taste;
                }
                best.put(r, total);
            }
            matching.add(r);
        }
        // With a tag chosen, the strongest come first.
        if (app.recipeTags != 0) {
            Collections.sort(matching, new Comparator<Recipe>() {
                public int compare(Recipe a, Recipe b) {
                    return Double.compare(best.get(b), best.get(a));
                }
            });
        }
        if (matching.isEmpty()) {
            TextView none = ui.text("No dish matches.", 15, Ui.MUTED);
            none.setGravity(Gravity.CENTER);
            none.setPadding(0, ui.dp(40), 0, 0);
            results.addView(none, Ui.match());
            return;
        }
        columns = app.columns(170);
        rows = ui.column();
        results.addView(rows, Ui.match());
        // Only the cards that can be seen are made now. A card is at least 190dp tall, so this
        // also reaches the place the list was scrolled to, which a redraw goes back to.
        int screen = app.getResources().getDisplayMetrics().heightPixels;
        addRows((app.scroll.getScrollY() + screen) / ui.dp(190) + 1);
    }

    private void addRows(int count) {
        for (int i = 0; i < count && built < matching.size(); i++) {
            List<View> cells = new ArrayList<View>();
            while (cells.size() < columns && built < matching.size()) cells.add(card(matching.get(built++)));
            // Each row is a grid of its own, so that a short last row keeps the card width.
            rows.addView(ui.grid(cells, columns), Ui.match());
        }
    }

    /** Makes the next cards whenever less than a screen of them is left below. */
    private void buildAsScrolled(final LinearLayout results) {
        final Runnable more = new Runnable() {
            public void run() {
                View page = app.scroll.getChildAt(0);
                if (page == null || !results.isAttachedToWindow() || built >= matching.size()) return;
                if (page.getHeight() - app.scroll.getScrollY() < 2 * app.scroll.getHeight()) addRows(2);
            }
        };
        final ViewTreeObserver.OnScrollChangedListener scrolled = new ViewTreeObserver.OnScrollChangedListener() {
            public void onScrollChanged() {
                // Not while the screen is being drawn: rows are added right after.
                results.removeCallbacks(more);
                results.post(more);
            }
        };
        results.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) {
                app.scroll.getViewTreeObserver().addOnScrollChangedListener(scrolled);
            }

            public void onViewDetachedFromWindow(View v) {
                app.scroll.getViewTreeObserver().removeOnScrollChangedListener(scrolled);
            }
        });
        // Also after each change of height: a tall screen may still have room, with nothing to scroll.
        results.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if (bottom - top != oldBottom - oldTop) results.post(more);
            }
        });
    }

    /** How wide the picture on a recipe card comes out, to know what fits on it. */
    private int cardPhotoDp() {
        int across = app.getResources().getConfiguration().screenWidthDp - (app.rail() ? 88 : 0);
        int side = Math.max(app.wide() ? 24 : 12, (across - 1200) / 2);
        // Less the grid's gaps and the card's own edge.
        return (across - 2 * side) / app.columns(170) - 8 - 12;
    }

    private void nutrition(Recipe r) {
        app.message(r.name + ", estimate", Nutrition.about(app.store, r, app.me()));
    }

    /** A photo card: the "+" on the picture puts the dish on the week, a tap elsewhere opens it. */
    private View card(final Recipe r) {
        LinearLayout card = ui.column();
        card.setBackground(ui.pressable(ui.fill(Ui.CARD, 18), 18));
        card.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(8));
        FrameLayout photo = new FrameLayout(app);
        photo.addView(app.images.whole(r.name, 14), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        ImageView plus = ui.iconButton(R.drawable.ic_add, "add " + r.name + " to the week",
                new View.OnClickListener() {
                    public void onClick(View v) { new WeekScreen(app).plan(r); }
                });
        plus.setColorFilter(Ui.ON_PRIMARY);
        plus.setBackground(ui.pressable(ui.fill(Ui.PRIMARY, 20), 20));
        plus.setMinimumWidth(ui.dp(40));
        plus.setMinimumHeight(ui.dp(40));
        plus.setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9));
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(ui.dp(40), ui.dp(40),
                Gravity.BOTTOM | Gravity.END);
        pp.setMargins(0, 0, ui.dp(6), ui.dp(6));
        plus.setTag("t-card-plus");
        photo.addView(plus, pp);
        card.addView(photo, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                // The shape most photos are, so there is little to fill at the sides.
                ui.dp(Math.max(124, Math.min(170, cardPhotoDp() * 3 / 4)))));
        Nutrition.Result facts = Nutrition.usual(app.store, r, app.me());
        card.addView(NutritionViews.strip(app, facts, cardPhotoDp() - 8, new View.OnClickListener() {
            public void onClick(View v) { nutrition(r); }
        }));
        TextView name = ui.medium(r.name, 15, Ui.TEXT);
        name.setLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(ui.dp(4), ui.dp(6), ui.dp(4), 0);
        card.addView(name);
        String taste = Tags.stars(app.store, r);
        TextView about = ui.text((r.video.isEmpty() && r.reel.isEmpty() && r.pin.isEmpty() ? "" : "▶  ")
                + (taste.isEmpty() ? "" : taste + "  ·  ") + meals(r), 12, Ui.MUTED);
        about.setLines(1);
        about.setEllipsize(TextUtils.TruncateAt.END);
        about.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        card.addView(about);
        card.setFocusable(true);
        card.setContentDescription("open " + r.name);
        card.setTag("t-card");
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { view(r.id); }
        });
        return card;
    }

    /** Healthier, Easy and Taste as three small chips; a tap says why. */
    private void fillScores(final LinearLayout row, final Recipe r) {
        row.removeAllViews();
        int health = Tags.health(r);
        final Tags.Ease ease = Tags.ease(app.store, r);
        String stars = Tags.stars(app.store, r);
        if (health > 0) {
            String words = Tags.healthWords(r);
            score(row, "Healthier " + health + "/5", "Healthier " + health + " out of 5",
                    words.isEmpty() ? "From the nutrition estimate."
                            : words.substring(0, 1).toUpperCase(Locale.US) + words.substring(1) + ".");
        }
        StringBuilder why = new StringBuilder();
        why.append(ease.minutes).append(ease.own ? " minutes, set at home. " : " minutes, estimated. ")
                .append(ease.things).append(ease.things == 1 ? " thing" : " things").append(" to have in");
        if (!ease.extras.isEmpty()) why.append(", dearer or harder to get: ").append(TextUtils.join(", ", ease.extras));
        if (ease.soak) why.append(", needs soaking");
        why.append('.');
        score(row, "Easy " + ease.score + "/5", "Easy " + ease.score + " out of 5", why.toString());
        if (stars.isEmpty()) return;
        StringBuilder taste = new StringBuilder();
        for (Household.Person p : Household.people(app.store)) {
            int given = Tags.rating(app.store, p.id, r.id);
            if (given > 0) taste.append(p.name).append(" gave it ").append(given).append(" of 5.\n");
        }
        Tags.Public seen = Tags.published(r.name);
        if (seen == null) {
            taste.append("No public taste score found for this one.");
        } else {
            taste.append("TasteAtlas readers: ").append(seen.score).append(" out of 5");
            if (!seen.like.isEmpty()) taste.append(" for ").append(seen.like).append(", a close dish");
            taste.append('.');
        }
        score(row, "Taste " + stars, "Taste", taste.toString());
    }

    private void score(LinearLayout row, String label, final String title, final String why) {
        TextView chip = ui.medium(label, 12, Ui.ON_TINT);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine();
        chip.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
        chip.setBackground(ui.pressable(ui.fill(Ui.TINT, 10), 10));
        chip.setContentDescription(label + ", why");
        chip.setFocusable(true);
        chip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { app.message(title, why); }
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, 0, ui.dp(6), 0);
        row.addView(chip, p);
    }

    /** The cooking time (a tap changes it), then the meals and servings. */
    private void fillLine(final LinearLayout line, final Recipe r, final Runnable changed) {
        line.removeAllViews();
        Tags.Ease ease = Tags.ease(app.store, r);
        TextView time = ui.medium((ease.own ? "" : "~") + ease.minutes + " min  ✎", 13, Ui.PRIMARY);
        time.setGravity(Gravity.CENTER_VERTICAL);
        time.setMinHeight(ui.dp(32));
        time.setContentDescription("change cooking time, now " + ease.minutes + " minutes");
        time.setFocusable(true);
        time.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                askTime(r, changed);
            }
        });
        line.addView(time);
        String when = meals(r);
        TextView about = ui.text("  ·  " + (when.isEmpty() ? "" : when + "  ·  ") + "serves " + r.servings,
                13, Ui.MUTED);
        about.setSingleLine();
        about.setEllipsize(TextUtils.TruncateAt.END);
        line.addView(about, Ui.weight());
    }

    /** Your own stars, and what the others gave it. */
    private void fillRating(final LinearLayout block, final Recipe r, final Runnable changed) {
        block.removeAllViews();
        final String me = app.me();
        final int mine = Tags.rating(app.store, me, r.id);
        LinearLayout row = ui.row();
        row.addView(ui.text("Your rating", 13, Ui.TEXT));
        for (int n = 1; n <= 5; n++) {
            final int given = n;
            TextView star = ui.text(n <= mine ? "★" : "☆", 24, n <= mine ? Ui.PRIMARY : Ui.MUTED);
            star.setGravity(Gravity.CENTER);
            star.setMinWidth(ui.dp(40));
            star.setMinHeight(ui.dp(44));
            star.setContentDescription("rate " + n + " of 5");
            star.setFocusable(true);
            star.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    try {
                        Tags.rate(app.store, me, r.id, given == mine ? 0 : given);
                    } catch (org.json.JSONException e) {
                        throw new IllegalStateException(e);
                    }
                    app.changed();
                    fillRating(block, r, changed);
                    changed.run();
                }
            });
            row.addView(star);
        }
        block.addView(row);
        for (Household.Person p : Household.people(app.store)) {
            int theirs = p.id.equals(me) ? 0 : Tags.rating(app.store, p.id, r.id);
            if (theirs > 0) block.addView(ui.text(p.name + " gave it " + theirs + " of 5", 12, Ui.MUTED));
        }
    }

    /** Sets how long a dish takes at home, which Easy then goes by. */
    private void askTime(final Recipe r, final Runnable changed) {
        final Tags.Ease now = Tags.ease(app.store, r);
        final EditText minutes = ui.input("Minutes", String.valueOf(now.minutes));
        minutes.setInputType(InputType.TYPE_CLASS_NUMBER);
        minutes.setFilters(new InputFilter[] {new InputFilter.LengthFilter(3)});
        minutes.setSelectAllOnFocus(true);
        LinearLayout form = ui.column();
        form.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
        form.addView(ui.text("Minutes from start to table, not counting soaking.", 13, Ui.MUTED));
        form.addView(minutes);
        AlertDialog.Builder builder = new AlertDialog.Builder(app).setTitle("Time for " + r.name).setView(form)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String typed = minutes.getText().toString().trim();
                        int value = typed.isEmpty() ? 0 : Integer.parseInt(typed);
                        // Saving the estimate unchanged leaves it an estimate.
                        if (value == 0 || (!now.own && value == now.minutes)) return;
                        keepTime(r, value, changed);
                    }
                });
        if (now.own) {
            builder.setNeutralButton("Use estimate", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    keepTime(r, 0, changed);
                }
            });
        }
        builder.show();
        minutes.requestFocus();
    }

    private void keepTime(Recipe r, int minutes, Runnable changed) {
        try {
            Tags.setTime(app.store, r.id, minutes);
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
        app.changed();
        changed.run();
    }

    /** A short head (time, picture, scores, links), then tabs for what goes in it and how. */
    void view(String id) {
        final Recipe r = app.store.recipe(id);
        if (r == null) return;
        final Sheet sheet = new Sheet(app, r.name);

        final LinearLayout line = ui.row();
        line.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        final LinearLayout scores = ui.row();
        scores.setPadding(ui.dp(2), ui.dp(6), 0, 0);
        final Runnable changed = new Runnable() {
            public void run() {
                fillLine(line, r, this);
                fillScores(scores, r);
            }
        };
        changed.run();
        sheet.body.addView(line, Ui.match());
        sheet.body.addView(picture(r), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                ui.dp(photoHeightDp())));
        sheet.body.addView(scores, Ui.match());
        sheet.body.addView(links(r), Ui.match());
        tabs(sheet, r, changed);

        LinearLayout actions = ui.row();
        actions.addView(ui.button("Add to week", true, new View.OnClickListener() {
            public void onClick(View v) {
                sheet.dialog.dismiss();
                new WeekScreen(app).plan(r);
            }
        }), Ui.weight());
        String links = r.video.isEmpty() && r.reel.isEmpty() && r.pin.isEmpty()
                ? "Add a video or pin link" : "Change links";
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44));
        mp.setMargins(ui.dp(8), 0, 0, 0);
        actions.addView(ui.more(new String[] {"Edit recipe", "Change photo", links, "Delete"}, new Ui.Picked() {
            public void pick(int which) {
                if (which == 0) {
                    sheet.dialog.dismiss();
                    edit(r);
                } else if (which == 1) {
                    sheet.dialog.dismiss();
                    app.changePhoto(r.name);
                } else if (which == 2) {
                    askLinks(sheet, r);
                } else {
                    app.confirm("Delete " + r.name + "?", "Delete", new Runnable() {
                        public void run() {
                            sheet.dialog.dismiss();
                            app.store.removeCover(r.id);
                            app.store.delete(r.id);
                            app.changed();
                        }
                    });
                }
            }
        }), mp);
        actions.setTag("t-actions");
        sheet.footer.addView(actions, Ui.match());
        sheet.show();
    }

    /**
     * Tall enough for the whole dish to show well, but never more than about a quarter of the
     * screen, so that the ingredients stay in sight.
     */
    private int photoHeightDp() {
        int tall = app.getResources().getConfiguration().screenHeightDp;
        int across = Math.min(MainActivity.PANEL_DP, app.getResources().getConfiguration().screenWidthDp) - 20;
        return Math.max(120, Math.min(across * 58 / 100, tall * 245 / 1000));
    }

    /** The dish, with its photo credit one tap away. */
    private View picture(final Recipe r) {
        FrameLayout frame = new FrameLayout(app);
        frame.addView(app.images.whole(r.name, 18), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        final String credit = app.images.credit(r.name);
        if (credit.isEmpty()) return frame;
        TextView info = ui.text("i", 14, Ui.ON_PHOTO);
        info.setTypeface(Ui.MEDIUM);
        info.setGravity(Gravity.CENTER);
        info.setBackground(ui.fill(0x99000000, 13));
        FrameLayout touch = new FrameLayout(app);
        touch.addView(info, new FrameLayout.LayoutParams(ui.dp(26), ui.dp(26), Gravity.CENTER));
        touch.setContentDescription("photo credit");
        touch.setFocusable(true);
        touch.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                app.message("Photo credit", credit + " (Wikimedia Commons)\n\nEvery photo's credit and page "
                        + "are under Sync, Photo credits.");
            }
        });
        frame.addView(touch, new FrameLayout.LayoutParams(ui.dp(44), ui.dp(44), Gravity.BOTTOM | Gravity.END));
        return frame;
    }

    /** Video, reel and pin in one small row. */
    private View links(final Recipe r) {
        LinearLayout row = ui.row();
        link(row, r.video.isEmpty() ? "▶ Search YouTube" : "▶ Video", r.video.isEmpty() ? "search YouTube"
                : "watch video", new View.OnClickListener() {
            public void onClick(View v) {
                if (r.video.isEmpty()) open(Videos.search(r.name));
                else preview(r.name, r.video);
            }
        });
        if (!r.reel.isEmpty()) {
            link(row, "▶ Reel", "watch reel", new View.OnClickListener() {
                public void onClick(View v) { previewReel(r); }
            });
        }
        if (!r.pin.isEmpty()) {
            link(row, "Pin", "view pin", new View.OnClickListener() {
                public void onClick(View v) { previewPin(r); }
            });
        }
        row.setTag("t-video");
        row.setPadding(ui.dp(2), ui.dp(6), 0, 0);
        return row;
    }

    private void link(LinearLayout row, String label, String description, View.OnClickListener click) {
        TextView chip = ui.chip(label, false, click);
        chip.setSingleLine();
        chip.setContentDescription(description);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, 0, ui.dp(8), 0);
        row.addView(chip, p);
    }

    /** Ingredients, Method and Nutrition, one at a time, Ingredients first. */
    private void tabs(Sheet sheet, final Recipe r, final Runnable changed) {
        final String[] names = {"Ingredients", "Method", "Nutrition"};
        final TextView[] heads = new TextView[names.length];
        final View[] marks = new View[names.length];
        final LinearLayout page = ui.column();
        page.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), 0);
        // Keeps the sheet from jumping when a short tab replaces a long one.
        page.setMinimumHeight(ui.dp(260));
        LinearLayout bar = ui.row();
        for (int i = 0; i < names.length; i++) {
            final int which = i;
            LinearLayout head = ui.column();
            heads[i] = ui.medium(names[i], 14, Ui.MUTED);
            heads[i].setGravity(Gravity.CENTER);
            heads[i].setMinHeight(ui.dp(42));
            head.addView(heads[i], Ui.match());
            marks[i] = new View(app);
            head.addView(marks[i], new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(2)));
            head.setFocusable(true);
            head.setContentDescription(names[i] + " tab");
            head.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    show(which, heads, marks, page, r, changed);
                }
            });
            bar.addView(head, Ui.weight());
        }
        LinearLayout.LayoutParams bp = Ui.match();
        bp.setMargins(0, ui.dp(2), 0, 0);
        sheet.body.addView(bar, bp);
        sheet.body.addView(page, Ui.match());
        show(0, heads, marks, page, r, changed);
    }

    private void show(int which, TextView[] heads, View[] marks, LinearLayout page, Recipe r, Runnable changed) {
        for (int i = 0; i < heads.length; i++) {
            heads[i].setTextColor(i == which ? Ui.PRIMARY : Ui.MUTED);
            heads[i].setSelected(i == which);
            marks[i].setBackgroundColor(i == which ? Ui.PRIMARY : Ui.OUTLINE);
        }
        page.removeAllViews();
        if (which == 0) ingredients(page, r);
        else if (which == 1) method(page, r, changed);
        else nutritionPage(page, r);
    }

    /** What goes in, each marked with whether it is already in the kitchen. */
    private void ingredients(LinearLayout page, Recipe r) {
        if (r.ingredients.isEmpty()) {
            page.addView(ui.text("No ingredients saved for this dish yet.", 14, Ui.MUTED));
            return;
        }
        List<Item> pantry = app.store.pantry();
        List<AtHome.Mark> marks = new ArrayList<AtHome.Mark>();
        int ready = 0;
        for (Ingredient i : r.ingredients) {
            AtHome.Mark mark = AtHome.of(app.store, i, pantry);
            marks.add(mark);
            if (mark.ready()) ready++;
        }
        TextView count = ui.text(ready == marks.size() ? "Everything is at home"
                : ready + " of " + marks.size() + " at home", 12, Ui.MUTED);
        count.setPadding(0, 0, 0, ui.dp(4));
        page.addView(count);
        for (int n = 0; n < marks.size(); n++) {
            Ingredient i = r.ingredients.get(n);
            AtHome.Mark mark = marks.get(n);
            LinearLayout line = ui.row();
            line.setMinimumHeight(ui.dp(44));
            LinearLayout.LayoutParams tile = new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36));
            tile.setMargins(0, ui.dp(3), ui.dp(10), ui.dp(3));
            line.addView(app.images.tile(i.name, 10), tile);
            line.addView(ui.text(IngredientParser.format(i), 15, Ui.TEXT), Ui.weight());
            String words;
            if (mark.state == AtHome.State.HAVE) words = "✓ At home";
            else if (mark.state == AtHome.State.BASIC) words = "✓ Basic";
            else if (mark.state == AtHome.State.SOME) words = "Only " + mark.held;
            else if (mark.state == AtHome.State.LOW) words = "Running low";
            else words = "Not at home";
            TextView where = mark.ready() ? ui.text(words, 12, Ui.MUTED) : ui.medium(words, 12, Ui.PRIMARY);
            where.setPadding(ui.dp(8), 0, 0, 0);
            line.addView(where);
            page.addView(line);
        }
    }

    /** How to cook it, and your stars at the end, for after you have. */
    private void method(LinearLayout page, final Recipe r, Runnable changed) {
        if (r.method.isEmpty()) {
            page.addView(ui.text("No method saved for this dish yet.", 14, Ui.MUTED));
            TextView add = ui.button("Add a method", false, new View.OnClickListener() {
                public void onClick(View v) {
                    if (app.sheet != null) app.sheet.dialog.dismiss();
                    edit(r);
                }
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            p.setMargins(0, ui.dp(8), 0, 0);
            page.addView(add, p);
        } else {
            TextView text = ui.text(r.method, 15, Ui.TEXT);
            text.setLineSpacing(0, 1.2f);
            page.addView(text);
        }
        LinearLayout rating = ui.column();
        rating.setPadding(0, ui.dp(16), 0, 0);
        fillRating(rating, r, changed);
        page.addView(rating, Ui.match());
    }

    private void nutritionPage(LinearLayout page, final Recipe r) {
        Nutrition.Result facts = Nutrition.usual(app.store, r, app.me());
        if (!facts.known()) {
            page.addView(ui.text("No estimate for this dish: too little is known about its ingredients.",
                    14, Ui.MUTED));
            return;
        }
        page.addView(NutritionViews.grid(app, facts, Nutrition.portionName(app.store, r, app.me()),
                new View.OnClickListener() {
                    public void onClick(View v) { nutrition(r); }
                }), Ui.match());
    }

    /** The video's picture first, so you can see it is the right one before leaving the app. */
    void preview(String dish, final String link) {
        String thumbnail = Videos.thumbnail(link);
        if (thumbnail.isEmpty()) return;

        FrameLayout frame = new FrameLayout(app);
        frame.setBackground(ui.fill(Ui.TEXT, 14));
        frame.setClipToOutline(true);
        final ImageView picture = new ImageView(app);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP); // trims the black bars YouTube adds
        picture.setContentDescription("Video preview");
        frame.addView(picture, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        TextView play = ui.text("▶", 24, Ui.ON_PHOTO);
        play.setGravity(Gravity.CENTER);
        play.setBackground(ui.fill(Ui.PRIMARY, 30));
        play.setContentDescription("Open in YouTube");
        frame.addView(play, new FrameLayout.LayoutParams(ui.dp(60), ui.dp(60), Gravity.CENTER));

        final TextView status = ui.text("Loading the preview…", 13, Ui.MUTED);
        status.setPadding(0, ui.dp(8), 0, 0);
        LinearLayout body = ui.column();
        body.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
        // 16 by 9 for the width a dialog gets on this screen.
        int width = Math.min(app.getResources().getConfiguration().screenWidthDp - 80, 440);
        body.addView(frame, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                ui.dp(width * 9 / 16)));
        body.addView(status);

        final AlertDialog dialog = new AlertDialog.Builder(app).setTitle(dish).setView(body)
                .setPositiveButton("Open in YouTube", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { open(link); }
                })
                .setNegativeButton("Close", null)
                .create();
        play.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                dialog.dismiss();
                open(link);
            }
        });
        dialog.show();
        app.images.load(thumbnail, new Images.Loaded() {
            public void done(Bitmap b) {
                if (b == null) {
                    status.setText("The preview could not load. You can still open the video.");
                } else {
                    picture.setImageBitmap(b);
                    status.setVisibility(View.GONE);
                }
            }
        });
    }

    /** In the YouTube app if there is one, else the browser. */
    void open(String link) {
        try {
            app.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
        } catch (ActivityNotFoundException e) {
            app.toast("No app can open that link");
        }
    }

    private EditText linkInput(String hint, String value) {
        EditText input = ui.input(hint, value);
        input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        return input;
    }

    /** Both fields must be empty or a link of the right kind; marks the one that is not. */
    private boolean linksFine(EditText video, EditText reel, EditText pin) {
        String typed = video.getText().toString().trim();
        if (!typed.isEmpty() && Videos.link(typed).isEmpty()) {
            video.setError("That is not a YouTube video link");
            video.requestFocus();
            return false;
        }
        typed = reel.getText().toString().trim();
        if (!typed.isEmpty() && Videos.reel(typed).isEmpty()) {
            reel.setError("That is not an Instagram reel link");
            reel.requestFocus();
            return false;
        }
        typed = pin.getText().toString().trim();
        if (!typed.isEmpty() && Videos.pin(typed).isEmpty()) {
            pin.setError("That is not a Pinterest pin link");
            pin.requestFocus();
            return false;
        }
        return true;
    }

    private void askLinks(final Sheet sheet, final Recipe r) {
        LinearLayout form = ui.column();
        form.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), 0);
        final EditText video = linkInput("YouTube link", r.video);
        final EditText reel = linkInput("Instagram reel link", r.reel);
        final EditText pin = linkInput("Pinterest pin link", r.pin);
        form.addView(video, Ui.match());
        form.addView(reel, Ui.match());
        form.addView(pin, Ui.match());
        form.addView(ui.text("Empty a box to remove that link. You can also share from YouTube, "
                + "Instagram or Pinterest straight to Rasoi.", 12, Ui.MUTED));
        final AlertDialog dialog = new AlertDialog.Builder(app).setTitle("Links for " + r.name).setView(form)
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!linksFine(video, reel, pin)) return;
                dialog.dismiss();
                sheet.dialog.dismiss();
                saveLinks(r.id, Videos.link(video.getText().toString().trim()),
                        Videos.reel(reel.getText().toString().trim()),
                        Videos.pin(pin.getText().toString().trim()));
            }
        });
    }

    /** A null link is left as it is. */
    private void saveLinks(String id, String video, String reel, String pin) {
        // Read it again: a sync may have changed the recipe while you were choosing.
        Recipe r = app.store.recipe(id);
        if (r == null) return;
        if (video != null) r.video = video;
        if (reel != null) r.reel = reel;
        if (pin != null) r.pin = pin;
        try {
            app.store.saveRecipe(r);
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
        app.changed();
        view(id);
    }

    /** A YouTube video, Instagram reel or Pinterest pin shared to Rasoi: which recipe is it for? */
    void attach(final String link) {
        final boolean instagram = !Videos.reel(link).isEmpty();
        final boolean pinterest = !Videos.pin(link).isEmpty();
        final String what = instagram ? "reel" : pinterest ? "pin" : "video";
        final List<Recipe> recipes = app.store.recipes();
        String[] names = new String[recipes.size() + 1];
        names[0] = "＋ New recipe with this " + what;
        for (int i = 0; i < recipes.size(); i++) {
            Recipe r = recipes.get(i);
            names[i + 1] = r.name + ((instagram ? r.reel : pinterest ? r.pin : r.video).isEmpty() ? "" : "  ▶");
        }
        new AlertDialog.Builder(app).setTitle("Save this " + what + " to")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            Recipe fresh = new Recipe();
                            if (instagram) fresh.reel = link;
                            else if (pinterest) fresh.pin = link;
                            else fresh.video = link;
                            edit(fresh);
                            return;
                        }
                        final Recipe r = recipes.get(which - 1);
                        final Runnable save = new Runnable() {
                            public void run() {
                                saveLinks(r.id, instagram || pinterest ? null : link, instagram ? link : null,
                                        pinterest ? link : null);
                            }
                        };
                        String old = instagram ? r.reel : pinterest ? r.pin : r.video;
                        if (old.isEmpty() || old.equals(link)) save.run();
                        else app.confirm("Replace the " + what + " saved for " + r.name + "?", "Replace", save);
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** The pin's picture first, like a video's, then Pinterest. */
    void previewPin(final Recipe r) {
        final String link = Videos.pin(r.pin);
        if (link.isEmpty()) return;
        FrameLayout frame = new FrameLayout(app);
        frame.setBackground(ui.fill(Ui.TEXT, 14));
        frame.setClipToOutline(true);
        final ImageView picture = new ImageView(app);
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER); // pins are tall; show the whole of it
        picture.setContentDescription("Pin preview");
        frame.addView(picture, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        final TextView status = ui.text("Loading the preview…", 13, Ui.MUTED);
        status.setPadding(0, ui.dp(8), 0, 0);
        LinearLayout body = ui.column();
        body.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
        int height = Math.max(200, Math.min(420, app.getResources().getConfiguration().screenHeightDp - 320));
        body.addView(frame, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(height)));
        body.addView(status);
        ScrollView scroll = new ScrollView(app);
        scroll.addView(body);
        final AlertDialog dialog = new AlertDialog.Builder(app).setTitle(r.name).setView(scroll)
                .setPositiveButton("Open in Pinterest", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { open(link); }
                })
                .setNegativeButton("Close", null)
                .create();
        frame.setContentDescription("Open in Pinterest");
        frame.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                dialog.dismiss();
                open(link);
            }
        });
        dialog.show();
        app.images.loadPin(link, new Images.Loaded() {
            public void done(Bitmap b) {
                if (b == null) {
                    status.setText("The preview could not load. You can still open the pin.");
                } else {
                    picture.setImageBitmap(b);
                    status.setVisibility(View.GONE);
                }
            }
        });
    }

    /**
     * Instagram gives apps no picture for a reel without a Meta account and token (and dropped
     * thumbnails from that too in 2025), so it is your screenshot, or the dish photo until you add one.
     */
    void previewReel(final Recipe r) {
        final String link = Videos.reel(r.reel);
        if (link.isEmpty()) return;
        final Bitmap cover = picture(app.store.cover(r.id));
        LinearLayout body = ui.column();
        body.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
        FrameLayout frame = new FrameLayout(app);
        frame.setBackground(ui.fill(Ui.TEXT, 14));
        frame.setClipToOutline(true);
        View photo;
        if (cover == null) {
            photo = app.images.whole(r.name, 14);
        } else {
            ImageView shot = new ImageView(app);
            shot.setImageBitmap(cover);
            shot.setScaleType(ImageView.ScaleType.FIT_CENTER); // the whole screenshot, nothing cut off
            shot.setContentDescription("Your screenshot of the reel");
            photo = shot;
        }
        frame.addView(photo, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        TextView play = ui.text("▶", 24, Ui.ON_PHOTO);
        play.setGravity(Gravity.CENTER);
        play.setBackground(ui.fill(Ui.PRIMARY, 30));
        play.setContentDescription("Open in Instagram");
        frame.addView(play, new FrameLayout.LayoutParams(ui.dp(60), ui.dp(60), Gravity.CENTER));
        // A screenshot is tall, so give it what the screen can spare.
        int height = cover == null ? 190
                : Math.max(200, Math.min(420, app.getResources().getConfiguration().screenHeightDp - 320));
        body.addView(frame, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(height)));
        if (cover == null) {
            TextView note = ui.text("This is your dish photo. Screenshot the reel and add it as the cover "
                    + "to see it here.", 12, Ui.MUTED);
            note.setPadding(0, ui.dp(8), 0, 0);
            body.addView(note);
        }
        ScrollView scroll = new ScrollView(app);
        scroll.addView(body);
        final AlertDialog dialog = new AlertDialog.Builder(app).setTitle(r.name).setView(scroll)
                .setPositiveButton("Open in Instagram", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { open(link); }
                })
                .setNeutralButton(cover == null ? "Add cover" : "Change cover",
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int which) {
                                if (cover == null) app.pickCover(r.id);
                                else changeCover(r);
                            }
                        })
                .setNegativeButton("Close", null)
                .create();
        play.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                dialog.dismiss();
                open(link);
            }
        });
        dialog.show();
    }

    private void changeCover(final Recipe r) {
        new AlertDialog.Builder(app).setTitle("Cover for " + r.name)
                .setItems(new String[] {"Choose another screenshot", "Remove the cover"},
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int which) {
                                if (which == 0) {
                                    app.pickCover(r.id);
                                } else {
                                    app.store.removeCover(r.id);
                                    app.changed();
                                }
                            }
                        }).show();
    }

    private static Bitmap picture(String base64) {
        if (base64.isEmpty()) return null;
        try {
            byte[] data = Base64.decode(base64, Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(data, 0, data.length);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** A screenshot shared to Rasoi: whose reel is it? Only recipes with a reel can take one. */
    void attachCover(final Uri picture) {
        final List<Recipe> reels = new ArrayList<Recipe>(), covered = new ArrayList<Recipe>();
        for (Recipe r : app.store.recipes()) {
            if (r.reel.isEmpty()) continue;
            (app.store.cover(r.id).isEmpty() ? reels : covered).add(r);
        }
        reels.addAll(covered); // the ones still without a cover come first
        String[] names = new String[reels.size()];
        for (int i = 0; i < names.length; i++) {
            Recipe r = reels.get(i);
            names[i] = r.name + (app.store.cover(r.id).isEmpty() ? "" : "  (replace cover)");
        }
        new AlertDialog.Builder(app).setTitle("Cover for which reel?")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        app.saveCover(picture, reels.get(which).id);
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }


    private void edit(final Recipe r) {
        LinearLayout form = ui.column();
        form.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), ui.dp(4));
        final EditText name = ui.input("Name", r.name);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        form.addView(name, Ui.match());

        LinearLayout row = ui.row();
        final CheckBox[] boxes = new CheckBox[3];
        for (int i = 0; i < 3; i++) {
            boxes[i] = new CheckBox(app);
            boxes[i].setText(WeekScreen.MEAL_NAMES[i]);
            boxes[i].setTextSize(12);
            boxes[i].setChecked(r.meals.contains("BLD".substring(i, i + 1)));
            row.addView(boxes[i], Ui.weight());
        }
        form.addView(row, Ui.match());

        final CheckBox side = new CheckBox(app);
        side.setText("Never suggest on its own (like roti, rice or curd)");
        side.setTextSize(13);
        side.setChecked(r.side);
        form.addView(side, Ui.match());

        form.addView(ui.text("Serves", 13, Ui.MUTED));
        final EditText servings = ui.input("2", String.valueOf(r.servings));
        servings.setInputType(InputType.TYPE_CLASS_NUMBER);
        form.addView(servings, Ui.match());

        form.addView(ui.text("Ingredients, one per line (200 g paneer, 2 onion, salt)", 13, Ui.MUTED));
        StringBuilder lines = new StringBuilder();
        for (Ingredient i : r.ingredients) lines.append(IngredientParser.format(i)).append('\n');
        final EditText ingredients = multiline(lines.toString(), 5);
        form.addView(ingredients, Ui.match());

        form.addView(ui.text("Method", 13, Ui.MUTED));
        final EditText method = multiline(r.method, 3);
        form.addView(method, Ui.match());

        form.addView(ui.text("YouTube link (optional)", 13, Ui.MUTED));
        final EditText video = linkInput("https://youtu.be/…", r.video);
        form.addView(video, Ui.match());
        form.addView(ui.text("Instagram reel link (optional)", 13, Ui.MUTED));
        final EditText reel = linkInput("https://www.instagram.com/reel/…", r.reel);
        form.addView(reel, Ui.match());
        form.addView(ui.text("Pinterest pin link (optional)", 13, Ui.MUTED));
        final EditText pin = linkInput("https://pin.it/…", r.pin);
        form.addView(pin, Ui.match());

        ScrollView scroll = new ScrollView(app);
        scroll.addView(form);
        final AlertDialog dialog = new AlertDialog.Builder(app)
                .setTitle(r.id == null ? "New recipe" : "Edit recipe")
                .setView(scroll)
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null)
                .create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        // Set after show() so a missing name does not close the form and lose the typing.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                r.name = name.getText().toString().trim();
                if (r.name.isEmpty()) {
                    name.setError("Give it a name");
                    return;
                }
                if (!linksFine(video, reel, pin)) return;
                r.video = Videos.link(video.getText().toString().trim());
                r.reel = Videos.reel(reel.getText().toString().trim());
                r.pin = Videos.pin(pin.getText().toString().trim());
                String meals = "";
                for (int i = 0; i < 3; i++) if (boxes[i].isChecked()) meals += "BLD".charAt(i);
                r.meals = meals.isEmpty() ? "BLD" : meals;
                r.side = side.isChecked();
                try {
                    r.servings = Math.max(1, Integer.parseInt(servings.getText().toString().trim()));
                } catch (NumberFormatException e) {
                    r.servings = 2;
                }
                r.ingredients = IngredientParser.parseAll(ingredients.getText().toString());
                r.method = method.getText().toString().trim();
                try {
                    app.store.saveRecipe(r);
                } catch (org.json.JSONException e) {
                    throw new IllegalStateException(e);
                }
                dialog.dismiss();
                app.changed();
            }
        });
    }

    private EditText multiline(String value, int lines) {
        EditText e = ui.input("", value);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setMinLines(lines);
        e.setGravity(android.view.Gravity.TOP);
        return e;
    }
}
