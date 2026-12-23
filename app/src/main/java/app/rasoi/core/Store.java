package app.rasoi.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The whole app database, held in memory and saved as one JSON document.
 * It plays the role of a repository layer: typed reads and writes on top of records.
 * Not thread safe: the app only touches it from the UI thread.
 */
public final class Store {
    private final Map<String, Rec> records = new LinkedHashMap<String, Rec>();

    /** Overridable so tests can control time. */
    long now() {
        return System.currentTimeMillis();
    }

    public void load(String json) throws JSONException {
        records.clear();
        merge(new JSONObject(json).getJSONArray("records"));
    }

    public String save() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("records", toArray());
        return o.toString();
    }

    public JSONArray toArray() throws JSONException {
        JSONArray a = new JSONArray();
        for (Rec r : records.values()) a.put(r.toJson());
        return a;
    }

    /**
     * Last write wins, per record. On a tie the incoming copy wins, because the
     * incoming side during sync is the server, which is the referee.
     * Returns how many records changed here.
     */
    public int merge(JSONArray incoming) throws JSONException {
        // Parse everything first, so a bad payload changes nothing.
        List<Rec> parsed = new ArrayList<Rec>();
        for (int i = 0; i < incoming.length(); i++) parsed.add(Rec.fromJson(incoming.getJSONObject(i)));
        int changed = 0;
        for (Rec r : parsed) {
            Rec mine = records.get(r.id);
            if (mine == null || r.updatedAt > mine.updatedAt
                    || (r.updatedAt == mine.updatedAt && (r.deleted != mine.deleted
                    || !r.data.toString().equals(mine.data.toString())))) {
                // Same version with the same content but keys in another order is not a change.
                if (mine != null && mine.updatedAt == r.updatedAt && mine.deleted == r.deleted
                        && same(mine.data, r.data)) continue;
                records.put(r.id, r);
                changed++;
            }
        }
        return changed;
    }

    private static boolean same(Object a, Object b) throws JSONException {
        if (a instanceof JSONObject && b instanceof JSONObject) {
            JSONObject x = (JSONObject) a, y = (JSONObject) b;
            if (x.length() != y.length()) return false;
            java.util.Iterator<?> keys = x.keys();
            while (keys.hasNext()) {
                String k = (String) keys.next();
                if (!y.has(k) || !same(x.get(k), y.get(k))) return false;
            }
            return true;
        }
        if (a instanceof JSONArray && b instanceof JSONArray) {
            JSONArray x = (JSONArray) a, y = (JSONArray) b;
            if (x.length() != y.length()) return false;
            for (int i = 0; i < x.length(); i++) if (!same(x.get(i), y.get(i))) return false;
            return true;
        }
        if (a instanceof Number && b instanceof Number) {
            return ((Number) a).doubleValue() == ((Number) b).doubleValue();
        }
        return a.equals(b);
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }

    void put(String id, String type, JSONObject data, boolean deleted) {
        Rec old = records.get(id);
        // Always move forward, even if the other phone's clock is ahead of ours.
        long at = old == null ? now() : Math.max(now(), old.updatedAt + 1);
        records.put(id, new Rec(id, type, at, deleted, data));
    }

    /** Starter content: a fixed id and the oldest version, so two phones never duplicate it. */
    void seed(String id, String type, JSONObject data) {
        if (!records.containsKey(id)) records.put(id, new Rec(id, type, 1, false, data));
    }

    public void delete(String id) {
        Rec r = records.get(id);
        if (r != null && !r.deleted) put(id, r.type, r.data, true);
    }

    /** True for any record ever saved under this id, deleted ones too. */
    boolean has(String id) {
        return records.containsKey(id);
    }

    /** Data of a record that exists and is not deleted, else null. */
    JSONObject data(String id) {
        Rec r = records.get(id);
        return r == null || r.deleted ? null : r.data;
    }

    List<Rec> live(String type) {
        List<Rec> out = new ArrayList<Rec>();
        for (Rec r : records.values()) if (!r.deleted && r.type.equals(type)) out.add(r);
        return out;
    }

    // ---- recipes ----

    static JSONObject encode(Ingredient i) throws JSONException {
        return new JSONObject().put("name", i.name).put("qty", i.qty).put("unit", i.unit);
    }

    static Ingredient decodeIngredient(JSONObject o) {
        return new Ingredient(o.optString("name"), o.optDouble("qty", 0), o.optString("unit"));
    }

    static JSONObject encode(Recipe r) throws JSONException {
        JSONArray ing = new JSONArray();
        for (Ingredient i : r.ingredients) ing.put(encode(i));
        return new JSONObject().put("name", r.name).put("meals", r.meals).put("servings", r.servings)
                .put("ingredients", ing).put("method", r.method).put("side", r.side).put("video", r.video).put("reel", r.reel).put("pin", r.pin);
    }

    private static Recipe decodeRecipe(Rec rec) {
        Recipe r = new Recipe();
        r.id = rec.id;
        r.name = rec.data.optString("name");
        r.meals = rec.data.optString("meals");
        r.servings = Math.max(1, rec.data.optInt("servings", 2));
        r.method = rec.data.optString("method");
        r.video = Videos.link(rec.data.optString("video"));
        r.reel = Videos.reel(rec.data.optString("reel"));
        r.pin = Videos.pin(rec.data.optString("pin"));
        r.side = rec.data.has("side") ? rec.data.optBoolean("side") : Recipe.looksLikeSide(r.name);
        JSONArray ing = rec.data.optJSONArray("ingredients");
        for (int i = 0; ing != null && i < ing.length(); i++) {
            JSONObject o = ing.optJSONObject(i);
            if (o != null) r.ingredients.add(decodeIngredient(o));
        }
        return r;
    }

    public List<Recipe> recipes() {
        List<Recipe> out = new ArrayList<Recipe>();
        for (Rec r : live("recipe")) out.add(decodeRecipe(r));
        Collections.sort(out, new Comparator<Recipe>() {
            public int compare(Recipe a, Recipe b) { return a.name.compareToIgnoreCase(b.name); }
        });
        return out;
    }

    /** Null when unknown or deleted. */
    public Recipe recipe(String id) {
        Rec r = records.get(id);
        return r == null || r.deleted || !r.type.equals("recipe") ? null : decodeRecipe(r);
    }

    public void saveRecipe(Recipe r) throws JSONException {
        if (r.id == null) r.id = newId();
        put(r.id, "recipe", encode(r), false);
    }

    // ---- your screenshot of a reel, kept small so it can travel through the sheet ----

    /** A sheet cell holds 50,000 characters; this leaves room for the rest of the record. */
    public static final int COVER_LIMIT = 30000;

    public void saveCover(String recipeId, String reel, String jpegBase64) throws JSONException {
        if (jpegBase64.length() > COVER_LIMIT) throw new IllegalArgumentException("Cover picture is too large");
        put("cover:" + recipeId, "cover", new JSONObject().put("reel", reel).put("jpg", jpegBase64), false);
    }

    /** The picture saved for the recipe's current reel, or "". A changed link drops the old picture. */
    public String cover(String recipeId) {
        Recipe r = recipe(recipeId);
        JSONObject o = data("cover:" + recipeId);
        return r == null || o == null || r.reel.isEmpty() || !r.reel.equals(o.optString("reel"))
                ? "" : o.optString("jpg");
    }

    public void removeCover(String recipeId) {
        // The picture itself goes too, not just a mark that it is deleted.
        if (data("cover:" + recipeId) != null) put("cover:" + recipeId, "cover", new JSONObject(), true);
    }

    // ---- meal plan ----

    public List<PlanEntry> plan(String fromDate, String toDate) {
        List<PlanEntry> out = new ArrayList<PlanEntry>();
        for (Rec r : live("plan")) {
            String date = r.data.optString("date");
            if (date.compareTo(fromDate) < 0 || date.compareTo(toDate) > 0) continue;
            PlanEntry p = new PlanEntry();
            p.id = r.id;
            p.date = date;
            p.meal = r.data.optString("meal", "B");
            p.recipeId = r.data.optString("recipeId");
            p.title = r.data.optString("title");
            p.servings = Math.max(1, r.data.optInt("servings", 2));
            p.side = r.data.optBoolean("side");
            p.leftoverOf = r.data.optString("leftoverOf");
            p.leftoverRecipe = r.data.optString("leftoverRecipe");
            out.add(p);
        }
        return out;
    }

    public void savePlan(PlanEntry p) throws JSONException {
        if (p.id == null) p.id = newId();
        JSONObject data = new JSONObject().put("date", p.date).put("meal", p.meal)
                .put("recipeId", p.recipeId).put("title", p.title).put("servings", p.servings);
        if (p.side) data.put("side", true);
        if (p.isLeftovers()) data.put("leftoverOf", p.leftoverOf).put("leftoverRecipe", p.leftoverRecipe);
        put(p.id, "plan", data, false);
    }

    /** Fills only the empty meal slots of the target week. Returns dishes added. */
    public int copyWeek(String fromMonday, String toMonday) throws JSONException {
        List<PlanEntry> target = plan(toMonday, Dates.plusDays(toMonday, 6));
        List<String> taken = new ArrayList<String>();
        for (PlanEntry p : target) taken.add(p.date + p.meal);
        int added = 0;
        // Leftovers last: they follow their dish, and without it there are none.
        List<PlanEntry> source = new ArrayList<PlanEntry>(), leftovers = new ArrayList<PlanEntry>();
        for (PlanEntry p : plan(fromMonday, Dates.plusDays(fromMonday, 6))) {
            (p.isLeftovers() ? leftovers : source).add(p);
        }
        source.addAll(leftovers);
        Map<String, String> copies = new LinkedHashMap<String, String>();
        for (PlanEntry p : source) {
            int offset = 0;
            while (offset < 6 && !Dates.plusDays(fromMonday, offset).equals(p.date)) offset++;
            String date = Dates.plusDays(toMonday, offset);
            if (taken.contains(date + p.meal)) continue;
            if (!p.recipeId.isEmpty() && recipe(p.recipeId) == null) continue;
            if (p.isLeftovers()) {
                if (!copies.containsKey(p.leftoverOf)) continue;
                p.leftoverOf = copies.get(p.leftoverOf);
            }
            String original = p.id;
            p.id = null;
            p.date = date;
            savePlan(p);
            copies.put(original, p.id);
            added++;
        }
        return added;
    }

    // ---- pantry and hand-added grocery items ----

    private List<Item> items(String type) {
        List<Item> out = new ArrayList<Item>();
        for (Rec r : live(type)) {
            Item item = new Item(r.id, decodeIngredient(r.data), r.data.optBoolean("done", false));
            item.stamp = r.updatedAt;
            out.add(item);
        }
        Collections.sort(out, new Comparator<Item>() {
            public int compare(Item a, Item b) {
                return a.ingredient.name.compareToIgnoreCase(b.ingredient.name);
            }
        });
        return out;
    }

    /** Amounts are what is left: the typed amount minus what cooked meals used. */
    public List<Item> pantry() {
        Map<String, Double> used = Cooking.used(this);
        List<Item> out = items("pantry");
        for (Item item : out) {
            Ingredient i = item.ingredient;
            item.staple = i.qty <= 0;
            Double spent = used.get(item.id + "@" + item.stamp);
            if (item.staple || spent == null) continue;
            double perUnit = Units.toBase(1, i.unit);
            double left = Units.toBase(i.qty, i.unit) - spent;
            item.ingredient = new Ingredient(i.name, left <= 1e-6 ? 0 : left / perUnit, i.unit);
        }
        return out;
    }

    public List<Item> extras() { return items("extra"); }

    public void savePantry(String id, Ingredient i) throws JSONException {
        put(id == null ? newId() : id, "pantry", encode(i), false);
    }

    public void saveExtra(String id, Ingredient i, boolean done) throws JSONException {
        put(id == null ? newId() : id, "extra", encode(i).put("done", done), false);
    }

    // ---- ticks on the generated grocery list ----

    private static String tickId(String week, String key) {
        return "tick:" + week + ":" + key;
    }

    /** Amount (base unit) already bought for this line, or -1 if the line is not ticked. */
    public double bought(String week, String key) {
        Rec r = records.get(tickId(week, key));
        return r == null || r.deleted ? -1 : r.data.optDouble("qty", 0);
    }

    public void setBought(String week, String key, double qty, boolean ticked) throws JSONException {
        if (ticked) {
            put(tickId(week, key), "tick", new JSONObject().put("week", week).put("key", key).put("qty", qty), false);
        } else {
            delete(tickId(week, key));
        }
    }
}
