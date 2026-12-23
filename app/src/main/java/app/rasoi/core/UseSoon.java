package app.rasoi.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Fresh food that has been at home longer than it usually keeps, and your own recipes that use it.
 * The days are rules of thumb for a fridge, not use-by dates: only you can see the food itself.
 */
public final class UseSoon {
    private UseSoon() { }

    private static final long DAY = 24 * 60 * 60 * 1000L;
    /** After this many times its usual life, food is to be checked, not cooked. */
    private static final int TOO_OLD = 3;

    /** Words of a normalised name; the longest one found decides. 0 = keeps too long to matter. */
    private static final Object[][] KEEPS = {
            // leaves
            {"spinach", 3}, {"coriander", 3}, {"methi", 3}, {"mint", 3}, {"lettuce", 3}, {"spring onion", 3},
            {"saag", 3}, {"leaf", 3}, {"greens", 3}, {"curry leaf", 7}, {"mushroom", 3},
            // dairy; anything not named here (butter, ghee, cheese) is left alone
            {"milk", 4}, {"curd", 4}, {"paneer", 4}, {"buttermilk", 4}, {"lassi", 4}, {"cream", 4}, {"tofu", 4},
            {"khoya", 4}, {"condensed milk", 0}, {"cheese", 0},
            // fruit
            {"banana", 4}, {"strawberry", 3}, {"apple", 21}, {"orange", 14}, {"sweet lime", 14},
            {"pomegranate", 14}, {"watermelon", 10}, {"pineapple", 5}, {"coconut", 0},
            // vegetables that outlast the rest
            {"onion", 0}, {"potato", 0}, {"sweet potato", 14}, {"garlic", 0}, {"ginger", 21}, {"pumpkin", 21},
            {"arbi", 14}, {"lemon", 14}, {"lime", 14}, {"amla", 14}, {"carrot", 14}, {"beetroot", 14},
            {"cabbage", 14}, {"radish", 10}, {"green chilli", 10}};
    private static final int VEGETABLE = 6;

    /** One item that has been at home a while. */
    public static final class Flag {
        public Item item;
        /** Whole days since the oldest of it came home. */
        public int days;
        int keeps;

        /** So long past its time that it should be looked at before anything else. */
        public boolean tooOld() {
            return days >= keeps * TOO_OLD;
        }

        public String age() {
            return "about " + days + " days at home";
        }
    }

    /** A recipe, and which of the flagged items it uses. */
    public static final class Idea {
        public Recipe recipe;
        public final List<String> uses = new ArrayList<String>();
        /** How many of those it uses in a measured amount, not as a garnish. */
        int measured;
        int missing;
    }

    private static String key(String name) {
        return GroceryPlanner.normalise(Names.canonical(name, Collections.<String>emptyList()));
    }

    /** Roughly how many days it keeps, or 0 for things that are not worth watching. */
    public static int keepDays(String name) {
        String plain = key(name);
        String category = GroceryPlanner.category(plain);
        boolean vegetable = category.equals(GroceryPlanner.CATEGORIES[0]);
        if (!vegetable && !category.equals(GroceryPlanner.CATEGORIES[1])) return 0;
        String n = " " + plain + " ";
        String all = " " + name.toLowerCase(Locale.US) + " ";
        for (String kept : new String[] {" frozen ", " dried ", " dry ", " canned ", " tinned ", " paste "}) {
            if (all.contains(kept)) return 0;
        }
        String best = "";
        int days = vegetable ? VEGETABLE : 0;
        for (Object[] row : KEEPS) {
            String word = (String) row[0];
            if (word.length() > best.length() && n.contains(" " + word + " ")) {
                best = word;
                days = (Integer) row[1];
            }
        }
        return days;
    }

    /**
     * When the oldest of what is left came home. An item keeps its first date while bills, ticks and
     * "+" add to it, so those are counted as separate arrivals, and the oldest is taken to be used first.
     */
    private static long since(Item item, List<Rec> ledger) {
        double left = Units.toBase(item.ingredient.qty, item.ingredient.unit);
        for (Rec r : ledger) {
            JSONArray uses = r.data.optJSONArray("uses");
            for (int i = 0; uses != null && i < uses.length(); i++) {
                JSONObject u = uses.optJSONObject(i);
                if (u == null || !u.optString("item").equals(item.id) || u.optLong("stamp") != item.stamp) continue;
                left += Math.min(0, u.optDouble("qty", 0)); // what was added is negative
            }
            if (left <= 1e-6) return r.updatedAt;
        }
        return item.stamp;
    }

    /** What to use first: the most overdue on top, and things too old to trust at the end. */
    public static List<Flag> flagged(Store store, long now) {
        List<Rec> ledger = store.live("bought");
        Collections.sort(ledger, new Comparator<Rec>() {
            public int compare(Rec a, Rec b) { return Long.compare(b.updatedAt, a.updatedAt); }
        });
        List<Flag> out = new ArrayList<Flag>();
        for (Item item : store.pantry()) {
            if (item.staple || item.usedUp()) continue;
            int keeps = keepDays(item.ingredient.name);
            if (keeps == 0) continue;
            long days = (now - since(item, ledger)) / DAY;
            if (days < keeps) continue;
            Flag f = new Flag();
            f.item = item;
            f.days = (int) days;
            f.keeps = keeps;
            out.add(f);
        }
        Collections.sort(out, new Comparator<Flag>() {
            public int compare(Flag a, Flag b) {
                if (a.tooOld() != b.tooOld()) return a.tooOld() ? 1 : -1;
                return (b.days - b.keeps) - (a.days - a.keeps);
            }
        });
        return out;
    }

    /** Your recipes that use the most of what is flagged, best first. Nothing too old is cooked. */
    public static List<Idea> recipes(Store store, List<Flag> flags, int limit) {
        List<String> soon = new ArrayList<String>(), home = new ArrayList<String>();
        for (Flag f : flags) if (!f.tooOld()) soon.add(key(f.item.ingredient.name));
        for (Item item : store.pantry()) if (!item.usedUp()) home.add(key(item.ingredient.name));
        List<Idea> out = new ArrayList<Idea>();
        for (Recipe r : store.recipes()) {
            if (!Suggester.vegetarian(r)) continue;
            Idea idea = new Idea();
            idea.recipe = r;
            List<String> seen = new ArrayList<String>();
            for (Ingredient i : r.ingredients) {
                String name = key(i.name);
                if (seen.contains(name)) continue;
                seen.add(name);
                if (soon.contains(name)) {
                    idea.uses.add(i.name);
                    if (i.qty > 0) idea.measured++;
                } else if (i.qty > 0 && !home.contains(name)) {
                    idea.missing++;
                }
            }
            if (!idea.uses.isEmpty()) out.add(idea);
        }
        // The sort keeps the order of equals, which is by name.
        Collections.sort(out, new Comparator<Idea>() {
            public int compare(Idea a, Idea b) {
                if (a.uses.size() != b.uses.size()) return b.uses.size() - a.uses.size();
                if (a.measured != b.measured) return b.measured - a.measured;
                if (a.recipe.side != b.recipe.side) return a.recipe.side ? 1 : -1;
                return a.missing - b.missing;
            }
        });
        return out.size() > limit ? new ArrayList<Idea>(out.subList(0, limit)) : out;
    }
}
