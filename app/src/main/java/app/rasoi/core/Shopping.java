package app.rasoi.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** What was bought: read from a typed or spoken line, or from the text of a bill, into the pantry. */
public final class Shopping {
    private Shopping() { }

    /** Names already used in recipes and the pantry. */
    public static List<String> known(Store store) {
        Set<String> out = new LinkedHashSet<String>();
        for (Recipe r : store.recipes()) for (Ingredient i : r.ingredients) out.add(i.name.toLowerCase(Locale.US).trim());
        for (Item i : store.pantry()) out.add(i.ingredient.name.toLowerCase(Locale.US).trim());
        return new ArrayList<String>(out);
    }

    // ---- "2 kg aloo, 1 kg tamatar" ----

    private static final String[][] NUMBER_WORDS = {
            {"ek", "1"}, {"one", "1"}, {"do", "2"}, {"two", "2"}, {"teen", "3"}, {"three", "3"}, {"char", "4"},
            {"chaar", "4"}, {"four", "4"}, {"paanch", "5"}, {"panch", "5"}, {"five", "5"}, {"chhe", "6"},
            {"six", "6"}, {"seven", "7"}, {"eight", "8"}, {"nine", "9"}, {"ten", "10"}, {"aadha", "0.5"},
            {"adha", "0.5"}, {"half", "0.5"}, {"dedh", "1.5"}, {"dhai", "2.5"}, {"sava", "1.25"}};

    private static final Pattern NUMBER = Pattern.compile("\\d+/\\d+|\\d*\\.?\\d+");

    private static boolean isNumber(String token) {
        return NUMBER.matcher(token).matches();
    }

    private static double value(String token) {
        int slash = token.indexOf('/');
        if (slash < 0) return Double.parseDouble(token);
        double den = Double.parseDouble(token.substring(slash + 1));
        return den == 0 ? 0 : Double.parseDouble(token.substring(0, slash)) / den;
    }

    private static String unitOf(String token) {
        if (token.equals("kilo") || token.equals("kilos") || token.equals("kgs")) return "kg";
        if (token.equals("gaddi")) return "bunch";
        if (token.equals("dozen")) return "dozen";
        return Units.canonical(token);
    }

    /** One line of speech or typing into items. Anything without an amount counts as 1. */
    public static List<Ingredient> parseList(String text, Collection<String> known) {
        List<Ingredient> out = new ArrayList<Ingredient>();
        String s = text.toLowerCase(Locale.US).replaceAll("(\\d),(\\d{3})\\b", "$1$2")
                .replaceAll("(\\d)(?=[a-z])", "$1 ");
        for (String part : s.split("[,;\\n+&।]| and | aur ")) {
            for (List<String> tokens : split(words(part))) {
                Ingredient i = item(tokens, known);
                if (i != null) out.add(i);
            }
        }
        return out;
    }

    private static List<String> words(String part) {
        List<String> out = new ArrayList<String>();
        String[] raw = part.trim().split("\\s+");
        for (int i = 0; i < raw.length; i++) {
            String w = raw[i].replaceAll("\\.$", "");
            if (w.isEmpty()) continue;
            // "pav kilo aloo" or "paav aloo" is 250 g; "pav" on its own is bread.
            if ((w.equals("pav") || w.equals("paav") || w.equals("pao") || w.equals("quarter")) && i + 1 < raw.length) {
                out.add("250");
                out.add("g");
                if (unitOf(raw[i + 1]) != null) i++;
                continue;
            }
            String number = null;
            for (String[] n : NUMBER_WORDS) if (n[0].equals(w)) number = n[1];
            out.add(number != null ? number : w);
        }
        return out;
    }

    /** Splits "2 kg aloo 1 kg tamatar" or "aloo 2 kg tamatar 1 kg", said without commas. */
    private static List<List<String>> split(List<String> words) {
        List<List<String>> out = new ArrayList<List<String>>();
        boolean amountFirst = !words.isEmpty() && isNumber(words.get(0));
        List<String> current = new ArrayList<String>();
        boolean hasName = false, hasAmount = false;
        for (String w : words) {
            boolean number = isNumber(w);
            boolean unit = !number && unitOf(w) != null && hasAmount;
            boolean startsNext = amountFirst
                    ? number && hasName
                    : hasName && hasAmount && !number && !unit;
            if (startsNext) {
                out.add(current);
                current = new ArrayList<String>();
                hasName = false;
                hasAmount = false;
            }
            current.add(w);
            if (number) hasAmount = true;
            else if (!unit) hasName = true;
        }
        if (!current.isEmpty()) out.add(current);
        return out;
    }

    private static Ingredient item(List<String> tokens, Collection<String> known) {
        double qty = 0;
        String unit = "";
        StringBuilder name = new StringBuilder();
        boolean afterNumber = false;
        for (String t : tokens) {
            if (isNumber(t)) {
                qty += value(t); // "1 1/2"
                afterNumber = true;
                continue;
            }
            String u = unitOf(t);
            // "cloves" straight after a number is the spice unless something else names the item.
            if (u != null && afterNumber && !(u.equals("clove") && tokens.size() == 2)) {
                unit = u;
                afterNumber = false;
                continue;
            }
            afterNumber = false;
            if (t.equals("of") || t.equals("ka") || t.equals("ki") || t.equals("a") || t.equals("an")) continue;
            name.append(name.length() == 0 ? "" : " ").append(t);
        }
        if (name.length() == 0) return null;
        if (qty <= 0) qty = 1;
        if (unit.equals("dozen")) {
            qty *= 12;
            unit = "";
        }
        return new Ingredient(Names.canonical(name.toString(), known), qty, unit);
    }

    // ---- text read off a bill or an order screenshot ----

    /** A piece of text and where it sits in the picture. */
    public static final class Box {
        final String text;
        final int left, top, bottom;

        public Box(String text, int left, int top, int bottom) {
            this.text = text;
            this.left = left;
            this.top = top;
            this.bottom = bottom;
        }
    }

    /** Puts pieces that sit side by side back on one line, so a bill's columns stay together. */
    public static List<String> rows(List<Box> boxes) {
        List<Box> sorted = new ArrayList<Box>(boxes);
        Collections.sort(sorted, new Comparator<Box>() {
            public int compare(Box a, Box b) {
                return (a.top + a.bottom) - (b.top + b.bottom);
            }
        });
        List<List<Box>> rows = new ArrayList<List<Box>>();
        int middle = 0, height = 0;
        for (Box b : sorted) {
            int m = (b.top + b.bottom) / 2;
            if (rows.isEmpty() || m - middle > height / 2) {
                rows.add(new ArrayList<Box>());
                middle = m;
                height = b.bottom - b.top;
            }
            rows.get(rows.size() - 1).add(b);
        }
        List<String> out = new ArrayList<String>();
        for (List<Box> row : rows) {
            Collections.sort(row, new Comparator<Box>() {
                public int compare(Box a, Box b) { return a.left - b.left; }
            });
            StringBuilder s = new StringBuilder();
            for (Box b : row) s.append(s.length() == 0 ? "" : "  ").append(b.text);
            out.add(s.toString());
        }
        return out;
    }

    private static final Pattern SIZE = Pattern.compile(
            "(?i)(?<![\\d.])(\\d+(?:\\.\\d+)?)\\s*(kgs?|gms?|grams?|g|ml|ltrs?|litres?|l)\\b");
    private static final Pattern TIMES = Pattern.compile(
            "(?i)(?:(?<![\\w.])[x×]\\s*(\\d{1,2})(?![\\d.])|(?<![\\d.])(\\d{1,2})\\s*[x×](?![a-z])|\\bqty\\s*[:.-]?\\s*(\\d{1,2})\\b)");
    private static final Pattern PIECES = Pattern.compile(
            "(?i)(?:\\bpack of (\\d{1,2})\\b|(?<![\\d.])(\\d{1,2})\\s*(?:pcs?|pieces?|units?|nos?)\\b)");
    /** A bill's last columns: quantity, rate, amount. */
    private static final Pattern COLUMNS = Pattern.compile(
            "\\s(\\d{1,3}(?:\\.\\d{1,3})?)\\s+\\d+\\.\\d{2}\\s+\\d+\\.\\d{2}\\s*$");

    /**
     * Picks out groceries Rasoi knows by name. The size and count are taken from the same line or
     * the two below it, which is how order screens lay them out.
     */
    public static List<Ingredient> fromText(List<String> rows, Collection<String> known) {
        List<Ingredient> out = new ArrayList<Ingredient>();
        String[] names = new String[rows.size()];
        for (int i = 0; i < rows.size(); i++) names[i] = Names.find(rows.get(i), known);
        for (int i = 0; i < rows.size(); i++) {
            if (names[i] == null) continue;
            StringBuilder around = new StringBuilder(rows.get(i));
            for (int j = i + 1; j <= i + 2 && j < rows.size() && names[j] == null; j++) {
                // A line with letters and no amount is probably another product we do not know.
                String next = rows.get(j);
                if (!SIZE.matcher(next).find() && !TIMES.matcher(next).find() && !PIECES.matcher(next).find()) break;
                around.append("  ").append(next);
            }
            out.add(amount(names[i], rows.get(i), around.toString()));
        }
        return out;
    }

    private static Ingredient amount(String name, String row, String around) {
        double size = 0;
        String unit = "";
        Matcher m = SIZE.matcher(around);
        if (m.find()) {
            size = Double.parseDouble(m.group(1));
            String u = m.group(2).toLowerCase(Locale.US);
            unit = u.startsWith("k") ? "kg" : u.startsWith("g") ? "g" : u.startsWith("m") ? "ml" : "l";
        }
        int count = 0;
        Matcher times = TIMES.matcher(around);
        if (times.find()) count = Integer.parseInt(first(times));
        Matcher columns = COLUMNS.matcher(row);
        if (columns.find()) {
            double q = Double.parseDouble(columns.group(1));
            if (q != Math.rint(q)) return new Ingredient(name, q, "kg"); // weighed at the counter
            if (size == 0) return new Ingredient(name, q, "");
            count = (int) q;
        }
        if (size > 0) return new Ingredient(name, size * Math.max(1, count), unit);
        Matcher pieces = PIECES.matcher(around);
        double each = pieces.find() ? Integer.parseInt(first(pieces)) : 1;
        return new Ingredient(name, each * Math.max(1, count), "");
    }

    private static String first(Matcher m) {
        for (int g = 1; g <= m.groupCount(); g++) if (m.group(g) != null) return m.group(g);
        return "1";
    }

    /**
     * Joins what was read from several pictures. Long orders take overlapping screenshots, so a
     * line already seen in an earlier picture is not counted again.
     */
    public static List<Ingredient> combine(List<List<Ingredient>> pictures) {
        List<Ingredient> out = new ArrayList<Ingredient>();
        List<String> seen = new ArrayList<String>();
        for (List<Ingredient> picture : pictures) {
            List<String> mine = new ArrayList<String>();
            for (Ingredient i : picture) {
                String line = i.name + "|" + i.qty + "|" + i.unit;
                mine.add(line);
                if (seen.contains(line)) continue;
                add(out, i);
            }
            seen.addAll(mine);
        }
        return out;
    }

    private static void add(List<Ingredient> list, Ingredient i) {
        for (int n = 0; n < list.size(); n++) {
            Ingredient have = list.get(n);
            if (have.name.equals(i.name) && have.unit.equals(i.unit)) {
                list.set(n, new Ingredient(i.name, have.qty + i.qty, i.unit));
                return;
            }
        }
        list.add(i);
    }

    // ---- into the pantry ----

    /**
     * Adds bought items to stock. Like "Cooked it", an existing amount is not overwritten: a
     * "bought" entry is added to the ledger, so two phones adding shopping offline both count.
     * Returns one line per item saying what happened.
     */
    public static List<String> addToPantry(Store store, List<Ingredient> bought) throws JSONException {
        List<String> done = new ArrayList<String>();
        for (Ingredient b : bought) {
            if (b.qty <= 0) continue;
            String name = GroceryPlanner.normalise(b.name);
            String unit = Units.base(b.unit);
            double qty = Units.toBase(b.qty, b.unit);
            Item target = null;
            double add = 0;
            boolean staple = false;
            for (Item item : store.pantry()) {
                if (!GroceryPlanner.normalise(item.ingredient.name).equals(name)) continue;
                if (item.staple) {
                    staple = true;
                    break;
                }
                String theirs = Units.base(item.ingredient.unit);
                if (theirs.equals(unit)) {
                    target = item;
                    add = qty;
                    break;
                }
                double from = Estimates.grams(name, unit), to = Estimates.grams(name, theirs);
                if (target == null && from > 0 && to > 0) {
                    target = item;
                    add = qty * from / to;
                }
            }
            if (staple) {
                done.add(b.name + ": already marked always in stock");
            } else if (target == null) {
                store.savePantry(null, b);
                done.add(IngredientParser.format(b));
            } else {
                JSONObject use = new JSONObject().put("item", target.id).put("stamp", target.stamp).put("qty", -add);
                store.put("bought:" + Store.newId(), "bought",
                        new JSONObject().put("name", target.ingredient.name).put("uses", new JSONArray().put(use)), false);
                done.add(IngredientParser.format(b));
            }
        }
        return done;
    }
}
