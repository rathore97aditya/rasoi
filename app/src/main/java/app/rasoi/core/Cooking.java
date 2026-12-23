package app.rasoi.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * "Cooked it", kept as a ledger. Cooking a meal does not overwrite pantry amounts; it adds one
 * record listing what the meal used. Stock = the amount you last typed, minus those entries.
 * So two phones can cook different meals offline and both count, and undo just removes the entry.
 */
public final class Cooking {
    private Cooking() { }

    public static final class Result {
        /** Lines such as "200 g rice". */
        public final List<String> taken = new ArrayList<String>();
        /** In the recipe but with no (or not enough) stock recorded. */
        public final List<String> notInStock = new ArrayList<String>();
        /** In stock, but in a unit we cannot convert. */
        public final List<String> checkByHand = new ArrayList<String>();
    }

    private static String id(String planId) {
        return "cooked:" + planId;
    }

    public static boolean isCooked(Store store, String planId) {
        return store.data(id(planId)) != null;
    }

    public static void undo(Store store, String planId) {
        store.delete(id(planId));
    }

    public static Result cook(Store store, PlanEntry meal) throws JSONException {
        Result result = new Result();
        if (isCooked(store, meal.id)) return result;
        if (meal.isLeftovers()) {
            // Eaten, but its ingredients went into the meal it comes from.
            store.put(id(meal.id), "cooked", new JSONObject().put("date", meal.date).put("name", meal.title)
                    .put("uses", new JSONArray()).put("short", new JSONArray()), false);
            return result;
        }
        Recipe recipe = store.recipe(meal.recipeId);
        if (recipe == null) return result;
        double factor = Household.factor(store, meal, recipe);
        if (factor <= 0) return result;

        List<Item> pantry = store.pantry();
        Map<String, Double> left = new LinkedHashMap<String, Double>(); // item id -> base units left
        for (Item i : pantry) left.put(i.id, Units.toBase(i.ingredient.qty, i.ingredient.unit));

        JSONArray uses = new JSONArray();
        JSONArray shortfall = new JSONArray();
        for (Ingredient ing : recipe.ingredients) {
            if (ing.qty <= 0) continue;
            String name = GroceryPlanner.normalise(ing.name);
            String unit = Units.base(ing.unit);
            double wanted = Units.toBase(ing.qty, ing.unit) * factor;
            double still = wanted;
            boolean staple = false;
            String unconvertible = null;
            for (Item item : pantry) {
                if (!GroceryPlanner.normalise(item.ingredient.name).equals(name)) continue;
                if (item.staple) {
                    staple = true;
                    break;
                }
                if (still <= 1e-6 || left.get(item.id) <= 1e-6) continue;
                String stockUnit = Units.base(item.ingredient.unit);
                // How many of the stock's unit make one of the recipe's unit.
                double rate = 1;
                if (!stockUnit.equals(unit)) {
                    double from = Estimates.grams(name, unit);
                    double to = Estimates.grams(name, stockUnit);
                    if (from == 0 || to == 0) {
                        unconvertible = item.ingredient.name;
                        continue;
                    }
                    rate = from / to;
                }
                double use = Math.min(left.get(item.id), still * rate);
                left.put(item.id, left.get(item.id) - use);
                still -= use / rate;
                uses.put(new JSONObject().put("item", item.id).put("stamp", item.stamp).put("qty", use));
                result.taken.add((stockUnit.equals(unit) ? "" : "about ")
                        + amount(use, stockUnit) + " " + item.ingredient.name);
            }
            if (staple || still <= 1e-6) continue;
            shortfall.put(new JSONObject().put("key", name + "|" + unit).put("qty", still));
            if (unconvertible != null && still >= wanted - 1e-6) result.checkByHand.add(unconvertible);
            else result.notInStock.add(amount(still, unit) + " " + ing.name);
        }
        store.put(id(meal.id), "cooked", new JSONObject().put("date", meal.date).put("name", recipe.name)
                .put("uses", uses).put("short", shortfall), false);
        return result;
    }

    /** Stock keeps its real value; unlike a shopping amount it is not rounded up. */
    private static String amount(double qty, String baseUnit) {
        if (baseUnit.equals("g") && qty >= 1000) return Units.number(qty / 1000) + " kg";
        if (baseUnit.equals("ml") && qty >= 1000) return Units.number(qty / 1000) + " L";
        return Units.number(qty) + (baseUnit.isEmpty() ? "" : " " + baseUnit);
    }

    /**
     * How much each pantry item has given to cooked meals since you last typed its amount, less
     * what was bought since then (those entries are negative).
     */
    static Map<String, Double> used(Store store) {
        Map<String, Double> out = new LinkedHashMap<String, Double>();
        List<Rec> ledger = new ArrayList<Rec>(store.live("cooked"));
        ledger.addAll(store.live("bought"));
        for (Rec r : ledger) {
            JSONArray uses = r.data.optJSONArray("uses");
            for (int i = 0; uses != null && i < uses.length(); i++) {
                JSONObject u = uses.optJSONObject(i);
                if (u == null) continue;
                add(out, u.optString("item") + "@" + u.optLong("stamp"), u.optDouble("qty", 0));
            }
        }
        return out;
    }

    /**
     * What this week's cooked meals used that did not come out of the pantry, so it came out of
     * the shopping. Keyed like a grocery line.
     */
    static Map<String, Double> shortfall(Store store, String monday) {
        Map<String, Double> out = new LinkedHashMap<String, Double>();
        String sunday = Dates.plusDays(monday, 6);
        for (Rec r : store.live("cooked")) {
            String date = r.data.optString("date");
            if (date.compareTo(monday) < 0 || date.compareTo(sunday) > 0) continue;
            JSONArray list = r.data.optJSONArray("short");
            for (int i = 0; list != null && i < list.length(); i++) {
                JSONObject s = list.optJSONObject(i);
                if (s != null) add(out, s.optString("key"), s.optDouble("qty", 0));
            }
        }
        return out;
    }

    private static void add(Map<String, Double> map, String key, double qty) {
        Double before = map.get(key);
        map.put(key, (before == null ? 0 : before) + qty);
    }
}
