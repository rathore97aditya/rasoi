package app.rasoi.core;

/**
 * What to ask for in a shop. A recipe says "20 clove" of garlic or "0.75 cup" of peas; a shop sells
 * garlic by the 100 g and peas by the 250 g.
 */
public final class Buy {
    private Buy() { }

    /** Grams (or ml) in one of {@code unit}, or 0 when we cannot say. */
    static double grams(String name, String unit) {
        if (unit.equals("bunch")) return has(name, "coriander", "mint", "methi", "spinach", "palak", "basil") ? 100 : 0;
        return Estimates.grams(name, unit);
    }

    private static boolean leafy(String n) {
        return has(n, "coriander", "mint", "methi", "spinach", "palak", "basil", "curry leaf", "curry leaves",
                "spring onion", "dill") && !has(n, "powder", "seed", "dana", "kasuri", "kasoori", "chutney");
    }

    /** Sold in bunches or packets, so that any of it at home covers what a week's recipes use. */
    static boolean loose(String name) {
        String n = GroceryPlanner.normalise(name);
        return leafy(n);
    }

    /** {@code need} in the base {@code unit} (0 = no amount given), as a shop amount in a base unit. */
    public static Ingredient amount(String name, String unit, double need) {
        String n = GroceryPlanner.normalise(name);
        String s = " " + n + " ";
        if (leafy(n)) {
            double bunches = unit.equals("bunch") ? need : unit.equals("g") ? need / 100 : 1;
            return new Ingredient(name, Math.max(1, up(bunches)), "bunch");
        }
        if (need <= 0) return new Ingredient(name, 0, "");
        if (has(n, "bread", "mushroom") || n.equals("pav")) {
            return new Ingredient(name, unit.equals("packet") ? up(need) : 1, "packet");
        }
        if (has(n, "banana") || has(s, " egg ")) {
            if (unit.isEmpty()) return new Ingredient(name, up(need / 6) * 6, "");
        }
        if (has(n, "lemon", "cauliflower", "cabbage", "apple", "coconut", "gourd", "pumpkin", "lettuce",
                "broccoli", "pineapple", "melon") && !has(n, "water", "oil", "milk", "chutney", "powder")) {
            return new Ingredient(name, up(need), unit);
        }
        int step = step(n);
        if (step == 0) return new Ingredient(name, up(need), unit);
        String sold = has(s, " milk ", " oil ", " buttermilk ", " juice ") ? "ml" : "g";
        double grams = unit.equals("g") || unit.equals("ml") ? need : need * grams(n, unit);
        // A spoonful or a measure we cannot weigh: one pack will do.
        if (grams <= 0) return new Ingredient(name, step, sold);
        return new Ingredient(name, up(grams / step) * step, sold);
    }

    /** The amount a shop sells this in, in grams or ml; 0 when it goes by count or we do not know. */
    private static int step(String n) {
        String s = " " + n + " ";
        if (has(n, "onion", "potato", "tomato")) return has(n, "powder", "ketchup", "sauce") ? 100 : 500;
        if (has(n, "powder", "masala", "seed", "jeera", "cumin", "turmeric", "hing", "pepper", "cardamom",
                "cinnamon", "clove", "bay leaf", "garlic", "ginger", "chilli", "peanut", "tamarind")) return 100;
        if (has(s, " milk ")) return 500;
        if (has(s, " oil ", " salt ", " sugar ", " atta ", " rice ", " maida ", " batter ")) return 1000;
        if (has(n, "curd", "yogurt", "dahi")) return 400;
        if (has(n, "paneer", "tofu", "ghee", "cream")) return 200;
        if (has(n, "butter", "cheese")) return 100;
        if (has(n, "dal", "rajma", "chickpea", "chana", "besan", "rava", "sooji", "poha", "oat", "jaggery",
                "soya", "vermicelli", "pasta")) return 500;
        if (GroceryPlanner.category(n).equals(GroceryPlanner.CATEGORIES[0])) return 250;
        return 0;
    }

    private static double up(double d) {
        return Math.ceil(d - 1e-6);
    }

    private static boolean has(String haystack, String... needles) {
        for (String needle : needles) if (haystack.contains(needle)) return true;
        return false;
    }
}
