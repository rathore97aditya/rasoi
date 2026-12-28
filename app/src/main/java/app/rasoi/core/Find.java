package app.rasoi.core;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Recipe search that forgives how a word is spelt: Hindi and English names find each other, "panner"
 * finds paneer, and ingredients count too. Name matches come before ingredient matches.
 */
public final class Find {
    private Find() { }

    /** Names of two words or more, put into one word before anything else is done. */
    private static final String[][] PHRASES = {
            {"shimla mirch", "capsicum"}, {"bell pepper", "capsicum"}, {"lady finger", "bhindi"},
            {"ladies finger", "bhindi"}, {"gram flour", "besan"}, {"wheat flour", "atta"},
            {"flattened rice", "poha"}, {"cottage cheese", "paneer"}, {"fox nut", "makhane"},
            {"lotus seed", "makhane"}, {"kidney bean", "rajma"}, {"chick pea", "chickpea"},
            {"bottle gourd", "lauki"}, {"patta gobi", "cabbage"}, {"band gobi", "cabbage"},
            {"phool gobi", "cauliflower"}, {"sweet corn", "corn"}};

    /** Words that mean the same thing, so that any of them finds the others. */
    private static final String[][] SAME = {
            {"paneer", "panir", "paner", "panner"}, {"aloo", "alu", "potato"}, {"pyaaz", "pyaz", "kanda", "onion"}, {"tamatar", "tomato"},
            {"gobi", "gobhi", "cauliflower"}, {"bhindi", "okra"}, {"baingan", "brinjal", "eggplant", "aubergine"},
            {"matar", "mutter", "pea", "peas"}, {"palak", "spinach"}, {"dahi", "curd", "yogurt", "yoghurt"},
            {"chawal", "chaval", "rice"}, {"chole", "chhole", "chana", "channa", "chickpea"},
            {"sooji", "suji", "rava", "rawa", "semolina"}, {"jeera", "cumin"}, {"dhania", "coriander", "cilantro"},
            {"pudina", "mint"}, {"lahsun", "garlic"}, {"adrak", "ginger"}, {"nimbu", "lemon", "lime"},
            {"mirch", "chilli", "chili"}, {"doodh", "milk"}, {"roti", "chapati", "chapathi", "phulka"},
            {"paratha", "parantha", "parotha"}, {"sabzi", "sabji", "subzi"}, {"dal", "daal", "dhal", "lentil"},
            {"moong", "mung"}, {"soya", "soy"}, {"makhane", "makhana", "foxnut"}, {"dosa", "dosai"},
            {"idli", "idly"}, {"khumb", "mushroom"}, {"gajar", "carrot"}, {"kheera", "cucumber"},
            {"sev", "sevai", "seviyan", "vermicelli"}, {"mungphali", "peanut", "groundnut"},
            {"nariyal", "coconut"}, {"anda", "egg"}};

    private static final Map<String, Integer> GROUP = new HashMap<String, Integer>();
    private static final List<List<String>> GROUPS = new ArrayList<List<String>>();

    static {
        for (String[] row : SAME) {
            List<String> folded = new ArrayList<String>();
            for (String w : row) {
                String f = word(w);
                folded.add(f);
                GROUP.put(f, GROUPS.size());
            }
            GROUPS.add(folded);
        }
    }

    /** One word with the usual spelling differences ironed out: "chhole" and "chole", "daal" and "dal". */
    private static String word(String w) {
        String s = w.replace("aa", "a").replace("ee", "i").replace("oo", "u").replace("chh", "ch")
                .replace("kh", "k").replace("gh", "g").replace("jh", "j").replace("th", "t").replace("dh", "d")
                .replace("bh", "b").replace("ph", "f").replace('w', 'v').replace('z', 'j');
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && s.charAt(i) == s.charAt(i - 1)) continue;
            out.append(s.charAt(i));
        }
        s = out.toString();
        if (s.length() > 4 && s.endsWith("oes")) return s.substring(0, s.length() - 2);
        if (s.length() > 3 && s.endsWith("s")) s = s.substring(0, s.length() - 1);
        // "rajmah"
        if (s.length() > 3 && s.endsWith("ah")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static String plain(String text) {
        String s = Normalizer.normalize(text.toLowerCase(Locale.US), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replaceAll("[^a-z0-9\\p{L}]+", " ").trim();
        s = " " + s + " ";
        for (String[] p : PHRASES) {
            s = s.replace(" " + p[0] + " ", " " + p[1] + " ").replace(" " + p[0] + "s ", " " + p[1] + " ");
        }
        return s.trim();
    }

    private static List<String> words(String text) {
        List<String> out = new ArrayList<String>();
        for (String w : plain(text).split(" ")) {
            if (w.isEmpty() || w.equals("and") || w.equals("with") || w.equals("the")) continue;
            out.add(word(w));
        }
        return out;
    }

    /** Edits (a swapped pair counts once) to turn one into the other, or more than {@code most}. */
    private static int distance(String a, String b, int most) {
        if (Math.abs(a.length() - b.length()) > most) return most + 1;
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) d[i][0] = i;
        for (int j = 0; j <= b.length(); j++) d[0][j] = j;
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
                }
            }
        }
        return d[a.length()][b.length()];
    }

    /** The same word with two neighbouring letters the other way round. */
    private static boolean swapped(String a, String b) {
        for (int i = 1; i < a.length(); i++) {
            if (b.equals(a.substring(0, i - 1) + a.charAt(i) + a.charAt(i - 1) + a.substring(i + 1))) return true;
        }
        return false;
    }

    /** How well a typed word fits a word of the recipe, from 0 to 1. Under 0.6 is a guess at a typo. */
    private static double fit(String typed, String word) {
        if (typed.equals(word)) return 1;
        Integer group = GROUP.get(word);
        if (group != null && group.equals(GROUP.get(typed))) return 0.95;
        if (word.startsWith(typed)) return 0.9;
        if (group != null && typed.length() >= 3) {
            for (String other : GROUPS.get(group)) if (other.startsWith(typed)) return 0.7;
        }
        // Slips of the finger rarely land on the first letter.
        if (typed.length() >= 4 && typed.charAt(0) == word.charAt(0)) {
            int most = typed.length() >= 7 ? 2 : 1;
            // In a word of four, a changed letter makes another word ("chai", "chat"); a letter left out
            // or two swapped is a slip.
            if (typed.length() == 4 && word.length() == 4 && !swapped(typed, word)) return 0;
            // The whole word, or as much of it as has been typed so far.
            if (distance(typed, word, most) <= most) return 0.5;
            if (typed.length() >= 5 && word.length() > typed.length() && distance(typed, word.substring(0, typed.length()), 1) <= 1) {
                return 0.4;
            }
        }
        return 0;
    }

    private static double best(String typed, List<String> words) {
        double best = 0;
        for (String w : words) best = Math.max(best, fit(typed, w));
        return best;
    }

    /**
     * The recipes that have every typed word, the closest first; ties keep their order. An empty
     * query gives them all. {@code tags} may add words a recipe can be found by, or be null.
     */
    public static List<Recipe> search(List<Recipe> recipes, String query, Map<Recipe, String> tags) {
        List<String> typed = words(query);
        if (typed.isEmpty()) return new ArrayList<Recipe>(recipes);
        StringBuilder whole = new StringBuilder();
        for (String w : typed) whole.append(' ').append(w);

        final Map<Recipe, Double> score = new HashMap<Recipe, Double>();
        List<Recipe> sure = new ArrayList<Recipe>(), guessed = new ArrayList<Recipe>();
        for (Recipe r : recipes) {
            List<String> name = words(r.name), inside = new ArrayList<String>(), more = new ArrayList<String>();
            for (Ingredient i : r.ingredients) inside.addAll(words(i.name));
            if (tags != null && tags.get(r) != null) more = words(tags.get(r));
            double total = 0;
            boolean all = true, guess = false;
            for (String t : typed) {
                double n = best(t, name);
                // One letter is only ever the start of a name; in ingredients it would match everything.
                double in = t.length() < 2 ? 0 : best(t, inside), tag = t.length() < 2 ? 0 : best(t, more);
                double most = Math.max(10 * n, Math.max(3 * in, 2 * tag));
                if (most <= 0) {
                    all = false;
                    break;
                }
                guess |= Math.max(n, Math.max(in, tag)) < 0.6;
                total += most;
            }
            if (!all) continue;
            StringBuilder called = new StringBuilder();
            for (String w : name) called.append(' ').append(w);
            if (called.toString().startsWith(whole.toString())) total += 30;
            else if (called.toString().contains(whole.toString())) total += 20;
            score.put(r, total);
            (guess ? guessed : sure).add(r);
        }
        // Guesses at a typo are only worth showing when nothing fits properly.
        List<Recipe> out = sure.isEmpty() ? guessed : sure;
        Collections.sort(out, new Comparator<Recipe>() {
            public int compare(Recipe a, Recipe b) {
                return Double.compare(score.get(b), score.get(a));
            }
        });
        return out;
    }
}
