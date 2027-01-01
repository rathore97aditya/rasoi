package app.rasoi.core;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The watch's reading of what the phone sent. The watch app is built from this one file of the
 * phone app, so it must not use anything else from it.
 */
public final class WristView {
    private WristView() { }

    /** Where the phone leaves the summary, and where the watch leaves its taps. */
    public static final String STATE = "/rasoi/state", ACTION = "/rasoi/do", REFRESH = "/rasoi/refresh";

    private static final int[] OVER = {11, 16, 23};

    public static String mealName(String meal) {
        return meal.equals("B") ? "Breakfast" : meal.equals("L") ? "Lunch"
                : meal.equals("D") ? "Dinner" : "Snacks";
    }

    /** That day in the summary, or null when the summary is too old or empty. */
    public static JSONObject day(JSONObject state, String date) {
        JSONArray days = state == null ? null : state.optJSONArray("days");
        if (days == null) return null;
        for (int i = 0; i < days.length(); i++) {
            JSONObject d = days.optJSONObject(i);
            if (d != null && d.optString("date").equals(date)) return d;
        }
        return null;
    }

    /**
     * The meal to open on: the first of today's neither cooked nor past its time, else
     * tomorrow's breakfast. The answer is {date, meal: {meal, dishes, note, nobody}}, or null.
     */
    public static JSONObject next(JSONObject state, String today, String tomorrow, int hour)
            throws JSONException {
        JSONObject day = day(state, today);
        if (day != null) {
            JSONArray meals = day.getJSONArray("meals");
            for (int i = 0; i < OVER.length; i++) {
                JSONObject meal = meals.getJSONObject(i);
                if (hour < OVER[i] && !cooked(meal)) return new JSONObject().put("date", today).put("meal", meal);
            }
        }
        JSONObject after = day(state, tomorrow);
        if (after == null) return null;
        return new JSONObject().put("date", tomorrow).put("meal", after.getJSONArray("meals").getJSONObject(0));
    }

    /** Every main dish ticked, or every side where there is no main one. */
    static boolean cooked(JSONObject meal) throws JSONException {
        int mains = 0, sides = 0, mainsDone = 0, sidesDone = 0;
        JSONArray dishes = meal.getJSONArray("dishes");
        for (int i = 0; i < dishes.length(); i++) {
            JSONObject d = dishes.getJSONObject(i);
            if (!d.has("cooked")) continue;
            if (d.getBoolean("side")) {
                sides++;
                if (d.getBoolean("cooked")) sidesDone++;
            } else {
                mains++;
                if (d.getBoolean("cooked")) mainsDone++;
            }
        }
        return mains > 0 ? mainsDone == mains : sides > 0 && sidesDone == sides;
    }

    /** The dishes on one line and what goes with them on the next. */
    public static String dishes(JSONObject meal) {
        if (meal.optBoolean("nobody")) return "Nobody eating at home";
        JSONArray dishes = meal.optJSONArray("dishes");
        StringBuilder mains = new StringBuilder(), sides = new StringBuilder();
        for (int i = 0; dishes != null && i < dishes.length(); i++) {
            JSONObject d = dishes.optJSONObject(i);
            StringBuilder line = d.optBoolean("side") ? sides : mains;
            if (line.length() > 0) line.append(", ");
            line.append(d.optString("name"));
        }
        if (mains.length() == 0) return sides.length() == 0 ? "Nothing planned yet" : sides.toString();
        return sides.length() == 0 ? mains.toString() : mains + "\nwith " + sides;
    }

    /**
     * Shows taps the phone has not answered yet, by changing the summary the way the phone will.
     */
    public static JSONObject overlay(JSONObject state, List<JSONObject> waiting) throws JSONException {
        JSONObject s = new JSONObject(state.toString());
        for (JSONObject a : waiting) {
            String what = a.optString("do");
            if (what.equals("buy")) {
                move(s, "buy", "got", a.has("extra") ? "extra" : "key",
                        a.has("extra") ? a.optString("extra") : a.optString("key"), a.optString("week"));
            } else if (what.equals("unbuy")) {
                move(s, "got", "buy", "got", a.optString("got"), null);
            } else if (what.equals("cook") || what.equals("uncook")) {
                JSONObject day = day(s, a.optString("date"));
                JSONArray meals = day == null ? null : day.optJSONArray("meals");
                for (int i = 0; meals != null && i < meals.length(); i++) {
                    JSONArray dishes = meals.getJSONObject(i).getJSONArray("dishes");
                    for (int j = 0; j < dishes.length(); j++) {
                        JSONObject d = dishes.getJSONObject(j);
                        if (d.optString("id").equals(a.optString("id"))) d.put("cooked", what.equals("cook"));
                    }
                }
            }
        }
        return s;
    }

    private static void move(JSONObject s, String from, String to, String field, String value, String week)
            throws JSONException {
        if (week != null && !week.equals(s.optString("week"))) return;
        JSONArray in = s.optJSONArray(from);
        if (in == null) return;
        JSONArray left = new JSONArray(), out = s.optJSONArray(to);
        if (out == null) out = new JSONArray();
        JSONObject moved = null;
        for (int i = 0; i < in.length(); i++) {
            JSONObject o = in.getJSONObject(i);
            if (moved == null && o.optString(field).equals(value) && o.has(field)) moved = o;
            else left.put(o);
        }
        if (moved == null) return;
        moved.put("waiting", true);
        if (!moved.has("group")) moved.put("group", "Just unticked");
        out.put(moved);
        s.put(from, left);
        s.put(to, out);
    }
}
