package app.rasoi.core;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Salt, oil and spices: taken to be in the kitchen, and left off the list until marked low.
 * The mark is a record like any other, so both phones see it.
 */
public final class Staples {
    private Staples() { }

    public static boolean basic(String name) {
        return GroceryPlanner.category(name).equals(GroceryPlanner.CATEGORIES[3]);
    }

    private static String id(String name) {
        return "low:" + GroceryPlanner.normalise(name);
    }

    public static boolean low(Store store, String name) {
        return store.data(id(name)) != null;
    }

    public static void set(Store store, String name, boolean low) throws JSONException {
        if (low) {
            store.put(id(name), "low", new JSONObject().put("name", name.trim()), false);
        } else if (store.data(id(name)) != null) {
            store.delete(id(name));
        }
    }

    /** Everything marked low. */
    static List<String> marked(Store store) {
        List<String> out = new ArrayList<String>();
        for (Rec r : store.live("low")) out.add(r.data.optString("name"));
        return out;
    }
}
