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
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The guided tour: the real screens filled with a made-up kitchen, one control lit up at a time.
 * A layer on top takes every touch and passes on only the press a step asks for, so you can try
 * things without saving or sending anything.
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
        /** For a hands-on step: the control that can be pressed, and what to ask for. */
        String act, ask, done, after;
        /** The press opens what the next step is about, so that step follows by itself. */
        boolean goes;
        int weeksAhead;

        Step(int section, int tab, boolean atHome, int scene, String tag, String title, String text) {
            this.section = section;
            this.tab = tab;
            this.atHome = atHome;
            this.scene = scene;
            this.tag = tag;
            this.title = title;
            this.text = text;
        }

        /** After the press, {@code done} is shown with {@code after} lit up. */
        Step press(String act, String ask, String done, String after) {
            this.act = act;
            this.ask = ask;
            this.done = done;
            this.after = after;
            return this;
        }

        Step open(String act, String ask) {
            this.act = act;
            this.ask = ask;
            this.goes = true;
            return this;
        }

        Step ahead(int weeks) {
            weeksAhead = weeks;
            return this;
        }
    }

    private static List<Step> steps() {
        List<Step> s = new ArrayList<Step>();
        s.add(new Step(0, 0, false, NONE, "t-weekhead", "Your week",
                "The arrows move between weeks. Tap the title to come back to this week.")
                .press("t-next", "tap the right arrow.", "That is next week. The title brings you back.",
                        "t-weekhead"));
        s.add(new Step(0, 0, false, NONE, "t-today", "Today's meals",
                "The next meal is open and the others are folded to a line. Tap a dish to see the recipe, set portions or remove it.")
                .press("t-drawer", "open another meal.", "Open. Tap its name to fold it again.", "t-today"));
        s.add(new Step(0, 0, false, NONE, "t-tick", "Cooked it",
                "Tick a dish once it is cooked. Its ingredients come off At home.")
                .press("t-tick", "tick this dish.", "Ticked. Tapping it again would undo that.", "t-tick"));
        s.add(new Step(0, 0, false, NONE, "t-plus", "Add a dish",
                "The + adds a dish to that meal. The bin on a dish removes it, with Undo. + Snack is for anything in between.")
                .open("t-plus", "tap the +."));
        s.add(new Step(0, 0, false, PICK_DISH, "t-sides", "Picking a dish",
                "Sides are one tap. Main courses are below, and you can ask for a suggestion or type anything.")
                .press("t-sides", "add a side.", "Added to breakfast.", "t-meal-B"));
        s.add(new Step(0, 0, false, NONE, "t-day", "Other days", "Other days stay on one line.")
                .press("t-day", "open this day.", "The whole day, the same way as today.", "t-today"));
        s.add(new Step(0, 0, false, NONE, "t-plan", "Plan quickly",
                "This is an empty week. Suggest meals uses what is at home, Copy last week repeats it.")
                .press("t-plan", "try either button.", "Both fill only the empty meals.", null)
                .ahead(1));

        s.add(new Step(1, 0, false, NONE, "t-who", "Who is eating", "This chip shows who eats a meal at home.")
                .open("t-who", "tap the chip."));
        s.add(new Step(1, 0, false, WHO_EATS, "t-eaters", "Hunger and eating out",
                "Usual needs no tap. Light is three quarters, very hungry a quarter more. Eating out buys nothing for that person.")
                .press("t-eaters", "pick how hungry someone is.",
                        "That scales their whole plate for this meal.", "t-eaters"));
        s.add(new Step(1, 0, false, PORTIONS, "t-portions", "Portions",
                "Rotis are counted, dal and sabzi go in katoris, the rest is less, same or more. Set it once per dish.")
                .press("t-portions", "tap − or +.", "The total below follows.", "t-portions"));

        s.add(new Step(2, 2, false, NONE, "t-search", "Find a recipe",
                "Search by dish or ingredient here, or filter by meal below. New recipe adds your own.")
                .press("t-chips", "tap Breakfast.", "Only those dishes now. All brings the rest back.", "t-chips"));
        s.add(new Step(2, 2, false, NONE, "t-card", "Recipe cards",
                "The + puts a dish on a day. Tapping the picture opens the recipe.")
                .press("t-card-plus", "tap the + and pick a day.", "That is how a dish gets onto a day.", "t-card"));
        s.add(new Step(2, 2, false, RECIPE, "t-video", "Videos",
                "Open the YouTube video, Instagram reel or Pinterest pin saved with a recipe. To save one, share it to Rasoi."));
        s.add(new Step(2, 2, false, RECIPE, "t-actions", "More for a recipe",
                "Add it to the week. The three dots edit it, change its photo or links, or delete it."));

        s.add(new Step(3, MainActivity.GROCERY, false, NONE, "t-switch", "Grocery",
                "To buy is what your meals still need. At home is what is in your kitchen.")
                .press("t-athome", "switch to At home.", "That is At home. To buy is on the left.", "t-switch"));
        s.add(new Step(3, MainActivity.GROCERY, false, NONE, "t-buy", "Tick what you bought",
                "The circle moves an item to At home. Items you added yourself have a stepper.")
                .press("t-buy", "tap the circle.", "Gone from To buy, and now in At home.", "t-switch"));
        s.add(new Step(3, MainActivity.GROCERY, false, NONE, "t-more", "Share the list",
                "The three dots share the list, for WhatsApp or anything else."));
        s.add(new Step(3, MainActivity.GROCERY, false, NONE, "t-add", "Add items",
                "One button for everything you want to add.")
                .open("t-add", "tap Add items."));
        s.add(new Step(3, MainActivity.GROCERY, true, ADD_ITEMS, "t-ways", "Type, speak or scan",
                "Type \"2 kg aloo, 1 kg atta\", speak it, pick an invoice PDF or photograph a bill. You check it before it is added."));
        s.add(new Step(3, MainActivity.GROCERY, true, NONE, "t-ticked", "Ticked by mistake?",
                "What you ticked lately is kept here.")
                .press("t-ticked", "open the list.", "Undo sends an item back to To buy.", "t-ticked"));
        s.add(new Step(3, MainActivity.GROCERY, true, NONE, "t-home", "At home",
                "Change amounts with − and +, or tap a picture to correct or remove it.")
                .press("t-step", "tap − or + on an item.", "Changed. To buy counts the new amount.", "t-home"));

        s.add(new Step(4, 3, false, NONE, "t-sync", "One kitchen, every device",
                "Your phones and tablet sync through your Google Sheet, on opening and every few minutes."));
        s.add(new Step(4, 3, false, NONE, "t-names", "Who eats here",
                "Add your two names, and say whose device this is, or that it is shared. Portions need this."));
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
    private FrameLayout root;
    private Spot spot;
    private View card;
    private boolean pressed;
    private int at;
    /** Grows with every step, so that a late callback of an earlier one does nothing. */
    private int turn;

    /** The real data and where you were, to go back to. */
    final Store real;
    final int tab;
    final String week, day, focusDate;
    final Set<String> openMeals;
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
        focusDate = app.focusDate;
        openMeals = new HashSet<String>(app.openMeals);
    }

    /** Swaps in the sample kitchen. {@code section} below 0 is the whole tour. */
    static Tour start(MainActivity app, int section) {
        Tour tour = new Tour(app, section);
        app.tour = tour;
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
        card = null;
        pressed = false;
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
        // A fresh kitchen for every step: going back or trying twice always behaves the same.
        app.store = sample();
        app.week = Dates.plusDays(Dates.weekStart(Dates.today()), 7 * s.weeksAhead);
        app.day = "";
        app.focusDate = Dates.today();
        app.openMeals.clear();
        app.openMeals.add(app.focusDate + "|B");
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
                reveal(find(s.tag));
                handler.postDelayed(new Runnable() {
                    public void run() {
                        if (mine == turn && !app.isDestroyed()) cover(s);
                    }
                }, 200);
            }
        }, 400);
    }

    private static Store sample() {
        try {
            return Demo.sample(Dates.today());
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private void scene(int scene) {
        String today = Dates.today();
        String slot = Dates.label(today, "EEE") + " breakfast";
        if (scene == PICK_DISH) {
            new WeekScreen(app).pickDish(today, "B", slot);
        } else if (scene == WHO_EATS) {
            new WeekScreen(app).pickEaters(today, "B", slot, Household.people(app.store));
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

    /** The view with this tag, in the open sheet if there is one, else on the screen. */
    private View find(String tag) {
        if (tag == null) return null;
        Window window = app.sheet != null && app.sheet.dialog.isShowing()
                ? app.sheet.dialog.getWindow() : app.getWindow();
        return window.getDecorView().findViewWithTag(tag);
    }

    private static void reveal(View v) {
        if (v != null) v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true);
    }

    /** Dims the screen around the control and puts the words where they do not hide it. */
    private void cover(final Step s) {
        layer = new Dialog(app, android.R.style.Theme_Translucent_NoTitleBar);
        layer.setCancelable(false);
        root = new FrameLayout(app);
        spot = new Spot(app);
        root.addView(spot, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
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
        spot.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_UP) touched(s, event.getRawX(), event.getRawY());
                return true;
            }
        });
        layer.show();
        Window w = layer.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0));
        w.setDimAmount(0);
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        point(s, s.tag, false);
    }

    /** Lights up the view with this tag and writes the card for it. */
    private void point(final Step s, final String tag, final boolean tried) {
        if (card != null) root.removeView(card);
        card = card(s, tried);
        final View mine = card;
        int across = app.getResources().getConfiguration().screenWidthDp;
        final FrameLayout.LayoutParams where = new FrameLayout.LayoutParams(
                ui.dp(Math.min(520, across - 24)), FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        where.setMargins(0, ui.dp(12), 0, ui.dp(12));
        mine.setVisibility(View.INVISIBLE);
        root.addView(mine, where);
        spot.hole = null;
        root.post(new Runnable() {
            public void run() {
                View target = find(tag);
                // With nothing to point at after a press, the screen is left readable.
                spot.faint = tried && target == null;
                if (target != null && target.getWidth() > 0) {
                    int[] ours = new int[2], theirs = new int[2];
                    root.getLocationOnScreen(ours);
                    target.getLocationOnScreen(theirs);
                    float x = theirs[0] - ours[0], y = theirs[1] - ours[1], pad = ui.dp(5);
                    spot.hole = new RectF(x - pad, y - pad, x + target.getWidth() + pad,
                            y + target.getHeight() + pad);
                    // The card goes to the other half from whatever has to be pressed.
                    float middle = spot.hole.centerY();
                    View held = !tried && s.act != null ? target.findViewWithTag(s.act) : null;
                    List<View> buttons = new ArrayList<View>();
                    if (held != null) pressables(held, buttons);
                    if (!buttons.isEmpty()) {
                        // The second of a set, where there is one: the first is often already chosen.
                        View press = buttons.get(buttons.size() > 1 ? 1 : 0);
                        int[] there = new int[2];
                        press.getLocationOnScreen(there);
                        middle = there[1] - ours[1] + press.getHeight() / 2f;
                        // Read by the screenshot run, which presses the same spot.
                        Log.d("RasoiTour", "step " + (at + 1) + " press " + (there[0] + press.getWidth() / 2)
                                + " " + (there[1] + press.getHeight() / 2) + " goes=" + s.goes);
                    }
                    if (middle > root.getHeight() / 2f) {
                        where.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                        where.topMargin = ui.dp(40);
                        mine.setLayoutParams(where);
                    }
                }
                spot.invalidate();
                mine.setVisibility(View.VISIBLE);
            }
        });
    }

    private static void pressables(View v, List<View> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v.hasOnClickListeners()) {
            out.add(v);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) pressables(group.getChildAt(i), out);
        }
    }

    /**
     * A touch on the dimmed layer. Only the step's own control, inside the lit window, is passed
     * on; nothing else underneath can be pressed.
     */
    private void touched(final Step s, float x, float y) {
        if (s.act == null || pressed) return;
        View lit = find(s.tag);
        if (lit == null) return;
        View hit = hit(lit.getRootView(), s.act, (int) x, (int) y, false);
        if (hit == null || spot.hole == null) return;
        int[] ours = new int[2];
        root.getLocationOnScreen(ours);
        if (!spot.hole.contains(x - ours[0], y - ours[1])) return;
        pressed = true;
        Log.d("RasoiTour", "step " + (at + 1) + " done");
        final int mine = turn;
        hit.performClick();
        handler.postDelayed(new Runnable() {
            public void run() {
                if (mine != turn || app.isDestroyed()) return;
                if (s.goes) {
                    show(at + 1);
                    return;
                }
                reveal(find(s.after));
                handler.postDelayed(new Runnable() {
                    public void run() {
                        if (mine == turn && !app.isDestroyed()) point(s, s.after, true);
                    }
                }, 200);
            }
        }, 450);
    }

    /** The deepest pressable view at a point that is, or sits inside, a view tagged {@code act}. */
    private static View hit(View v, String act, int x, int y, boolean inside) {
        if (v.getVisibility() != View.VISIBLE) return null;
        inside |= act.equals(v.getTag());
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        boolean here = x >= at[0] && x < at[0] + v.getWidth() && y >= at[1] && y < at[1] + v.getHeight();
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View found = hit(group.getChildAt(i), act, x, y, inside);
                if (found != null) return found;
            }
        }
        return here && inside && v.hasOnClickListeners() ? v : null;
    }

    private View card(final Step s, boolean tried) {
        LinearLayout card = ui.column();
        card.setBackground(ui.fill(Ui.BACKGROUND, 20));
        card.setPadding(ui.dp(18), ui.dp(14), ui.dp(14), ui.dp(10));
        card.setClickable(true);
        card.addView(ui.text("Sample data, nothing is saved  ·  " + (at + 1) + " of " + steps.size(), 12, Ui.MUTED));
        TextView title = ui.medium(s.title, 18, Ui.TEXT);
        title.setPadding(0, ui.dp(6), 0, ui.dp(4));
        card.addView(title);
        card.addView(ui.text(tried ? s.done : s.text, 14, Ui.TEXT));
        if (!tried && s.act != null) {
            TextView ask = ui.medium("Try it: " + s.ask, 14, Ui.PRIMARY);
            ask.setPadding(0, ui.dp(6), 0, 0);
            card.addView(ask);
        }
        LinearLayout row = ui.row();
        row.addView(link("Exit", "tour end", new View.OnClickListener() {
            public void onClick(View v) { end(); }
        }));
        row.addView(link("Skip section", "tour skip section", new View.OnClickListener() {
            public void onClick(View v) { skip(); }
        }));
        row.addView(new View(app), new LinearLayout.LayoutParams(0, 1, 1f));
        if (at > 0) {
            TextView back = ui.button("Back", false, new View.OnClickListener() {
                public void onClick(View v) { show(at - 1); }
            });
            back.setContentDescription("tour back");
            row.addView(back);
        }
        final boolean last = at == steps.size() - 1;
        TextView next = ui.button(last ? "Finish" : "Next", tried || s.act == null, new View.OnClickListener() {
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

    private TextView link(String label, String description, View.OnClickListener click) {
        TextView t = ui.medium(label, 14, Ui.MUTED);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(ui.dp(44));
        t.setPadding(0, 0, ui.dp(14), 0);
        t.setContentDescription(description);
        t.setFocusable(true);
        t.setOnClickListener(click);
        return t;
    }

    /** On to the first step of the next section, or out if this was the last. */
    private void skip() {
        for (int i = at + 1; i < steps.size(); i++) {
            if (steps.get(i).section != steps.get(at).section) {
                show(i);
                return;
            }
        }
        end();
    }

    /** A dark sheet with a rounded window in it. */
    private static final class Spot extends View {
        RectF hole;
        boolean faint;
        private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float radius;

        Spot(Context context) {
            super(context);
            float dp = context.getResources().getDisplayMetrics().density;
            radius = 16 * dp;
            ring.setColor(0xFFFFFFFF);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(2 * dp);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            shade.setColor(faint ? 0x33000000 : 0xB3000000);
            Path path = new Path();
            path.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
            if (hole != null) path.addRoundRect(hole, radius, radius, Path.Direction.CW);
            path.setFillType(Path.FillType.EVEN_ODD);
            canvas.drawPath(path, shade);
            if (hole != null) canvas.drawRoundRect(hole, radius, radius, ring);
        }
    }
}
