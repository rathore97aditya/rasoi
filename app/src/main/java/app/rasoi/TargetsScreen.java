package app.rasoi;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import app.rasoi.core.Dates;
import app.rasoi.core.Health;
import app.rasoi.core.Targets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Calories and protein for the person holding this phone, and what Health Connect shares. All of it is
 * kept in its own file on this phone, outside the synced data and the backup.
 */
final class TargetsScreen {
    /** The code of the question to Health Connect. */
    static final int ASK = 73;
    private static final long AGAIN = 60 * 60 * 1000L;
    private static boolean reading;
    /** The sheet on screen, so that new readings show in it. */
    private static Sheet open;

    private final MainActivity app;
    private final Ui ui;

    TargetsScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("health", Context.MODE_PRIVATE);
    }

    static Targets.Me me(Context c) {
        return Targets.Me.load(prefs(c).getString("me", ""));
    }

    static Health health(Context c) {
        return Health.load(prefs(c).getString("data", ""));
    }

    private static Targets.Target target(Context c) {
        return Targets.of(me(c), health(c), Dates.today(), System.currentTimeMillis());
    }

    /** Targets belong to one person, so a shared device has none; the tour shows none either. */
    static boolean shown(MainActivity app) {
        return app.tour == null && !"shared".equals(app.me());
    }

    /** Reads Health Connect again if something is allowed and the last read is old. */
    static void refresh(final MainActivity app, boolean now) {
        if (reading || !HealthReader.available(app) || HealthReader.allowed(app) == 0) return;
        if (!now && System.currentTimeMillis() - health(app).readAt < AGAIN) return;
        reading = true;
        final Context c = app.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                String read = null;
                try {
                    read = HealthReader.read(c).save();
                } catch (RuntimeException e) {
                    android.util.Log.w("Rasoi", "Health Connect", e);
                }
                final String data = read;
                app.runOnUiThread(new Runnable() {
                    public void run() {
                        reading = false;
                        // Forgotten or switched off while it was being read.
                        if (data == null || HealthReader.allowed(c) == 0) return;
                        prefs(c).edit().putString("data", data).apply();
                        changed(app);
                    }
                });
            }
        }).start();
    }

    private static void changed(MainActivity app) {
        if (app.isDestroyed() || app.tour != null) return;
        app.redraw();
        if (open != null && open.dialog.isShowing()) new TargetsScreen(app).fill(open);
    }

    // ---- the line on the Week tab ----

    View weekCard() {
        Targets.Target t = target(app);
        LinearLayout card = ui.column();
        card.setBackground(ui.pressable(ui.fill(Ui.CARD, 18), 18));
        card.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        card.setFocusable(true);
        card.setContentDescription("your targets");
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { open(); }
        });
        if (t == null) {
            card.addView(ui.medium("Set your calorie and protein targets  ›", 14, Ui.PRIMARY));
            return card;
        }
        Targets.Planned p = Targets.planned(app.store, Dates.today(), app.me());
        card.addView(ui.text("Planned today", 12, Ui.MUTED));
        card.addView(amount(number(p.kcal) + " of " + number(t.kcal) + " kcal", p.kcal, t.kcal), Ui.match());
        card.addView(amount(number(p.protein) + " of " + t.protein + " g protein", p.protein, t.protein),
                Ui.match());
        return card;
    }

    private View amount(String words, double have, double want) {
        LinearLayout out = ui.column();
        out.setPadding(0, ui.dp(4), 0, 0);
        out.addView(ui.medium(words, 14, Ui.TEXT));
        LinearLayout bar = ui.row();
        bar.setBackground(ui.fill(Ui.OUTLINE, 3));
        float part = (float) Math.max(0, Math.min(1, want <= 0 ? 0 : have / want));
        View done = new View(app);
        done.setBackground(ui.fill(Ui.PRIMARY, 3));
        bar.addView(done, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, part));
        bar.addView(new View(app), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT,
                1 - part));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                ui.dp(5));
        p.setMargins(0, ui.dp(3), 0, 0);
        out.addView(bar, p);
        return out;
    }

    private static String number(double v) {
        return String.format(Locale.US, "%,d", Math.round(v));
    }

    // ---- the sheet ----

    void open() {
        Sheet sheet = new Sheet(app, "Your targets");
        fill(sheet);
        open = sheet;
        sheet.show();
        refresh(app, false);
    }

    private void fill(final Sheet sheet) {
        LinearLayout body = sheet.body;
        body.removeAllViews();
        Targets.Target t = target(app);
        if (t == null) {
            body.addView(line("Add your weight, or connect Samsung Health and let it come from your watch."));
        } else {
            LinearLayout both = ui.row();
            both.addView(big(number(t.kcal), "kcal a day"), Ui.weight());
            LinearLayout.LayoutParams p = Ui.weight();
            p.setMargins(ui.dp(8), 0, 0, 0);
            both.addView(big(t.protein + " g", "protein a day"), p);
            body.addView(both, Ui.match());
            Targets.Planned planned = Targets.planned(app.store, Dates.today(), app.me());
            String today = "Planned today: " + number(planned.kcal) + " kcal and " + number(planned.protein)
                    + " g protein.";
            if (planned.uncounted > 0) {
                today += " " + planned.uncounted + (planned.uncounted == 1 ? " dish has" : " dishes have")
                        + " no estimate.";
            }
            body.addView(line(today));
            double logged = health(app).on(Dates.today(), "food");
            if (logged > 0) body.addView(line("Food logged in Samsung Health today: " + number(logged) + " kcal."));
            body.addView(ui.heading("How this is worked out"));
            for (String how : t.how) body.addView(quiet(how));
            body.addView(quiet("An estimate to plan by, not medical advice."));
        }
        body.addView(gap(ui.button("Edit my details", t == null, new View.OnClickListener() {
            public void onClick(View v) { details(); }
        })));
        connection(body);
    }

    private void connection(LinearLayout body) {
        body.addView(ui.heading("Samsung Health"));
        if (!HealthReader.available(app)) {
            body.addView(quiet("This device can't read Health Connect, which needs Android 14 or later. Targets "
                    + "work from what you type."));
            return;
        }
        int allowed = HealthReader.allowed(app);
        if (allowed == 0) {
            body.addView(quiet("First, in Samsung Health open Settings, then Health Connect, and allow it to share. "
                    + "Then connect here and choose Allow all. What Rasoi reads stays on this phone."));
            body.addView(gap(ui.button("Connect Samsung Health", true, new View.OnClickListener() {
                public void onClick(View v) {
                    // Android stops showing the question after it was turned down twice.
                    if (prefs(app).getBoolean("asked", false) && HealthReader.manage(app)) return;
                    prefs(app).edit().putBoolean("asked", true).apply();
                    HealthReader.ask(app, ASK);
                }
            })));
            return;
        }
        Health h = health(app);
        body.addView(quiet((h.readAt == 0 ? "Reading now." : "Read " + android.text.format.DateUtils
                .getRelativeTimeSpanString(h.readAt).toString().toLowerCase(Locale.US) + ".") + " " + allowed
                + " of " + HealthReader.asked() + " kinds allowed. It stays on this phone."));
        if (h.readAt > 0) shared(body, h);
        LinearLayout row = ui.row();
        row.addView(ui.button("Read again", false, new View.OnClickListener() {
            public void onClick(View v) { refresh(app, true); }
        }), Ui.weight());
        LinearLayout.LayoutParams p = Ui.weight();
        p.setMargins(ui.dp(8), 0, 0, 0);
        row.addView(ui.button("Change access", false, new View.OnClickListener() {
            public void onClick(View v) {
                if (!HealthReader.manage(app)) HealthReader.ask(app, ASK);
            }
        }), p);
        body.addView(gap(row));
        body.addView(gap(ui.button("Forget what was read", false, new View.OnClickListener() {
            public void onClick(View v) {
                app.confirm("Forget what was read from Samsung Health? Turn off access too, or it is read again.",
                        "Forget", new Runnable() {
                            public void run() {
                                prefs(app).edit().remove("data").apply();
                                changed(app);
                            }
                        });
            }
        })));
    }

    /** Everything that came through, newest figure or daily average; then what has nothing. */
    private void shared(LinearLayout body, Health h) {
        List<String> nothing = new ArrayList<String>();
        String today = Dates.today();
        daily(body, nothing, h, today, "Steps a day", "steps", "%,.0f", "");
        daily(body, nothing, h, today, "Distance a day", "distance", "%.1f", " km");
        daily(body, nothing, h, today, "Floors a day", "floors", "%.0f", "");
        daily(body, nothing, h, today, "Climb a day", "climb", "%.0f", " m");
        double sleep = h.average(today, "sleep", 7);
        if (sleep > 0) row(body, "Sleep a night", (long) sleep / 60 + " h " + Math.round(sleep % 60) + " min");
        else nothing.add("sleep");
        daily(body, nothing, h, today, "Heart rate", "heart", "%.0f", " bpm");
        daily(body, nothing, h, today, "Lowest in a day", "heartLow", "%.0f", " bpm");
        daily(body, nothing, h, today, "Highest in a day", "heartHigh", "%.0f", " bpm");
        latest(body, nothing, h, "Resting heart rate", "restingHeart", "%.0f", " bpm");
        latest(body, nothing, h, "Heart rate variability", "hrv", "%.0f", " ms");
        latest(body, nothing, h, "Weight", "weight", "%.1f", " kg");
        latest(body, nothing, h, "Height", "height", "%.0f", " cm");
        latest(body, nothing, h, "Body fat", "bodyfat", "%.1f", "%");
        latest(body, nothing, h, "Lean mass", "lean", "%.1f", " kg");
        latest(body, nothing, h, "Bone mass", "bone", "%.1f", " kg");
        latest(body, nothing, h, "Body water", "bodywater", "%.1f", " kg");
        latest(body, nothing, h, "Burned at rest", "bmr", "%,.0f", " kcal a day");
        latest(body, nothing, h, "VO2 max", "vo2max", "%.1f", "");
        Health.Reading bp = h.latest.get("pressure");
        if (bp == null) nothing.add("blood pressure");
        else row(body, "Blood pressure", Math.round(bp.value) + "/" + Math.round(bp.other) + when(bp.at));
        latest(body, nothing, h, "Blood glucose", "glucose", "%.1f", " mmol/L");
        latest(body, nothing, h, "Blood oxygen", "oxygen", "%.0f", "%");
        latest(body, nothing, h, "Body temperature", "temperature", "%.1f", " °C");
        latest(body, nothing, h, "Breaths a minute", "breathing", "%.0f", "");
        daily(body, nothing, h, today, "Food logged a day", "food", "%,.0f", " kcal");
        daily(body, nothing, h, today, "Protein logged a day", "foodProtein", "%.0f", " g");
        daily(body, nothing, h, today, "Water a day", "water", "%.1f", " L");
        if (h.workouts.isEmpty()) {
            nothing.add("exercise");
        } else {
            body.addView(ui.heading("Recent exercise"));
            for (int i = 0; i < Math.min(8, h.workouts.size()); i++) {
                Health.Workout w = h.workouts.get(i);
                StringBuilder about = new StringBuilder(w.minutes + " min");
                if (w.km >= 0.1) about.append(", ").append(String.format(Locale.US, "%.1f km", w.km));
                if (w.kcal > 0) about.append(", ").append(number(w.kcal)).append(" kcal");
                if (w.heart > 0) about.append(", ").append(Math.round(w.heart)).append(" bpm");
                if (w.watts > 0) about.append(", ").append(Math.round(w.watts)).append(" W");
                String name = w.name.substring(0, 1).toUpperCase(Locale.US) + w.name.substring(1);
                row(body, name + "  " + Dates.label(Dates.of(w.start), "d MMM"), about.toString());
            }
        }
        if (!nothing.isEmpty()) {
            body.addView(quiet("Nothing shared yet for: " + android.text.TextUtils.join(", ", nothing) + "."));
        }
        body.addView(quiet("Daily figures are averages of the last 7 days that have one."));
    }

    private void daily(LinearLayout body, List<String> nothing, Health h, String today, String label, String key,
            String format, String unit) {
        double v = h.average(today, key, 7);
        if (v > 0) row(body, label, String.format(Locale.US, format, v) + unit);
        else nothing.add(label.toLowerCase(Locale.US).replace(" a day", ""));
    }

    private void latest(LinearLayout body, List<String> nothing, Health h, String label, String key, String format,
            String unit) {
        Health.Reading r = h.latest.get(key);
        if (r == null) nothing.add(key.equals("vo2max") ? "VO2 max" : label.toLowerCase(Locale.US));
        else row(body, label, String.format(Locale.US, format, r.value) + unit + when(r.at));
    }

    private static String when(long at) {
        String date = Dates.of(at);
        return date.equals(Dates.today()) ? "" : "  (" + Dates.label(date, "d MMM") + ")";
    }

    private void row(LinearLayout body, String label, String value) {
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(4), ui.dp(5), ui.dp(4), ui.dp(5));
        row.addView(ui.text(label, 14, Ui.MUTED), Ui.weight());
        TextView v = ui.medium(value, 14, Ui.TEXT);
        v.setGravity(Gravity.END);
        v.setPadding(ui.dp(8), 0, 0, 0);
        row.addView(v);
        body.addView(row, Ui.match());
    }

    private View big(String figure, String under) {
        LinearLayout box = ui.column();
        box.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        box.setBackground(ui.fill(Ui.TINT, 14));
        box.addView(ui.medium(figure, 28, Ui.ON_TINT));
        box.addView(ui.text(under, 12, Ui.ON_TINT));
        return box;
    }

    private TextView line(String words) {
        TextView t = ui.text(words, 14, Ui.TEXT);
        t.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), 0);
        return t;
    }

    private TextView quiet(String words) {
        TextView t = ui.text(words, 12, Ui.MUTED);
        t.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), 0);
        return t;
    }

    private View gap(View v) {
        LinearLayout.LayoutParams p = Ui.match();
        p.setMargins(0, ui.dp(10), 0, 0);
        v.setLayoutParams(p);
        return v;
    }

    // ---- what only you know ----

    private void details() {
        final Targets.Me me = me(app);
        final Health h = health(app);
        LinearLayout form = ui.column();
        form.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), ui.dp(4));
        double weight = Targets.weight(me, h);
        final String weightWas = weight > 0 ? trim(weight) : "";
        final EditText weightBox = field(form, "Weight in kg", weightWas, true);
        final EditText heightBox = field(form, "Height in cm", me.height > 0 ? trim(me.height) : "", true);
        final EditText ageBox = field(form, "Age", me.age > 0 ? String.valueOf(me.age) : "", false);
        final RadioGroup sex = choice(form, "Sex, for the at-rest formula",
                new String[] {"Female", "Male", "Skip"}, new String[] {"f", "m", ""}, me.sex);
        final RadioGroup goal = choice(form, "Your aim", new String[] {"Stay as you are", "Lose slowly",
                "Gain slowly"}, new String[] {Targets.KEEP, Targets.LOSE, Targets.GAIN}, me.goal);
        final RadioGroup activity = choice(form, "A usual day (used until there are steps to go by)",
                new String[] {"Mostly sitting", "Some movement", "Very active"},
                new String[] {Targets.LOW, Targets.MID, Targets.HIGH}, me.activity);
        ScrollView scroll = new ScrollView(app);
        scroll.addView(form);
        final AlertDialog dialog = new AlertDialog.Builder(app).setTitle("My details").setView(scroll)
                .setPositiveButton("Save", null).setNegativeButton("Cancel", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String typed = weightBox.getText().toString().trim();
                double kg = parse(weightBox, 25, 300);
                double cm = parse(heightBox, 100, 250);
                double years = parse(ageBox, 18, 100);
                if (kg < 0 || cm < 0 || years < 0) return;
                // Saving the watch's weight unchanged does not make it a typed one.
                if (!typed.equals(weightWas)) {
                    me.weight = kg;
                    me.weightAt = System.currentTimeMillis();
                }
                me.height = cm;
                me.age = (int) years;
                me.sex = picked(sex);
                me.goal = picked(goal);
                me.activity = picked(activity);
                prefs(app).edit().putString("me", me.save()).apply();
                dialog.dismiss();
                changed(app);
            }
        });
    }

    private static String trim(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.US, "%.1f", v);
    }

    /** 0 for an empty box, -1 (with a note on the box) for something out of range. */
    private static double parse(EditText box, double low, double high) {
        String s = box.getText().toString().trim().replace(',', '.');
        if (s.isEmpty()) return 0;
        try {
            double v = Double.parseDouble(s);
            if (v >= low && v <= high) return v;
        } catch (NumberFormatException e) {
            // Falls through to the note.
        }
        box.setError((long) low + " to " + (long) high);
        box.requestFocus();
        return -1;
    }

    private EditText field(LinearLayout form, String label, String value, boolean decimal) {
        form.addView(ui.text(label, 13, Ui.MUTED));
        EditText e = ui.input("", value);
        e.setSingleLine();
        e.setInputType(InputType.TYPE_CLASS_NUMBER | (decimal ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0));
        e.setContentDescription(label);
        form.addView(e, Ui.match());
        return e;
    }

    private RadioGroup choice(LinearLayout form, String label, String[] names, String[] values, String now) {
        TextView t = ui.text(label, 13, Ui.MUTED);
        t.setPadding(0, ui.dp(8), 0, 0);
        form.addView(t);
        RadioGroup group = new RadioGroup(app);
        for (int i = 0; i < names.length; i++) {
            RadioButton b = new RadioButton(app);
            b.setId(View.generateViewId());
            b.setText(names[i]);
            b.setTag(values[i]);
            group.addView(b);
            if (values[i].equals(now)) group.check(b.getId());
        }
        form.addView(group);
        return group;
    }

    private static String picked(RadioGroup group) {
        View b = group.findViewById(group.getCheckedRadioButtonId());
        return b == null ? "" : (String) b.getTag();
    }
}
