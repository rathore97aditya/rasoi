package app.rasoi.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Grocery list = what the week's plan needs, minus what the pantry already holds. */
public final class GroceryPlanner {
    private GroceryPlanner() { }

    public static final String[] CATEGORIES = {
            "Vegetables & fruit", "Dairy", "Grains, pulses & bread", "Spices, oil & basics", "Snacks & drinks",
            "Household", "Other"
    };

    public static final class Line {
        public String key;
        public String name;
        public String unit;
        /** Still to buy, in the base unit. 0 = no amount known. */
        public double need;
        /** What to remember when ticked: need, plus what was already bought and cooked this week. */
        public double tickQty;
        public String note = "";
        public String category;
        public boolean ticked;

        /** The same as a shop sells it, in its own base unit. 0 = no amount known. */
        public double buy;
        public String buyUnit = "";
        /** A basic that was marked as running low. */
        public boolean low;

        public String amount() {
            return Units.format(buy, buyUnit);
        }
    }

    public static String normalise(String name) {
        String n = name.toLowerCase(Locale.US).trim().replaceAll("\\s+", " ");
        if (n.endsWith("chillies")) return n.substring(0, n.length() - 2);
        if (n.endsWith("leaves")) return n.substring(0, n.length() - 3) + "f";
        if (n.endsWith("oes")) return n.substring(0, n.length() - 2);
        if (n.length() > 3 && n.endsWith("s") && !n.endsWith("ss")) return n.substring(0, n.length() - 1);
        return n;
    }

    public static String category(String name) {
        String plain = name.toLowerCase(Locale.US).trim();
        int shelf = Catalog.shelf(plain);
        if (shelf < 0) shelf = Catalog.shelf(normalise(plain));
        if (shelf >= 0) return CATEGORIES[shelf];
        String n = " " + normalise(name) + " ";
        if (has(n, "powder", "masala", "seed", " oil ", "salt", "sugar", "jeera", "cumin", "hing",
                "turmeric", "sauce", "vinegar", "bay leaf", "cardamom", "cinnamon", "clove", "black pepper",
                "jaggery", "pickle")) return CATEGORIES[3];
        if (has(n, "milk", "curd", "yogurt", "paneer", "butter", "ghee", "cheese", "cream", "dahi"))
            return n.contains("peanut butter") || n.contains("coconut milk") ? CATEGORIES[6] : CATEGORIES[1];
        if (has(n, "rice", "atta", "flour", "besan", "dal", "rajma", "chana", "chickpea", "poha", "rava",
                "sooji", "oat", "bread", "lentil", "batter", "pasta", "noodle", "quinoa", "sevai", "pav "))
            return CATEGORIES[2];
        if (has(n, "onion", "tomato", "potato", "chilli", "coriander", "ginger", "garlic", "lemon", "lime",
                "carrot", "bean", " pea ", "capsicum", "cauliflower", "gobi", "cabbage", "spinach", "palak",
                "cucumber", "methi", "mint", "curry leaf", "banana", "apple", "fruit", "mango", "brinjal",
                "okra", "bhindi", "mushroom", "beetroot", "gourd", "pumpkin", "corn", "coconut", "vegetable"))
            return CATEGORIES[0];
        return CATEGORIES[6];
    }

    private static boolean has(String haystack, String... needles) {
        for (String needle : needles) if (haystack.contains(needle)) return true;
        return false;
    }

    private static final class Sum {
        String name;
        String unit;
        double qty;
    }

    private static boolean hasAny(Map<String, Double> have) {
        for (double v : have.values()) if (v > 0) return true;
        return false;
    }

    public static List<Line> build(Store store, String monday) {
        // name -> unit -> total needed
        Map<String, Map<String, Sum>> need = new LinkedHashMap<String, Map<String, Sum>>();
        for (PlanEntry p : store.plan(monday, Dates.plusDays(monday, 6))) {
            if (p.recipeId.isEmpty() || Cooking.isCooked(store, p.id)) continue;
            Recipe r = store.recipe(p.recipeId);
            if (r == null) continue;
            double factor = Household.factor(store, p, r);
            if (factor <= 0) continue;
            for (Ingredient i : r.ingredients) {
                String name = normalise(i.name);
                String unit = Units.base(i.unit);
                Map<String, Sum> byUnit = need.get(name);
                if (byUnit == null) need.put(name, byUnit = new LinkedHashMap<String, Sum>());
                // "coriander" with no amount folds into the line that has one.
                String slot = i.qty <= 0 ? "" : unit;
                Sum s = byUnit.get(slot);
                if (s == null) {
                    byUnit.put(slot, s = new Sum());
                    s.name = i.name.trim();
                    s.unit = i.qty <= 0 ? "" : unit;
                }
                if (i.qty > 0) s.qty += Units.toBase(i.qty, i.unit) * factor;
            }
        }
        for (Map<String, Sum> byUnit : need.values()) {
            Sum vague = byUnit.get("");
            if (byUnit.size() > 1 && vague != null && vague.qty == 0) byUnit.remove("");
        }

        // "2 tomato" and "1 cup tomato" become one weight, so stock is only taken off once.
        for (Map.Entry<String, Map<String, Sum>> e : need.entrySet()) {
            Map<String, Sum> byUnit = e.getValue();
            if (byUnit.size() < 2) continue;
            double grams = 0;
            for (Sum s : byUnit.values()) {
                double one = Buy.grams(e.getKey(), s.unit);
                if (one <= 0) {
                    grams = -1;
                    break;
                }
                grams += s.qty * one;
            }
            if (grams <= 0) continue;
            Sum all = new Sum();
            all.name = byUnit.values().iterator().next().name;
            all.unit = "g";
            all.qty = grams;
            byUnit.clear();
            byUnit.put("g", all);
        }

        List<Item> pantry = store.pantry();
        Map<String, Double> cookedFromShopping = Cooking.shortfall(store, monday);
        List<Line> out = new ArrayList<Line>();
        for (Map.Entry<String, Map<String, Sum>> e : need.entrySet()) {
            boolean stocked = false;
            Map<String, Double> have = new LinkedHashMap<String, Double>();
            for (Item item : pantry) {
                Ingredient i = item.ingredient;
                if (!normalise(i.name).equals(e.getKey())) continue;
                if (item.staple) {
                    stocked = true;
                } else {
                    String unit = Units.base(i.unit);
                    Double before = have.get(unit);
                    have.put(unit, (before == null ? 0 : before) + Units.toBase(i.qty, i.unit));
                }
            }
            boolean basic = Staples.basic(e.getKey());
            boolean low = basic && Staples.low(store, e.getKey());
            if (basic && !low) continue;
            if (stocked && !low) continue;
            for (Sum s : e.getValue().values()) {
                double left = s.qty;
                String note = "";
                // What is at home, in the recipe's unit where the two can be compared.
                double at = 0;
                String held = "";
                for (Map.Entry<String, Double> h : have.entrySet()) {
                    if (h.getValue() <= 0) continue;
                    double from = Buy.grams(e.getKey(), h.getKey()), to = Buy.grams(e.getKey(), s.unit);
                    if (h.getKey().equals(s.unit)) at += h.getValue();
                    else if (from > 0 && to > 0) at += h.getValue() * from / to;
                    else continue;
                    if (held.isEmpty()) held = Units.format(h.getValue(), h.getKey());
                }
                if (low) {
                    note = "running low";
                } else if (s.qty <= 0 || Buy.loose(e.getKey())) {
                    if (hasAny(have)) continue;
                } else if (at > 0) {
                    left = s.qty - at;
                    if (left <= 1e-6) continue;
                    note = held + " at home already taken off";
                } else {
                    for (Map.Entry<String, Double> h : have.entrySet()) {
                        if (h.getValue() <= 0) continue;
                        note = "you have " + Units.format(h.getValue(), h.getKey()) + " at home, check";
                        break;
                    }
                }
                Line line = new Line();
                line.key = e.getKey() + "|" + s.unit;
                line.name = s.name;
                line.unit = s.unit;
                line.need = left;
                line.note = note;
                line.category = category(s.name);
                line.low = low;
                shop(line);
                Double cooked = cookedFromShopping.get(line.key);
                line.tickQty = left + (cooked == null ? 0 : cooked);
                double bought = store.bought(monday, line.key);
                line.ticked = bought >= 0 && bought + 1e-6 >= line.tickQty;
                if (bought > 0 && !line.ticked) {
                    line.note = cooked != null && cooked + 1e-6 >= bought
                            ? "what you ticked has been cooked"
                            : "you ticked " + Units.format(bought, s.unit) + ", the plan now needs more";
                }
                out.add(line);
            }
        }
        // Basics marked low that no planned dish uses.
        for (String name : Staples.marked(store)) {
            if (need.containsKey(normalise(name))) continue;
            Line line = new Line();
            line.key = normalise(name) + "|";
            line.name = name;
            line.unit = "";
            line.category = category(name);
            line.low = true;
            line.note = "running low";
            shop(line);
            out.add(line);
        }
        Collections.sort(out, new Comparator<Line>() {
            public int compare(Line a, Line b) { return a.name.compareToIgnoreCase(b.name); }
        });
        return out;
    }

    private static void shop(Line line) {
        Ingredient buy = Buy.amount(line.name, line.unit, line.need);
        // Something that has run low is bought by the pack, whatever this week's spoonfuls add up to.
        if (line.low) {
            Ingredient pack = Packs.pack(line.name);
            if (!Units.base(pack.unit).equals(buy.unit) || Units.toBase(pack.qty, pack.unit) > buy.qty) {
                buy = new Ingredient(line.name, Units.toBase(pack.qty, pack.unit), Units.base(pack.unit));
            }
        }
        line.buy = buy.qty;
        line.buyUnit = buy.unit;
    }

    /** The basics the week's dishes use that are not marked low, so not on the list. */
    public static List<String> assumed(Store store, String monday) {
        Map<String, String> found = new java.util.TreeMap<String, String>();
        for (PlanEntry p : store.plan(monday, Dates.plusDays(monday, 6))) {
            if (p.recipeId.isEmpty() || Cooking.isCooked(store, p.id)) continue;
            Recipe r = store.recipe(p.recipeId);
            if (r == null) continue;
            for (Ingredient i : r.ingredients) {
                if (Staples.basic(i.name) && !Staples.low(store, i.name)) found.put(normalise(i.name), i.name.trim());
            }
        }
        return new ArrayList<String>(found.values());
    }

    /** Plain text for WhatsApp and friends. Ticked lines are left out. */
    public static String shareText(Store store, String monday) {
        StringBuilder sb = new StringBuilder("Groceries, week of " + Dates.label(monday, "d MMM") + "\n");
        List<Line> lines = build(store, monday);
        for (String category : CATEGORIES) {
            StringBuilder part = new StringBuilder();
            for (Line l : lines) {
                if (l.ticked || !l.category.equals(category)) continue;
                part.append("- ").append(l.name);
                if (!l.amount().isEmpty()) part.append(": ").append(l.amount());
                part.append('\n');
            }
            for (Item x : store.extras()) {
                if (x.done || !category(x.ingredient.name).equals(category)) continue;
                part.append("- ").append(IngredientParser.format(x.ingredient)).append('\n');
            }
            if (part.length() > 0) sb.append('\n').append(category).append('\n').append(part);
        }
        return sb.toString();
    }
}
