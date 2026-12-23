package app.rasoi.core;

import java.util.List;

/** What the Home screen widget says: the next meal, and anything to soak tonight. */
public final class Glance {
    /** "Lunch today" */
    public final String when;
    /** The mains on one line, sides on the next. */
    public final String dishes;
    /** "Tonight: soak rajma", or "". */
    public final String soak;

    private Glance(String when, String dishes, String soak) {
        this.when = when;
        this.dishes = dishes;
        this.soak = soak;
    }

    public static Glance of(Store store, String today, int hour) {
        NextMeal next = NextMeal.of(store, today, hour);
        String meal = next.meal.equals("B") ? "Breakfast" : next.meal.equals("L") ? "Lunch" : "Dinner";
        StringBuilder mains = new StringBuilder(), sides = new StringBuilder();
        for (PlanEntry e : store.plan(next.date, next.date)) {
            if (!e.meal.equals(next.meal)) continue;
            Recipe recipe = e.recipeId.isEmpty() ? null : store.recipe(e.recipeId);
            if (recipe == null && !e.recipeId.isEmpty()) continue;
            StringBuilder line = e.isSide(recipe) ? sides : mains;
            if (line.length() > 0) line.append(", ");
            line.append(recipe != null ? recipe.name : e.title);
        }
        String dishes = mains.length() == 0 ? sides.toString()
                : sides.length() == 0 ? mains.toString() : mains + "\nwith " + sides;
        if (Household.eaters(store, next.date, next.meal).equals(Household.NOBODY)) dishes = "Nobody eating at home";
        else if (dishes.isEmpty()) dishes = "Nothing planned yet";
        List<Soak.Need> needs = Soak.on(store, today);
        return new Glance(meal + (next.date.equals(today) ? " today" : " tomorrow"), dishes,
                needs.isEmpty() ? "" : "Tonight: soak " + Soak.list(needs));
    }
}
