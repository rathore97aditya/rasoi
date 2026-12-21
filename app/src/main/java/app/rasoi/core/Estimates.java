package app.rasoi.core;

/**
 * Rough kitchen weights, for when the pantry is kept in grams but a recipe says "1 onion"
 * or "1 cup rice". Used only to take stock off after cooking.
 */
final class Estimates {
    private Estimates() { }

    /** Grams (or ml, treated alike) for one of the base unit, or 0 when we cannot say. */
    static double grams(String name, String baseUnit) {
        String n = GroceryPlanner.normalise(name);
        if (baseUnit.equals("g") || baseUnit.equals("ml")) return 1;
        if (baseUnit.equals("")) {
            return pick(n, new String[] {"green chilli", "onion", "tomato", "potato", "carrot",
                    "capsicum", "cauliflower", "lemon", "banana", "apple"},
                    new double[] {5, 100, 100, 150, 70, 120, 600, 60, 120, 180});
        }
        if (baseUnit.equals("clove")) return n.equals("garlic") ? 5 : 0;
        if (baseUnit.equals("inch")) return n.equals("ginger") ? 10 : 0;
        if (baseUnit.equals("cup")) {
            return pick(n, new String[] {"rice", "basmati rice", "atta", "besan", "rava", "poha", "oat",
                    "toor dal", "moong dal", "rajma", "chickpea", "pea", "curd", "milk"},
                    new double[] {200, 200, 130, 100, 170, 75, 90, 200, 200, 180, 180, 145, 245, 240});
        }
        if (baseUnit.equals("tsp")) {
            return pick(n, new String[] {"ghee", "oil", "butter", "honey", "peanut", "salt", "sugar",
                    "turmeric powder", "chilli powder", "coriander powder", "cumin seed", "mustard seed",
                    "rajma masala", "chole masala", "sambar powder"},
                    new double[] {5, 5, 5, 7, 3, 6, 4, 3, 3, 2, 2, 4, 3, 3, 3});
        }
        return 0;
    }

    private static double pick(String name, String[] names, double[] values) {
        for (int i = 0; i < names.length; i++) if (names[i].equals(name)) return values[i];
        return 0;
    }
}
