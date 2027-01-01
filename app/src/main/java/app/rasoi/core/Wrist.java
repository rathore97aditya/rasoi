package app.rasoi.core;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What the watch is told, and what it may ask for. The phone does all the thinking: the watch
 * gets a small, ready-made summary and sends back single taps, which are applied here.
 */
public final class Wrist {
    private Wrist() { }

    /** Days of meals sent, so the watch stays right for a while without the phone. */
    private static final int DAYS = 7;
    private static final String[] MEALS = {"B", "L", "D", "S"};

    public static JSONObject snapshot(Store store, String today, int hour) throws JSONException {
        JSONArray days = new JSONArray();
        for (int i = 0; i < DAYS; i++) {
            String date = Dates.plusDays(today, i);
            List<PlanEntry> plan = store.plan(date, date);
            JSONArray meals = new JSONArray();
            for (String meal : MEALS) {
                JSONArray dishes = new JSONArray();
                for (PlanEntry e : plan) {
                    if (!e.meal.equals(meal)) continue;
                    Recipe recipe = e.recipeId.isEmpty() ? null : store.recipe(e.recipeId);
                    if (recipe == null && !e.recipeId.isEmpty()) continue;
                    JSONObject dish = new JSONObject().put("id", e.id)
                            .put("name", recipe != null ? recipe.name : e.title)
                            .put("side", e.isSide(recipe));
                    if (recipe != null || e.isLeftovers()) dish.put("cooked", Cooking.isCooked(store, e.id));
                    // Mains first, then what goes with them.
                    dishes.put(dish);
                }
                JSONObject m = new JSONObject().put("meal", meal).put("dishes", mainsFirst(dishes));
                JSONObject note = store.data("note:" + date + ":" + meal);
                if (note != null && !note.optString("text").isEmpty()) m.put("note", note.optString("text"));
                if (!meal.equals("S") && Household.eaters(store, date, meal).equals(Household.NOBODY)) {
                    m.put("nobody", true);
                }
                meals.put(m);
            }
            JSONObject day = new JSONObject().put("date", date).put("meals", meals);
            List<Soak.Need> soak = Soak.on(store, date);
            if (!soak.isEmpty()) day.put("soak", Soak.list(soak));
            days.put(day);
        }

        // The shopping list of the week the next meal is in, as the phone opens it.
        String week = Dates.weekStart(NextMeal.of(store, today, hour).date);
        JSONArray buy = new JSONArray();
        List<GroceryPlanner.Line> lines = GroceryPlanner.build(store, week);
        for (String category : GroceryPlanner.CATEGORIES) {
            for (GroceryPlanner.Line l : lines) {
                if (l.ticked || !l.category.equals(category)) continue;
                buy.put(new JSONObject().put("key", l.key).put("name", l.name).put("amount", l.amount())
                        .put("group", category));
            }
            for (Item x : store.extras()) {
                if (x.done || !GroceryPlanner.category(x.ingredient.name).equals(category)) continue;
                Ingredient i = x.ingredient;
                buy.put(new JSONObject().put("extra", x.id).put("name", i.name)
                        .put("amount", Units.format(Units.toBase(i.qty, i.unit), Units.base(i.unit)))
                        .put("group", category));
            }
        }
        JSONArray got = new JSONArray();
        for (Basket.Got g : Basket.ticked(store, Dates.weekStart(today))) {
            if (got.length() == 30) break;
            got.put(new JSONObject().put("got", g.id).put("name", g.name).put("amount", g.amount));
        }
        return new JSONObject().put("days", days).put("week", week).put("buy", buy).put("got", got);
    }

    private static JSONArray mainsFirst(JSONArray dishes) throws JSONException {
        JSONArray out = new JSONArray();
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i < dishes.length(); i++) {
                JSONObject d = dishes.getJSONObject(i);
                if (d.getBoolean("side") == (side == 1)) out.put(d);
            }
        }
        return out;
    }

    /**
     * One tap from the watch. Applying the same one twice changes nothing the second time,
     * because the watch may send it again. True if the data changed.
     */
    public static boolean apply(Store store, JSONObject action) throws JSONException {
        String what = action.optString("do");
        if (what.equals("buy")) {
            String week = action.optString("week");
            if (action.has("extra")) {
                for (Item x : store.extras()) {
                    if (x.id.equals(action.optString("extra")) && !x.done) {
                        Basket.tickExtra(store, x);
                        return true;
                    }
                }
                return false;
            }
            for (GroceryPlanner.Line l : GroceryPlanner.build(store, week)) {
                if (l.key.equals(action.optString("key")) && !l.ticked) {
                    Basket.tick(store, week, l);
                    return true;
                }
            }
            return false;
        }
        if (what.equals("unbuy")) {
            String monday = Dates.weekStart(Dates.today());
            for (Basket.Got g : Basket.ticked(store, monday)) {
                if (g.id.equals(action.optString("got"))) {
                    Basket.untick(store, g);
                    return true;
                }
            }
            return false;
        }
        if (what.equals("cook") || what.equals("uncook")) {
            String date = action.optString("date"), id = action.optString("id");
            for (PlanEntry e : store.plan(date, date)) {
                if (!e.id.equals(id)) continue;
                boolean cooked = Cooking.isCooked(store, id);
                if (what.equals("cook") && !cooked) {
                    Cooking.cook(store, e);
                    return Cooking.isCooked(store, id);
                }
                if (what.equals("uncook") && cooked) {
                    Cooking.undo(store, id);
                    return true;
                }
            }
            return false;
        }
        return false;
    }
}
