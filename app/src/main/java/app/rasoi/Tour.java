package app.rasoi;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.rasoi.core.Dates;
import app.rasoi.core.Demo;
import app.rasoi.core.Household;
import app.rasoi.core.PlanEntry;
import app.rasoi.core.Recipe;
import app.rasoi.core.Store;
import java.util.ArrayList;
import java.util.List;

/**
 * The guided tour: the real screens filled with a made-up kitchen, one control lit up at a time.
 * A layer on top takes every touch, so nothing underneath can be pressed, saved or sent.
 */
final class Tour {
    private static final String[] SECTIONS = {"Week", "Meals, portions and hunger", "Recipes",
            "Grocery and bills", "Setup and sync"};

    /** Something that has to be opened before its step. */
    private static final int NONE = 0, PICK_DISH = 1, WHO_EATS = 2, PORTIONS = 3, RECIPE = 4, ADD_ITEMS = 5;

    private static final class Step {
        final int section, tab, scene;
        final boolean atHome;
        final String tag, title, text;

        Step(int section, int tab, boolean atHome, int scene, String tag, String title, String text) {
            this.section = section;
            this.tab = tab;
            this.atHome = atHome;
            this.scene = scene;
            this.tag = tag;
            this.title = title;
            this.text = text;
        }
    }

    private static List<Step> steps() {
        List<Step> s = new ArrayList<Step>();
        s.add(new Step(0, 0, false, NONE, "t-weekhead", "Your week",
                "The arrows move between weeks. Tap the title to come back to this week."));
        s.add(new Step(0, 0, false, NONE, "t-dish", "Today's meals",
                "Each meal has its main course and its sides. Tap a dish to see the recipe, set portions or remove it."));
        s.add(new Step(0, 0, false, NONE, "t-tick", "Cooked it",
                "Tick a dish once it is cooked. Its ingredients come off At home. Tap again to undo."));
        s.add(new Step(0, 0, false, NONE, "t-plus", "Add a dish", "The + adds a dish to that meal. Next shows what opens."));
        s.add(new Step(0, 0, false, PICK_DISH, "t-quick", "Picking a dish",
                "Ask for a suggestion, mark eating out, or type anything. Sides and main courses are listed below."));
        s.add(new Step(0, 0, false, NONE, "t-day", "Other days",
                "Other days stay on one line. Tap one to open it."));
        s.add(new Step(0, 0, false, NONE, "t-plan", "Plan quickly",
                "Suggest meals uses what is at home. Copy last week repeats it. Both fill only empty meals."));

        s.add(new Step(1, 0, false, NONE, "t-who", "Who is eating",
                "This chip shows who eats a meal at home. Tap it to change."));
        s.add(new Step(1, 0, false, WHO_EATS, "t-eaters", "Hunger and eating out",
                "Usual needs no tap. Light is three quarters, very hungry a quarter more. Eating out buys nothing for that person."));
        s.add(new Step(1, 0, false, PORTIONS, "t-portions", "Portions",
                "Rotis are counted, dal and sabzi go in katoris, the rest is less, same or more. Set it once per dish."));

        s.add(new Step(2, 2, false, NONE, "t-search", "Find a recipe",
                "Search by dish or ingredient, or filter by meal. New recipe adds your own."));
        s.add(new Step(2, 2, false, NONE, "t-card", "Recipe cards",
                "The + puts a dish on a day. Tap the picture to open the recipe."));
        s.add(new Step(2, 2, false, RECIPE, "t-video", "Videos",
                "Watch the YouTube video or Instagram reel saved with a recipe. To save one, share it to Rasoi."));
        s.add(new Step(2, 2, false, RECIPE, "t-actions", "More for a recipe",
                "Add it to the week. The three dots edit it, change its photo or links, or delete it."));

        s.add(new Step(3, MainActivity.GROCERY, false, NONE, "t-switch", "Grocery",
                "To buy is what your meals still need. At home is what is in your kitchen."));
        s.add(new Step(3, MainActivity.GROCERY, false, NONE, "t-buy", "Tick what you bought",
                "The circle moves an item to At home. Items you added yourself have a stepper."));
        s.add(new Step(3, MainActivity.GROCERY, false, NONE, "t-more", "Share the list",
                "The three dots share the list, for WhatsApp or anything else."));
        s.add(new Step(3, MainActivity.GROCERY, false, NONE, "t-add", "Add items",
                "One button for everything you want to add. Next shows what opens."));
        s.add(new Step(3, MainActivity.GROCERY, true, ADD_ITEMS, "t-ways", "Type, speak or scan",
                "Type \"2 kg aloo, 1 kg atta\", speak it, pick an invoice PDF or photograph a bill. You check it before it is added."));
        s.add(new Step(3, MainActivity.GROCERY, true, NONE, "t-ticked", "Ticked by mistake?",
                "What you ticked lately is listed here. Undo sends it back to To buy."));
        s.add(new Step(3, MainActivity.GROCERY, true, NONE, "t-home", "At home",
                "Change amounts with − and +, or tap a picture to correct or remove it."));

        s.add(new Step(4, 3, false, NONE, "t-sync", "Two phones, one kitchen",
                "Both phones sync through your Google Sheet, on opening and every few minutes."));
        s.add(new Step(4, 3, false, NONE, "t-names", "Who eats here",
                "Add your two names, and say whose phone this is. Portions and hunger need this."));
        s.add(new Step(4, 3, false, NONE, "t-bill", "Bill reading",
                "Bills are read on the phone. A free Gemini key, typed here, is optional."));
        s.add(new Step(4, 3, false, NONE, "t-version", "Updates",
                "New versions are offered in a popup. Tap here to check now."));
        return s;
    }

    /** The list behind the "?" button. */
    static void menu(final MainActivity app) {
        String[] choices = new String[SECTIONS.length + 1];
        choices[0] = "Full tour";
        System.arraycopy(SECTIONS, 0, choices, 1, SECTIONS.length);
        new AlertDialog.Builder(app).setTitle("How Rasoi works")
                .setItems(choices, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { app.startTour(which - 1); }
                }).show();
    }

    private final MainActivity app;
    private final Ui ui;
    private final Handler handler = new Handler();
    private final List<Step> steps = new ArrayList<Step>();
    private Dialog layer;
    private int at;
    /** Grows with every step, so that a late callback of an earlier one does nothing. */
    private int turn;

    /** The real data and where you were, to go back to. */
    final Store real;
    final int tab;
    final String week, day;
    final boolean atHome;

    private Tour(MainActivity app, int section) {
        this.app = app;
        this.ui = app.ui;
        for (Step s : steps()) if (section < 0 || s.section == section) steps.add(s);
        real = app.store;
        tab = app.tab();
        week = app.week;
        day = app.day;
        atHome = app.atHome;
    }

    /** Swaps in the sample kitchen. {@code section} below 0 is the whole tour. */
    static Tour start(MainActivity app, int section) {
        Store sample;
        try {
            sample = Demo.sample(Dates.today());
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
        Tour tour = new Tour(app, section);
        app.tour = tour;
        app.store = sample;
        app.images.offline = true;
        app.hideKeyboard();
        tour.show(0);
        return tour;
    }

    void again() {
        show(at);
    }

    /** Takes down the layer and whatever the step opened. */
    void dismiss() {
        turn++;
        handler.removeCallbacksAndMessages(null);
        if (layer != null) layer.dismiss();
        layer = null;
        if (app.sheet != null) app.sheet.dialog.dismiss();
        app.sheet = null;
    }

    void end() {
        dismiss();
        app.tourDone(this);
    }

    private void show(int index) {
        at = index;
        dismiss();
        final int mine = turn;
        final Step s = steps.get(at);
        app.week = Dates.weekStart(Dates.today());
        app.day = "";
        app.atHome = s.atHome;
        app.showTicked = false;
        app.recipeSearch = "";
        app.recipeMeal = "";
        app.editSync = false;
        app.open(s.tab);
        scene(s.scene);
        handler.postDelayed(new Runnable() {
            public void run() {
                if (mine != turn || app.isDestroyed()) return;
                final View target = target(s);
                if (target != null) {
                    target.requestRectangleOnScreen(new Rect(0, 0, target.getWidth(), target.getHeight()), true);
                }
                handler.postDelayed(new Runnable() {
                    public void run() {
                        if (mine == turn && !app.isDestroyed()) cover(s, target);
                    }
                }, 200);
            }
        }, 400);
    }

    private void scene(int scene) {
        String today = Dates.today();
        String slot = Dates.label(today, "EEE") + " dinner";
        if (scene == PICK_DISH) {
            new WeekScreen(app).pickDish(today, "D", slot);
        } else if (scene == WHO_EATS) {
            new WeekScreen(app).pickEaters(today, "D", slot, Household.people(app.store));
        } else if (scene == PORTIONS) {
            Recipe roti = app.store.recipe("seed-roti");
            for (PlanEntry e : app.store.plan(today, today)) {
                if (e.recipeId.equals(roti.id)) {
                    new WeekScreen(app).portionSheet(e, roti, Household.people(app.store));
                    break;
                }
            }
        } else if (scene == RECIPE) {
            new RecipeScreen(app).view("seed-dal");
        } else if (scene == ADD_ITEMS) {
            new AddSheet(app, true).show();
        }
    }

    private View target(Step s) {
        if (s.tag == null) return null;
        Window window = app.sheet != null ? app.sheet.dialog.getWindow() : app.getWindow();
        return window.getDecorView().findViewWithTag(s.tag);
    }

    /** Dims the screen around the control and puts the words where they do not hide it. */
    private void cover(final Step s, final View target) {
        layer = new Dialog(app, android.R.style.Theme_Translucent_NoTitleBar);
        layer.setCancelable(false);
        final FrameLayout root = new FrameLayout(app);
        final Spot spot = new Spot(app);
        root.addView(spot, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        final View card = card(s);
        final FrameLayout.LayoutParams where = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        where.setMargins(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        card.setVisibility(View.INVISIBLE);
        root.addView(card, where);
        layer.setContentView(root);
        layer.setOnKeyListener(new DialogInterface.OnKeyListener() {
            public boolean onKey(DialogInterface d, int key, KeyEvent event) {
                if (key != KeyEvent.KEYCODE_BACK) return false;
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    if (at > 0) show(at - 1);
                    else end();
                }
                return true;
            }
        });
        layer.show();
        Window w = layer.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0));
        w.setDimAmount(0);
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        root.post(new Runnable() {
            public void run() {
                if (target != null && target.getWidth() > 0) {
                    int[] mine = new int[2], theirs = new int[2];
                    root.getLocationOnScreen(mine);
                    target.getLocationOnScreen(theirs);
                    float x = theirs[0] - mine[0], y = theirs[1] - mine[1], pad = ui.dp(5);
                    spot.hole = new RectF(x - pad, y - pad, x + target.getWidth() + pad,
                            y + target.getHeight() + pad);
                    spot.invalidate();
                    if (spot.hole.centerY() > root.getHeight() / 2f) {
                        where.gravity = Gravity.TOP;
                        where.topMargin = ui.dp(40);
                        card.setLayoutParams(where);
                    }
                }
                card.setVisibility(View.VISIBLE);
            }
        });
    }

    private View card(Step s) {
        LinearLayout card = ui.column();
        card.setBackground(ui.fill(Ui.BACKGROUND, 20));
        card.setPadding(ui.dp(18), ui.dp(14), ui.dp(14), ui.dp(10));
        card.addView(ui.text("Sample data, nothing is saved  ·  " + (at + 1) + " of " + steps.size(), 12, Ui.MUTED));
        TextView title = ui.medium(s.title, 18, Ui.TEXT);
        title.setPadding(0, ui.dp(6), 0, ui.dp(4));
        card.addView(title);
        card.addView(ui.text(s.text, 14, Ui.TEXT));
        LinearLayout row = ui.row();
        TextView end = ui.medium("End tour", 14, Ui.MUTED);
        end.setGravity(Gravity.CENTER_VERTICAL);
        end.setMinHeight(ui.dp(44));
        end.setContentDescription("tour end");
        end.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { end(); }
        });
        row.addView(end, Ui.weight());
        if (at > 0) {
            TextView back = ui.button("Back", false, new View.OnClickListener() {
                public void onClick(View v) { show(at - 1); }
            });
            back.setContentDescription("tour back");
            row.addView(back);
        }
        final boolean last = at == steps.size() - 1;
        TextView next = ui.button(last ? "Finish" : "Next", true, new View.OnClickListener() {
            public void onClick(View v) {
                if (last) end();
                else show(at + 1);
            }
        });
        next.setContentDescription("tour next");
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(ui.dp(8), 0, 0, 0);
        row.addView(next, p);
        LinearLayout.LayoutParams rp = Ui.match();
        rp.setMargins(0, ui.dp(10), 0, 0);
        card.addView(row, rp);
        return card;
    }

    /** A dark sheet with a rounded window in it. */
    private static final class Spot extends View {
        RectF hole;
        private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float radius;

        Spot(Context context) {
            super(context);
            float dp = context.getResources().getDisplayMetrics().density;
            radius = 16 * dp;
            shade.setColor(0xB3000000);
            ring.setColor(0xFFFFFFFF);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(2 * dp);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            Path path = new Path();
            path.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
            if (hole != null) path.addRoundRect(hole, radius, radius, Path.Direction.CW);
            path.setFillType(Path.FillType.EVEN_ODD);
            canvas.drawPath(path, shade);
            if (hole != null) canvas.drawRoundRect(hole, radius, radius, ring);
        }
    }
}
