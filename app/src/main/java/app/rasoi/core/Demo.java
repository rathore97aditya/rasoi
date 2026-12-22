package app.rasoi.core;

import org.json.JSONException;

/** A made-up kitchen for the tour. It lives only in memory and is never saved or synced. */
public final class Demo {
    private Demo() { }

    public static final String FIRST = "person:1", SECOND = "person:2";

    public static Store sample(String today) throws JSONException {
        Store store = new Store();
        Seed.apply(store);
        Household.setNames(store, "Asha", "Ravi");

        Recipe dal = store.recipe("seed-dal");
        dal.video = Videos.link("https://youtu.be/AAAAAAAAAAA");
        dal.reel = Videos.reel("https://www.instagram.com/reel/SAMPLE/");
        store.saveRecipe(dal);

        plan(store, today, "B", "seed-poha");
        PlanEntry lunch = plan(store, today, "L", "seed-dal");
        plan(store, today, "L", "seed-rice");
        plan(store, today, "L", "seed-side-curd");
        plan(store, today, "D", "seed-bhurji");
        plan(store, today, "D", "seed-roti");
        String monday = Dates.weekStart(today);
        String[] dishes = {"seed-idli", "seed-rajma", "seed-gobi", "seed-upma", "seed-chole", "seed-khichdi",
                "seed-paratha", "seed-curdrice", "seed-chilla"};
        int next = 0;
        for (int day = 0; day < 7; day++) {
            String date = Dates.plusDays(monday, day);
            if (date.equals(today)) continue;
            for (String meal : new String[] {"B", "L", "D"}) plan(store, date, meal, dishes[next++ % dishes.length]);
        }

        Household.setHunger(store, today, "D", FIRST, Household.HUNGRY);
        Shopping.addToPantry(store, IngredientParser.parseAll("2 kg atta\n1 kg onion\n500 g paneer\n6 tomato"));
        Cooking.cook(store, lunch);
        store.saveExtra("demo-milk", IngredientParser.parse("2 l milk"), false);
        for (GroceryPlanner.Line line : GroceryPlanner.build(store, monday)) {
            if (line.name.equals("potato") || line.name.equals("capsicum")) Basket.tick(store, monday, line);
        }
        return store;
    }

    private static PlanEntry plan(Store store, String date, String meal, String recipe) throws JSONException {
        PlanEntry p = new PlanEntry();
        p.date = date;
        p.meal = meal;
        p.recipeId = recipe;
        store.savePlan(p);
        return p;
    }
}
