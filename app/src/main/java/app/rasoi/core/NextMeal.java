package app.rasoi.core;

import java.util.List;

/**
 * The meal the Week view opens on: the first of today's that is neither cooked nor past its usual
 * time, and after the last one, tomorrow's breakfast.
 */
public final class NextMeal {
    private static final String[] MEALS = {"B", "L", "D"};
    /** The hour from which breakfast, lunch and dinner count as over. */
    private static final int[] OVER = {11, 16, 23};

    public final String date, meal;

    private NextMeal(String date, String meal) {
        this.date = date;
        this.meal = meal;
    }

    public static NextMeal of(Store store, String today, int hour) {
        List<PlanEntry> plan = store.plan(today, today);
        for (int i = 0; i < MEALS.length; i++) {
            if (hour < OVER[i] && !cooked(store, plan, MEALS[i])) return new NextMeal(today, MEALS[i]);
        }
        return new NextMeal(Dates.plusDays(today, 1), "B");
    }

    /**
     * Ticked off: every main dish of the meal, or every side where there is no main one; leftovers
     * are ticked once eaten. A typed dish cannot be ticked, so a meal of only
     * those ends with its hour.
     */
    public static boolean cooked(Store store, List<PlanEntry> day, String meal) {
        int mains = 0, sides = 0, mainsDone = 0, sidesDone = 0;
        for (PlanEntry e : day) {
            Recipe recipe = e.recipeId.isEmpty() ? null : store.recipe(e.recipeId);
            if (!e.meal.equals(meal) || recipe == null && !e.isLeftovers()) continue;
            boolean done = Cooking.isCooked(store, e.id);
            if (e.isSide(recipe)) {
                sides++;
                if (done) sidesDone++;
            } else {
                mains++;
                if (done) mainsDone++;
            }
        }
        return mains > 0 ? mainsDone == mains : sides > 0 && sidesDone == sides;
    }
}
