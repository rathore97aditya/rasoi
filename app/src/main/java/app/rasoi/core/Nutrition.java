package app.rasoi.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A rough idea of what is in a dish. Figures per 100 g of each raw ingredient are those of USDA
 * FoodData Central (public domain), mostly SR Legacy; the weight of a cup, a spoon or one onion is
 * a kitchen average. So the result is an estimate and is always shown as one.
 */
public final class Nutrition {
    private Nutrition() { }

    /** name, kcal, protein, carbs, fat, fibre per 100 g; then grams in a cup, a tbsp and one piece. */
    private static final Object[][] TABLE = {
        {"toor dal", 343, 21.7, 62.8, 1.49, 15, 200, 12, 0},
        {"rajma", 333, 23.6, 60, 0.83, 24.9, 185, 12, 0},
        {"chickpeas", 378, 20.5, 63, 6.04, 12.2, 190, 12, 0},
        {"moong dal", 347, 23.9, 62.6, 1.15, 16.3, 200, 13, 0},
        {"rice", 365, 7.13, 80, 0.66, 1.3, 190, 12, 0},
        {"atta", 340, 13.2, 72, 2.5, 10.7, 125, 8, 0},
        {"besan", 387, 22.4, 57.8, 6.69, 10.8, 95, 6, 0},
        {"oats", 379, 13.2, 67.7, 6.52, 10.1, 85, 6, 0},
        {"rava", 360, 12.7, 72.8, 1.05, 3.9, 170, 11, 0},
        {"onion", 40, 1.1, 9.34, 0.1, 1.7, 150, 10, 100},
        {"tomato", 18, 0.88, 3.89, 0.2, 1.2, 170, 10, 90},
        {"potato", 77, 2.05, 17.5, 0.09, 2.1, 150, 0, 100},
        {"curd", 61, 3.47, 4.66, 3.25, 0, 245, 15, 0},
        {"paneer", 299, 18.1, 3, 23.8, 0, 150, 9, 0},
        {"ghee", 876, 0.28, 0, 99.5, 0, 210, 13, 0},
        {"oil", 884, 0, 0, 100, 0, 218, 14, 0},
        {"milk", 61, 3.15, 4.8, 3.25, 0, 244, 15, 0},
        {"butter", 717, 0.85, 0.06, 81.1, 0, 227, 14, 0},
        {"peanuts", 567, 25.8, 16.1, 49.2, 8.5, 146, 9, 0},
        {"carrot", 41, 0.93, 9.58, 0.24, 2.8, 120, 0, 60},
        {"peas", 81, 5.42, 14.4, 0.4, 5.7, 145, 9, 0},
        {"capsicum", 20, 0.86, 4.64, 0.17, 1.7, 150, 0, 100},
        {"cauliflower", 25, 1.92, 4.97, 0.28, 2, 107, 0, 500},
        {"garlic", 149, 6.36, 33.1, 0.5, 2.1, 0, 9, 25},
        {"ginger root", 80, 1.82, 17.8, 0.75, 2, 0, 6, 25},
        {"green chilli", 40, 2, 9.46, 0.2, 1.5, 0, 0, 5},
        {"coriander", 23, 2.13, 3.67, 0.52, 2.8, 16, 1, 50},
        {"lemon", 29, 1.1, 9.32, 0.3, 2.8, 0, 15, 60},
        {"banana", 89, 1.09, 22.8, 0.33, 2.6, 150, 0, 100},
        {"apple", 52, 0.26, 13.8, 0.17, 2.4, 125, 0, 180},
        {"cucumber", 16, 0.62, 2.95, 0.18, 0.5, 120, 0, 200},
        {"honey", 304, 0.3, 82.4, 0, 0.2, 340, 21, 0},
        {"soya chunks", 327, 51.5, 33.9, 1.22, 17.5, 70, 5, 0},
        {"urad dal", 341, 25.2, 59, 1.64, 18.3, 200, 13, 0},
        {"masoor dal", 358, 23.9, 63.1, 2.17, 10.8, 195, 12, 0},
        {"moong sprouts", 30, 3.04, 5.94, 0.18, 1.8, 100, 7, 0},
        {"maida", 364, 10.3, 76.3, 0.98, 2.7, 125, 8, 0},
        {"sugar", 387, 0, 100, 0, 0, 200, 12.5, 0},
        {"coconut", 354, 3.33, 15.2, 33.5, 9, 80, 5, 350},
        {"spinach", 23, 2.86, 3.63, 0.39, 2.2, 30, 0, 250},
        {"brinjal", 25, 0.98, 5.88, 0.18, 3, 80, 0, 200},
        {"green beans", 31, 1.83, 6.97, 0.22, 2.7, 110, 0, 0},
        {"lauki", 14, 0.62, 3.39, 0.02, 0.5, 120, 0, 600},
        {"pumpkin", 26, 1, 6.5, 0.1, 0.5, 115, 0, 0},
        {"beetroot", 43, 1.61, 9.56, 0.17, 2.8, 135, 0, 100},
        {"radish", 18, 0.6, 4.1, 0.1, 1.6, 115, 0, 150},
        {"sweet corn", 86, 3.27, 18.7, 1.35, 2, 145, 0, 120},
        {"mango", 60, 0.82, 15, 0.38, 1.6, 165, 0, 200},
        {"watermelon", 30, 0.61, 7.55, 0.15, 0.4, 150, 0, 0},
        {"pomegranate", 83, 1.67, 18.7, 1.17, 4, 170, 0, 200},
        {"turmeric", 312, 9.68, 67.1, 3.25, 22.7, 0, 7, 0},
        {"okra", 33, 1.93, 7.45, 0.19, 3.2, 100, 0, 12},
        {"papaya", 43, 0.47, 10.8, 0.26, 1.7, 145, 0, 0},
        {"guava", 68, 2.55, 14.3, 0.95, 5.4, 165, 0, 120},
        {"lobia", 336, 23.5, 60, 1.26, 10.6, 170, 11, 0},
        {"bread", 266, 8.85, 49.4, 3.33, 2.7, 0, 0, 28},
        {"cashew", 553, 18.2, 30.2, 43.9, 3.3, 130, 9, 1.5},
        {"almonds", 579, 21.1, 21.6, 49.9, 12.5, 140, 9, 1.2},
        {"cheese", 408, 23.3, 2.44, 34, 0, 110, 7, 20},
        {"cream", 195, 3, 3.66, 19.1, 0, 240, 15, 0},
        {"cabbage", 25, 1.3, 5.8, 0.1, 2.5, 90, 0, 600},
        {"mushroom", 31, 2.9, 4.13, 0.35, 1.7, 70, 0, 18},
        {"orange", 47, 0.94, 11.8, 0.12, 2.4, 180, 0, 130},
        {"grapes", 69, 0.72, 18.1, 0.16, 0.9, 150, 0, 0},
        {"pasta", 371, 13, 74.7, 1.51, 3.2, 100, 0, 0},
        {"cumin seed", 375, 17.8, 44.2, 22.3, 10.5, 0, 6, 0},
        {"mustard seed", 508, 26.1, 28.1, 36.2, 12.2, 0, 9, 0},
        {"chili powder", 318, 12.01, 56.63, 17.27, 27.2, 0, 7, 0},
        {"coriander seed", 298, 12.37, 54.99, 17.77, 41.9, 0, 6, 0},
        {"poha", 365, 7.13, 80, 0.66, 1.3, 80, 5, 0},
        {"avocado", 160, 2, 8.53, 14.66, 6.7, 150, 0, 150},
        {"chia seeds", 486, 16.54, 42.12, 30.74, 34.4, 0, 12, 0},
        {"protein powder", 352, 78.13, 6.25, 1.56, 3.1, 0, 7, 0},
        {"cocoa powder", 228, 19.6, 57.9, 13.7, 37, 86, 5.4, 0},
        {"peanut butter", 598, 22.21, 22.31, 51.36, 5, 258, 16, 0},
        {"quinoa", 368, 14.12, 64.16, 6.07, 7, 170, 0, 0},
        {"tahini", 595, 17, 21.19, 53.76, 9.3, 0, 15, 0},
        {"tortilla", 306, 8.2, 49.4, 8, 3.5, 0, 0, 45},
        {"bun", 279, 9.77, 50.12, 3.91, 1.8, 0, 0, 50},
        {"soy sauce", 53, 8.14, 4.93, 0.57, 0.8, 0, 16, 0},
        {"ketchup", 101, 1.04, 27.4, 0.1, 0.3, 0, 17, 0},
        {"mayonnaise", 680, 0.96, 0.57, 74.85, 0, 0, 14, 0},
        {"lettuce", 15, 1.36, 2.87, 0.15, 1.3, 40, 0, 300},
        {"cornflour", 381, 0.26, 91.27, 0.05, 0.9, 128, 8, 0},
        {"dried peas", 352, 23.82, 63.74, 1.16, 25.5, 200, 12, 0},
    };

    /** How else an ingredient is written, then the table's name for it. */
    private static final String[][] SAME = {
        {"basmati rice", "rice"}, {"brown rice", "rice"}, {"chawal", "rice"}, {"murmura", "rice"},
        {"wheat flour", "atta"}, {"oat", "oats"}, {"suji", "rava"}, {"sooji", "rava"}, {"semolina", "rava"},
        {"gram flour", "besan"}, {"chickpea", "chickpeas"}, {"chana", "chickpeas"}, {"kabuli chana", "chickpeas"},
        {"chole", "chickpeas"}, {"kala chana", "chickpeas"}, {"chana dal", "chickpeas"}, {"arhar dal", "toor dal"},
        {"tur dal", "toor dal"}, {"dal", "toor dal"}, {"mung dal", "moong dal"}, {"moong", "moong dal"},
        {"whole moong", "moong dal"}, {"green gram", "moong dal"}, {"urad", "urad dal"}, {"whole urad", "urad dal"},
        {"masoor", "masoor dal"}, {"kidney bean", "rajma"}, {"black eyed pea", "lobia"}, {"sprout", "moong sprouts"},
        {"dahi", "curd"}, {"yogurt", "curd"}, {"yoghurt", "curd"}, {"toned milk", "milk"}, {"doodh", "milk"},
        {"aloo", "potato"}, {"pyaz", "onion"}, {"tamatar", "tomato"}, {"pea", "peas"}, {"matar", "peas"},
        {"gobi", "cauliflower"}, {"patta gobi", "cabbage"}, {"palak", "spinach"}, {"bhindi", "okra"},
        {"baingan", "brinjal"}, {"eggplant", "brinjal"}, {"kheera", "cucumber"}, {"bottle gourd", "lauki"},
        {"shimla mirch", "capsicum"}, {"beans", "green beans"}, {"french beans", "green beans"},
        {"corn", "sweet corn"}, {"ginger", "ginger root"}, {"adrak", "ginger root"}, {"lehsun", "garlic"},
        {"green chili", "green chilli"}, {"chilli", "green chilli"}, {"coriander leaf", "coriander"},
        {"dhania", "coriander"}, {"coriander powder", "coriander seed"}, {"dhania powder", "coriander seed"},
        {"cumin", "cumin seed"}, {"jeera", "cumin seed"}, {"mustard", "mustard seed"}, {"rai", "mustard seed"},
        {"turmeric powder", "turmeric"}, {"haldi", "turmeric"}, {"chilli powder", "chili powder"},
        {"red chilli powder", "chili powder"}, {"rajma masala", "coriander seed"}, {"chole masala", "coriander seed"},
        {"chana masala", "coriander seed"}, {"sambar powder", "coriander seed"}, {"garam masala", "coriander seed"},
        {"pav bhaji masala", "coriander seed"}, {"biryani masala", "coriander seed"}, {"peanut", "peanuts"},
        {"groundnut", "peanuts"}, {"cashew nut", "cashew"}, {"kaju", "cashew"}, {"almond", "almonds"},
        {"badam", "almonds"}, {"jaggery", "sugar"}, {"gud", "sugar"}, {"cooking oil", "oil"}, {"mango", "mango"},
        {"grape", "grapes"}, {"soya chunk", "soya chunks"}, {"soy chunk", "soya chunks"}, {"macaroni", "pasta"},
        {"spaghetti", "pasta"}, {"nimbu", "lemon"}, {"lemon juice", "lemon"}, {"cheese slice", "cheese"},
        {"vermicelli", "pasta"}, {"noodles", "pasta"}, {"lasagna sheets", "pasta"}, {"burger bun", "bun"},
        {"sub roll", "bun"}, {"white peas", "dried peas"}, {"corn flour", "cornflour"}, {"custard powder", "cornflour"}, {"chaat masala", "coriander seed"},
    };

    /** In the pot but too little, or nothing, to count. */
    private static final String[] NOTHING = {"salt", "black salt", "water", "curry leaf", "curry leaves",
            "bay leaf", "hing", "asafoetida", "mint", "pudina", "basil", "black pepper", "chilli flakes", "oregano",
            "mixed herbs", "vinegar", "fruit salt", "kasuri methi", "cardamom", "clove", "cinnamon", "ajwain",
            "fennel seeds", "dried ginger powder", "chilli sauce"};

    /** Named like something in the table but quite different. */
    private static final String[] UNKNOWN = {"coconut milk", "coconut oil milk", "almond milk",
            "soy milk", "soya milk", "condensed milk", "milk powder", "rice flour"};

    private static final Map<String, String> ALIASES = new HashMap<String, String>();
    private static final Map<String, Object[]> FOODS = new HashMap<String, Object[]>();
    static {
        for (Object[] row : TABLE) FOODS.put((String) row[0], row);
        for (String[] pair : SAME) ALIASES.put(pair[0], pair[1]);
    }

    public static final class Result {
        public double kcal, protein, carbs, fat, fibre;
        /** Ingredients with an amount that could not be counted. */
        public final List<String> left = new ArrayList<String>();
        /** How many ingredients were counted. */
        public int counted;

        public boolean known() {
            return counted > 0 && kcal > 0;
        }

        public Result times(double by) {
            Result r = new Result();
            r.kcal = kcal * by;
            r.protein = protein * by;
            r.carbs = carbs * by;
            r.fat = fat * by;
            r.fibre = fibre * by;
            r.counted = counted;
            r.left.addAll(left);
            return r;
        }

        public void add(Result other) {
            kcal += other.kcal;
            protein += other.protein;
            carbs += other.carbs;
            fat += other.fat;
            fibre += other.fibre;
            counted += other.counted;
            for (String s : other.left) if (!left.contains(s)) left.add(s);
        }

        /** Calories, rounded so that they do not look exact. */
        public long energy() {
            return kcal < 100 ? Math.round(kcal / 5) * 5 : Math.round(kcal / 10) * 10;
        }

        /** "460 kcal" and, under it, "protein 22 g · carbs 60 g · fat 12 g · fibre 15 g" */
        public String say() {
            return energy() + " kcal\nprotein " + Math.round(protein) + " g  ·  carbs " + Math.round(carbs)
                    + " g  ·  fat " + Math.round(fat) + " g  ·  fibre " + Math.round(fibre) + " g";
        }
    }

    /** The table's row for an ingredient, or null. "red onion" and "mustard oil" go by their last word. */
    private static Object[] find(String name) {
        String n = name.toLowerCase(Locale.US).replaceAll("\\(.*?\\)", " ").replaceAll("[^a-z ]", " ")
                .replaceAll("\\b(fresh|chopped|sliced|grated|boiled|soaked|dry|raw|small|medium|large|sabut)\\b", " ")
                .trim().replaceAll("\\s+", " ");
        for (String no : UNKNOWN) if (n.contains(no)) return null;
        while (!n.isEmpty()) {
            for (String form : new String[] {n, GroceryPlanner.normalise(n)}) {
                Object[] row = FOODS.get(form);
                if (row == null && ALIASES.containsKey(form)) row = FOODS.get(ALIASES.get(form));
                if (row != null) return row;
            }
            int space = n.indexOf(' ');
            if (space < 0) break;
            n = n.substring(space + 1);
        }
        return null;
    }

    private static double number(Object o) {
        return ((Number) o).doubleValue();
    }

    /** Weight of an amount in grams, or -1 when we cannot say. */
    private static double grams(Object[] food, Ingredient i) {
        String unit = i.unit;
        double cup = number(food[6]), tbsp = number(food[7]), piece = number(food[8]);
        String name = (String) food[0];
        if (unit.equals("g")) return i.qty;
        if (unit.equals("kg")) return i.qty * 1000;
        double dense = name.equals("oil") || name.equals("ghee") ? 0.92 : name.equals("honey") ? 1.4 : 1.02;
        if (unit.equals("ml")) return i.qty * dense;
        if (unit.equals("l")) return i.qty * 1000 * dense;
        if (unit.equals("cup")) return cup > 0 ? i.qty * cup : -1;
        double spoon = tbsp > 0 ? tbsp : cup / 16;
        if (unit.equals("tbsp")) return spoon > 0 ? i.qty * spoon : -1;
        if (unit.equals("tsp")) return spoon > 0 ? i.qty * spoon / 3 : -1;
        if (unit.equals("pinch")) return i.qty * 0.3;
        if (unit.equals("clove")) return name.equals("garlic") ? i.qty * 3 : -1;
        if (unit.equals("inch")) return name.equals("ginger root") ? i.qty * 6 : -1;
        if (unit.equals("bunch")) return name.equals("coriander") ? i.qty * 50
                : name.equals("spinach") ? i.qty * 250 : -1;
        if (unit.equals("slice")) return name.equals("bread") ? i.qty * 28 : name.equals("cheese") ? i.qty * 20 : -1;
        // A clove of garlic is what "5 garlic" means.
        if (unit.isEmpty() && name.equals("garlic")) return i.qty * 3;
        return unit.isEmpty() && piece > 0 ? i.qty * piece : -1;
    }

    private static void count(Result r, Object[] food, double grams) {
        double share = grams / 100;
        r.kcal += number(food[1]) * share;
        r.protein += number(food[2]) * share;
        r.carbs += number(food[3]) * share;
        r.fat += number(food[4]) * share;
        r.fibre += number(food[5]) * share;
    }

    /** The whole recipe, as written. */
    public static Result of(Recipe recipe) {
        Result r = new Result();
        for (Ingredient i : recipe.ingredients) {
            String name = i.name.toLowerCase(Locale.US).trim();
            boolean nothing = false;
            for (String no : NOTHING) if (name.equals(no)) nothing = true;
            // No amount means "to taste", or a garnish.
            if (nothing || i.qty <= 0) continue;
            if (name.matches(".*\\b(idli|dosa)\\b.*\\bbatter\\b.*") && (i.unit.equals("g") || i.unit.equals("kg"))) {
                // Ready batter: about three parts rice to one of urad dal, a bit over a third of it dry.
                double g = i.unit.equals("kg") ? i.qty * 1000 : i.qty;
                count(r, FOODS.get("rice"), g * 0.29);
                count(r, FOODS.get("urad dal"), g * 0.10);
                r.counted++;
                continue;
            }
            if (name.endsWith("chaap") && (i.unit.equals("g") || i.unit.equals("kg"))) {
                // Chaap sticks are soya and maida dough: about a fifth of the weight each, dry.
                double g = i.unit.equals("kg") ? i.qty * 1000 : i.qty;
                count(r, FOODS.get("soya chunks"), g * 0.2);
                count(r, FOODS.get("maida"), g * 0.2);
                r.counted++;
                continue;
            }
            Object[] food = find(name);
            double grams = food == null ? -1 : grams(food, i);
            if (grams < 0) {
                r.left.add(i.name);
                continue;
            }
            count(r, food, grams);
            r.counted++;
        }
        return r;
    }

    /** One serving of the recipe. */
    public static Result serving(Recipe recipe) {
        return of(recipe).times(1.0 / recipe.servings);
    }

    /** Said under every figure. */
    public static final String NOTE = "An estimate, from USDA figures for the raw ingredients and everyday "
            + "kitchen measures.";

    /** "Not counted: tamarind." or "". */
    public static String leftOut(Result r) {
        if (r.left.isEmpty()) return "";
        StringBuilder s = new StringBuilder("Not counted: ");
        for (int i = 0; i < r.left.size(); i++) s.append(i == 0 ? "" : ", ").append(r.left.get(i));
        return s.append('.').toString();
    }

    /**
     * A planned dish and its whole meal, for each of you at your own portions; by the recipe's serving
     * while there are no names. "me" is the person holding the phone, who is called "You".
     */
    public static String report(Store store, PlanEntry dish, Recipe recipe, String mealName, String me) {
        List<Household.Person> people = Household.people(store);
        String eaters = people.isEmpty() ? "" : Household.eaters(store, dish.date, dish.meal);
        StringBuilder out = new StringBuilder();
        Result whole = of(recipe);
        if (!whole.known()) {
            out.append("No estimate for ").append(recipe.name).append(": it has no ingredients with amounts.");
        } else if (people.isEmpty() || eaters.equals(Household.NOBODY)) {
            out.append("One serving\n").append(whole.times(1.0 / recipe.servings).say());
        } else {
            for (Household.Person p : people) {
                if (!eaters.isEmpty() && !eaters.equals(p.id)) continue;
                double plate = Household.plate(store, dish, p.id, recipe);
                if (out.length() > 0) out.append("\n\n");
                out.append(p.id.equals(me) ? "You" : p.name).append(", ").append(portionWords(plate, recipe));
                out.append('\n').append(portion(store, dish, p.id, recipe).say());
            }
        }
        List<Recipe> dishes = new ArrayList<Recipe>();
        List<PlanEntry> entries = new ArrayList<PlanEntry>();
        List<String> without = new ArrayList<String>();
        for (PlanEntry e : store.plan(dish.date, dish.date)) {
            if (!e.meal.equals(dish.meal)) continue;
            Recipe r = e.onPlate().isEmpty() ? null : store.recipe(e.onPlate());
            if (r != null && of(r).known()) {
                dishes.add(r);
                entries.add(e);
            } else {
                without.add(r != null ? r.name : e.title);
            }
        }
        if (dishes.size() > 1 && !eaters.equals(Household.NOBODY)) {
            out.append("\n\nAll of ").append(mealName).append(people.isEmpty() ? ", one serving of each" : "");
            if (people.isEmpty()) {
                Result sum = new Result();
                for (Recipe r : dishes) sum.add(serving(r));
                out.append('\n').append(sum.say());
            } else {
                for (Household.Person p : people) {
                    if (!eaters.isEmpty() && !eaters.equals(p.id)) continue;
                    Result sum = new Result();
                    for (int i = 0; i < dishes.size(); i++) {
                        sum.add(portion(store, entries.get(i), p.id, dishes.get(i)));
                    }
                    out.append('\n').append(p.id.equals(me) ? "You" : p.name).append(": ").append(sum.say());
                    if (people.size() > 1) out.append('\n');
                }
            }
            if (!without.isEmpty()) {
                out.append("\nWithout ");
                for (int i = 0; i < without.size(); i++) out.append(i == 0 ? "" : ", ").append(without.get(i));
                out.append('.');
            }
        }
        String left = leftOut(whole);
        if (!left.isEmpty()) out.append("\n\n").append(left);
        return out.append("\n\n").append(NOTE).toString();
    }

    private static Household.Person named(Store store, String id) {
        for (Household.Person p : Household.people(store)) if (p.id.equals(id)) return p;
        return null;
    }

    /** "me"'s usual portion of a dish; one serving where this device is nobody's. */
    public static Result usual(Store store, Recipe recipe, String me) {
        if (named(store, me) == null) return serving(recipe);
        double servings = Household.amount(store, me, recipe) / Household.perServing(recipe);
        return of(recipe).times(servings / recipe.servings);
    }

    /** Whose figures {@link #usual} are: "Your usual portion, 2 katoris", or "One serving". */
    public static String portionName(Store store, Recipe recipe, String me) {
        if (named(store, me) == null) return "One serving";
        // A plate dish has no count to name.
        return Household.unit(recipe) == Household.ROUGH ? "Your usual portion"
                : "Your usual portion, " + portionWords(Household.amount(store, me, recipe), recipe);
    }

    /** The whole of it for a recipe: each of your usual portions, then one serving. */
    public static String about(Store store, Recipe recipe, String me) {
        StringBuilder out = new StringBuilder();
        for (Household.Person p : Household.people(store)) {
            double amount = Household.amount(store, p.id, recipe);
            out.append(p.id.equals(me) ? "You, " : p.name + ", ").append(portionWords(amount, recipe))
                    .append('\n').append(usual(store, recipe, p.id).say()).append("\n\n");
        }
        out.append("One serving\n").append(serving(recipe).say());
        String left = leftOut(serving(recipe));
        if (!left.isEmpty()) out.append("\n\n").append(left);
        return out.append("\n\n").append(NOTE).toString();
    }

    private static String portionWords(double plate, Recipe recipe) {
        if (Household.unit(recipe) == Household.ROUGH) {
            return plate < 0.99 ? "a smaller plate" : plate > 1.01 ? "a bigger plate" : "a usual plate";
        }
        return Household.say(plate, recipe) + " " + Household.unitWord(plate, recipe);
    }

    /** What one person's portion of a planned dish comes to. */
    public static Result portion(Store store, PlanEntry dish, String person, Recipe recipe) {
        return of(recipe).times(Household.servings(store, dish, person, recipe) / recipe.servings);
    }
}
