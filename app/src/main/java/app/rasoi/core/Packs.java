package app.rasoi.core;

/** How much one tap of "+" means: roughly the pack or bunch a shop sells. */
public final class Packs {
    private Packs() { }

    public static Ingredient pack(String name) {
        String n = " " + GroceryPlanner.normalise(name) + " ";
        if (n.contains(" curry leaf ")) return new Ingredient(name, 10, "");
        if (has(n, "coriander", "mint", "methi", "spinach", "palak") && !has(n, "powder", "seed")) {
            return new Ingredient(name, 1, "bunch");
        }
        if (has(n, " milk ")) return new Ingredient(name, 500, "ml");
        if (has(n, " oil ")) return new Ingredient(name, 1, "l");
        if (has(n, "curd", "yogurt", "dahi")) return new Ingredient(name, 400, "g");
        if (has(n, "paneer", "tofu")) return new Ingredient(name, 200, "g");
        if (has(n, "butter", "cheese")) return new Ingredient(name, 100, "g");
        if (has(n, "ghee", "honey")) return new Ingredient(name, 500, "g");
        if (has(n, "batter")) return new Ingredient(name, 1, "kg");
        if (has(n, "powder", "masala", "seed", "jeera", "turmeric", "ginger", "garlic", "chilli", "peanut")) {
            return new Ingredient(name, 100, "g");
        }
        if (has(n, " atta ", " rice ", " salt ", " sugar ")) return new Ingredient(name, 1, "kg");
        if (has(n, "dal", "rajma", "chickpea", "chana", "besan", "rava", "sooji", "poha", "oat", "jaggery",
                "soya")) return new Ingredient(name, 500, "g");
        if (has(n, "onion", "potato", "tomato", "carrot", "pea", "okra", "brinjal", "grape")) {
            return new Ingredient(name, 500, "g");
        }
        if (has(n, "banana", "egg")) return new Ingredient(name, 6, "");
        if (has(n, "lemon")) return new Ingredient(name, 4, "");
        if (has(n, "bread", "mushroom")) return new Ingredient(name, 1, "packet");
        return new Ingredient(name, 1, "");
    }

    /** How far one "+" or "−" moves an amount already kept in {@code unit}. */
    public static double step(String name, String unit) {
        Ingredient pack = pack(name);
        if (Units.base(pack.unit).equals(Units.base(unit))) {
            return Units.toBase(pack.qty, pack.unit) / Units.toBase(1, unit);
        }
        if (unit.equals("g") || unit.equals("ml")) return 100;
        if (unit.equals("kg") || unit.equals("l")) return 0.5;
        return 1;
    }

    private static boolean has(String haystack, String... needles) {
        for (String needle : needles) if (haystack.contains(needle)) return true;
        return false;
    }
}
