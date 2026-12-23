package app.rasoi.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Turns what a shop, a bill or a person calls something ("Pyaz", "Toned Milk", "aloo") into the
 * name the recipes use, so bought stock matches what a meal needs.
 */
public final class Names {
    private Names() { }

    /** Each row: the name we store, then other ways people write it. */
    private static final String[][] COMMON = {
            {"potato", "aloo", "alu", "potatoes", "batata"}, {"onion", "pyaz", "pyaaz", "kanda", "onions"},
            {"tomato", "tamatar", "tomatoes"}, {"ginger", "adrak"}, {"garlic", "lehsun", "lahsun", "lasun"},
            {"green chilli", "hari mirch", "hari mirchi", "green chillies", "green chili", "chilli green", "mirchi"},
            {"coriander", "dhaniya", "dhania", "hara dhaniya", "hara dhania", "coriander leaves"},
            {"coriander powder", "dhania powder", "dhaniya powder"}, {"lemon", "nimbu", "lemons"},
            {"carrot", "gajar", "carrots"}, {"peas", "matar", "mutter", "green peas", "green pea"},
            {"capsicum", "shimla mirch", "capsicum green"}, {"cauliflower", "gobi", "gobhi", "phool gobi", "phool gobhi"},
            {"cabbage", "patta gobi", "patta gobhi", "band gobi"}, {"spinach", "palak"},
            {"okra", "bhindi", "lady finger", "ladyfinger"}, {"brinjal", "baingan", "eggplant"},
            {"cucumber", "kheera", "kakdi"}, {"bottle gourd", "lauki"}, {"methi", "fenugreek leaves"},
            {"mint", "pudina"}, {"radish", "mooli"}, {"pumpkin", "kaddu"}, {"beetroot", "chukandar"},
            {"mushroom", "mushrooms"}, {"corn", "sweet corn"}, {"banana", "kela", "bananas"}, {"apple", "seb", "apples"},
            {"mango", "aam"}, {"orange", "santra", "oranges"}, {"grapes", "angoor"}, {"pomegranate", "anar"},
            {"papaya", "papita"}, {"watermelon", "tarbooz"},
            {"milk", "doodh", "toned milk"}, {"curd", "dahi", "yogurt", "yoghurt"}, {"paneer"},
            {"butter", "makhan"}, {"ghee"}, {"cheese"}, {"cream"}, {"tofu"},
            {"atta", "wheat flour", "chakki atta", "whole wheat atta"}, {"rice", "chawal"}, {"basmati rice"},
            {"sugar", "chini", "cheeni"}, {"jaggery", "gud"}, {"salt", "namak"},
            {"oil", "tel", "cooking oil", "sunflower oil", "mustard oil", "refined oil", "soyabean oil", "groundnut oil"},
            {"turmeric powder", "haldi", "turmeric"}, {"chilli powder", "red chilli powder", "lal mirch", "mirch powder"},
            {"cumin seeds", "jeera", "cumin"}, {"mustard seeds", "rai", "sarson"}, {"besan", "gram flour"},
            {"rava", "suji", "sooji", "semolina"}, {"poha"}, {"oats"}, {"bread"}, {"idli batter", "dosa batter",
            "idli dosa batter", "idli and dosa batter"}, {"honey"}, {"rajma", "kidney beans"},
            {"chickpeas", "chana", "chole", "kabuli chana", "chick peas"}, {"chana dal"},
            {"toor dal", "arhar dal", "tur dal", "toor", "arhar"}, {"moong dal", "mung dal"}, {"urad dal"},
            {"masoor dal"}, {"curry leaves", "kadi patta", "curry patta"},
            {"peanuts", "moongfali", "groundnut"}, {"rajma masala"}, {"chole masala", "chana masala"},
            {"sambar powder", "sambar masala"}, {"garam masala"}, {"eggs", "egg", "anda"},
            {"soya chunks", "soy chunks"}};

    /** A tomato is stock; tomato ketchup is not. */
    private static final Pattern PROCESSED = Pattern.compile(
            "\\b(ketchup|sauce|chips|soup|juice|flavou?r(ed)?|biscuits?|cookies?|namkeen|bhujia|soap|shampoo|"
            + "detergent|handwash|hand wash|face wash|body wash|toothpaste|cleaner|chocolate|ice ?cream|"
            + "noodles|wafers?|candy|drink|shake|lotion|conditioner|puree|pickle|jam)\\b");

    public static String clean(String raw) {
        return raw.toLowerCase(Locale.US).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    /** Every way of writing something -> the name to store. Names you already use win. */
    static Map<String, String> aliases(Collection<String> known) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (String[] row : COMMON) for (String alias : row) out.put(alias, row[0]);
        for (Map.Entry<String, String> e : Catalog.aliases().entrySet()) {
            if (!out.containsKey(e.getKey())) out.put(e.getKey(), e.getValue());
        }
        for (String k : known) {
            String c = clean(k);
            if (c.length() < 2) continue;
            // "green chillies" in a recipe and "green chilli" here are one thing.
            String same = out.get(c);
            out.put(c, same != null ? same : k.toLowerCase(Locale.US).trim());
        }
        return out;
    }

    /**
     * The grocery named in a line of text, or null. The longest match wins, so "chole masala"
     * is not read as chickpeas.
     */
    public static String find(String line, Collection<String> known) {
        String text = " " + clean(line) + " ";
        // "Onion flavour chips" is chips: with such a word on the line, only a product named by the
        // last of them counts, so nothing made from a grocery is read as the grocery.
        String made = null;
        boolean flavoured = false;
        java.util.regex.Matcher words = PROCESSED.matcher(text);
        while (words.find()) {
            if (words.group().startsWith("flavo")) flavoured = true;
            else made = words.group();
        }
        if (made == null && flavoured) return null;
        String best = null, name = null;
        for (Map.Entry<String, String> e : aliases(known).entrySet()) {
            String alias = e.getKey();
            boolean hit = text.contains(" " + alias + " ") || text.contains(" " + alias + "s ")
                    || text.contains(" " + alias + "es ");
            // "No Maida" on a label is the one thing that is not in the packet.
            if (text.contains(" no " + alias) || text.contains(" zero " + alias)) continue;
            if (hit && (made == null || alias.contains(made))
                    && (best == null || alias.length() > best.length())) {
                best = alias;
                name = e.getValue();
            }
        }
        return name;
    }

    /**
     * Puts right what a camera reader often gets wrong: "0nion" is onion, "5OOg" is 500 g. Only
     * letters and digits that cannot be meant as written are changed.
     */
    static String tidyReading(String line) {
        StringBuilder out = new StringBuilder();
        for (String word : line.split(" ", -1)) {
            if (out.length() > 0) out.append(' ');
            java.util.regex.Matcher size = SIZE_WORD.matcher(word);
            if (size.matches() && size.group(1).matches(".*\\d.*")) {
                out.append(size.group(1).replace('O', '0').replace('o', '0').replace('l', '1').replace('I', '1'))
                        .append(size.group(2));
            } else if (word.matches("(?i)[015]?[a-z]+[015][a-z015]*|[015][a-z]{3,}") && word.length() > 3) {
                out.append(word.replace('0', 'o').replace('1', 'l').replace('5', 's'));
            } else {
                out.append(word);
            }
        }
        return out.toString();
    }

    private static final Pattern SIZE_WORD = Pattern.compile("(?i)([0-9OolI.]+)(kgs?|gms?|g|ml|ltr|l)");

    /**
     * Like {@link #find}, then forgiving one wrong letter in a long word, which is as far as a
     * misread "Panecr" goes without turning one food into another.
     */
    static String findRead(String line, Collection<String> known) {
        String name = find(line, known);
        if (name != null) return name;
        String text = " " + clean(line) + " ";
        if (PROCESSED.matcher(text).find()) return null;
        for (String word : text.trim().split(" ")) {
            if (word.length() < 6) continue;
            for (Map.Entry<String, String> e : aliases(known).entrySet()) {
                String alias = e.getKey();
                if (alias.length() >= 6 && alias.indexOf(' ') < 0 && oneLetterOff(word, alias)) return e.getValue();
            }
        }
        return null;
    }

    /** One letter swapped, missing or extra. A trailing "s" is a plural, not a mistake. */
    static boolean oneLetterOff(String a, String b) {
        if (a.equals(b) || a.equals(b + "s") || Math.abs(a.length() - b.length()) > 1) return false;
        int i = 0;
        while (i < a.length() && i < b.length() && a.charAt(i) == b.charAt(i)) i++;
        if (a.length() == b.length()) return a.substring(i + 1).equals(b.substring(i + 1));
        String longer = a.length() > b.length() ? a : b, shorter = a.length() > b.length() ? b : a;
        return longer.substring(i + 1).equals(shorter.substring(i));
    }

    /** Whether the line is something made from the grocery, not the grocery itself. */
    static boolean processed(String text, String matched) {
        java.util.regex.Matcher m = PROCESSED.matcher(text);
        while (m.find()) if (!matched.contains(m.group())) return true;
        return false;
    }

    /** For something a person typed or said: the usual name if we know it, else their own words. */
    public static String canonical(String raw, Collection<String> known) {
        String c = clean(raw);
        String same = aliases(known).get(c);
        return same != null ? same : raw.toLowerCase(Locale.US).trim();
    }

    /** Names to offer a reader: your own first, then common groceries. */
    public static List<String> all(Collection<String> known) {
        List<String> out = new ArrayList<String>();
        for (String k : known) add(out, canonical(k, known));
        for (String[] row : COMMON) add(out, row[0]);
        return out;
    }

    private static void add(List<String> list, String s) {
        if (!s.isEmpty() && !list.contains(s)) list.add(s);
    }
}
