package app.rasoi.core;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What the things on the list to buy cost at Zepto. It only searches: nothing is put in a cart and
 * nothing is ordered. Zepto's search gives prices in paise and a pack size in words.
 */
public final class ZeptoPrices {
    private ZeptoPrices() { }

    /** One product Zepto answered with. */
    public static final class Offer {
        public final String name, pack;
        /** In rupees. */
        public final double price;
        /** Shown by Zepto as an advertisement. */
        public final boolean ad;

        Offer(String name, String pack, double price, boolean ad) {
            this.name = name;
            this.pack = pack;
            this.price = price;
            this.ad = ad;
        }

        /** Tells the same product and pack apart from others, to remember a choice. */
        public String key() {
            return name + "|" + pack;
        }

        public String describe() {
            return pack.isEmpty() ? name : name + ", " + pack;
        }
    }

    /** The price of one item on the list: which product, and how many packs of it. */
    public static final class Quote {
        public final Offer offer;
        public final int packs;
        /** False when the pack could not be set against the amount needed, so one pack is priced. */
        public final boolean sized;

        Quote(Offer offer, int packs, boolean sized) {
            this.offer = offer;
            this.packs = packs;
            this.sized = sized;
        }

        public double cost() {
            return offer.price * packs;
        }
    }

    /** Searches for one item. */
    public static List<Offer> search(Mcp mcp, String item) throws IOException, JSONException {
        JSONObject result = Zepto.read(mcp, "search_products", new JSONObject().put("query", item));
        if (result.optBoolean("isError")) {
            String why = Zepto.text(result).replaceAll("\\s+", " ");
            throw new IOException(why.isEmpty() ? "Zepto could not search"
                    : why.length() > 200 ? why.substring(0, 200) : why);
        }
        return offers(Zepto.body(result));
    }

    public static List<Offer> offers(Object body) {
        List<Offer> out = new ArrayList<Offer>();
        collect(body, out, 0);
        return out;
    }

    private static void collect(Object o, List<Offer> out, int depth) {
        if (depth > 8 || out.size() >= 24) return;
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) collect(a.opt(i), out, depth + 1);
        } else if (o instanceof JSONObject) {
            JSONObject x = (JSONObject) o;
            String name = x.optString("name", x.optString("productName", "")).trim();
            Object price = x.opt("price");
            if (!(price instanceof Number)) price = x.opt("sellingPrice");
            if (!name.isEmpty() && price instanceof Number) {
                double paise = ((Number) price).doubleValue();
                Object left = x.opt("availableQuantity");
                boolean gone = (left instanceof Number && ((Number) left).doubleValue() <= 0)
                        || x.optBoolean("outOfStock") || x.optBoolean("isSoldOut");
                if (!gone && paise > 0) {
                    String pack = x.optString("packSize", x.optString("formattedPacksize", "")).trim();
                    out.add(new Offer(name, pack, paise / 100, x.optBoolean("isAd")));
                }
                return;
            }
            Iterator<?> keys = x.keys();
            while (keys.hasNext()) collect(x.opt((String) keys.next()), out, depth + 1);
        }
    }

    // ---- is it the thing asked for ----

    /** Names that mean the same thing in a shop. */
    private static final String[][] SAME = {
            {"curd", "dahi"}, {"okra", "bhindi", "lady finger", "ladyfinger"}, {"brinjal", "baingan", "eggplant"},
            {"capsicum", "shimla mirch"}, {"coriander", "dhaniya", "coriander leaf"}, {"potato", "aloo"},
            {"onion", "pyaz", "pyaaz"}, {"tomato", "tamatar"}, {"ginger", "adrak"}, {"garlic", "lehsun", "lahsun"},
            {"green chilli", "hari mirch"}, {"chickpea", "kabuli chana", "chole"}, {"rajma", "kidney bean"},
            {"toor dal", "tur dal", "arhar dal"}, {"atta", "wheat flour"}, {"besan", "gram flour"},
            {"rava", "sooji", "suji"}, {"spinach", "palak"}, {"mint", "pudina"}, {"cumin seed", "jeera"},
            {"turmeric powder", "haldi powder"}, {"pea", "matar"}, {"cauliflower", "gobi", "gobhi"},
            {"lemon", "nimbu"}, {"curry leaf", "kadi patta"}};

    /** A word like these makes it a different thing, unless the item itself says it. */
    private static final Set<String> OTHER = new HashSet<String>(Arrays.asList(
            "powder", "paste", "chip", "chocolate", "shake", "milkshake", "flavoured", "flavour", "sauce",
            "ketchup", "juice", "pickle", "sev", "namkeen", "biscuit", "cookie", "soup", "noodle", "masala",
            "oil", "seed", "flake", "puree", "wafer", "candy", "toffee", "jam", "snack", "bar", "ladoo",
            "halwa", "papad", "bhujia", "spread", "syrup", "drink", "kit", "face", "body", "soap", "shampoo",
            "cream", "butter", "milk", "dried", "instant", "mix", "ring", "cake", "tea", "coffee", "tikka",
            "paratha", "momo", "pizza", "sandwich", "burger", "patty", "roll", "samosa", "nugget", "fry",
            "popcorn", "bread", "crumb", "rice", "flour", "coconut", "almond", "badam", "soy", "soya", "oat",
            "condensed", "peanut", "cocoa", "cadbury", "silk", "mayonnaise", "vinegar", "cider", "soda", "ale",
            "grass", "spring", "sweet", "seasoning", "essence", "extract", "lassi"));

    private static List<String> words(String s) {
        List<String> out = new ArrayList<String>();
        for (String w : s.toLowerCase(Locale.US).split("[^a-z0-9]+")) {
            if (w.isEmpty()) continue;
            out.add(w.equals("leaves") ? "leaf" : w.equals("chips") ? "chip" : w.equals("fries") ? "fry"
                    : GroceryPlanner.normalise(w));
        }
        return out;
    }

    /** Every word of the item, or of another name for it, is in the product and nothing changes it. */
    public static boolean matches(String item, String product) {
        List<String> wanted = words(item);
        if (wanted.isEmpty()) return false;
        List<List<String>> names = new ArrayList<List<String>>();
        names.add(wanted);
        for (String[] group : SAME) {
            boolean here = false;
            for (String n : group) here |= words(n).equals(wanted);
            if (here) for (String n : group) names.add(words(n));
        }
        // "Full cream milk" is milk.
        List<String> has = words(product.toLowerCase(Locale.US).replace("full cream", " "));
        for (List<String> name : names) {
            if (!has.containsAll(name)) continue;
            boolean changed = false;
            for (String w : has) changed |= OTHER.contains(w) && !name.contains(w) && !wanted.contains(w);
            if (!changed) return true;
        }
        return false;
    }

    // ---- how much is in a pack ----

    /** Weight or volume (g and ml are counted alike), and pieces; 0 where the words do not say. */
    static final class Size {
        double grams, pieces;
    }

    private static final String WEIGHT = "(kg|kgs|gms|gm|grams|g|ml|litres|litre|ltr|l)\\b";
    private static final Pattern TIMES = Pattern.compile("(\\d+)\\s*[x×]\\s*(\\d+(?:\\.\\d+)?)\\s*" + WEIGHT);
    private static final Pattern TIMES_AFTER =
            Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*" + WEIGHT + "\\s*[x×]\\s*(\\d+)\\b");
    private static final Pattern MEASURE = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*" + WEIGHT);
    private static final Pattern PIECES = Pattern.compile("(\\d+)\\s*(?:pcs|pc|pieces|piece|units|unit|bunches|bunch)\\b");

    static Size size(String pack) {
        String p = pack.toLowerCase(Locale.US);
        Size s = new Size();
        Matcher m = TIMES.matcher(p);
        if (m.find()) {
            s.grams = Integer.parseInt(m.group(1)) * grams(m.group(2), m.group(3));
        } else if ((m = TIMES_AFTER.matcher(p)).find()) {
            s.grams = grams(m.group(1), m.group(2)) * Integer.parseInt(m.group(3));
        } else if ((m = MEASURE.matcher(p)).find()) {
            // Of a range such as "250 g - 300 g", the least is what one can count on.
            s.grams = grams(m.group(1), m.group(2));
        }
        Matcher n = PIECES.matcher(p);
        if (n.find()) s.pieces = Integer.parseInt(n.group(1));
        return s;
    }

    private static double grams(String number, String unit) {
        double n = Double.parseDouble(number);
        return unit.startsWith("kg") || unit.equals("l") || unit.startsWith("lit") || unit.equals("ltr") ? n * 1000 : n;
    }

    /** Packs that cover {@code need} in the base {@code unit}; -1 when the two cannot be compared. */
    public static int packs(String item, double need, String unit, String pack) {
        // No amount, or "one of it": one pack.
        if (need <= 0 || (unit.isEmpty() && need <= 1) || unit.equals("packet")) {
            return unit.equals("packet") && need > 1 ? (int) Math.ceil(need - 1e-6) : 1;
        }
        Size s = size(pack);
        double piece = Estimates.grams(item, "");
        double have = 0, want = need;
        if (unit.equals("g") || unit.equals("ml")) {
            have = s.grams > 0 ? s.grams : s.pieces * piece;
        } else if (unit.equals("bunch")) {
            if (s.pieces > 0) {
                have = s.pieces;
            } else {
                have = s.grams;
                want = need * 100;
            }
        } else if (unit.isEmpty()) {
            if (s.pieces > 0) {
                have = s.pieces;
            } else if (piece > 0) {
                have = s.grams;
                want = need * piece;
            }
        }
        if (have <= 0) return -1;
        double count = Math.ceil(want / have - 1e-6);
        return count > 20 ? -1 : (int) Math.max(1, count);
    }

    // ---- choosing ----

    /** The products that are the item, in Zepto's order with advertisements after the rest. */
    public static List<Offer> fitting(String item, List<Offer> offers) {
        List<Offer> out = new ArrayList<Offer>(), ads = new ArrayList<Offer>();
        for (Offer o : offers) if (matches(item, o.name)) (o.ad ? ads : out).add(o);
        out.addAll(ads);
        return out;
    }

    public static Quote quote(String item, double need, String unit, Offer offer) {
        int n = packs(item, need, unit, offer.pack);
        return new Quote(offer, n < 0 ? 1 : n, n >= 0);
    }

    /**
     * The person's own choice if Zepto still has it. Else the first product that is the item, in the
     * pack size of that same product that covers the need for least. Null when nothing fits.
     */
    public static Quote pick(String item, double need, String unit, List<Offer> offers, String chosen) {
        for (Offer o : offers) if (o.key().equals(chosen)) return quote(item, need, unit, o);
        List<Offer> fit = fitting(item, offers);
        if (fit.isEmpty()) return null;
        Offer first = fit.get(0);
        for (Offer o : fit) {
            if (packs(item, need, unit, o.pack) >= 0) {
                first = o;
                break;
            }
        }
        Quote best = quote(item, need, unit, first);
        for (Offer o : fit) {
            if (!o.name.equals(first.name)) continue;
            Quote q = quote(item, need, unit, o);
            if (q.sized && best.sized && q.cost() < best.cost()) best = q;
        }
        return best;
    }
}
