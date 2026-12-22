package app.rasoi.core;

import org.json.JSONException;

/** Starter recipes (all vegetarian, no egg) and pantry basics. Everything is editable. */
public final class Seed {
    private Seed() { }

    public static void apply(Store store) throws JSONException {
        recipe(store, "poha", "Poha", "B",
                "1.5 cup poha\n1 onion\n1 potato\n2 tbsp peanuts\n2 green chilli\n10 curry leaves\n1 tsp mustard seeds\n0.5 tsp turmeric powder\n1 tbsp oil\nsalt\n1 lemon\ncoriander",
                "Rinse poha and drain. Temper mustard seeds, peanuts, curry leaves and chilli. Cook onion and potato with turmeric. Add poha and salt, cover 3 minutes. Finish with lemon and coriander.");
        recipe(store, "upma", "Vegetable upma", "B",
                "1 cup rava\n1 onion\n1 carrot\n0.25 cup peas\n1 tsp mustard seeds\n10 curry leaves\n2 green chilli\n1 tbsp ghee\nsalt",
                "Roast rava and set aside. Temper, saute vegetables, add 2.5 cups water and salt, then stir in rava and cover.");
        recipe(store, "chilla", "Besan chilla", "B",
                "1 cup besan\n1 onion\n1 tomato\n1 green chilli\n0.25 tsp turmeric powder\n2 tbsp oil\nsalt\ncoriander",
                "Whisk besan with water into a thin batter, add the chopped vegetables and spices, and cook like pancakes.");
        recipe(store, "paratha", "Aloo paratha with curd", "BD",
                "2 cup atta\n4 potato\n1 green chilli\n0.5 tsp chilli powder\n2 tbsp ghee\n200 g curd\nsalt\ncoriander",
                "Boil and mash potatoes with spices. Stuff into dough, roll and cook with ghee. Serve with curd.");
        recipe(store, "idli", "Idli or dosa (ready batter)", "BD",
                "500 g idli batter\n1 onion\n1 tomato\n0.5 cup toor dal\n1 tbsp sambar powder\nsalt",
                "Steam idlis or make dosas. Cook dal soft and simmer with vegetables and sambar powder.");
        recipe(store, "oats", "Fruit and curd oats", "B",
                "1 cup oats\n200 g curd\n1 banana\n1 apple\n1 tbsp honey",
                "Soak oats in curd for ten minutes (or overnight) and top with fruit.");
        recipe(store, "dal", "Dal tadka", "LD",
                "1 cup toor dal\n1 onion\n2 tomato\n5 clove garlic\n1 tsp cumin seeds\n0.5 tsp turmeric powder\n0.5 tsp chilli powder\n1 tbsp ghee\nsalt\ncoriander",
                "Pressure cook dal with turmeric. Make a tadka of ghee, cumin, garlic, onion and tomato and pour it in.");
        recipe(store, "rajma", "Rajma", "LD",
                "1 cup rajma\n2 onion\n3 tomato\n1 inch ginger\n5 clove garlic\n1 tbsp rajma masala\n1 tbsp oil\nsalt",
                "Soak rajma overnight and pressure cook. Cook the onion, ginger, garlic and tomato masala, add rajma and simmer.");
        recipe(store, "chole", "Chole", "LD",
                "1 cup chickpeas\n2 onion\n2 tomato\n1 inch ginger\n5 clove garlic\n1 tbsp chole masala\n1 tbsp oil\nsalt",
                "Soak chickpeas overnight and pressure cook. Simmer in the onion and tomato masala.");
        recipe(store, "rice", "Jeera rice", "LD",
                "1 cup basmati rice\n1 tsp cumin seeds\n1 tbsp ghee\nsalt",
                "Temper cumin in ghee, add washed rice, salt and 2 cups water, and cook covered.");
        recipe(store, "roti", "Roti", "LD",
                "1.5 cup atta\n1 tbsp ghee\nsalt",
                "Knead a soft dough, rest 20 minutes, roll and cook on a hot tawa.");
        recipe(store, "bhurji", "Paneer bhurji", "BD",
                "200 g paneer\n2 onion\n2 tomato\n1 capsicum\n2 green chilli\n0.5 tsp turmeric powder\n1 tbsp butter\nsalt\ncoriander",
                "Saute onion, chilli, capsicum and tomato with spices, then crumble in the paneer.");
        recipe(store, "gobi", "Aloo gobi", "LD",
                "1 cauliflower\n2 potato\n1 onion\n1 tomato\n1 inch ginger\n1 tsp cumin seeds\n0.5 tsp turmeric powder\n1 tsp coriander powder\n2 tbsp oil\nsalt",
                "Temper cumin, add onion, ginger and tomato, then the potato and cauliflower. Cover and cook until soft.");
        recipe(store, "khichdi", "Moong dal khichdi", "LD",
                "0.5 cup rice\n0.5 cup moong dal\n1 carrot\n0.25 cup peas\n1 tsp cumin seeds\n0.5 tsp turmeric powder\n1 tbsp ghee\nsalt",
                "Temper cumin in ghee, add everything with 4 cups water and pressure cook for 3 whistles.");
        recipe(store, "curdrice", "Curd rice", "LD",
                "1 cup rice\n300 g curd\n100 ml milk\n1 tsp mustard seeds\n10 curry leaves\n1 green chilli\n1 tbsp oil\nsalt",
                "Mash soft rice with curd and milk and pour the tempering over it.");

        addSides(store);

        for (String basic : new String[] {"salt", "oil", "turmeric powder", "chilli powder",
                "cumin seeds", "mustard seeds"}) {
            store.seed("seed-pantry-" + basic.replace(' ', '-'), "pantry",
                    Store.encode(new Ingredient(basic, 0, "")));
        }
    }

    /** The everyday sides offered with a meal. */
    public static final String[] QUICK_SIDES = {"Curd", "Salad", "Fruit"};

    /**
     * Adds the everyday sides, also to data made before they existed. One that was deleted stays
     * deleted, and a recipe of the same name is left as the only one.
     */
    public static void addSides(Store store) throws JSONException {
        side(store, "side-curd", QUICK_SIDES[0], "200 g curd", "Set out a bowl of curd.");
        side(store, "side-salad", QUICK_SIDES[1], "1 cucumber\n1 tomato\n1 onion\n0.5 lemon",
                "Slice, then add salt and lemon.");
        side(store, "side-fruit", QUICK_SIDES[2], "", "Whatever fruit is at home.");
    }

    private static void side(Store store, String id, String name, String ingredients, String method)
            throws JSONException {
        for (Recipe r : store.recipes()) if (r.name.trim().equalsIgnoreCase(name)) return;
        Recipe r = new Recipe();
        r.name = name;
        r.meals = "BLD";
        r.ingredients = IngredientParser.parseAll(ingredients);
        r.method = method;
        r.side = true;
        store.seed("seed-" + id, "recipe", Store.encode(r));
    }

    private static void recipe(Store store, String id, String name, String meals, String ingredients,
                               String method) throws JSONException {
        Recipe r = new Recipe();
        r.name = name;
        r.meals = meals;
        r.ingredients = IngredientParser.parseAll(ingredients);
        r.method = method;
        r.side = Recipe.looksLikeSide(name);
        store.seed("seed-" + id, "recipe", Store.encode(r));
    }
}
