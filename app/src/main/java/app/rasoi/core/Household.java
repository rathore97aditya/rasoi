package app.rasoi.core;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The two people who eat from this kitchen: their names, how big a portion each takes of a dish, and
 * who is at home for a meal. The plan stays one plan; only the amounts follow the people. Until both
 * names are filled in, a dish is cooked for its number of servings, as before.
 */
public final class Household {
    private Household() { }

    /** Fixed ids, so the two phones describe the same two people. */
    private static final String[] IDS = {"person:1", "person:2"};

    /** In servings of the recipe. */
    public static final double[] SIZES = {0.5, 0.75, 1, 1.25, 1.5, 2};
    public static final String[] SIZE_NAMES = {"half", "small", "regular", "hearty", "large", "double"};

    /** {@link #eaters} when nobody eats this meal at home. */
    public static final String NOBODY = "none";

    public static final class Person {
        public final String id;
        public final String name;

        Person(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    /** Both people, or nobody while the names are not both filled in. */
    public static List<Person> people(Store store) {
        List<Person> out = new ArrayList<Person>();
        for (String id : IDS) {
            JSONObject o = store.data(id);
            String name = o == null ? "" : o.optString("name").trim();
            if (name.isEmpty()) return new ArrayList<Person>();
            out.add(new Person(id, name));
        }
        return out;
    }

    public static void setNames(Store store, String first, String second) throws JSONException {
        String[] names = {first.trim(), second.trim()};
        for (int i = 0; i < IDS.length; i++) {
            store.put(IDS[i], "person", new JSONObject().put("name", names[i]), false);
        }
    }

    public static double portion(Store store, String person, String recipeId) {
        JSONObject o = store.data("portion:" + person + ":" + recipeId);
        double size = o == null ? 1 : o.optDouble("qty", 1);
        return size > 0 ? size : 1;
    }

    /** Remembered for the dish, so it holds every time the dish is planned. */
    public static void setPortion(Store store, String person, String recipeId, double size) throws JSONException {
        store.put("portion:" + person + ":" + recipeId, "portion", new JSONObject().put("qty", size), false);
    }

    public static String sizeName(double size) {
        for (int i = 0; i < SIZES.length; i++) if (Math.abs(SIZES[i] - size) < 1e-6) return SIZE_NAMES[i];
        return Units.number(size);
    }

    private static String mealId(String date, String meal) {
        return "meal:" + date + ":" + meal;
    }

    /** "" for both, {@link #NOBODY}, or the id of the only one eating at home. */
    public static String eaters(Store store, String date, String meal) {
        JSONObject o = store.data(mealId(date, meal));
        return o == null ? "" : o.optString("eaters");
    }

    public static void setEaters(Store store, String date, String meal, String eaters) throws JSONException {
        store.put(mealId(date, meal), "meal", new JSONObject().put("eaters", eaters), false);
    }

    /** How much of the recipe this planned dish takes: 1 is the recipe as written. */
    public static double factor(Store store, PlanEntry dish, Recipe recipe) {
        List<Person> people = people(store);
        double asPlanned = (double) dish.servings / recipe.servings;
        if (people.isEmpty()) return asPlanned;
        String eaters = eaters(store, dish.date, dish.meal);
        if (eaters.equals(NOBODY)) return 0;
        // A number of servings chosen by hand (guests, or cooking extra) wins over the portions.
        if (dish.servings != 2) return asPlanned;
        double servings = 0;
        for (Person p : people) {
            if (eaters.isEmpty() || eaters.equals(p.id)) servings += portion(store, p.id, recipe.id);
        }
        return servings / recipe.servings;
    }
}
