import app.rasoi.core.*;
import java.util.List;

/** Plain-Java tests for the logic; no Android needed. */
public class CoreTest {
    static int checks;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    static GroceryPlanner.Line line(Store s, String week, String key) {
        for (GroceryPlanner.Line l : GroceryPlanner.build(s, week)) if (l.key.equals(key)) return l;
        return null;
    }

    static void plan(Store s, String date, String meal, String recipe, int servings) throws Exception {
        PlanEntry p = new PlanEntry();
        p.date = date; p.meal = meal; p.recipeId = recipe; p.servings = servings;
        s.savePlan(p);
    }

    static PlanEntry meal(Store s, String date, String recipe, int servings) throws Exception {
        plan(s, date, "L", recipe, servings);
        for (PlanEntry p : s.plan(date, date)) if (p.recipeId.equals(recipe)) return p;
        throw new AssertionError("no meal");
    }

    static Item stock(Store s, String name) {
        for (Item i : s.pantry()) if (i.ingredient.name.equals(name)) return i;
        return null;
    }

    static String recipeOf(Store s, String ingredients) throws Exception {
        Recipe r = new Recipe();
        r.name = "R" + ingredients.hashCode();
        r.ingredients = IngredientParser.parseAll(ingredients);
        s.saveRecipe(r);
        return r.id;
    }

    static void cooking() throws Exception {
        String week = "2026-12-21";
        Store s = new Store();
        Seed.apply(s);
        s.savePantry("rice", IngredientParser.parse("2 kg rice"));
        s.savePantry("onion", IngredientParser.parse("6 onion"));
        s.savePantry("milk", IngredientParser.parse("1 packet milk"));
        String r = recipeOf(s, "1 cup rice\n2 onion\n100 ml milk\n2 tomato\n1 tsp mustard seeds\nsalt\ncoriander");
        PlanEntry a = meal(s, week, r, 2);
        check(line(s, week, "tomato|").need == 2, "before cooking");
        Cooking.Result res = Cooking.cook(s, a);
        check(res.taken.contains("about 200 g rice") && res.taken.contains("2 onion"), "taken " + res.taken);
        check(res.notInStock.equals(java.util.Arrays.asList("2 tomato")), "short " + res.notInStock);
        check(res.checkByHand.equals(java.util.Arrays.asList("milk")), "units " + res.checkByHand);
        check(stock(s, "rice").ingredient.qty == 1.8 && stock(s, "rice").ingredient.unit.equals("kg"), "rice left");
        check(stock(s, "onion").ingredient.qty == 4, "onion left");
        check(stock(s, "salt").staple && !stock(s, "salt").usedUp(), "staple untouched");
        check(Cooking.isCooked(s, a.id), "flag");
        check(line(s, week, "tomato|") == null && line(s, week, "onion|") == null, "cooked meal leaves the list");
        check(Cooking.cook(s, a).taken.isEmpty() && stock(s, "onion").ingredient.qty == 4, "tap twice");
        Cooking.undo(s, a.id);
        check(stock(s, "rice").ingredient.qty == 2 && stock(s, "onion").ingredient.qty == 6, "undo");
        check(line(s, week, "tomato|").need == 2, "back on the list");
        Cooking.cook(s, a);
        check(stock(s, "onion").ingredient.qty == 4, "cook again after undo");

        // using everything up must not turn into "always in stock"
        PlanEntry b = meal(s, "2026-12-22", recipeOf(s, "6 onion"), 2);
        res = Cooking.cook(s, b);
        check(res.taken.contains("4 onion") && res.notInStock.contains("2 onion"), "partial " + res.taken);
        check(stock(s, "onion").usedUp() && !stock(s, "onion").staple, "used up");
        meal(s, "2026-12-23", recipeOf(s, "1 onion"), 2);
        check(line(s, week, "onion|").need == 1 && line(s, week, "onion|").note.isEmpty(), "used up is listed");

        // typing a new amount is the new truth; older cooking no longer counts against it
        s.savePantry("onion", IngredientParser.parse("10 onion"));
        check(stock(s, "onion").ingredient.qty == 10, "recount");
        Cooking.undo(s, b.id);
        check(stock(s, "onion").ingredient.qty == 10, "undo after recount adds nothing");

        // ticks: bought, cooked, then planned again
        Store t = new Store();
        String eggless = recipeOf(t, "3 tomato");
        PlanEntry first = meal(t, week, eggless, 2);
        t.setBought(week, "tomato|", line(t, week, "tomato|").tickQty, true);
        meal(t, "2026-12-22", recipeOf(t, "1 tomato"), 2);
        check(!line(t, week, "tomato|").ticked, "needs more");
        t.setBought(week, "tomato|", line(t, week, "tomato|").tickQty, true);
        Cooking.cook(t, first);
        check(line(t, week, "tomato|").ticked && line(t, week, "tomato|").need == 1, "still ticked after cooking");
        meal(t, "2026-12-24", recipeOf(t, "2 tomato"), 2);
        check(!line(t, week, "tomato|").ticked && line(t, week, "tomato|").need == 3, "bought ones are gone");

        // stock in grams, recipe in pieces
        t.savePantry("o", IngredientParser.parse("1 kg onion"));
        res = Cooking.cook(t, meal(t, "2026-12-25", recipeOf(t, "2 onion"), 4));
        check(res.taken.equals(java.util.Arrays.asList("about 400 g onion")), "estimate " + res.taken);
        check(stock(t, "onion").ingredient.qty == 0.6, "kg left");
    }

    static boolean rejects(String repo, String json) {
        try {
            Update.parse(repo, json);
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    static void updates() throws Exception {
        String repo = "someone/rasoi";
        String good = "{\"versionCode\":105,\"versionName\":\"0.3.5\",\"apkUrl\":\"https://github.com/someone/rasoi/releases/download/v0.3.5/rasoi.apk\",\"sha256\":\"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad\"}";
        Update u = Update.parse(repo, good);
        check(u.newerThan(104) && !u.newerThan(105) && !u.newerThan(106), "only forwards");
        check(u.notes.isEmpty(), "notes optional");
        check(Update.parse(repo, good.replace("{\"versionCode", "{\"notes\":\"New popup\",\"versionCode")).notes.equals("New popup"), "notes");
        u.verify("abc".getBytes("UTF-8"));
        boolean refused = false;
        try { u.verify("abd".getBytes("UTF-8")); } catch (java.io.IOException e) { refused = true; }
        check(refused, "wrong bytes refused");
        check(rejects("other/rasoi", good), "other repo refused");
        check(rejects(repo, good.replace("https://github.com/", "https://evil.example/")), "other host refused");
        check(rejects(repo, good.replace("v0.3.5/", "../")), "path tricks refused");
        check(rejects(repo, "<html>"), "html refused");
        check(Update.manifestUrl(repo).equals("https://github.com/someone/rasoi/releases/latest/download/version.json"), "manifest url");
    }

    static void suggestions() throws Exception {
        String week = "2026-12-21";
        Store s = new Store();
        Seed.apply(s);
        check(s.recipe("seed-roti").side && s.recipe("seed-rice").side && !s.recipe("seed-dal").side
                && !s.recipe("seed-curdrice").side && !s.recipe("seed-khichdi").side, "sides");
        Recipe egg = new Recipe();
        egg.name = "Masala omelette"; egg.meals = "BLD"; egg.ingredients = IngredientParser.parseAll("3 eggs");
        s.saveRecipe(egg);
        Recipe brinjal = new Recipe();
        brinjal.name = "Eggplant bharta"; brinjal.meals = "LD"; brinjal.ingredients = IngredientParser.parseAll("2 eggplant");
        s.saveRecipe(brinjal);

        for (long seed = 0; seed < 40; seed++) {
            List<Suggester.Pick> picks = Suggester.week(s, week, week, 0, seed);
            check(picks.size() == 21, "all slots " + picks.size());
            java.util.Map<String, Integer> times = new java.util.HashMap<String, Integer>();
            java.util.Set<String> sameDay = new java.util.HashSet<String>();
            for (Suggester.Pick p : picks) {
                check(!p.main.name.contains("omelette"), "egg suggested");
                check(!p.main.side, "a side as the main");
                check(p.main.meals.contains(p.meal), "wrong meal " + p.main.name + " " + p.meal);
                check(sameDay.add(p.date + p.main.id), "same dish twice in a day, seed " + seed);
                boolean needsSide = !p.meal.equals("B") && p.main.id.matches("seed-(dal|rajma|chole|gobi|bhurji)");
                check(!needsSide || p.side != null, "no side for " + p.main.name);
                check(!p.main.id.matches("seed-(khichdi|curdrice|paratha|idli)") || p.side == null, "extra side");
                Integer n = times.get(p.main.id);
                times.put(p.main.id, n == null ? 1 : n + 1);
            }
            for (int n : times.values()) check(n <= 3, "too repetitive, seed " + seed + " " + times);
        }
        check(Suggester.week(s, week, "2026-12-23", 2, 1).size() == 13, "from Wednesday dinner");
        check(Suggester.week(s, week, "2026-12-28", 0, 1).isEmpty(), "past week");

        // planned slots are left alone, and accepted picks fill the week exactly once
        plan(s, week, "L", "seed-rajma", 2);
        List<Suggester.Pick> picks = Suggester.week(s, week, week, 0, 7);
        check(picks.size() == 20, "taken slot skipped");
        for (Suggester.Pick p : picks) Suggester.add(s, p);
        check(Suggester.week(s, week, week, 0, 8).isEmpty(), "nothing left");

        // what is at home comes first, and dishes from the last days wait
        Store t = new Store();
        Seed.apply(t);
        t.savePantry("a", IngredientParser.parse("1 kg poha"));
        for (String basic : new String[] {"onion", "potato", "peanuts", "green chilli", "curry leaves", "lemon"}) {
            t.savePantry(basic, IngredientParser.parse(basic));
        }
        Suggester.Pick first = Suggester.options(t, week, "B", week, 3, 1).get(0);
        check(first.main.id.equals("seed-poha") && first.why().equals("all at home"), "stock first " + first.dishes() + " " + first.why());
        plan(t, "2026-12-20", "B", "seed-poha", 2);
        check(!Suggester.options(t, week, "B", week, 3, 1).get(0).main.id.equals("seed-poha"), "not two days running");

        // an older record without the side field is still understood
        Store u = new Store();
        u.load("{\"records\":[{\"id\":\"x\",\"type\":\"recipe\",\"updatedAt\":5,\"data\":{\"name\":\"Jeera rice\",\"meals\":\"LD\"}}]}");
        check(u.recipe("x").side, "old record side");
    }

    public static void main(String[] args) throws Exception {
        // parser
        Ingredient i = IngredientParser.parse("200g paneer");
        check(i.qty == 200 && i.unit.equals("g") && i.name.equals("paneer"), "200g");
        i = IngredientParser.parse("1/2 tsp turmeric powder");
        check(i.qty == 0.5 && i.unit.equals("tsp") && i.name.equals("turmeric powder"), "fraction");
        i = IngredientParser.parse("1 1/2 cups of rice");
        check(i.qty == 1.5 && i.unit.equals("cup") && i.name.equals("rice"), "mixed number");
        i = IngredientParser.parse("2 onion");
        check(i.qty == 2 && i.unit.equals("") && i.name.equals("onion"), "count");
        i = IngredientParser.parse("salt to taste");
        check(i.qty == 0 && i.name.equals("salt"), "to taste");
        check(IngredientParser.parse("2 cloves").name.equals("cloves"), "spice cloves");
        check(IngredientParser.parse("   ") == null, "blank");
        check(IngredientParser.parse("7up").name.equals("up") || IngredientParser.parse("7up") != null, "no crash");

        // dates
        check(Dates.weekStart("2026-12-22").equals("2026-12-21"), "Tue -> Mon");
        check(Dates.weekStart("2026-12-27").equals("2026-12-21"), "Sun -> Mon");
        check(Dates.weekStart("2026-12-21").equals("2026-12-21"), "Mon -> Mon");
        check(Dates.plusDays("2026-12-31", 1).equals("2027-01-01"), "year roll");

        String week = "2026-12-21";
        Store s = new Store();
        Seed.apply(s);
        int recipes = s.recipes().size();
        check(recipes == 15, "seed count " + recipes);
        Seed.apply(s);
        check(s.recipes().size() == recipes, "seed twice");
        for (Recipe r : s.recipes()) {
            for (Ingredient g : r.ingredients) {
                check(!g.name.matches("(?i).*(egg(?!plant)|chicken|mutton|fish|meat).*"), "non-veg in " + r.name);
            }
        }

        // grocery: scaling, adding up, pantry
        plan(s, week, "B", "seed-poha", 2);
        plan(s, "2026-12-22", "L", "seed-dal", 4);
        check(line(s, week, "onion|").need == 3, "1 + 1x2 onions");
        check(line(s, week, "salt|") == null, "pantry staple hidden");
        check(line(s, week, "toor dal|cup").need == 2, "scaled");
        s.savePantry("p1", IngredientParser.parse("2 onion"));
        check(line(s, week, "onion|").need == 1, "pantry subtracted");
        s.savePantry("p1", IngredientParser.parse("5 onion"));
        check(line(s, week, "onion|") == null, "pantry covers");
        s.savePantry("p1", IngredientParser.parse("1 kg onion"));
        check(line(s, week, "onion|").need == 3 && line(s, week, "onion|").note.contains("1 kg"), "unit mismatch");
        s.delete("p1");
        check(line(s, "2026-12-28", "onion|") == null, "other week empty");

        // ticks
        s.setBought(week, "onion|", 3, true);
        check(line(s, week, "onion|").ticked, "ticked");
        plan(s, "2026-12-23", "D", "seed-rajma", 2);
        check(!line(s, week, "onion|").ticked && line(s, week, "onion|").need == 5, "needs more");
        s.setBought(week, "onion|", 5, true);
        s.setBought(week, "onion|", 5, false);
        check(!line(s, week, "onion|").ticked, "unticked");

        // unit conversion across recipes
        Recipe r = new Recipe();
        r.name = "Test"; r.servings = 2;
        r.ingredients = IngredientParser.parseAll("1 kg curd\n1 tbsp ghee");
        s.saveRecipe(r);
        plan(s, "2026-12-24", "L", r.id, 2);
        plan(s, "2026-12-24", "D", "seed-paratha", 2);
        check(line(s, week, "curd|g").need == 1200 && line(s, week, "curd|g").amount().equals("1.2 kg"), "kg + g");

        // copy week fills empty slots only
        plan(s, "2026-12-28", "B", "seed-oats", 2);
        int added = s.copyWeek(week, "2026-12-28");
        check(added == 4, "copied " + added);
        check(s.plan("2026-12-28", "2026-12-28").size() == 1, "taken slot untouched");
        check(s.copyWeek(week, "2026-12-28") == 0, "copy twice");

        // deleted recipe drops out
        s.delete(r.id);
        check(line(s, week, "curd|g").need == 200, "deleted recipe");

        // save / load round trip
        Store t = new Store();
        t.load(s.save());
        check(t.save().equals(s.save()), "round trip");
        check(t.merge(s.toArray()) == 0, "merge with self");

        check(GroceryPlanner.shareText(s, week).contains("- onion: 5"), "share text");
        check(GroceryPlanner.category("green chilli").equals(GroceryPlanner.CATEGORIES[0]), "cat veg");
        check(GroceryPlanner.category("chilli powder").equals(GroceryPlanner.CATEGORIES[3]), "cat spice");
        check(GroceryPlanner.category("coconut milk").equals(GroceryPlanner.CATEGORIES[4]), "cat coconut milk");
        cooking();
        updates();
        suggestions();
        System.out.println("CoreTest: " + checks + " checks passed");
    }
}
