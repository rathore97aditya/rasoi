package app.rasoi.core;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONException;

/**
 * The extra of one meal, eaten as a later one. It is kept as a typed dish ("Rajma (leftovers)")
 * that remembers where it came from. Having no recipeId is the point: nothing is bought, taken off
 * the pantry or soaked for it, also on a phone whose app does not know leftovers yet.
 */
public final class Leftovers {
    private Leftovers() { }

    /** Offered up to this many days after cooking. */
    public static final int DAYS = 2;
    private static final String[] MEALS = {"B", "L", "D"};
    private static final String ORDER = "BLSD";

    /** A later meal the extra could go to. */
    public static final class Slot {
        public final String date, meal;
        /** What is planned there already, or "". */
        public final String planned;

        Slot(String date, String meal, String planned) {
            this.date = date;
            this.meal = meal;
            this.planned = planned;
        }
    }

    /** The meals after this one, from today on; the likeliest first. Empty when it cannot have any. */
    public static List<Slot> slots(Store store, PlanEntry dish, String today) {
        List<Slot> out = new ArrayList<Slot>();
        if (dish.isLeftovers() || dish.title.startsWith("Eating out")
                || !dish.recipeId.isEmpty() && store.recipe(dish.recipeId) == null) return out;
        List<PlanEntry> plan = store.plan(dish.date, Dates.plusDays(dish.date, DAYS));
        for (int day = 0; day <= DAYS; day++) {
            String date = Dates.plusDays(dish.date, day);
            if (date.compareTo(today) < 0) continue;
            for (String meal : MEALS) {
                if (day == 0 && ORDER.indexOf(meal) <= ORDER.indexOf(dish.meal)) continue;
                StringBuilder planned = new StringBuilder();
                boolean there = false;
                for (PlanEntry e : plan) {
                    if (!e.date.equals(date) || !e.meal.equals(meal)) continue;
                    there |= e.leftoverOf.equals(dish.id);
                    planned.append(planned.length() == 0 ? "" : ", ").append(name(store, e));
                }
                if (there) continue;
                Slot slot = new Slot(date, meal, planned.toString());
                // Dinner's extra is lunch the next day more often than breakfast.
                boolean likely = dish.meal.equals("D") && day == 1 && meal.equals("L");
                out.add(likely ? 0 : out.size(), slot);
            }
        }
        return out;
    }

    private static String name(Store store, PlanEntry e) {
        Recipe r = e.recipeId.isEmpty() ? null : store.recipe(e.recipeId);
        return r != null ? r.name : e.recipeId.isEmpty() ? e.title : "(deleted recipe)";
    }

    public static PlanEntry add(Store store, PlanEntry dish, String date, String meal) throws JSONException {
        PlanEntry p = new PlanEntry();
        p.date = date;
        p.meal = meal;
        p.title = name(store, dish) + " (leftovers)";
        p.side = dish.isSide(dish.recipeId.isEmpty() ? null : store.recipe(dish.recipeId));
        p.leftoverOf = dish.id;
        p.leftoverRecipe = dish.recipeId;
        store.savePlan(p);
        return p;
    }

    /** The later meals this dish's extra is planned for. */
    public static List<PlanEntry> of(Store store, PlanEntry dish) {
        List<PlanEntry> out = new ArrayList<PlanEntry>();
        for (PlanEntry e : store.plan(dish.date, Dates.plusDays(dish.date, DAYS))) {
            if (e.leftoverOf.equals(dish.id)) out.add(e);
        }
        return out;
    }

    /** "Leftovers from Thu dinner", or for a dish with extra, "Extra for Fri lunch"; else "". */
    public static String line(Store store, PlanEntry dish) {
        if (dish.isLeftovers()) {
            for (PlanEntry e : store.plan(Dates.plusDays(dish.date, -DAYS), dish.date)) {
                if (e.id.equals(dish.leftoverOf)) return "Leftovers from " + slot(e);
            }
            return "Leftovers";
        }
        StringBuilder out = new StringBuilder();
        for (PlanEntry e : of(store, dish)) out.append(out.length() == 0 ? "Extra for " : ", ").append(slot(e));
        return out.toString();
    }

    private static String slot(PlanEntry e) {
        return Dates.label(e.date, "EEE") + " " + (e.meal.equals("B") ? "breakfast" : e.meal.equals("L") ? "lunch"
                : e.meal.equals("D") ? "dinner" : "snack");
    }

    /**
     * What goes when these dishes are taken off the plan: a dish that was never cooked leaves
     * nothing over. The extra of a cooked dish stays, as does any already eaten.
     */
    public static List<PlanEntry> removedWith(Store store, List<PlanEntry> dishes) {
        List<PlanEntry> out = new ArrayList<PlanEntry>();
        for (PlanEntry dish : dishes) {
            if (Cooking.isCooked(store, dish.id)) continue;
            for (PlanEntry e : of(store, dish)) {
                boolean listed = false;
                for (PlanEntry d : dishes) listed |= d.id.equals(e.id);
                if (!listed && !Cooking.isCooked(store, e.id)) out.add(e);
            }
        }
        return out;
    }
}
