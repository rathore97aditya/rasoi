package app.rasoi.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.json.JSONException;

/**
 * Suggests meals by scoring your own recipes. No AI and nothing leaves the phone.
 *
 * A recipe scores higher when more of it is at home and you cook it often, and lower when you had
 * it recently. A main with no grain of its own (dal, sabzi) gets a side such as roti or rice.
 * A little seeded randomness means "Shuffle" gives another sensible answer.
 */
public final class Suggester {
    public static final String[] MEALS = {"B", "L", "D"};

    /** The home kitchen is vegetarian and egg-free, so these are never suggested. */
    private static final Pattern NOT_VEG = Pattern.compile(
            "(?i)\\b(eggs?|omelet(te)?|chicken|mutton|lamb|pork|beef|bacon|ham|meat|(?<!soya |soy |veg |paneer )keema|fish|prawns?|shrimp|crab|seafood)\\b");
    private static final Pattern GRAIN = Pattern.compile(
            "(?i)\\b(rice|atta|flour|maida|poha|rava|sooji|bread|pav|batter|oats?|pasta|noodles?|quinoa|sevai|vermicelli|roti|tortilla)\\b");
    /** A meal on their own, so no roti or rice goes with them. */
    private static final Pattern COMPLETE = Pattern.compile(
            "(?i)\\b(salad|soup|chaat|bowl|sandwich|wrap|burger|sub|quesadilla|momos|pudding|lasagna)\\b");
    private static final Pattern LEGUME = Pattern.compile("(?i)\\b(dal|rajma|chana|chole|chickpeas?|kadhi|sambar)\\b");

    public static final class Pick {
        public String date;
        public String meal;
        public Recipe main;
        /** Null when the main is a meal by itself. */
        public Recipe side;
        /** Ingredients not at home in the needed amount. */
        public final List<String> missing = new ArrayList<String>();

        public String dishes() {
            return side == null ? main.name : main.name + " + " + side.name;
        }

        public String why() {
            if (missing.isEmpty()) return "all at home";
            StringBuilder s = new StringBuilder("buy ");
            for (int i = 0; i < missing.size() && i < 3; i++) s.append(i == 0 ? "" : ", ").append(missing.get(i));
            if (missing.size() > 3) s.append(" +").append(missing.size() - 3).append(" more");
            return s.toString();
        }
    }

    private static final class Stock {
        boolean staple;
        /** base unit -> amount */
        final Map<String, Double> amounts = new LinkedHashMap<String, Double>();
    }

    private final Store store;
    private final String monday;
    private final long seed;
    private final List<Recipe> recipes;
    private final Map<String, Stock> stock = new LinkedHashMap<String, Stock>();
    private final Map<String, Double> tags = new LinkedHashMap<String, Double>();
    /** recipe id -> the dates it was, or is going to be, eaten */
    private final Map<String, Set<String>> eaten = new LinkedHashMap<String, Set<String>>();

    private Suggester(Store store, String monday, String today, long seed) {
        this.store = store;
        this.monday = monday;
        this.seed = seed;
        this.recipes = store.recipes();
        for (Item item : store.pantry()) {
            String name = GroceryPlanner.normalise(item.ingredient.name);
            Stock s = stock.get(name);
            if (s == null) stock.put(name, s = new Stock());
            if (item.staple) {
                s.staple = true;
            } else {
                String unit = Units.base(item.ingredient.unit);
                Double before = s.amounts.get(unit);
                s.amounts.put(unit, (before == null ? 0 : before)
                        + Units.toBase(item.ingredient.qty, item.ingredient.unit));
            }
        }
        String sunday = Dates.plusDays(monday, 6);
        for (PlanEntry p : store.plan(Dates.plusDays(monday, -14), sunday)) {
            if (!p.leftoverRecipe.isEmpty()) remember(p.leftoverRecipe, p.date);
            if (p.recipeId.isEmpty()) continue;
            remember(p.recipeId, p.date);
            // Meals already planned and not yet cooked will use part of what is at home.
            Recipe r = store.recipe(p.recipeId);
            if (r != null && p.date.compareTo(today) >= 0 && !Cooking.isCooked(store, p.id)) {
                use(r, Household.factor(store, p, r));
            }
        }
    }

    private void remember(String recipeId, String date) {
        Set<String> dates = eaten.get(recipeId);
        if (dates == null) eaten.put(recipeId, dates = new TreeSet<String>());
        dates.add(date);
    }

    static boolean vegetarian(Recipe r) {
        if (NOT_VEG.matcher(r.name).find()) return false;
        for (Ingredient i : r.ingredients) if (NOT_VEG.matcher(i.name).find()) return false;
        return true;
    }

    static boolean hasGrain(Recipe r) {
        for (Ingredient i : r.ingredients) if (GRAIN.matcher(i.name).find()) return true;
        return false;
    }

    /** How much of one ingredient is at home, in the recipe's base unit. */
    private double have(Stock s, String name, String unit) {
        double total = 0;
        for (Map.Entry<String, Double> e : s.amounts.entrySet()) {
            if (e.getKey().equals(unit)) {
                total += e.getValue();
                continue;
            }
            double from = Estimates.grams(name, e.getKey());
            double to = Estimates.grams(name, unit);
            if (from > 0 && to > 0) total += e.getValue() * from / to;
        }
        return total;
    }

    /** Share of the measured ingredients at home (0 to 1); fills in what is missing. */
    private double coverage(Recipe r, double factor, List<String> missing) {
        int total = 0, found = 0;
        for (Ingredient i : r.ingredients) {
            if (i.qty <= 0) continue;
            total++;
            String name = GroceryPlanner.normalise(i.name);
            Stock s = stock.get(name);
            double need = Units.toBase(i.qty, i.unit) * factor;
            if (Staples.basic(name) && !Staples.low(store, name)
                    || s != null && (s.staple || have(s, name, Units.base(i.unit)) + 1e-6 >= need)) {
                found++;
            } else if (missing != null && !missing.contains(i.name)) {
                missing.add(i.name);
            }
        }
        return total == 0 ? 0.5 : (double) found / total;
    }

    private void use(Recipe r, double factor) {
        for (Ingredient i : r.ingredients) {
            String name = GroceryPlanner.normalise(i.name);
            Stock s = stock.get(name);
            if (s == null || s.staple || i.qty <= 0) continue;
            String unit = Units.base(i.unit);
            double left = Units.toBase(i.qty, i.unit) * factor;
            for (Map.Entry<String, Double> e : s.amounts.entrySet()) {
                double rate = 1;
                if (!e.getKey().equals(unit)) {
                    double from = Estimates.grams(name, unit);
                    double to = Estimates.grams(name, e.getKey());
                    if (from == 0 || to == 0) continue;
                    rate = from / to;
                }
                double take = Math.min(e.getValue(), left * rate);
                e.setValue(e.getValue() - take);
                left -= take / rate;
                if (left <= 1e-6) break;
            }
        }
    }

    private double jitter(Recipe r, String date, String meal) {
        return new Random((r.id + date + meal + seed).hashCode() * 31L + seed).nextDouble();
    }

    private double mainScore(Recipe r, String date, String meal, List<Recipe> sameDay) {
        double score = 3 * coverage(r, 2.0 / r.servings, null) + jitter(r, date, meal) + liked(r);
        Set<String> dates = eaten.get(r.id);
        if (dates != null) {
            int gap = 99, thisWeek = 0;
            String sunday = Dates.plusDays(monday, 6);
            for (int days = 0; days <= 6; days++) {
                if (dates.contains(Dates.plusDays(date, -days)) || dates.contains(Dates.plusDays(date, days))) {
                    gap = days;
                    break;
                }
            }
            for (String d : dates) if (d.compareTo(monday) >= 0 && d.compareTo(sunday) <= 0) thisWeek++;
            double[] penalty = {10, 5, 3, 1.5, 0.7, 0.7, 0.7};
            if (gap < penalty.length) score -= penalty[gap];
            score -= 1.5 * thisWeek;
            score += 0.2 * Math.min(dates.size(), 5); // a favourite
        }
        for (Recipe other : sameDay) {
            boolean bothLegume = LEGUME.matcher(other.name).find() && LEGUME.matcher(r.name).find();
            boolean sameLead = !r.ingredients.isEmpty() && !other.ingredients.isEmpty()
                    && GroceryPlanner.normalise(r.ingredients.get(0).name)
                    .equals(GroceryPlanner.normalise(other.ingredients.get(0).name));
            if (bothLegume || sameLead) score -= 1.5;
        }
        return score;
    }

    /** Tasty, healthier and easier dishes come a little higher; one either of you marked low, much lower. */
    private double liked(Recipe r) {
        Double known = tags.get(r.id);
        if (known != null) return known;
        double out = 0, taste = Tags.taste(store, r);
        if (taste > 0) out += taste - 3.8;
        for (int stars : Tags.ratings(store, r.id).values()) if (stars <= 2) out -= 2;
        int health = Tags.health(r);
        if (health > 0) out += 0.25 * (health - 3);
        out += 0.2 * (Tags.ease(store, r).score - 3);
        tags.put(r.id, out);
        return out;
    }

    private Recipe sideFor(Recipe main, String date, String meal) {
        Recipe best = null;
        double bestScore = 0;
        boolean wantsRice = LEGUME.matcher(main.name).find();
        for (Recipe side : recipes) {
            // Only roti, rice and the like make up for a main without a grain; curd or salad do not.
            if (!side.side || !side.meals.contains(meal) || !vegetarian(side) || !hasGrain(side)) continue;
            boolean rice = false;
            for (Ingredient i : side.ingredients) rice |= GroceryPlanner.normalise(i.name).contains("rice");
            double score = coverage(side, 2.0 / side.servings, null) + jitter(side, date, meal)
                    + (rice == wantsRice ? 0.8 : 0);
            Set<String> dates = eaten.get(side.id);
            if (dates != null && dates.contains(date)) score -= 0.5;
            if (best == null || score > bestScore) {
                best = side;
                bestScore = score;
            }
        }
        return best;
    }

    /** Best first. */
    private List<Pick> rank(final String date, final String meal, List<Recipe> sameDay) {
        final Map<Recipe, Double> scores = new LinkedHashMap<Recipe, Double>();
        for (Recipe r : recipes) {
            if (r.side || !r.meals.contains(meal) || !vegetarian(r)) continue;
            scores.put(r, mainScore(r, date, meal, sameDay));
        }
        List<Recipe> order = new ArrayList<Recipe>(scores.keySet());
        Collections.sort(order, new Comparator<Recipe>() {
            public int compare(Recipe a, Recipe b) {
                return Double.compare(scores.get(b), scores.get(a));
            }
        });
        List<Pick> out = new ArrayList<Pick>();
        for (Recipe r : order) {
            Pick p = new Pick();
            p.date = date;
            p.meal = meal;
            p.main = r;
            if (!meal.equals("B") && !hasGrain(r) && !COMPLETE.matcher(r.name).find()) p.side = sideFor(r, date, meal);
            coverage(r, 2.0 / r.servings, p.missing);
            if (p.side != null) coverage(p.side, 2.0 / p.side.servings, p.missing);
            out.add(p);
        }
        return out;
    }

    private List<Recipe> dishesOn(String date) {
        List<Recipe> out = new ArrayList<Recipe>();
        for (PlanEntry p : store.plan(date, date)) {
            Recipe r = p.recipeId.isEmpty() ? null : store.recipe(p.recipeId);
            if (r != null && !r.side) out.add(r);
        }
        return out;
    }

    /**
     * One pick for every empty slot from today to the end of the week.
     *
     * @param firstMealToday 0 to include today's breakfast, 1 to start at lunch, 2 at dinner, 3 for none
     */
    public static List<Pick> week(Store store, String monday, String today, int firstMealToday, long seed) {
        Suggester s = new Suggester(store, monday, today, seed);
        List<Pick> out = new ArrayList<Pick>();
        for (int day = 0; day < 7; day++) {
            String date = Dates.plusDays(monday, day);
            if (date.compareTo(today) < 0) continue;
            List<Recipe> sameDay = s.dishesOn(date);
            List<PlanEntry> planned = store.plan(date, date);
            for (int m = date.equals(today) ? firstMealToday : 0; m < MEALS.length; m++) {
                boolean taken = false;
                for (PlanEntry p : planned) taken |= p.meal.equals(MEALS[m]);
                if (taken) continue;
                List<Pick> ranked = s.rank(date, MEALS[m], sameDay);
                if (ranked.isEmpty()) continue;
                Pick pick = ranked.get(0);
                out.add(pick);
                sameDay.add(pick.main);
                s.remember(pick.main.id, date);
                s.use(pick.main, 2.0 / pick.main.servings);
                if (pick.side != null) {
                    s.remember(pick.side.id, date);
                    s.use(pick.side, 2.0 / pick.side.servings);
                }
            }
        }
        return out;
    }

    /** A few choices for one slot. */
    public static List<Pick> options(Store store, String date, String meal, String today, int limit, long seed) {
        Suggester s = new Suggester(store, Dates.weekStart(date), today, seed);
        List<Pick> ranked = s.rank(date, meal, s.dishesOn(date));
        return ranked.size() > limit ? new ArrayList<Pick>(ranked.subList(0, limit)) : ranked;
    }

    /** Puts a suggestion into the plan, for two. */
    public static void add(Store store, Pick pick) throws JSONException {
        addDish(store, pick, pick.main);
        if (pick.side != null) addDish(store, pick, pick.side);
    }

    private static void addDish(Store store, Pick pick, Recipe recipe) throws JSONException {
        PlanEntry p = new PlanEntry();
        p.date = pick.date;
        p.meal = pick.meal;
        p.recipeId = recipe.id;
        store.savePlan(p);
    }
}
