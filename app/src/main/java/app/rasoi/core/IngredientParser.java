package app.rasoi.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads lines such as "200 g paneer", "1/2 tsp turmeric", "2 onion" or "salt". */
public final class IngredientParser {
    private IngredientParser() { }

    private static final Pattern QTY = Pattern.compile("^(\\d+\\s+\\d+/\\d+|\\d+/\\d+|\\d*\\.?\\d+)\\s*(.*)$");

    public static Ingredient parse(String line) {
        String s = line.trim().replaceAll("\\s+", " ");
        if (s.startsWith("- ")) s = s.substring(2);
        if (s.isEmpty()) return null;
        s = s.replaceAll("(?i)\\s*,?\\s*to taste$", "");
        double qty = 0;
        String unit = "";
        Matcher m = QTY.matcher(s);
        if (m.matches() && !m.group(2).isEmpty()) {
            qty = number(m.group(1));
            s = m.group(2).trim();
            int space = s.indexOf(' ');
            String first = space < 0 ? s : s.substring(0, space);
            String canonical = Units.canonical(first);
            // "2 cloves" alone is the spice, not two of nothing.
            if (canonical != null && space > 0) {
                unit = canonical;
                s = s.substring(space + 1).trim();
                if (s.startsWith("of ")) s = s.substring(3);
            }
        }
        return new Ingredient(s, qty, unit);
    }

    public static List<Ingredient> parseAll(String text) {
        List<Ingredient> out = new ArrayList<Ingredient>();
        for (String line : text.split("\n")) {
            Ingredient i = parse(line);
            if (i != null) out.add(i);
        }
        return out;
    }

    public static String format(Ingredient i) {
        if (i.qty <= 0) return i.name;
        String unit = i.unit.isEmpty() ? "" : i.unit + " ";
        return Units.number(i.qty) + " " + unit + i.name;
    }

    private static double number(String s) {
        double total = 0;
        for (String part : s.split("\\s+")) {
            int slash = part.indexOf('/');
            if (slash < 0) {
                total += Double.parseDouble(part);
            } else {
                double den = Double.parseDouble(part.substring(slash + 1));
                if (den != 0) total += Double.parseDouble(part.substring(0, slash)) / den;
            }
        }
        return total;
    }
}
