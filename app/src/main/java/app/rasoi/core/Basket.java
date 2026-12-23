package app.rasoi.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Ticking "To buy": the amount goes into the kitchen, and a "got" record remembers what was added,
 * so unticking takes it back and a bill for the same shopping does not count it a second time.
 */
public final class Basket {
    private Basket() { }

    private static final long DAY = 24 * 60 * 60 * 1000L;
    /** A bill that arrives this soon after a tick is taken to be the same shopping. */
    static final long SAME_SHOPPING = 2 * DAY;
    /** How long a ticked item stays listed, ready to be unticked. */
    static final long LISTED = 7 * DAY;

    /** One ticked item. */
    public static final class Got {
        public String id;
        public String name;
        /** Such as "500 g", or "" when no amount is known. */
        public String amount = "";
        long at;
    }

    /** What a bill's item has already been given credit for by earlier ticks. */
    static final class Claim {
        /** In the base unit of the bought item. */
        double qty;
        /** Where the last of those ticks put its stock, or "". */
        String item = "";
    }

    public static void tick(Store store, String week, GroceryPlanner.Line line) throws JSONException {
        String id = free(store, "got:" + week + ":" + line.key + ":");
        // A line without an amount ("coriander") counts as one of it, as a typed item does.
        // What was bought is the shop amount. A line without one ("salt") counts as one of it.
        double qty = line.buy > 0 ? line.buy : 1;
        String unit = line.buy > 0 ? line.buyUnit : "";
        // Added to what is already kept, in its unit: 500 g of onion joins "3 onion" as five more.
        String normal = GroceryPlanner.normalise(line.name), theirs = null;
        for (Item item : store.pantry()) {
            if (item.staple || !GroceryPlanner.normalise(item.ingredient.name).equals(normal)) continue;
            String kept = Units.base(item.ingredient.unit);
            if (kept.equals(unit)) {
                theirs = null;
                break;
            }
            if (Buy.grams(normal, kept) > 0 && Buy.grams(normal, unit) > 0) theirs = kept;
        }
        if (theirs != null) {
            qty = qty * Buy.grams(normal, unit) / Buy.grams(normal, theirs);
            unit = theirs;
        }
        qty = whole(qty, unit);
        JSONObject got = stock(store, id, line.name, unit, qty);
        if (line.low) {
            got.put("low", true);
            Staples.set(store, line.name, false);
        }
        store.put(id, "got", got, false);
    }

    public static void tickExtra(Store store, Item extra) throws JSONException {
        Ingredient i = extra.ingredient;
        String unit = Units.base(i.unit);
        double qty = i.qty > 0 ? Units.toBase(i.qty, i.unit) : 1;
        String id = free(store, "got:x:" + extra.id + ":");
        JSONObject got = stock(store, id, i.name, unit, qty).put("extra", extra.id);
        store.put(id, "got", got, false);
        store.saveExtra(extra.id, i, true);
    }

    /**
     * The next unused id. Unticked ones are not reused, so a new tick never revives old entries, and
     * two phones ticking the same line offline pick the same id and count it once.
     */
    private static String free(Store store, String prefix) {
        int n = 0;
        while (store.has(prefix + n)) n++;
        return prefix + n;
    }

    /** Shop amounts are whole grams and whole pieces, as the list shows them. */
    private static double whole(double qty, String unit) {
        return unit.equals("tsp") || unit.equals("cup") ? qty : Math.ceil(qty - 1e-6);
    }

    /** Puts the amount into the kitchen and returns the "got" record describing where it went. */
    private static JSONObject stock(Store store, String gotId, String name, String unit, double qty)
            throws JSONException {
        JSONObject got = new JSONObject().put("name", name).put("qty", qty).put("unit", unit)
                .put("at", store.now());
        String normal = GroceryPlanner.normalise(name);
        Item target = null;
        for (Item item : store.pantry()) {
            if (!GroceryPlanner.normalise(item.ingredient.name).equals(normal)) continue;
            if (item.staple) return got.put("item", "");
            if (target == null && Units.base(item.ingredient.unit).equals(unit)) target = item;
        }
        if (target != null) {
            use(store, "bought:" + gotId, target, -qty);
            return got.put("item", target.id);
        }
        String id = "pantry:" + gotId;
        double shown = qty;
        String shownUnit = unit;
        if (qty >= 1000 && (unit.equals("g") || unit.equals("ml"))) {
            shown = qty / 1000;
            shownUnit = unit.equals("g") ? "kg" : "l";
        }
        store.savePantry(id, new Ingredient(name, shown, shownUnit));
        return got.put("item", id).put("own", true).put("stamp", stamp(store, id));
    }

    /** A ledger entry: positive takes from the item, negative adds to it (in its base unit). */
    static void use(Store store, String recordId, Item item, double qty) throws JSONException {
        JSONObject use = new JSONObject().put("item", item.id).put("stamp", item.stamp).put("qty", qty);
        store.put(recordId, "bought",
                new JSONObject().put("name", item.ingredient.name).put("uses", new JSONArray().put(use)), false);
    }

    private static Item pantryItem(Store store, String id) {
        for (Item item : store.pantry()) if (item.id.equals(id)) return item;
        return null;
    }

    private static long stamp(Store store, String id) {
        Item item = pantryItem(store, id);
        return item == null ? 0 : item.stamp;
    }

    /** False once the item this tick added to has been removed from the kitchen. */
    private static boolean stillThere(Store store, JSONObject got) {
        String item = got.optString("item");
        return item.isEmpty() || store.data(item) != null;
    }

    /** Takes back what a tick put into the kitchen. */
    private static void takeBack(Store store, String gotId, JSONObject got) throws JSONException {
        Item item = pantryItem(store, got.optString("item"));
        if (item == null) return;
        if (!got.optBoolean("own")) {
            store.delete("bought:" + gotId);
            return;
        }
        // The item this tick made goes, unless something else has been counted against it since.
        if (item.stamp == got.optLong("stamp") && !used(store, item)) {
            store.delete(item.id);
            return;
        }
        double qty = got.optDouble("qty", 0);
        String theirs = Units.base(item.ingredient.unit);
        String unit = got.optString("unit");
        double rate = rate(got.optString("name"), unit, theirs);
        if (rate > 0) use(store, "bought:un:" + gotId, item, qty * rate);
    }

    private static boolean used(Store store, Item item) {
        List<Rec> ledger = new ArrayList<Rec>(store.live("cooked"));
        ledger.addAll(store.live("bought"));
        for (Rec r : ledger) {
            JSONArray uses = r.data.optJSONArray("uses");
            for (int i = 0; uses != null && i < uses.length(); i++) {
                JSONObject u = uses.optJSONObject(i);
                if (u != null && u.optString("item").equals(item.id) && u.optLong("stamp") == item.stamp) return true;
            }
        }
        return false;
    }

    /** How many of unit {@code to} make one of unit {@code from}, or 0 when we cannot say. */
    static double rate(String name, String from, String to) {
        if (from.equals(to)) return 1;
        double a = Estimates.grams(name, from), b = Estimates.grams(name, to);
        return a == 0 || b == 0 ? 0 : a / b;
    }

    public static void untick(Store store, Got g) throws JSONException {
        if (g.id.startsWith("tick:")) {
            store.delete(g.id);
            return;
        }
        if (g.id.startsWith("extra:")) {
            String id = g.id.substring("extra:".length());
            for (Item x : store.extras()) if (x.id.equals(id)) store.saveExtra(id, x.ingredient, false);
            return;
        }
        JSONObject got = store.data(g.id);
        if (got == null) return;
        takeBack(store, g.id, got);
        store.delete(g.id);
        if (got.optBoolean("low")) Staples.set(store, got.optString("name"), true);
        String extra = got.optString("extra");
        for (Item x : store.extras()) if (x.id.equals(extra)) store.saveExtra(x.id, x.ingredient, false);
    }

    /** Recently ticked items, newest first. */
    public static List<Got> ticked(Store store, String thisMonday) {
        List<Got> out = new ArrayList<Got>();
        List<String> extrasSeen = new ArrayList<String>();
        long since = store.now() - LISTED;
        for (Rec r : store.live("got")) {
            String extra = r.data.optString("extra");
            if (!extra.isEmpty()) extrasSeen.add(extra);
            if (r.data.optBoolean("billed") || r.data.optLong("at") < since || !stillThere(store, r.data)) continue;
            out.add(got(r.id, r.data.optString("name"),
                    Units.format(r.data.optDouble("qty", 0), r.data.optString("unit")), r.data.optLong("at")));
        }
        // Ticks made before ticking added to the kitchen.
        for (Rec r : store.live("tick")) {
            String week = r.data.optString("week"), key = r.data.optString("key");
            int bar = key.lastIndexOf('|');
            if (week.compareTo(thisMonday) < 0 || bar < 0) continue;
            out.add(got(r.id, key.substring(0, bar),
                    Units.format(r.data.optDouble("qty", 0), key.substring(bar + 1)), r.updatedAt));
        }
        for (Item x : store.extras()) {
            if (!x.done || extrasSeen.contains(x.id) || x.stamp < since) continue;
            Ingredient i = x.ingredient;
            out.add(got("extra:" + x.id, i.name,
                    Units.format(Units.toBase(i.qty, i.unit), Units.base(i.unit)), x.stamp));
        }
        Collections.sort(out, new Comparator<Got>() {
            public int compare(Got a, Got b) { return a.at > b.at ? -1 : a.at < b.at ? 1 : a.name.compareTo(b.name); }
        });
        return out;
    }

    private static Got got(String id, String name, String amount, long at) {
        Got g = new Got();
        g.id = id;
        g.name = name;
        g.amount = amount;
        g.at = at;
        return g;
    }

    private static boolean recent(Store store, Rec r, String normal) {
        return !r.data.optBoolean("billed") && r.data.optLong("at") >= store.now() - SAME_SHOPPING
                && GroceryPlanner.normalise(r.data.optString("name")).equals(normal)
                && stillThere(store, r.data);
    }

    /** True when a bill or a typed purchase of this item would replace a recent tick. */
    public static boolean justTicked(Store store, String name) {
        String normal = GroceryPlanner.normalise(name);
        for (Rec r : store.live("got")) if (recent(store, r, normal)) return true;
        return false;
    }

    /**
     * Called when a purchase is recorded: recent ticks of the same item were this purchase. What
     * they added is reported so that only the difference is added; an amount that cannot be
     * compared is taken back instead.
     */
    static Claim claim(Store store, String name, String unit) throws JSONException {
        Claim claim = new Claim();
        String normal = GroceryPlanner.normalise(name);
        for (Rec r : store.live("got")) {
            if (!recent(store, r, normal)) continue;
            double rate = rate(name, r.data.optString("unit"), unit);
            if (rate > 0 && !r.data.optString("item").isEmpty()) {
                claim.qty += r.data.optDouble("qty", 0) * rate;
                claim.item = r.data.optString("item");
            } else {
                takeBack(store, r.id, r.data);
            }
            JSONObject done = new JSONObject(r.data.toString()).put("billed", true);
            store.put(r.id, "got", done, false);
        }
        return claim;
    }

    /** Takes a bought item off the hand-added part of "To buy". */
    static void settleExtras(Store store, String name, String unit, double qty) throws JSONException {
        Staples.set(store, name, false);
        String normal = GroceryPlanner.normalise(name);
        for (Item x : store.extras()) {
            Ingredient i = x.ingredient;
            if (x.done || !GroceryPlanner.normalise(i.name).equals(normal)) continue;
            double wanted = Units.toBase(i.qty, i.unit);
            if (Units.base(i.unit).equals(unit) && qty < wanted - 1e-6) {
                store.saveExtra(x.id, new Ingredient(i.name, (wanted - qty) / Units.toBase(1, i.unit), i.unit), false);
                return;
            }
            // Marked as settled by this purchase, so it is not offered for unticking.
            store.put(free(store, "got:x:" + x.id + ":"), "got", new JSONObject().put("name", i.name)
                    .put("extra", x.id).put("billed", true).put("at", store.now()), false);
            store.saveExtra(x.id, i, true);
            qty -= Units.base(i.unit).equals(unit) ? wanted : 0;
            if (qty <= 1e-6) return;
        }
    }
}
