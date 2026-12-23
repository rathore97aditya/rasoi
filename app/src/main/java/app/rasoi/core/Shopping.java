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
        /** How much the line of text falls for each step to the right; NaN when not known. */
        final double slope;

        public Box(String text, int left, int top, int bottom) {
            this(text, left, top, bottom, Double.NaN);
        }

        /** top and bottom are the corners at the left end of the line. */
        public Box(String text, int left, int top, int bottom, double slope) {
            this.text = text;
            this.left = left;
            this.top = top;
            this.bottom = bottom;
            this.slope = slope;
        }
    }

    /** The tilt of the photo: the middle one of the lines' own slopes. */
    private static double tilt(List<Box> boxes) {
        List<Double> slopes = new ArrayList<Double>();
        for (Box b : boxes) if (!Double.isNaN(b.slope) && Math.abs(b.slope) < 0.3) slopes.add(b.slope);
        if (slopes.isEmpty()) return 0;
        Collections.sort(slopes);
        return slopes.get(slopes.size() / 2);
    }

    /** Puts pieces that sit side by side back on one line, so a bill's columns stay together. */
    public static List<String> rows(List<Box> boxes) {
        // A bill photographed askew puts the price well above or below its item. Level it first.
        double slope = tilt(boxes);
        List<Box> sorted = new ArrayList<Box>();
        for (Box b : boxes) {
            int drop = (int) Math.round(slope * b.left);
            sorted.add(new Box(b.text, b.left, b.top - drop, b.bottom - drop));
        }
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
            "(?i)(?<![\\d.])(\\d+(?:\\.\\d+)?)\\s*(kgs?|gms?|grams?|g|ml|ltrs?|litres?|l)\\b(?!\\s*(?:of\\s+)?(?:protein|fibre|fiber))");
    private static final Pattern TIMES = Pattern.compile(
            "(?i)(?:(?<![\\w.])[x×]\\s*(\\d{1,2})(?![\\d.])|(?<![\\d.])(\\d{1,2})\\s*[x×](?![a-z])|\\bqty\\s*[:.-]?\\s*(\\d{1,2})\\b)");
    private static final Pattern PIECES = Pattern.compile(
            "(?i)(?:\\bpack of (\\d{1,2})\\b|(?<![\\d.])(\\d{1,2})\\s*(?:pcs?|pieces?|units?|nos?)\\b)");
    private static final Pattern PLAIN_NUMBER = Pattern.compile("(?<![\\w.])\\d+(?:\\.\\d+)?(?![\\w.%])");

    /** The groceries Rasoi is sure of: the ticked part of {@link #readBill}. */
    public static List<Ingredient> fromText(List<String> rows, Collection<String> known) {
        List<Ingredient> out = new ArrayList<Ingredient>();
        for (Invoice.Line l : readBill(rows, known, null)) if (l.food) out.add(l.item);
        return out;
    }

    // ---- a picture of a bill or an order, read on the phone ----

    /** Lines that are about the order or the shop, never a thing bought. */
    private static final Pattern NOT_ITEM = Pattern.compile("(?i)\\b(total|subtotal|delivery|delivered|handling|"
            + "charges?|fees?|gst|cgst|sgst|taxes|tax|discount|savings?|saved|invoice|order|bill|cash|paid|payment|"
            + "upi|mrp|items?|qty|rate|amount|thank|thanks|visit|address|phone|mobile|gstin|fssai|help|support|"
            + "refund|cashback|coupon|wallet|status|arriving|minutes?|mins?|summary|details|review|rating|"
            + "supermarts?|limited|ltd|store|cashier|counter|date|time|change|tender|card|balance|points|"
            + "pan|cin|igst|cess|hsn|upc|asin|seller|sold|supply|state|pincode|code|license|licence|"
            + "reverse|authorised|signatory|convenience|registration|description|taxable|unit)\\b");
    /** Shop codes such as "B01DIO6JXG", which are not words. */
    private static final Pattern CODE = Pattern.compile("(?i)\\b(?=[a-z0-9]*\\d[a-z0-9]*[a-z])(?=[a-z0-9]*[a-z][a-z0-9]*\\d)[a-z0-9]{6,}\\b");
    private static final Pattern MONEY = Pattern.compile("(?i)(?:₹|\\brs\\.?|\\binr)\\s*\\d[\\d,]*(?:\\.\\d+)?|\\b\\d+\\.\\d{2,3}\\b");

    /** What to remember a line by: its words, without amounts and prices. */
    static String key(String row) {
        String s = CODE.matcher(MONEY.matcher(Names.tidyReading(row)).replaceAll(" ")).replaceAll(" ");
        s = TIMES.matcher(SIZE.matcher(s).replaceAll(" ")).replaceAll(" ");
        s = Names.clean(s).replaceAll("\\b\\d+\\b", " ").replaceAll("\\s+", " ").trim();
        return s.length() > 60 ? s.substring(0, 60) : s;
    }

    private static boolean hasAmount(String row) {
        return SIZE.matcher(row).find() || TIMES.matcher(row).find() || PIECES.matcher(row).find();
    }

    /** A line holding only a size, a count or a price, which belongs to the name above it. */
    private static boolean onlyAmounts(String row) {
        return key(row).replaceAll("\\b(pack|packet|pouch|bottle|jar|box|combo|pcs?|pieces?|units?|nos?|of|x|off)\\b", "")
                .trim().length() < 3;
    }

    /**
     * Everything that looks like a thing bought. Groceries Rasoi knows come ticked. Other products
     * are listed unticked, so nothing is silently dropped; corrections made before are applied.
     */
    public static List<Invoice.Line> readBill(List<String> read, Collection<String> known, Store store) {
        List<String> rows = new ArrayList<String>();
        for (String r : read) rows.add(Names.tidyReading(r));
        int n = rows.size();
        String[] names = new String[n];
        boolean[] ticked = new boolean[n];
        for (int i = 0; i < n; i++) {
            String key = key(rows.get(i));
            JSONObject fix = store == null || key.isEmpty() ? null : store.data("billfix:" + key);
            if (fix != null) {
                names[i] = fix.optString("name");
                ticked[i] = true;
            } else {
                names[i] = Names.findRead(rows.get(i), known);
                ticked[i] = names[i] != null && !Catalog.household(names[i]);
            }
        }
        // A long name in a bill's table wraps onto the lines below its numbers: that is one product.
        boolean[] wrapped = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (wrapped[i] || quantityColumn(rows.get(i)) <= 0) continue;
            for (int j = i + 1; j <= i + 3 && j < n; j++) {
                if (hasAmount(rows.get(j)) || quantityColumn(rows.get(j)) > 0) break;
                if (names[j] == null) continue;
                if (names[i] == null) {
                    names[i] = names[j];
                    ticked[i] = ticked[j];
                }
                names[j] = null;
                ticked[j] = false;
                wrapped[j] = true;
            }
        }
        // The same name again close by, with no amount of its own, is the same product still.
        for (int i = 0; i < n; i++) {
            if (names[i] == null || wrapped[i]) continue;
            for (int j = i + 1; j <= i + 2 && j < n; j++) {
                if (wrapped[j] || !names[i].equals(names[j])) continue;
                if (!hasAmount(rows.get(j)) && quantityColumn(rows.get(j)) <= 0) {
                    wrapped[j] = true;
                    names[j] = null;
                } else if (!hasAmount(rows.get(i)) && quantityColumn(rows.get(i)) <= 0) {
                    wrapped[i] = true;
                }
            }
        }
        List<Invoice.Line> out = new ArrayList<Invoice.Line>();
        for (int i = 0; i < n; i++) {
            String row = rows.get(i);
            if (wrapped[i]) continue;
            if (names[i] == null) {
                if (NOT_ITEM.matcher(row).find() || onlyAmounts(row) || !row.matches(".*\\p{L}{3}.*")) continue;
                // It has to look bought: a size or a bill's quantity on the line, or a size or count below.
                boolean bought = hasAmount(row) || quantityColumn(row) > 0;
                // On an order screen the price often sits on a line of its own between name and size.
                for (int j = i + 1; !bought && j <= i + 2 && j < n && names[j] == null && onlyAmounts(rows.get(j)); j++) {
                    bought = hasAmount(rows.get(j));
                }
                if (!bought) continue;
            }
            StringBuilder around = new StringBuilder(row);
            for (int j = i + 1; j <= i + 3 && j < n && names[j] == null; j++) {
                // A line with words of its own is probably another product; a bare price is passed over.
                if (!onlyAmounts(rows.get(j))) break;
                around.append("  ").append(rows.get(j));
            }
            String key = key(row);
            if (names[i] != null) {
                out.add(new Invoice.Line(amount(names[i], row, around.toString()), ticked[i], key,
                        around.toString()));
            } else {
                String name = shortName(key);
                if (!name.isEmpty()) {
                    out.add(new Invoice.Line(amount(name, row, around.toString()), false, key, around.toString()));
                }
            }
        }
        return out;
    }

    private static String shortName(String key) {
        String[] words = key.replaceAll("\\b(pack|of|pcs?|x)\\b", " ").trim().split("\\s+");
        StringBuilder s = new StringBuilder();
        for (int i = 0, kept = 0; i < words.length && kept < 5; i++) {
            if (words[i].length() < 2) continue;
            s.append(s.length() == 0 ? "" : " ").append(words[i]);
            kept++;
        }
        return s.toString();
    }

    /**
     * {@link #combine} for read lines: a line already seen in an earlier screenshot is not counted
     * again; pages of a PDF all count.
     */
    public static List<Invoice.Line> combineLines(List<List<Invoice.Line>> screenshots,
            List<List<Invoice.Line>> documents) {
        List<Invoice.Line> out = new ArrayList<Invoice.Line>();
        List<String> seen = new ArrayList<String>();
        for (List<Invoice.Line> picture : screenshots) {
            List<String> mine = new ArrayList<String>();
            for (Invoice.Line l : picture) {
                String line = l.item.name + "|" + l.item.qty + "|" + l.item.unit;
                mine.add(line);
                if (!seen.contains(line)) out.add(l);
            }
            seen.addAll(mine);
        }
        for (List<Invoice.Line> document : documents) out.addAll(document);
        return Invoice.merge(out);
    }

    /**
     * What the person fixed on the check list, kept as a pair: the line as read, and what it really
     * was. A corrected name or a newly ticked unknown line is used from the next bill on; amounts are
     * kept for improving the reading, not replayed. Only lines the person ticked are ever saved, and
     * the pair stays in the household's own records. Unticking forgets; it never teaches Rasoi to skip
     * a grocery, since that is usually just "not this time".
     */
    public static void learn(Store store, Invoice.Line read, boolean ticked, Ingredient fixed)
            throws JSONException {
        if (read.source.length() < 3) return;
        String id = "billfix:" + read.source;
        if (!ticked) {
            store.delete(id);
            return;
        }
        boolean changed = !read.food || !fixed.name.equals(read.item.name) || !fixed.unit.equals(read.item.unit)
                || Math.abs(fixed.qty - read.item.qty) > 1e-6;
        if (!changed) return;
        // Long numbers on a bill line are codes or phone numbers; neither helps.
        String line = read.read.replaceAll("\\d{6,}", " ").replaceAll("\\S+@\\S+", " ").replaceAll("\\s+", " ").trim();
        store.put(id, "billfix", new JSONObject().put("name", fixed.name)
                .put("read", line.length() > 160 ? line.substring(0, 160) : line)
                .put("was", IngredientParser.format(read.item))
                .put("qty", fixed.qty).put("unit", fixed.unit)
                .put("category", GroceryPlanner.category(fixed.name)), false);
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
        double column = quantityColumn(row);
        if (column > 0) {
            if (column != Math.rint(column)) return new Ingredient(name, column, "kg"); // weighed at the counter
            if (size == 0) return new Ingredient(name, column, "");
            count = (int) column;
        }
        if (size > 0) return new Ingredient(name, size * Math.max(1, count), unit);
        Matcher pieces = PIECES.matcher(around);
        double each = pieces.find() ? Integer.parseInt(first(pieces)) : 1;
        return new Ingredient(name, each * Math.max(1, count), "");
    }

    /**
     * The quantity in a row of a bill or invoice, or 0. Those rows also hold codes, tax and
     * discounts, so a number only counts as the quantity when quantity x rate gives a later amount.
     */
    private static double quantityColumn(String row) {
        List<String> numbers = new ArrayList<String>();
        Matcher m = PLAIN_NUMBER.matcher(SIZE.matcher(row).replaceAll(" "));
        while (m.find()) numbers.add(m.group());
        double one = 0;
        // Some bills print rate, quantity, amount: "43.00  3  129.00".
        // A discount column may sit between the rate and the quantity.
        for (int i = 0; i + 2 < numbers.size(); i++) {
            if (!numbers.get(i).contains(".")) continue;
            double rate = Double.parseDouble(numbers.get(i));
            for (int j = i + 1; j <= i + 2 && j + 1 < numbers.size(); j++) {
                if (!numbers.get(j).matches("\\d{1,2}") || !numbers.get(j + 1).contains(".")) continue;
                double q = Double.parseDouble(numbers.get(j));
                if (q > 1 && q <= 50 && rate > 0
                        && Math.abs(rate * q - Double.parseDouble(numbers.get(j + 1))) <= 0.05) return q;
            }
        }
        for (int i = 0; i + 2 < numbers.size(); i++) {
            double q = Double.parseDouble(numbers.get(i));
            boolean weighed = numbers.get(i).matches("\\d+\\.\\d{3}");
            if (q <= 0 || q > 50 || (q != Math.rint(q) && !weighed)) continue;
            for (int j = i + 1; j + 1 < numbers.size(); j++) {
                if (!numbers.get(j).contains(".")) continue;
                double amount = q * Double.parseDouble(numbers.get(j));
                for (int k = j + 1; k < numbers.size(); k++) {
                    if (!numbers.get(k).contains(".") || amount <= 0) continue;
                    if (Math.abs(amount - Double.parseDouble(numbers.get(k))) > Math.max(0.05, amount * 0.005)) continue;
                    if (q != 1) return q;
                    one = 1;
                }
            }
        }
        return one;
    }

    private static String first(Matcher m) {
        for (int g = 1; g <= m.groupCount(); g++) if (m.group(g) != null) return m.group(g);
        return "1";
    }

    /**
     * Joins what was read. Long orders take overlapping screenshots, so a line already seen in an
     * earlier screenshot is not counted again. PDF invoices never overlap, so they are all added.
     */
    public static List<Ingredient> combine(List<List<Ingredient>> screenshots, List<List<Ingredient>> documents) {
        List<Ingredient> out = new ArrayList<Ingredient>();
        List<String> seen = new ArrayList<String>();
        for (List<Ingredient> picture : screenshots) {
            List<String> mine = new ArrayList<String>();
            for (Ingredient i : picture) {
                String line = i.name + "|" + i.qty + "|" + i.unit;
                mine.add(line);
                if (seen.contains(line)) continue;
                add(out, i);
            }
            seen.addAll(mine);
        }
        for (List<Ingredient> document : documents) for (Ingredient i : document) add(out, i);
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
     * One tap of "+" or "−" on something at home. It is a ledger entry like a purchase, so taps on
     * two phones both count. {@code delta} is in the item's own unit; stock never goes below zero.
     */
    public static void adjust(Store store, Item item, double delta) throws JSONException {
        if (item.staple) return;
        String unit = item.ingredient.unit;
        double change = Units.toBase(delta, unit), left = Units.toBase(item.ingredient.qty, unit);
        if (change < -left) change = -left;
        if (change == 0) return;
        JSONObject use = new JSONObject().put("item", item.id).put("stamp", item.stamp).put("qty", -change);
        store.put("bought:" + Store.newId(), "bought",
                new JSONObject().put("name", item.ingredient.name).put("uses", new JSONArray().put(use)), false);
    }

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
            Basket.settleExtras(store, name, unit, qty);
            // A recent tick of this item was this same shopping, so only the difference counts.
            Basket.Claim ticked = Basket.claim(store, name, unit);
            double more = qty - ticked.qty;
            Item target = null, fromTick = null;
            double rate = 0;
            boolean staple = false;
            for (Item item : store.pantry()) {
                if (!GroceryPlanner.normalise(item.ingredient.name).equals(name)) continue;
                if (item.staple) {
                    staple = true;
                    break;
                }
                if (item.id.equals(ticked.item)) fromTick = item;
                String theirs = Units.base(item.ingredient.unit);
                if (theirs.equals(unit)) {
                    if (target == null || rate != 1) target = item;
                    rate = 1;
                } else if (target == null && Basket.rate(name, unit, theirs) > 0) {
                    target = item;
                    rate = Basket.rate(name, unit, theirs);
                }
            }
            // Less than was ticked: the correction comes off what the tick added.
            if (more < 0 && fromTick != null) {
                target = fromTick;
                rate = Basket.rate(name, unit, Units.base(fromTick.ingredient.unit));
            }
            String line = IngredientParser.format(b) + (ticked.qty > 0 ? " (replaces your tick)" : "");
            if (staple) {
                done.add(b.name + ": already marked always in stock");
            } else if (target == null) {
                store.savePantry(null, b);
                done.add(line);
            } else {
                if (Math.abs(more) > 1e-6) Basket.use(store, "bought:" + Store.newId(), target, -more * rate);
                done.add(line);
            }
        }
        return done;
    }
}
