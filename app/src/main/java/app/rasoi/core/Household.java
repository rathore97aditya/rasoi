package app.rasoi.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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

    /** How a dish is served: rotis are counted, dal is a katori, the rest is less, same or more. */
    public static final int COUNT = 0, KATORI = 1, ROUGH = 2;

    /** The choices for {@link #ROUGH}, in servings of the recipe. */
    public static final double[] ROUGH_AMOUNTS = {0.75, 1, 1.5};
    public static final String[] ROUGH_NAMES = {"less", "same", "more"};

    /** How hungry someone is at one meal. Usual needs no tap. */
    public static final int LIGHT = -1, USUAL = 0, HUNGRY = 1;

    /** What a light or very hungry plate is, next to the usual one. */
    public static final double LIGHT_TIMES = 0.75, HUNGRY_TIMES = 1.25;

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

    public static int unit(Recipe r) {
        String n = r.name.toLowerCase(Locale.US);
        if (n.matches(".*\\b(roti|chapati|chapathi|phulka|paratha|parantha|thepla)s?\\b.*")) return COUNT;
        if (n.matches(".*\\b(sandwich|toast|wrap|roll|tikka|pizza|pasta|salad|chilla|cheela|dosa|idli|poha|upma|oats)\\b.*")) {
            return ROUGH;
        }
        return n.matches(".*\\b(dal|daal|sambar|rajma|chole|chana|kadhi|sabzi|sabji|curry|gobi|bhindi|paneer|bhurji|"
                + "khichdi|rice|pulao|biryani|bharta|aloo|matar|korma|kofta|saag|palak|yakhni|keema|chawal)\\b.*") ? KATORI : ROUGH;
    }

    /**
     * How many make one serving of the recipe: 3 rotis or 2 parathas, or 2 katoris. With these the
     * starting dal is a quarter cup a katori, and a roti a quarter cup of atta.
     */
    public static double perServing(Recipe r) {
        int unit = unit(r);
        if (unit == KATORI) return 2;
        if (unit == ROUGH) return 1;
        return r.name.toLowerCase(Locale.US).matches(".*(paratha|parantha).*") ? 2 : 3;
    }

    /** What a person takes of a dish, in its own unit: rotis, katoris, or one of the rough amounts. */
    public static double amount(Store store, String person, Recipe recipe) {
        JSONObject o = store.data("portion:" + person + ":" + recipe.id);
        double servings = o == null ? 1 : o.optDouble("qty", 1);
        if (!(servings >= 0)) servings = 1;
        double raw = servings * perServing(recipe);
        int unit = unit(recipe);
        if (unit == COUNT) return Math.round(raw + 1e-6);
        if (unit == KATORI) return Math.round(raw * 2 + 1e-6) / 2.0;
        double nearest = ROUGH_AMOUNTS[0];
        for (double a : ROUGH_AMOUNTS) if (Math.abs(a - raw) < Math.abs(nearest - raw) - 1e-9) nearest = a;
        return nearest;
    }

    /** Remembered for the dish, so it holds every time the dish is planned. Stored in servings. */
    public static void setAmount(Store store, String person, Recipe recipe, double amount) throws JSONException {
        store.put("portion:" + person + ":" + recipe.id, "portion",
                new JSONObject().put("qty", amount / perServing(recipe)), false);
    }

    /** "3", "1½", or "less", "same", "more". */
    public static String say(double amount, Recipe recipe) {
        if (unit(recipe) == ROUGH) {
            for (int i = 0; i < ROUGH_AMOUNTS.length; i++) {
                if (Math.abs(ROUGH_AMOUNTS[i] - amount) < 1e-6) return ROUGH_NAMES[i];
            }
        }
        if (Math.abs(amount - Math.floor(amount) - 0.5) < 1e-6) {
            return (amount < 1 ? "" : String.valueOf((long) Math.floor(amount))) + "½";
        }
        return Units.number(amount);
    }

    /** "rotis", "parathas", "katori" or "", to follow {@link #say}. */
    public static String unitWord(double amount, Recipe recipe) {
        int unit = unit(recipe);
        if (unit == ROUGH) return "";
        boolean one = amount > 0 && amount <= 1;
        if (unit == KATORI) return one ? "katori" : "katoris";
        String piece = recipe.name.toLowerCase(Locale.US).matches(".*(paratha|parantha).*") ? "paratha" : "roti";
        return one ? piece : piece + "s";
    }

    /** The main ingredient for that many, such as "0.25 cup toor dal", or "" without amounts. */
    public static String cooks(double amount, Recipe recipe) {
        for (Ingredient i : recipe.ingredients) {
            if (i.qty <= 0) continue;
            double qty = i.qty / recipe.servings * amount / perServing(recipe);
            return qty <= 0 ? "" : IngredientParser.format(new Ingredient(i.name, qty, i.unit));
        }
        return "";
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

    public static int hunger(Store store, String date, String meal, String person) {
        JSONObject o = store.data("hunger:" + date + ":" + meal + ":" + person);
        return o == null ? USUAL : o.optInt("level", USUAL);
    }

    /** Scales the whole plate, so amounts changed by hand for this meal are dropped. */
    public static void setHunger(Store store, String date, String meal, String person, int level)
            throws JSONException {
        if (level == hunger(store, date, meal, person)) return;
        for (PlanEntry dish : store.plan(date, date)) {
            if (dish.meal.equals(meal)) store.delete("exact:" + dish.id + ":" + person);
        }
        store.put("hunger:" + date + ":" + meal + ":" + person, "hunger",
                new JSONObject().put("level", level), false);
    }

    private static JSONObject exact(Store store, PlanEntry dish, String person) {
        return store.data("exact:" + dish.id + ":" + person);
    }

    /** One person's share of a planned dish, in servings of the recipe. */
    public static double servings(Store store, PlanEntry dish, String person, Recipe recipe) {
        JSONObject by = exact(store, dish, person);
        if (by != null) return Math.max(0, by.optDouble("qty", 1));
        double usual = amount(store, person, recipe);
        int level = hunger(store, dish.date, dish.meal, person);
        if (level == USUAL) return usual / perServing(recipe);
        double times = level == LIGHT ? LIGHT_TIMES : HUNGRY_TIMES;
        double scaled = usual * times;
        int unit = unit(recipe);
        if (unit != ROUGH) {
            // Whole rotis and half katoris, rounded away from the usual so a half still counts.
            double step = unit == COUNT ? 1 : 0.5;
            scaled = level == LIGHT ? Math.ceil(scaled / step - 0.5 - 1e-9) * step
                    : Math.floor(scaled / step + 0.5 + 1e-9) * step;
        }
        return scaled / perServing(recipe);
    }

    /**
     * What to show for one person at this meal, in the dish's own unit. A rough dish shows the
     * choice made, which hunger then scales.
     */
    public static double plate(Store store, PlanEntry dish, String person, Recipe recipe) {
        if (unit(recipe) == ROUGH && exact(store, dish, person) == null) return amount(store, person, recipe);
        return servings(store, dish, person, recipe) * perServing(recipe);
    }

    /**
     * A change made by hand. On a usual day it becomes the usual for the dish; for someone light or
     * very hungry it is for this meal only.
     */
    public static void setPlate(Store store, PlanEntry dish, String person, Recipe recipe, double amount)
            throws JSONException {
        if (hunger(store, dish.date, dish.meal, person) == USUAL && exact(store, dish, person) == null) {
            setAmount(store, person, recipe, amount);
        } else {
            store.put("exact:" + dish.id + ":" + person, "exact",
                    new JSONObject().put("qty", amount / perServing(recipe)), false);
        }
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
            if (eaters.isEmpty() || eaters.equals(p.id)) {
                servings += servings(store, dish, p.id, recipe);
            }
        }
        return servings / recipe.servings;
    }
}
