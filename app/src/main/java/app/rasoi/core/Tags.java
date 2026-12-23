package app.rasoi.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Three tags for a dish, each out of 5: healthier, easier and taste. Healthier comes from the
 * nutrition estimate, easier from the time and what has to be bought, and taste from a public score
 * until one of you rates the dish yourself.
 */
public final class Tags {
    private Tags() { }

    /** A score at or above this counts for the Healthier, Easy and Tasty filters. */
    public static final double GOOD = 3.95;

    // ---- healthier ----

    /** 1 to 5 from one serving's protein, fibre and calories, or 0 when it cannot be worked out. */
    public static int health(Recipe recipe) {
        Nutrition.Result n = Nutrition.serving(recipe);
        if (!n.known()) return 0;
        double protein = 100 * n.protein / n.kcal, fibre = 100 * n.fibre / n.kcal;
        double score = 1 + 2 * Math.min(protein / 6, 1) + Math.min(fibre / 3, 1)
                + Math.max(0, Math.min((700 - n.kcal) / 350, 1));
        return (int) Math.round(score);
    }

    /** "High protein, light", or "". */
    public static String healthWords(Recipe recipe) {
        Nutrition.Result n = Nutrition.serving(recipe);
        if (!n.known()) return "";
        List<String> words = new ArrayList<String>();
        if (n.protein >= 20 || 100 * n.protein / n.kcal >= 5.5) words.add("high protein");
        if (n.kcal <= 350) words.add("light");
        if (n.fibre >= 8) words.add("high fibre");
        return join(words);
    }

    // ---- easier ----

    /** Kitchen time in minutes for the dishes that came with the app; an estimate, not a timing. */
    private static final Object[][] MINUTES = {
            {"aglio olio", 20}, {"aloo gobi", 35}, {"aloo paratha with curd", 45}, {"aloo pyaaz lachha paratha", 50},
            {"aloo sandwich", 20}, {"appe", 30}, {"avocado toast", 10}, {"baingan bharta", 45},
            {"bambino vermicelli", 20}, {"besan chilla", 20}, {"bhindi", 30}, {"biryani pulao", 45},
            {"butter garlic potato fries (air fryer)", 30}, {"butter garlic soya chunks", 30}, {"chhole salad", 15},
            {"chia seed pudding", 5}, {"chilli paneer fried rice", 45}, {"chole", 50}, {"chowmein", 30},
            {"creamy coriander soya", 40}, {"curd", 1}, {"curd rice", 15}, {"dal tadka", 35}, {"dum aloo sabzi", 50},
            {"falafel and hummus wrap", 45}, {"fruit", 5}, {"fruit and curd oats", 10},
            {"fruit and yogurt protein bowl", 10}, {"fruit custard with makhane", 30}, {"grilled cheese", 10},
            {"herb rice with paneer steak", 50}, {"high-protein aloo tikki chaat", 45}, {"high-protein apple salad", 10},
            {"hot and sour soup", 30}, {"idli or dosa (ready batter)", 20}, {"jeera rice", 25}, {"kala chana soup", 40},
            {"kale chane", 45}, {"kali masoor dal", 45}, {"manchurian and rice", 55}, {"mexican lasagna", 60},
            {"mix sauce pasta", 30}, {"momos", 60}, {"moong dal cheela", 25}, {"moong dal khichdi", 30},
            {"moong dal masala baati", 75}, {"mushroom and cheese sandwich", 20}, {"mushroom matar sabzi", 35},
            {"mushroom yakhni", 40}, {"oats khichdi", 25}, {"one pot ragda chaat", 45}, {"paneer bhurji", 20},
            {"paneer butter masala", 45}, {"paneer sandwich", 15}, {"paneer sub", 20}, {"paneer tikka salad", 30},
            {"paneer tikka wrap", 40}, {"peanut butter and bread", 5}, {"poha", 20}, {"quesadilla", 20},
            {"quinoa pulao", 30}, {"rajma", 50}, {"rajma burger", 45}, {"rajma chawal", 55}, {"red sauce pasta", 30},
            {"roti", 30}, {"salad", 10}, {"soya chaap", 45}, {"soya keema sabzi", 35}, {"sprouts chana salad", 10},
            {"tamatar ka bharta", 25}, {"tomato basil soup with grilled cheese", 35}, {"uttapam", 25},
            {"vegetable upma", 25}, {"white sauce pasta", 30}};

    /** Things that cost more or are harder to find: 2 for a special trip or order, 1 for a bit dearer. */
    private static final Object[][] EXTRAS = {
            {"avocado", 2}, {"quinoa", 2}, {"tahini", 2}, {"lasagna sheet", 2}, {"tortilla", 2}, {"dragon fruit", 2},
            {"protein powder", 2}, {"soya chaap", 2}, {"chia seed", 2}, {"paneer", 1}, {"cheese", 1}, {"cream", 1},
            {"mushroom", 1}, {"broccoli", 1}, {"makhana", 1}, {"peanut butter", 1}, {"cocoa powder", 1},
            {"sub roll", 1}, {"burger bun", 1}, {"basil", 1}, {"olive oil", 1}};

    public static final class Ease {
        /** 1 to 5, where 5 is the easiest. */
        public int score;
        public int minutes;
        /** True when the minutes are ones you set, not our estimate. */
        public boolean own;
        /** Ingredients to have in, leaving out salt, oil and spices. */
        public int things;
        /** The dearer or harder to find ones. */
        public final List<String> extras = new ArrayList<String>();
        public boolean soak;
    }

    /** Longest cooking time that can be set, in minutes. */
    public static final int LONGEST = 600;

    /** The minutes set at home for a dish, or 0 to go by the estimate. */
    public static int time(Store store, String recipeId) {
        JSONObject o = recipeId == null ? null : store.data("cooktime:" + recipeId);
        int minutes = o == null ? 0 : o.optInt("minutes");
        return minutes >= 1 && minutes <= LONGEST ? minutes : 0;
    }

    /** One time per dish for the household; 0 goes back to the estimate. */
    public static void setTime(Store store, String recipeId, int minutes) throws JSONException {
        store.put("cooktime:" + recipeId, "cooktime",
                new JSONObject().put("minutes", Math.max(0, Math.min(LONGEST, minutes))), false);
    }

    /** Easier, by the time set at home if there is one. */
    public static Ease ease(Store store, Recipe recipe) {
        return ease(recipe, time(store, recipe.id));
    }

    /** Easier, going by the estimated time. */
    public static Ease ease(Recipe recipe) {
        return ease(recipe, 0);
    }

    private static Ease ease(Recipe recipe, int set) {
        Ease e = new Ease();
        String method = recipe.method.toLowerCase(Locale.US);
        e.soak = method.contains("soak");
        int weight = 0;
        for (Ingredient i : recipe.ingredients) {
            String name = i.name.toLowerCase(Locale.US).trim();
            for (Object[] extra : EXTRAS) {
                String word = (String) extra[0];
                if (name.matches(".*\\b" + word + "s?\\b.*") && !(word.equals("cream") && name.contains("ice"))) {
                    weight += (Integer) extra[1];
                    e.extras.add(i.name);
                    break;
                }
            }
            if (!Staples.basic(GroceryPlanner.normalise(i.name))) e.things++;
        }
        for (Object[] m : MINUTES) {
            if (m[0].equals(recipe.name.trim().toLowerCase(Locale.US))) e.minutes = (Integer) m[1];
        }
        // Your own recipes: from how much goes in and how many steps there are.
        if (e.minutes == 0) {
            int steps = method.isEmpty() ? 0 : method.split("[.\n]+").length;
            e.minutes = 5 * Math.max(2, Math.min(12, (e.things + 2 * steps) / 2));
        }
        if (set > 0) {
            e.minutes = set;
            e.own = true;
        }
        double effort = e.minutes / 20.0 + Math.max(0, e.things - 5) * 0.2 + weight * 0.5 + (e.soak ? 0.5 : 0);
        e.score = (int) Math.max(1, Math.min(5, Math.round(6 - effort)));
        return e;
    }

    // ---- taste ----

    /**
     * TasteAtlas readers' scores out of 5, read on 23 December 2026. The third value is the dish the
     * score belongs to when that is only close to ours, and "" when it is the same dish.
     */
    private static final Object[][] PUBLIC = {
            {"aglio olio", 4.0, ""}, {"aloo gobi", 4.0, ""}, {"aloo paratha with curd", 4.1, ""},
            {"avocado toast", 3.8, ""}, {"baingan bharta", 3.9, ""}, {"chole", 4.0, ""}, {"curd rice", 3.4, ""},
            {"dal tadka", 4.2, ""}, {"dum aloo sabzi", 3.8, ""}, {"grilled cheese", 4.0, ""}, {"jeera rice", 3.9, ""},
            {"moong dal khichdi", 3.4, ""}, {"paneer butter masala", 4.2, ""}, {"rajma", 4.1, ""},
            {"rajma chawal", 4.1, ""}, {"roti", 4.1, ""}, {"uttapam", 3.8, ""}, {"vegetable upma", 3.4, ""},
            {"aloo pyaaz lachha paratha", 4.0, "Laccha paratha"}, {"bhindi", 3.5, "Bhindi do pyaza"},
            {"biryani pulao", 4.1, "Biryani"}, {"chilli paneer fried rice", 4.2, "Chilli paneer"},
            {"high-protein aloo tikki chaat", 4.0, "Aloo tikki"}, {"idli or dosa (ready batter)", 3.9, "Idli and dosa"},
            {"kali masoor dal", 4.1, "Dal"}, {"manchurian and rice", 4.1, "Gobi manchurian"},
            {"moong dal cheela", 3.9, "Pesara dosa"}, {"moong dal masala baati", 3.3, "Baati"},
            {"oats khichdi", 3.4, "Khichdi"}, {"one pot ragda chaat", 3.7, "Ragda pattice"},
            {"paneer tikka salad", 4.1, "Paneer tikka"}, {"paneer tikka wrap", 3.7, "Paneer kathi roll"},
            {"red sauce pasta", 4.0, "Penne all'arrabbiata"}};

    public static final class Public {
        public final double score;
        /** "" when the score is for this very dish. */
        public final String like;

        Public(double score, String like) {
            this.score = score;
            this.like = like;
        }
    }

    /** The public score for a dish of this name, or null if none was found. */
    public static Public published(String name) {
        String n = name.trim().toLowerCase(Locale.US);
        for (Object[] p : PUBLIC) if (p[0].equals(n)) return new Public((Double) p[1], (String) p[2]);
        return null;
    }

    private static String id(String person, String recipeId) {
        return "taste:" + (person.isEmpty() ? "shared" : person) + ":" + recipeId;
    }

    /** The stars one person gave, 1 to 5, or 0. */
    public static int rating(Store store, String person, String recipeId) {
        JSONObject o = store.data(id(person, recipeId));
        int stars = o == null ? 0 : o.optInt("stars");
        return stars >= 1 && stars <= 5 ? stars : 0;
    }

    /** 0 takes the rating back. */
    public static void rate(Store store, String person, String recipeId, int stars) throws JSONException {
        store.put(id(person, recipeId), "taste", new JSONObject().put("stars", Math.max(0, Math.min(5, stars))), false);
    }

    /** Everyone's own stars for a dish, by person id ("shared" on a phone with no name set). */
    public static Map<String, Integer> ratings(Store store, String recipeId) {
        Map<String, Integer> out = new LinkedHashMap<String, Integer>();
        for (String person : new String[] {"person:1", "person:2", ""}) {
            int stars = rating(store, person, recipeId);
            if (stars > 0) out.put(person.isEmpty() ? "shared" : person, stars);
        }
        return out;
    }

    /** Your own stars (averaged if both of you rated) once anyone has, else the public score, else 0. */
    public static double taste(Store store, Recipe recipe) {
        Map<String, Integer> own = recipe.id == null ? null : ratings(store, recipe.id);
        if (own != null && !own.isEmpty()) {
            double sum = 0;
            for (int stars : own.values()) sum += stars;
            return sum / own.size();
        }
        Public p = published(recipe.name);
        return p == null ? 0 : p.score;
    }

    /** "★ 4.2", "★ ~4.1" for a score borrowed from a close dish, or "". */
    public static String stars(Store store, Recipe recipe) {
        double t = taste(store, recipe);
        if (t == 0) return "";
        Public p = published(recipe.name);
        boolean borrowed = ratings(store, recipe.id).isEmpty() && p != null && !p.like.isEmpty();
        String number = t == Math.rint(t) ? String.valueOf((int) t) : String.format(Locale.US, "%.1f", t);
        return "★ " + (borrowed ? "~" : "") + number;
    }

    /** Words a search can find a dish by. */
    public static String words(Store store, Recipe recipe) {
        StringBuilder out = new StringBuilder();
        if (health(recipe) >= GOOD) out.append(" healthy healthier");
        out.append(' ').append(healthWords(recipe));
        Ease e = ease(store, recipe);
        if (e.score >= GOOD) out.append(" easy easier");
        if (e.minutes <= 20) out.append(" quick");
        if (taste(store, recipe) >= GOOD) out.append(" tasty");
        return out.toString();
    }

    private static String join(List<String> words) {
        StringBuilder s = new StringBuilder();
        for (String w : words) s.append(s.length() == 0 ? "" : ", ").append(w);
        return s.toString();
    }
}
