package app.rasoi.core;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * A small note on one meal of one day. It is a record of its own, so that a phone on an older
 * version, which rewrites dishes and meals, carries it through sync without losing it.
 */
public final class Notes {
    public static final int LONGEST = 300;

    private Notes() { }

    private static String id(String date, String meal) {
        return "note:" + date + ":" + meal;
    }

    /** The note on that meal, or "". */
    public static String get(Store store, String date, String meal) {
        JSONObject o = store.data(id(date, meal));
        return o == null ? "" : o.optString("text");
    }

    /** Saves the note; one with nothing in it removes it. */
    public static void set(Store store, String date, String meal, String words) throws JSONException {
        String s = words.trim();
        if (s.length() > LONGEST) s = s.substring(0, LONGEST).trim();
        if (s.equals(get(store, date, meal))) return;
        if (s.isEmpty()) {
            store.delete(id(date, meal));
        } else {
            store.put(id(date, meal), "note",
                    new JSONObject().put("date", date).put("meal", meal).put("text", s), false);
        }
    }
}
