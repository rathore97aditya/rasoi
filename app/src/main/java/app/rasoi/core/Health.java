package app.rasoi.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What was last read from Health Connect. It stays on this phone: it is never part of the synced data
 * or of the phone's backup.
 */
public final class Health {
    /** The newest reading of one thing, such as weight. */
    public static final class Reading {
        public final double value, other;
        public final long at;

        public Reading(double value, double other, long at) {
            this.value = value;
            this.other = other;
            this.at = at;
        }
    }

    /** One exercise session. */
    public static final class Workout {
        public long start;
        public int minutes;
        public String name = "";
        /** 0 where nothing was shared. */
        public double kcal, km, steps, heart, watts;
    }

    /** When it was read, in milliseconds. */
    public long readAt;
    public final Map<String, Reading> latest = new TreeMap<String, Reading>();
    /** yyyy-MM-dd to the day's totals and averages. */
    public final TreeMap<String, Map<String, Double>> days = new TreeMap<String, Map<String, Double>>();
    public final List<Workout> workouts = new ArrayList<Workout>();

    public void day(String date, String key, double value) {
        Map<String, Double> d = days.get(date);
        if (d == null) days.put(date, d = new TreeMap<String, Double>());
        d.put(key, value);
    }

    /** The day's figure, or 0 where nothing was shared. */
    public double on(String date, String key) {
        Map<String, Double> d = days.get(date);
        Double v = d == null ? null : d.get(key);
        return v == null ? 0 : v;
    }

    /** The average over the days before {@code today}, at most {@code back} of them, that have the figure. */
    public double average(String today, String key, int back) {
        double sum = 0;
        int n = 0;
        for (int i = 1; i <= back; i++) {
            double v = on(Dates.plusDays(today, -i), key);
            if (v <= 0) continue;
            sum += v;
            n++;
        }
        return n == 0 ? 0 : sum / n;
    }

    public int daysWith(String today, String key, int back) {
        int n = 0;
        for (int i = 1; i <= back; i++) if (on(Dates.plusDays(today, -i), key) > 0) n++;
        return n;
    }

    public boolean empty() {
        return latest.isEmpty() && days.isEmpty() && workouts.isEmpty();
    }

    public String save() {
        try {
            JSONObject out = new JSONObject().put("readAt", readAt);
            JSONObject l = new JSONObject();
            for (Map.Entry<String, Reading> e : latest.entrySet()) {
                Reading r = e.getValue();
                l.put(e.getKey(), new JSONArray().put(r.value).put(r.other).put(r.at));
            }
            JSONObject d = new JSONObject();
            for (Map.Entry<String, Map<String, Double>> e : days.entrySet()) {
                JSONObject one = new JSONObject();
                for (Map.Entry<String, Double> v : e.getValue().entrySet()) one.put(v.getKey(), v.getValue().doubleValue());
                d.put(e.getKey(), one);
            }
            JSONArray w = new JSONArray();
            for (Workout x : workouts) {
                w.put(new JSONObject().put("start", x.start).put("minutes", x.minutes).put("name", x.name)
                        .put("kcal", x.kcal).put("km", x.km).put("steps", x.steps).put("heart", x.heart)
                        .put("watts", x.watts));
            }
            return out.put("latest", l).put("days", d).put("workouts", w).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Never fails: something unreadable is the same as nothing read. */
    public static Health load(String text) {
        Health h = new Health();
        if (text == null || text.isEmpty()) return h;
        try {
            JSONObject in = new JSONObject(text);
            h.readAt = in.optLong("readAt");
            JSONObject l = in.getJSONObject("latest");
            for (java.util.Iterator<String> k = l.keys(); k.hasNext();) {
                String key = k.next();
                JSONArray a = l.getJSONArray(key);
                h.latest.put(key, new Reading(a.getDouble(0), a.getDouble(1), a.getLong(2)));
            }
            JSONObject d = in.getJSONObject("days");
            for (java.util.Iterator<String> k = d.keys(); k.hasNext();) {
                String date = k.next();
                JSONObject one = d.getJSONObject(date);
                for (java.util.Iterator<String> v = one.keys(); v.hasNext();) {
                    String key = v.next();
                    h.day(date, key, one.getDouble(key));
                }
            }
            JSONArray w = in.getJSONArray("workouts");
            for (int i = 0; i < w.length(); i++) {
                JSONObject o = w.getJSONObject(i);
                Workout x = new Workout();
                x.start = o.optLong("start");
                x.minutes = o.optInt("minutes");
                x.name = o.optString("name");
                x.kcal = o.optDouble("kcal", 0);
                x.km = o.optDouble("km", 0);
                x.steps = o.optDouble("steps", 0);
                x.heart = o.optDouble("heart", 0);
                x.watts = o.optDouble("watts", 0);
                h.workouts.add(x);
            }
        } catch (JSONException e) {
            return new Health();
        }
        return h;
    }
}
