package app.rasoi.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the item table of a shop invoice (Amazon, Blinkit, Zepto and ones laid out like them) from
 * the PDF's own text. Every row is kept, known grocery or not; fees and things that are not food
 * are marked so they start unticked.
 */
public final class Invoice {
    private Invoice() { }

    /** A word and where it sits on its page, in PDF points from the top left. */
    public static final class Word {
        final int page;
        final float x0, x1, y;
        final String text;

        public Word(int page, float x0, float x1, float y, String text) {
            this.page = page;
            this.x0 = x0;
            this.x1 = x1;
            this.y = y;
            this.text = text;
        }
    }

    /** One thing on the invoice, ready to show. */
    public static final class Line {
        public final Ingredient item;
        /** False for fees, things like cream or a hair straightener, and names not yet trusted. */
        public final boolean food;
        /** What the picture said, for remembering a correction. "" when there is nothing to learn from. */
        public final String source;

        /** The line or two of the bill it came from, as read. */
        public final String read;

        public Line(Ingredient item, boolean food) {
            this(item, food, "", "");
        }

        public Line(Ingredient item, boolean food, String source, String read) {
            this.item = item;
            this.food = food;
            this.source = source;
            this.read = read;
        }
    }

    /** A column heading, or a run of words sitting together. */
    private static final class Cell {
        float x0, x1;
        String text;
    }

    /** A table row being collected; it can carry on over a page break. */
    private static final class Entry {
        final StringBuilder description = new StringBuilder();
        String quantity, hsn = "";
    }

    private static final class Columns {
        float serialLeft, serialRight, left, right, qtyLeft, qtyRight, hsnLeft = -1, hsnRight = -1;
    }

    private static final Pattern NUMBER = Pattern.compile("\\d{1,3}(?:\\.\\d{1,3})?");

    public static List<Line> read(List<Word> words, Collection<String> known) {
        List<Entry> entries = new ArrayList<Entry>();
        int page = Integer.MIN_VALUE;
        List<Word> onPage = new ArrayList<Word>();
        boolean[] open = {false}; // a table that has not reached its total yet
        for (Word w : words) {
            if (w.page != page) {
                page(onPage, entries, open);
                onPage = new ArrayList<Word>();
                page = w.page;
            }
            onPage.add(w);
        }
        page(onPage, entries, open);

        List<Line> out = new ArrayList<Line>();
        for (Entry e : entries) {
            Line line = line(e, known);
            if (line != null) add(out, line);
        }
        return out;
    }

    /** A product as a shop's past order lists it, named and measured the way an invoice row is. */
    public static Line product(String description, String pack, double count, Collection<String> known) {
        String all = description.replaceAll("\\s+", " ").trim();
        boolean food = food("", all);
        String name = food ? knownName(all, known) : null;
        if (name == null) name = shorten(all);
        return new Line(measure(name, (all + " " + pack).trim(), count > 0 ? count : 1), food);
    }

    /** Joins the same thing bought on two lines, and puts what starts unticked at the end. */
    public static List<Line> merge(List<Line> lines) {
        List<Line> out = new ArrayList<Line>();
        for (Line l : lines) add(out, l);
        List<Line> sorted = new ArrayList<Line>();
        for (Line l : out) if (l.food) sorted.add(l);
        for (Line l : out) if (!l.food) sorted.add(l);
        return sorted;
    }

    private static void add(List<Line> list, Line l) {
        for (int i = 0; i < list.size(); i++) {
            Line have = list.get(i);
            if (have.food == l.food && have.item.name.equals(l.item.name) && have.item.unit.equals(l.item.unit)) {
                list.set(i, new Line(amount(l.item.name, have.item.qty + l.item.qty, l.item.unit), l.food,
                        have.source.isEmpty() ? l.source : have.source, have.source.isEmpty() ? l.read : have.read));
                return;
            }
        }
        list.add(l);
    }

    // ---- finding the table ----

    private static List<List<Word>> rows(List<Word> words) {
        List<Word> sorted = new ArrayList<Word>(words);
        Collections.sort(sorted, new Comparator<Word>() {
            public int compare(Word a, Word b) { return Float.compare(a.y, b.y); }
        });
        List<List<Word>> rows = new ArrayList<List<Word>>();
        float y = 0;
        for (Word w : sorted) {
            if (rows.isEmpty() || w.y - y > 2) {
                rows.add(new ArrayList<Word>());
                y = w.y;
            }
            rows.get(rows.size() - 1).add(w);
        }
        for (List<Word> row : rows) {
            Collections.sort(row, new Comparator<Word>() {
                public int compare(Word a, Word b) { return Float.compare(a.x0, b.x0); }
            });
        }
        return rows;
    }

    private static List<Cell> cells(List<Word> row) {
        List<Cell> out = new ArrayList<Cell>();
        Cell last = null;
        for (Word w : row) {
            if (last != null && w.x0 - last.x1 < 4) {
                last.text += " " + w.text;
                last.x1 = Math.max(last.x1, w.x1);
                continue;
            }
            last = new Cell();
            last.x0 = w.x0;
            last.x1 = w.x1;
            last.text = w.text;
            out.add(last);
        }
        return out;
    }

    private static boolean has(List<Word> row, String... starts) {
        for (Word w : row) {
            String t = w.text.toLowerCase(Locale.US);
            for (String s : starts) if (t.startsWith(s)) return true;
        }
        return false;
    }

    private static void page(List<Word> words, List<Entry> entries, boolean[] open) {
        List<List<Word>> rows = rows(words);
        for (int i = 0; i < rows.size(); i++) {
            if (!has(rows.get(i), "qty", "quantity")) continue;
            float y = rows.get(i).get(0).y;
            boolean described = false;
            for (List<Word> row : rows) {
                if (Math.abs(row.get(0).y - y) <= 15 && has(row, "description")) described = true;
            }
            if (!described) continue;
            // The heading is often two or three tightly packed lines.
            int first = i, last = i;
            while (first > 0 && rows.get(first).get(0).y - rows.get(first - 1).get(0).y <= 8.5f) first--;
            while (last + 1 < rows.size() && rows.get(last + 1).get(0).y - rows.get(last).get(0).y <= 8.5f) last++;
            Columns c = columns(rows.subList(first, last + 1));
            if (c == null) continue;
            int end = last + 1;
            float before = rows.get(last).get(0).y;
            boolean totalled = false;
            while (end < rows.size()) {
                List<Word> row = rows.get(end);
                String start = row.get(0).text.toLowerCase(Locale.US);
                String all = text(row).toLowerCase(Locale.US);
                if (start.startsWith("total") || all.startsWith("item total") || all.startsWith("amount in")
                        || all.startsWith("grand total") || all.startsWith("invoice value")) {
                    totalled = true;
                    break;
                }
                // Page footers, or the next thing on the page.
                if (start.startsWith("*") || all.matches(".*page \\d+ of \\d+.*") || row.get(0).y - before > 40) break;
                before = row.get(0).y;
                end++;
            }
            body(rows.subList(last + 1, end), c, entries, open[0]);
            open[0] = !totalled;
            i = end - 1;
        }
    }

    private static String text(List<Word> row) {
        StringBuilder s = new StringBuilder();
        for (Word w : row) s.append(s.length() == 0 ? "" : " ").append(w.text);
        return s.toString();
    }

    private static Columns columns(List<List<Word>> heading) {
        List<Cell> cells = new ArrayList<Cell>();
        for (List<Word> row : heading) cells.addAll(cells(row));
        Cell description = null, qty = null, hsn = null;
        float leftmost = Float.MAX_VALUE;
        for (Cell cell : cells) {
            String t = cell.text.toLowerCase(Locale.US);
            if (description == null && t.contains("description")) description = cell;
            if (qty == null && (t.startsWith("qty") || t.startsWith("quantity"))) qty = cell;
            if (hsn == null && t.startsWith("hsn")) hsn = cell;
            leftmost = Math.min(leftmost, cell.x0);
        }
        if (description == null || qty == null) return null;
        Columns c = new Columns();
        c.serialLeft = leftmost - 4;
        float serialRight = leftmost;
        for (Cell cell : cells) if (cell.x0 - leftmost < 8 && cell != description) {
            serialRight = Math.max(serialRight, cell.x1);
        }
        c.serialRight = serialRight + 4;
        c.left = c.serialRight - 3;
        c.right = qty.x0 - 3;
        for (Cell cell : cells) {
            if (cell.x1 < description.x0) c.left = Math.max(c.left, cell.x1 + 1);
            if (cell.x0 > description.x1) c.right = Math.min(c.right, cell.x0 - 3);
        }
        // Item text starts no later than its own heading does.
        c.left = Math.min(c.left, description.x0 - 1);
        c.qtyLeft = qty.x0 - 8;
        c.qtyRight = qty.x1 + 8;
        if (hsn != null && hsn != description) {
            c.hsnLeft = hsn.x0 - 12;
            c.hsnRight = hsn.x1 + 12;
        }
        return c;
    }

    // ---- splitting the table into rows ----

    private static void body(List<List<Word>> rows, Columns c, List<Entry> entries, boolean continues) {
        List<Word> serials = new ArrayList<Word>();
        for (List<Word> row : rows) {
            Word w = row.get(0);
            if (w.x0 >= c.serialLeft && w.x1 <= c.serialRight && w.text.matches("\\d{1,3}")) serials.add(w);
        }
        float firstText = Float.MAX_VALUE;
        for (List<Word> row : rows) {
            for (Word w : row) {
                if (w.x0 >= c.left && w.x0 < c.right) firstText = Math.min(firstText, w.y);
            }
        }
        // Amazon and Blinkit number the first line of a row; Zepto puts the number halfway down it.
        boolean centred = !continues && !serials.isEmpty() && serials.get(0).y - firstText > 6;
        Entry carried = continues && !entries.isEmpty() ? entries.get(entries.size() - 1) : null;

        List<Entry> fresh = new ArrayList<Entry>();
        for (int i = 0; i < serials.size(); i++) fresh.add(new Entry());
        float[] tops = new float[serials.size()];
        float top = firstText;
        float bottom = -1;
        int k = 0;
        for (int i = 0; i < serials.size(); i++) tops[i] = serials.get(i).y - 5;
        if (centred) {
            // Each row reaches as far below its number as it starts above it.
            for (List<Word> row : rows) {
                float y = row.get(0).y;
                if (k >= serials.size() || y < firstText) continue;
                if (bottom >= 0 && y > bottom) {
                    k++;
                    if (k >= serials.size()) break;
                    top = y;
                    bottom = -1;
                }
                if (bottom < 0) {
                    tops[k] = top;
                    bottom = 2 * serials.get(k).y - top + 5;
                }
            }
        }
        for (List<Word> row : rows) {
            float y = row.get(0).y;
            int at = -1;
            while (at + 1 < serials.size() && y >= tops[at + 1] - 0.5f) at++;
            Entry e = at >= 0 ? fresh.get(at) : carried;
            if (e == null) continue;
            for (Word w : row) {
                float middle = (w.x0 + w.x1) / 2;
                if (w.x0 >= c.left && w.x0 < c.right) {
                    e.description.append(e.description.length() == 0 ? "" : " ").append(w.text);
                } else if (e.quantity == null && middle >= c.qtyLeft && middle <= c.qtyRight
                        && NUMBER.matcher(w.text).matches()) {
                    e.quantity = w.text;
                } else if (e.hsn.isEmpty() && middle >= c.hsnLeft && middle <= c.hsnRight
                        && w.text.matches("\\d{4,8}")) {
                    e.hsn = w.text;
                }
            }
        }
        entries.addAll(fresh);
    }

    // ---- what a row means ----

    private static final Pattern ASIN = Pattern.compile("\\bB0[A-Z0-9]{8}\\b");
    private static final Pattern HSN = Pattern.compile("(?i)\\(?\\s*HSN\\s*[-:]?\\s*(\\d{4,8})?\\s*\\)?");
    private static final Pattern MONEY = Pattern.compile("(?:₹|Rs\\.?\\s)\\s*[\\d,]+(?:\\.\\d+)?");
    private static final Pattern SIZE = Pattern.compile(
            "(?i)(?<![\\d.])(?:(\\d{1,2})\\s*[x×]\\s*)?(\\d+(?:\\.\\d+)?)\\s*(kgs?|gms?|grams?|g|ml|ltrs?|litres?|l)\\b"
            + "(?!\\s*(?:of\\s+)?(?:protein|fib))");
    private static final Pattern PIECES = Pattern.compile(
            "(?i)(?<![\\d.])(\\d{1,3})\\s*(?:pcs?|pieces?|units?|nos?)\\b");
    private static final Pattern PACK_OF = Pattern.compile("(?i)\\bpack of (\\d{1,2})\\b");
    private static final Pattern FEE = Pattern.compile(
            "(?i)\\b(fee|fees|charge|charges|delivery|shipping|handling|convenience|platform|surge|tip|donation)\\b");
    private static final Pattern NOT_FOOD = Pattern.compile(
            "(?i)\\b(soap|shampoo|conditioner|cream(?!\\s+(?:milk|cheese|biscuit))|lotion|detergent|cleaner|"
            + "toothpaste|brush|face ?wash|mascara|eyeliner|lipstick|deodorant|razor|diaper|sanitary|tissue|"
            + "napkin|foil|bulb|battery|charger|cable|cigarette|clove\\(packet\\))\\b");

    private static Line line(Entry e, Collection<String> known) {
        String all = e.description.toString();
        String hsn = e.hsn;
        Matcher h = HSN.matcher(all);
        while (h.find()) if (hsn.isEmpty() && h.group(1) != null) hsn = h.group(1);
        Matcher asin = ASIN.matcher(all);
        if (asin.find()) all = all.substring(0, asin.start());
        all = MONEY.matcher(HSN.matcher(all).replaceAll(" ")).replaceAll(" ");
        all = all.replaceAll("\\s+", " ").replaceAll("[\\s|(,-]+$", "").trim();
        if (all.isEmpty()) return null;

        boolean food = food(hsn, all);
        double bought = 1;
        if (e.quantity != null) bought = Double.parseDouble(e.quantity);
        if (bought <= 0) return null;

        String name = food ? knownName(all, known) : null;
        if (name == null) name = shorten(all);
        return new Line(measure(name, all, bought), food);
    }

    /** The tax code says what a thing is: chapters 2 to 22 are food and drink, 2501 is salt. */
    private static boolean food(String hsn, String description) {
        if (hsn.length() == 5 || hsn.length() == 7) hsn = "0" + hsn; // a leading zero gets dropped
        if (hsn.length() >= 4) {
            int chapter = Integer.parseInt(hsn.substring(0, 2));
            return (chapter >= 2 && chapter <= 22) || hsn.startsWith("2501");
        }
        return !FEE.matcher(description).find() && !NOT_FOOD.matcher(description).find();
    }

    private static Ingredient measure(String name, String description, double bought) {
        Matcher size = SIZE.matcher(description);
        Matcher pack = PACK_OF.matcher(description);
        int packOf = pack.find() ? Integer.parseInt(pack.group(1)) : 1;
        if (size.find()) {
            double each = Double.parseDouble(size.group(2));
            if (size.group(1) != null) each *= Integer.parseInt(size.group(1));
            String u = size.group(3).toLowerCase(Locale.US);
            String unit = u.startsWith("k") ? "kg" : u.startsWith("g") ? "g" : u.startsWith("m") ? "ml" : "l";
            return amount(name, each * packOf * bought, unit);
        }
        Matcher pieces = PIECES.matcher(description);
        if (pieces.find()) return amount(name, Integer.parseInt(pieces.group(1)) * bought, "");
        boolean packet = description.matches("(?is).*\\b(pack|packet|pouch)\\b.*");
        return amount(name, bought * packOf, packet ? "packet" : "");
    }

    private static Ingredient amount(String name, double qty, String unit) {
        if ((unit.equals("g") || unit.equals("ml")) && qty >= 1000) {
            qty /= 1000;
            unit = unit.equals("g") ? "kg" : "l";
        }
        return new Ingredient(name, Math.round(qty * 1000) / 1000.0, unit);
    }

    // ---- what to call it ----

    /** Words after the grocery's name that do not change what it is. */
    private static final Pattern FILLER = Pattern.compile(
            "( (pouch|pack|packet|bottle|jar|box|slice|slices|fresh|economy|robusta|premium|regular|medium|large|"
            + "small|loose|local|desi|hybrid))+$");

    private static String head(String description) {
        String s = description.toLowerCase(Locale.US).replaceAll("^amazon brand\\s*-\\s*", "");
        s = s.replaceAll("\\([^)]*\\)", " ").replaceAll("\\(.*$", " ");
        String[] parts = s.split("\\||,| - | -(?=\\d)");
        String head = parts.length == 0 ? "" : parts[0].trim();
        // "Kissan, Coconut Chutney": one word before the comma is only the brand.
        if (head.indexOf(' ') < 0 && parts.length > 1) head = head + " " + parts[1].trim();
        head = head.split(" with | for ")[0];
        head = SIZE.matcher(head).replaceAll(" ");
        head = PACK_OF.matcher(PIECES.matcher(head).replaceAll(" ")).replaceAll(" ");
        head = head.replaceAll("\\s+", " ").replaceAll("[\\s/&+.-]+$", "").trim();
        return head.replaceAll("( (pouch|pack|packet|bottle|jar|box))+$", "");
    }

    /** The grocery the row is, when its name ends in one. "Potato Cheese Bites" is neither potato nor cheese. */
    private static String knownName(String description, Collection<String> known) {
        String text = " " + Names.clean(head(description));
        text = FILLER.matcher(text).replaceAll("") + " ";
        String best = null, name = null;
        for (Map.Entry<String, String> e : Names.aliases(known).entrySet()) {
            String alias = e.getKey();
            boolean hit = text.endsWith(" " + alias + " ") || text.endsWith(" " + alias + "s ")
                    || text.endsWith(" " + alias + "es ");
            if (hit && (best == null || alias.length() > best.length())) {
                best = alias;
                name = e.getValue();
            }
        }
        if (best == null) return null;
        if (!best.contains(" ") && text.matches(".* (peanut|almond|cashew|coconut|soy|soya|oat|cocoa|condensed) "
                + "(milk|butter|cream) $")) {
            return null;
        }
        return Names.processed(text, best) ? null : name;
    }

    private static String shorten(String description) {
        String head = head(description);
        if (head.isEmpty()) head = description.toLowerCase(Locale.US);
        String[] words = head.split(" ");
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < words.length && i < 6; i++) s.append(i == 0 ? "" : " ").append(words[i]);
        return s.toString();
    }
}
