package app.rasoi.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * A person's calories and protein for a day. Measured figures from Health Connect are used where they
 * exist and are recent; a typed weight alone is enough for a rough answer. Estimates, not advice.
 */
public final class Targets {
    private Targets() { }

    public static final String LOSE = "lose", KEEP = "keep", GAIN = "gain";
    public static final String LOW = "low", MID = "mid", HIGH = "high";

    private static final long DAY = 24L * 60 * 60 * 1000;
    /** A body reading older than this no longer says how you are now. */
    private static final long FRESH = 120 * DAY;

    /** What was typed on this phone. Zero and "" mean not typed. */
    public static final class Me {
        public double weight, height;
        public long weightAt;
        public int age;
        /** "f", "m" or "". */
        public String sex = "";
        public String goal = KEEP;
        public String activity = MID;

        public String save() {
            try {
                return new JSONObject().put("weight", weight).put("weightAt", weightAt).put("height", height)
                        .put("age", age).put("sex", sex).put("goal", goal).put("activity", activity).toString();
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        }

        public static Me load(String text) {
            Me me = new Me();
            if (text == null || text.isEmpty()) return me;
            try {
                JSONObject o = new JSONObject(text);
                me.weight = o.optDouble("weight", 0);
                me.weightAt = o.optLong("weightAt");
                me.height = o.optDouble("height", 0);
                me.age = o.optInt("age");
                me.sex = o.optString("sex");
                me.goal = o.optString("goal", KEEP);
                me.activity = o.optString("activity", MID);
            } catch (JSONException e) {
                return new Me();
            }
            return me;
        }
    }

    public static final class Target {
        public int kcal, protein;
        /** How it was worked out, a sentence a line. */
        public final List<String> how = new ArrayList<String>();
    }

    private static Health.Reading fresh(Health h, String key, long now, double low, double high) {
        Health.Reading r = h.latest.get(key);
        if (r == null || now - r.at > FRESH || r.value < low || r.value > high) return null;
        return r;
    }

    /** The weight to go by: the newer of the typed one and the one in Health Connect. 0 if neither. */
    public static double weight(Me me, Health h) {
        Health.Reading r = h.latest.get("weight");
        if (r == null || r.value < 25 || r.value > 300) return me.weight;
        return me.weight > 0 && me.weightAt > r.at ? me.weight : r.value;
    }

    /** Null until there is a weight. */
    public static Target of(Me me, Health h, String today, long now) {
        double weight = weight(me, h);
        if (weight <= 0) return null;
        Target t = new Target();
        Health.Reading shared = h.latest.get("height");
        double height = me.height > 0 ? me.height
                : shared != null && shared.value > 100 && shared.value < 250 ? shared.value : 0;
        t.how.add("Weight " + one(weight) + " kg, " + (weight == me.weight ? "typed here." : "from Samsung Health."));

        Health.Reading bmr = fresh(h, "bmr", now, 800, 3500);
        Health.Reading fat = fresh(h, "bodyfat", now, 3, 60);
        double resting;
        String from;
        if (bmr != null) {
            resting = bmr.value;
            from = "your watch's body reading";
        } else if (fat != null) {
            resting = 370 + 21.6 * weight * (1 - fat.value / 100);
            from = "your weight and body fat";
        } else if (height > 0 && me.age > 0) {
            resting = 10 * weight + 6.25 * height - 5 * me.age
                    + (me.sex.equals("m") ? 5 : me.sex.equals("f") ? -161 : -78);
            from = "your weight, height and age";
        } else {
            resting = 22 * weight;
            from = "your weight alone, so it is rough";
        }
        t.how.add("At rest you use about " + round(resting, 10) + " kcal a day, going by " + from + ".");

        double day;
        int counted = h.daysWith(today, "steps", 14);
        if (counted >= 3) {
            double steps = h.average(today, "steps", 14);
            // The resting figure times 1.2 already covers about 3,000 steps of pottering about.
            double walking = Math.max(0, steps - 3000) * weight * 0.0004;
            double exercise = exercise(h, today, resting, weight);
            day = resting * 1.2 + walking + exercise;
            t.how.add("Over your last " + counted + " days: " + String.format(Locale.US, "%,d", Math.round(steps))
                    + " steps a day" + (exercise >= 1 ? " and about " + round(exercise, 10) + " kcal of other exercise" : "")
                    + ", so about " + round(day, 10) + " kcal a day in all.");
        } else {
            double times = me.activity.equals(LOW) ? 1.2 : me.activity.equals(HIGH) ? 1.55 : 1.375;
            day = resting * times;
            t.how.add("With no step history, going by the activity you picked: about " + round(day, 10)
                    + " kcal a day in all.");
        }

        int change = me.goal.equals(LOSE) ? -400 : me.goal.equals(GAIN) ? 250 : 0;
        double kcal = day + change;
        // Never advise eating below what the body uses lying still, or a very low intake.
        double floor = Math.min(day, Math.max(resting, me.sex.equals("f") ? 1200 : 1500));
        if (kcal < floor) kcal = floor;
        t.kcal = round(kcal, 10);
        if (change != 0) {
            t.how.add(change < 0 ? "To lose slowly, about " + round(day - kcal, 10) + " less than that."
                    : "To gain slowly, about " + change + " more than that.");
        }
        double perKg = me.goal.equals(KEEP) ? (me.activity.equals(HIGH) ? 1.4 : 1.2) : 1.6;
        t.protein = round(weight * perKg, 5);
        t.how.add("Protein: " + perKg + " g for each kg you weigh.");
        return t;
    }

    /** Daily kcal of exercise over the last 14 days, beyond resting and beyond the steps already counted. */
    private static double exercise(Health h, String today, double resting, double weight) {
        String from = Dates.plusDays(today, -14);
        double sum = 0;
        for (Health.Workout w : h.workouts) {
            String date = Dates.of(w.start);
            if (date.compareTo(from) < 0 || date.compareTo(today) >= 0 || w.kcal <= 0) continue;
            sum += Math.max(0, w.kcal - resting * 1.2 * w.minutes / 1440 - w.steps * weight * 0.0004);
        }
        return sum / 14;
    }

    private static int round(double v, int step) {
        return (int) Math.round(v / step) * step;
    }

    private static String one(double v) {
        return Units.number(Math.round(v * 10) / 10.0);
    }

    /** What the plan has one person eating on a day. */
    public static final class Planned {
        public double kcal, protein;
        /** Dishes counted, and dishes with no estimate (typed words, or unknown ingredients). */
        public int dishes, uncounted;
    }

    public static Planned planned(Store store, String date, String me) {
        Planned out = new Planned();
        boolean named = false;
        for (Household.Person p : Household.people(store)) if (p.id.equals(me)) named = true;
        for (PlanEntry dish : store.plan(date, date)) {
            if (named) {
                String eaters = Household.eaters(store, date, dish.meal);
                if (!eaters.isEmpty() && !eaters.equals(me)) continue;
            }
            Recipe r = dish.onPlate().isEmpty() ? null : store.recipe(dish.onPlate());
            Nutrition.Result whole = r == null ? null : Nutrition.of(r);
            if (whole == null || !whole.known()) {
                out.uncounted++;
                continue;
            }
            double servings = named ? Household.servings(store, dish, me, r) : 1;
            Nutrition.Result mine = whole.times(servings / r.servings);
            out.kcal += mine.kcal;
            out.protein += mine.protein;
            out.dishes++;
        }
        return out;
    }
}
