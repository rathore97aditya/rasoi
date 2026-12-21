package app.rasoi.core;

import java.util.Locale;

/** Converts to a base unit so "1 kg" and "500 g" can be added together. */
public final class Units {
    private Units() { }

    public static String canonical(String unit) {
        String u = unit.toLowerCase(Locale.US).trim();
        if (u.endsWith(".")) u = u.substring(0, u.length() - 1);
        switch (u) {
            case "g": case "gm": case "gms": case "gram": case "grams": return "g";
            case "kg": case "kgs": return "kg";
            case "ml": return "ml";
            case "l": case "ltr": case "litre": case "litres": case "liter": case "liters": return "l";
            case "tsp": case "teaspoon": case "teaspoons": return "tsp";
            case "tbsp": case "tablespoon": case "tablespoons": return "tbsp";
            case "cup": case "cups": return "cup";
            case "pc": case "pcs": case "piece": case "pieces": return "";
            case "pinch": case "pinches": return "pinch";
            case "bunch": case "bunches": return "bunch";
            case "packet": case "packets": case "pkt": return "packet";
            case "can": case "cans": return "can";
            case "slice": case "slices": return "slice";
            case "clove": case "cloves": return "clove";
            case "inch": return "inch";
            default: return null;
        }
    }

    public static String base(String unit) {
        if (unit.equals("kg")) return "g";
        if (unit.equals("l")) return "ml";
        if (unit.equals("tbsp")) return "tsp";
        return unit;
    }

    public static double toBase(double qty, String unit) {
        if (unit.equals("kg") || unit.equals("l")) return qty * 1000;
        if (unit.equals("tbsp")) return qty * 3;
        return qty;
    }

    /** Human text for an amount in a base unit. Shopping amounts are rounded up. */
    public static String format(double qty, String baseUnit) {
        if (qty <= 0) return "";
        if (baseUnit.equals("g") && qty >= 1000) return number(qty / 1000) + " kg";
        if (baseUnit.equals("ml") && qty >= 1000) return number(qty / 1000) + " L";
        if (baseUnit.equals("g") || baseUnit.equals("ml")) return number(Math.ceil(qty - 1e-6)) + " " + baseUnit;
        if (baseUnit.equals("tsp")) {
            if (qty >= 3 && Math.abs(qty / 3 - Math.rint(qty / 3)) < 1e-6) return number(qty / 3) + " tbsp";
            return number(qty) + " tsp";
        }
        if (baseUnit.equals("cup")) return number(qty) + " cup";
        String whole = number(Math.ceil(qty - 1e-6));
        return baseUnit.isEmpty() ? whole : whole + " " + baseUnit;
    }

    public static String number(double d) {
        if (Math.abs(d - Math.rint(d)) < 1e-6) return String.valueOf((long) Math.rint(d));
        String s = String.format(Locale.US, "%.2f", d);
        while (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        return s;
    }
}
