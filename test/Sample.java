import app.rasoi.core.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Writes made-up data for the screenshot run: the starting recipes and a few planned meals. */
public class Sample {
    public static void main(String[] args) throws Exception {
        Store store = new Store();
        Seed.apply(store);
        MoreRecipes.add(store);
        Recipe aglio = store.recipe("seed-x-aglio-olio");
        aglio.video = "https://youtu.be/dQw4w9WgXcQ";
        aglio.reel = "https://www.instagram.com/reel/Cabc123/";
        aglio.pin = "https://www.pinterest.com/pin/123456789012345/";
        store.saveRecipe(aglio);
        store.savePantry(null, IngredientParser.parse("500 g spaghetti"));
        store.savePantry(null, IngredientParser.parse("garlic"));
        Recipe bare = new Recipe();
        bare.name = "Aam panna";
        bare.ingredients = IngredientParser.parseAll("2 raw mango\n3 tbsp sugar");
        store.saveRecipe(bare);
        String today = Dates.today();
        plan(store, today, "B", "seed-poha");
        PlanEntry lunch = plan(store, today, "L", "seed-dal");
        plan(store, today, "L", "seed-rice");
        Cooking.cook(store, lunch);
        plan(store, today, "L", "seed-side-curd");
        plan(store, today, "D", "seed-roti");
        plan(store, today, "D", "seed-bhurji");
        String monday = Dates.weekStart(today);
        String[] ids = {"seed-idli", "seed-rajma", "seed-gobi", "seed-upma", "seed-chole", "seed-khichdi",
                "seed-paratha", "seed-curdrice", "seed-bhurji"};
        int next = 0;
        for (int day = 0; day < 7; day++) {
            String date = Dates.plusDays(monday, day);
            if (date.equals(today)) continue;
            for (String meal : new String[] {"B", "L", "D"}) {
                if (next % 4 != 3) plan(store, date, meal, ids[next % ids.length]);
                next++;
            }
        }
        Shopping.addToPantry(store, IngredientParser.parseAll("2 kg atta\n1 kg onion\n500 g paneer"));
        store.saveExtra(null, IngredientParser.parse("2 l milk"), false);
        // Made-up names, one smaller portion, and a dinner only one of them eats at home.
        Household.setNames(store, "Asha", "Ravi");
        Household.setAmount(store, "person:2", store.recipe("seed-dal"), 1.5);
        Household.setAmount(store, "person:2", store.recipe("seed-roti"), 2);
        Household.setEaters(store, today, "D", "person:1");
        Household.setHunger(store, today, "D", "person:1", Household.HUNGRY);
        Files.write(Paths.get(args[0]), store.save().getBytes(StandardCharsets.UTF_8));
    }

    private static PlanEntry plan(Store store, String date, String meal, String recipe) throws Exception {
        PlanEntry p = new PlanEntry();
        p.date = date;
        p.meal = meal;
        p.recipeId = recipe;
        store.savePlan(p);
        return p;
    }
}
