package app.rasoi.wear;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
<<<<<<< HEAD
=======
import app.rasoi.core.Update;
>>>>>>> main
import app.rasoi.core.WristView;
import com.google.android.gms.wearable.DataClient;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.Wearable;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The watch app: the next meal, a day's meals, and the shopping list to tick off. Each page is
 * this screen opened again, so swiping right goes back as it does everywhere on the watch.
 */
public class WatchActivity extends Activity implements DataClient.OnDataChangedListener {
    static final String PAGE = "page";
    private static final String HOME = "home", GROCERY = "grocery", TODAY = "today", TOMORROW = "tomorrow";

    private static final int ACCENT = 0xFFFFB59C, TEXT = 0xFFFFFFFF, MUTED = 0xFFBBAAA4,
            CHIP = 0xFF251D1A, BRAND = 0xFF8A2E0E, DONE = 0xFF9BD59B;

    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private ScrollView scroll;
    private LinearLayout page;
    private String which;
    private Phone.Seen seen;
    /** Null until the phone has been asked; then whether it is in reach. */
    private Boolean reach;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        which = getIntent().getStringExtra(PAGE);
        if (which == null) which = HOME;
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF000000);
        scroll.setVerticalScrollBarEnabled(true);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        // Round screens cut the corners, so everything keeps to the middle.
        int side = getResources().getDisplayMetrics().widthPixels * 9 / 100;
        int ends = getResources().getDisplayMetrics().heightPixels * 16 / 100;
        page.setPadding(side, ends, side, ends);
        scroll.addView(page);
        setContentView(scroll);
        scroll.setFocusable(true);
        scroll.setFocusableInTouchMode(true);
        scroll.requestFocus();
        // The bezel and the crown.
        scroll.setOnGenericMotionListener(new View.OnGenericMotionListener() {
            public boolean onGenericMotion(View v, MotionEvent e) {
                if (e.getAction() != MotionEvent.ACTION_SCROLL
                        || !e.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) return false;
                float by = -e.getAxisValue(MotionEvent.AXIS_SCROLL)
                        * ViewConfiguration.get(WatchActivity.this).getScaledVerticalScrollFactor();
                scroll.smoothScrollBy(0, Math.round(by));
                return true;
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        Wearable.getDataClient(this).addListener(this);
<<<<<<< HEAD
=======
        if (which.equals(HOME)) {
            WatchUpdate.changed = new Runnable() {
                public void run() {
                    if (seen != null && !isDestroyed()) draw();
                }
            };
            WatchUpdate.check(this, false);
        }
>>>>>>> main
        load();
        if (which.equals(HOME) || which.equals(GROCERY)) askPhone();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Wearable.getDataClient(this).removeListener(this);
<<<<<<< HEAD
=======
        if (which.equals(HOME)) WatchUpdate.changed = null;
>>>>>>> main
    }

    @Override
    protected void onDestroy() {
        work.shutdown();
        super.onDestroy();
    }

    public void onDataChanged(DataEventBuffer events) {
        load();
    }

    private void askPhone() {
        // On its own thread, so a phone that is slow to answer does not hold up taps.
        new Thread(new Runnable() {
            public void run() {
                final boolean there = Phone.refresh(getApplicationContext());
                main.post(new Runnable() {
                    public void run() {
                        reach = there;
                        if (seen != null) draw();
                    }
                });
            }
        }).start();
    }

    private void load() {
        if (work.isShutdown()) return;
        work.execute(new Runnable() {
            public void run() {
                final Phone.Seen now = Phone.read(getApplicationContext());
                main.post(new Runnable() {
                    public void run() {
                        seen = now;
                        if (!isDestroyed()) draw();
                    }
                });
            }
        });
    }

    // ---- pages ----

    private void draw() {
        int at = scroll.getScrollY();
        page.removeAllViews();
        try {
<<<<<<< HEAD
            if (seen.state == null) empty("Open Rasoi on your phone once, and your meals appear here.");
            else if (which.equals(GROCERY)) grocery();
            else if (which.equals(TODAY)) day(0);
            else if (which.equals(TOMORROW)) day(1);
            else home();
=======
            if (seen.state == null) {
                empty("Open Rasoi on your phone once, and your meals appear here.");
                if (which.equals(HOME)) updates();
            }
            else if (which.equals(GROCERY)) grocery();
            else if (which.equals(TODAY)) day(0);
            else if (which.equals(TOMORROW)) day(1);
            else {
                home();
                updates();
            }
>>>>>>> main
        } catch (JSONException e) {
            page.removeAllViews();
            empty("Could not read what the phone sent. Update Rasoi on both.");
        }
        scroll.scrollTo(0, at);
    }

    private void empty(String words) {
        page.addView(title("Rasoi"));
        page.addView(line(words, 14, MUTED));
        page.addView(button("Try again", false, new Runnable() {
            public void run() {
                load();
                askPhone();
            }
        }));
    }

    private static String date(int daysFromToday) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, daysFromToday);
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime());
    }

    private void home() throws JSONException {
        JSONObject next = WristView.next(seen.state, date(0), date(1),
                Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
        if (next == null) {
            empty("These meals are old. Open Rasoi on your phone to send new ones.");
            return;
        }
        JSONObject meal = next.getJSONObject("meal");
        String on = next.getString("date");
        page.addView(title(WristView.mealName(meal.getString("meal"))
                + (on.equals(date(0)) ? " today" : " tomorrow")));
        meal(on, meal);
        JSONObject today = WristView.day(seen.state, date(0));
        if (today != null && today.has("soak")) {
            page.addView(line("Tonight: soak " + today.getString("soak"), 13, ACCENT));
        }
        int buy = seen.state.getJSONArray("buy").length();
        page.addView(button(buy == 0 ? "Grocery list" : "Grocery · " + buy, true, opens(GROCERY)));
        page.addView(button("Today", false, opens(TODAY)));
        page.addView(button("Tomorrow", false, opens(TOMORROW)));
        String from = "Updated " + new SimpleDateFormat("h:mm a", Locale.US).format(new Date(seen.at));
        if (System.currentTimeMillis() - seen.at > 20 * 60 * 60 * 1000L) {
            from = "Updated " + new SimpleDateFormat("d MMM", Locale.US).format(new Date(seen.at));
        }
        if (Boolean.FALSE.equals(reach)) from += "\nPhone not in reach";
        page.addView(line(from, 11, MUTED));
    }

<<<<<<< HEAD
=======
    /** The foot of the first page: the version, and a newer one when there is one. */
    private void updates() {
        final Update update = WatchUpdate.available(this);
        if (update != null) {
            page.addView(heading("Rasoi " + update.versionName + " is ready"));
            if (!WatchUpdate.busy) {
                page.addView(button("Update", true, new Runnable() {
                    public void run() { WatchUpdate.install(WatchActivity.this, update); }
                }));
            }
        }
        if (!WatchUpdate.status.isEmpty()) page.addView(line(WatchUpdate.status, 12, ACCENT));
        TextView version = line("Rasoi " + WatchUpdate.installedName(this)
                + (update == null ? "\nCheck for update" : ""), 11, MUTED);
        version.setPadding(0, dp(10), 0, dp(10));
        tap(version, new Runnable() {
            public void run() { WatchUpdate.check(WatchActivity.this, true); }
        });
        page.addView(version);
    }

>>>>>>> main
    private void day(int from) throws JSONException {
        String date = date(from);
        JSONObject day = WristView.day(seen.state, date);
        page.addView(title(from == 0 ? "Today" : "Tomorrow"));
        if (day == null) {
            empty("Open Rasoi on your phone to send new meals.");
            return;
        }
        JSONArray meals = day.getJSONArray("meals");
        for (int i = 0; i < meals.length(); i++) {
            JSONObject meal = meals.getJSONObject(i);
            // Snacks only show when there are some.
            if (meal.getString("meal").equals("S") && meal.getJSONArray("dishes").length() == 0
                    && !meal.has("note")) continue;
            page.addView(heading(WristView.mealName(meal.getString("meal"))));
            meal(date, meal);
        }
        if (day.has("soak")) page.addView(line("Soak that night: " + day.getString("soak"), 13, ACCENT));
    }

    /** The dishes of one meal. A tap on a recipe marks it cooked, another undoes it. */
    private void meal(final String date, JSONObject meal) throws JSONException {
        JSONArray dishes = meal.getJSONArray("dishes");
        if (meal.optBoolean("nobody") || dishes.length() == 0) {
            page.addView(line(WristView.dishes(meal), 15, MUTED));
        } else {
            for (int i = 0; i < dishes.length(); i++) {
                final JSONObject dish = dishes.getJSONObject(i);
                final boolean cooked = dish.optBoolean("cooked");
                String name = (dish.getBoolean("side") ? "with " : "") + dish.getString("name");
                TextView row = chip((cooked ? "✓ " : "") + name, null, cooked ? DONE : TEXT);
                if (dish.has("cooked")) {
                    row.setContentDescription((cooked ? "undo cooked " : "mark cooked ") + dish.getString("name"));
                    tap(row, new Runnable() {
                        public void run() { cook(date, dish.optString("id"), !cooked); }
                    });
                }
                page.addView(row, spaced());
            }
        }
        if (meal.has("note")) page.addView(line("Note: " + meal.getString("note"), 13, ACCENT));
    }

    private void grocery() throws JSONException {
        JSONArray buy = seen.state.getJSONArray("buy");
        JSONArray got = seen.state.getJSONArray("got");
        final String week = seen.state.getString("week");
        page.addView(title("To buy" + (buy.length() > 0 ? " · " + buy.length() : "")));
        if (buy.length() == 0) page.addView(line("Nothing left to buy.", 14, MUTED));
        String group = "";
        for (int i = 0; i < buy.length(); i++) {
            final JSONObject item = buy.getJSONObject(i);
            if (!item.optString("group").equals(group)) {
                group = item.optString("group");
                page.addView(heading(group));
            }
            TextView row = chip(item.getString("name"), item.optString("amount"), TEXT);
            row.setContentDescription("got " + item.getString("name"));
            tap(row, new Runnable() {
                public void run() { tick(week, item); }
            });
            page.addView(row, spaced());
        }
        if (got.length() > 0) page.addView(heading("Got · tap to undo"));
        for (int i = 0; i < got.length(); i++) {
            final JSONObject item = got.getJSONObject(i);
            TextView row = chip("✓ " + item.getString("name"), item.optString("amount"), MUTED);
            row.setContentDescription("undo " + item.getString("name"));
            tap(row, new Runnable() {
                public void run() { untick(item); }
            });
            page.addView(row, spaced());
        }
    }

    // ---- taps ----

    private interface Job {
        void run() throws JSONException;
    }

    private void then(final Job job) {
        work.execute(new Runnable() {
            public void run() {
                try {
                    job.run();
                } catch (JSONException e) {
                    throw new IllegalStateException(e);
                }
            }
        });
        load();
    }

    private void cook(final String date, final String id, final boolean cooked) {
        then(new Job() {
            public void run() throws JSONException {
                Phone.send(getApplicationContext(), new JSONObject().put("do", cooked ? "cook" : "uncook")
                        .put("date", date).put("id", id));
            }
        });
    }

    private void tick(final String week, final JSONObject item) {
        then(new Job() {
            public void run() throws JSONException {
                JSONObject a = new JSONObject().put("do", "buy").put("week", week);
                if (item.has("extra")) a.put("extra", item.getString("extra"));
                else a.put("key", item.getString("key"));
                Phone.send(getApplicationContext(), a);
            }
        });
    }

    private void untick(final JSONObject item) {
        final Phone.Seen now = seen;
        then(new Job() {
            public void run() throws JSONException {
                if (!item.optBoolean("waiting")) {
                    Phone.send(getApplicationContext(),
                            new JSONObject().put("do", "unbuy").put("got", item.getString("got")));
                    return;
                }
                // The phone has not heard of this tick yet, so it is simply taken back.
                for (JSONObject a : now.waiting) {
                    if (!a.optString("do").equals("buy")) continue;
                    String field = item.has("extra") ? "extra" : "key";
                    if (a.optString(field).equals(item.optString(field))) {
                        Phone.cancel(getApplicationContext(), a.getString("uri"));
                    }
                }
            }
        });
    }

    private Runnable opens(final String where) {
        return new Runnable() {
            public void run() {
                startActivity(new Intent(WatchActivity.this, WatchActivity.class).putExtra(PAGE, where));
            }
        };
    }

    // ---- pieces ----

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView line(String words, int sp, int colour) {
        TextView t = new TextView(this);
        t.setText(words);
        t.setTextSize(sp);
        t.setTextColor(colour);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(3), 0, dp(3));
        return t;
    }

    private TextView title(String words) {
        TextView t = line(words, 15, ACCENT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 0, 0, dp(6));
        return t;
    }

    private TextView heading(String words) {
        TextView t = line(words, 12, MUTED);
        t.setPadding(0, dp(10), 0, dp(4));
        return t;
    }

    private static GradientDrawable round(int colour, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(colour);
        d.setCornerRadius(radius);
        return d;
    }

    private TextView chip(String words, String under, int colour) {
        TextView t = new TextView(this);
        if (under == null || under.isEmpty()) {
            t.setText(words);
        } else {
            android.text.SpannableString s = new android.text.SpannableString(words + "\n" + under);
            s.setSpan(new android.text.style.RelativeSizeSpan(0.8f), words.length(), s.length(), 0);
            s.setSpan(new android.text.style.ForegroundColorSpan(MUTED), words.length(), s.length(), 0);
            t.setText(s);
        }
        t.setTextSize(15);
        t.setTextColor(colour);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(48));
        t.setPadding(dp(12), dp(6), dp(12), dp(6));
        t.setBackground(round(CHIP, dp(24)));
        return t;
    }

    private View button(String words, boolean filled, final Runnable then) {
        TextView t = chip(words, null, TEXT);
        if (filled) t.setBackground(round(BRAND, dp(24)));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        tap(t, then);
        t.setLayoutParams(spaced());
        return t;
    }

    private void tap(View v, final Runnable then) {
        v.setFocusable(false);
        v.setOnClickListener(new View.OnClickListener() {
            public void onClick(View view) {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                then.run();
            }
        });
    }

    private LinearLayout.LayoutParams spaced() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(4);
        return p;
    }
}
