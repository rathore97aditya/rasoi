import app.rasoi.core.*;

/** Two "phones" syncing through the real Code.gs running in test/mock-server.js. */
public class SyncTest {
    static final String URL = "http://127.0.0.1:8765/exec";
    static final String KEY = "test-secret-123456";
    static final String WEEK = "2026-12-21";
    static int checks;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    static int sync(Store s) throws Exception {
        return SyncClient.apply(s, SyncClient.post(URL, SyncClient.request(s, KEY, WEEK)));
    }

    static double rice(Store s) {
        for (Item i : s.pantry()) if (i.ingredient.name.equals("rice")) return i.ingredient.qty;
        return -1;
    }

    public static void main(String[] args) throws Exception {
        Store a = new Store(), b = new Store();
        Seed.apply(a);
        Seed.apply(b);
        sync(a);
        check(sync(b) == 0, "same seeds, nothing new");
        check(a.recipes().size() == 18 && b.recipes().size() == 18, "no duplicate seeds");

        PlanEntry p = new PlanEntry();
        p.date = WEEK; p.meal = "D"; p.recipeId = "seed-dal"; p.servings = 2;
        a.savePlan(p);
        a.saveExtra("x1", IngredientParser.parse("=HYPERLINK(\"http://x\") soap"), false);
        sync(a);
        check(sync(b) > 0, "b receives");
        check(b.plan(WEEK, WEEK).size() == 1, "b sees the dinner");

        b.setBought(WEEK, "onion|", 1, true);
        b.delete("x1");
        b.savePantry("seed-pantry-salt", IngredientParser.parse("salt"));
        sync(b);
        sync(a);
        check(a.bought(WEEK, "onion|") == 1, "tick reaches a");
        check(a.extras().isEmpty(), "delete reaches a");
        sync(a);
        check(a.extras().isEmpty() && b.extras().isEmpty(), "no resurrection");

        // both edit the same recipe offline: the later edit wins on both
        Recipe ra = a.recipe("seed-roti");
        ra.name = "Roti (A)"; a.saveRecipe(ra);
        Thread.sleep(20);
        Recipe rb = b.recipe("seed-roti");
        rb.name = "Phulka (B)"; b.saveRecipe(rb);
        sync(b);
        sync(a);
        sync(b);
        check(a.recipe("seed-roti").name.equals("Phulka (B)"), "a converged");
        check(b.recipe("seed-roti").name.equals("Phulka (B)"), "b converged");

        try {
            SyncClient.apply(a, SyncClient.post(URL, SyncClient.request(a, "wrong-key", WEEK)));
            check(false, "wrong key accepted");
        } catch (java.io.IOException e) {
            check(e.getMessage().equals("Wrong key"), e.getMessage());
        }
        try {
            SyncClient.apply(a, "<!DOCTYPE html><html>sign in</html>");
            check(false, "html accepted");
        } catch (java.io.IOException e) {
            check(e.getMessage().contains("Anyone"), "html message");
        }
        // both phones cook different meals before syncing: both come off the stock
        a.savePantry("rice", IngredientParser.parse("2 kg rice"));
        sync(a);
        sync(b);
        PlanEntry one = new PlanEntry(), two = new PlanEntry();
        one.date = WEEK; one.meal = "L"; one.recipeId = "seed-khichdi";
        two.date = WEEK; two.meal = "D"; two.recipeId = "seed-curdrice";
        a.savePlan(one);
        b.savePlan(two);
        Cooking.cook(a, one);
        Cooking.cook(b, two);
        sync(a);
        sync(b);
        sync(a);
        check(rice(a) == 1.7 && rice(b) == 1.7, "both cooked meals count: " + rice(a) + " " + rice(b));
        Cooking.undo(a, two.id);
        sync(a);
        sync(b);
        check(rice(b) == 1.9 && !Cooking.isCooked(b, two.id), "undo reaches the other phone");
        // a third device, the shared tablet, joins later with its own fresh copy of the samples
        Store tab = new Store();
        Seed.apply(tab);
        sync(tab);
        check(tab.recipe("seed-roti").name.equals("Phulka (B)"), "tablet takes the edited recipe, not its sample");
        check(tab.plan(WEEK, WEEK).size() == a.plan(WEEK, WEEK).size() && rice(tab) == rice(a)
                && tab.extras().isEmpty(), "tablet matches the phones");
        PlanEntry fromTablet = new PlanEntry();
        fromTablet.date = WEEK; fromTablet.meal = "S"; fromTablet.title = "Chai";
        tab.savePlan(fromTablet);
        tab.delete(one.id);
        sync(tab);
        sync(a);
        sync(b);
        check(a.plan(WEEK, WEEK).size() == b.plan(WEEK, WEEK).size()
                && a.plan(WEEK, WEEK).size() == tab.plan(WEEK, WEEK).size(), "both phones get the tablet's changes");
        check(sync(a) == 0 && sync(b) == 0 && sync(tab) == 0, "all three settle");
        System.out.println("SyncTest: " + checks + " checks passed");
    }
}
