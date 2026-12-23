package app.rasoi.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * What in the week plan has to be soaked ahead, and on which evening. It is worked out from the
 * plan each time, so a dish that is moved or removed takes its reminder with it.
 */
public final class Soak {
    private Soak() { }

    public static final class Need {
        /** What to put in water, such as "rajma". */
        public final String what;
        public final String dish;
        /** The meal it is for. */
        public final String date, meal;
        /** The evening to do it. */
        public final String night;

        Need(String what, String dish, String date, String meal, String night) {
            this.what = what;
            this.dish = dish;
            this.date = date;
            this.meal = meal;
            this.night = night;
        }
    }

    private static final class Kind {
        final String what;
        final int evenings;
        final Pattern ingredient, title;

        Kind(String what, int evenings, String ingredient, String title) {
            this.what = what;
            this.evenings = evenings;
            this.ingredient = ingredient == null ? null : Pattern.compile("\\b(?:" + ingredient + ")\\b");
            this.title = title == null ? null : Pattern.compile("\\b(?:" + title + ")\\b");
        }
    }

    // The order matters: black chickpeas are not the white ones.
    private static final Kind[] KINDS = {
        new Kind("kala chana", 1, "kala chana|kale chane|black chana|brown chana|black chickpeas?", "kala chana|kale chane"),
        new Kind("rajma", 1, "rajma|kidney beans?", "rajma"),
        new Kind("chickpeas", 1, "chick ?peas?|chole|chana|kabuli chana|garbanzo(?: beans?)?",
                "chole|chana masala|chick ?peas?|hummus"),
        new Kind("whole urad", 1, "whole urad|sabut urad|urad sabut|black urad|whole black gram", "dal makhani"),
        new Kind("whole moong", 1, "whole moong|sabut moong|moong sabut|whole green gram|green gram", null),
        new Kind("lobia", 1, "lobia|black[ -]eyed (?:peas|beans)", "lobia"),
        new Kind("dried peas", 1, "white peas|dried peas|safed vatana|vatana", "ragda"),
        new Kind("matki", 1, "matki|moth beans?", "matki|misal"),
        new Kind("sabudana", 1, "sabudana|sago", "sabudana"),
        // Soaked one night, drained the next morning, ready the day after.
        new Kind("moong for sprouts", 2, "sprouts?|moong sprouts|sprouted [a-z ]+", "sprouts?|sprouted"),
    };

    /** Spices, flours and split dals named after these need no overnight soak, nor does a tin. */
    private static final Pattern NOT_DRY = Pattern.compile(
            "\\b(?:masala|powder|flour|atta|besan|dal|daal|canned|tinned|can|boiled|cooked|roasted|brussels)\\b");

    private static final Pattern IN_METHOD = Pattern.compile("\\bsoak\\b[^.]*(?<!\\bor )\\bovernight\\b");

    private static List<Kind> kinds(Recipe recipe, String title) {
        List<Kind> out = new ArrayList<Kind>();
        if (recipe != null) {
            for (Ingredient i : recipe.ingredients) {
                String name = i.name.toLowerCase(Locale.US).trim();
                if (NOT_DRY.matcher(name).find()) continue;
                for (Kind k : KINDS) {
                    if (k.ingredient == null || !k.ingredient.matcher(name).find()) continue;
                    if (!out.contains(k)) out.add(k);
                    break;
                }
            }
        }
        // A dish with no list of ingredients, or only typed: go by its name.
        if (out.isEmpty() && (recipe == null || recipe.ingredients.isEmpty())) {
            String name = (recipe != null ? recipe.name : title).toLowerCase(Locale.US);
            if (!name.matches(".*\\bdal\\b.*") || name.contains("makhani")) {
                for (Kind k : KINDS) {
                    if (k.title == null || !k.title.matcher(name).find()) continue;
                    out.add(k);
                    break;
                }
            }
        }
        return out;
    }

    /** Everything to be soaked on the evening of this date. */
    public static List<Need> on(Store store, String night) {
        List<Need> out = new ArrayList<Need>();
        List<String> seen = new ArrayList<String>();
        for (PlanEntry e : store.plan(Dates.plusDays(night, 1), Dates.plusDays(night, 2))) {
            if (e.isLeftovers()) continue;
            Recipe recipe = e.recipeId.isEmpty() ? null : store.recipe(e.recipeId);
            if (recipe == null && !e.recipeId.isEmpty()) continue;
            if (Household.eaters(store, e.date, e.meal).equals(Household.NOBODY)) continue;
            if (Cooking.isCooked(store, e.id)) continue;
            String dish = recipe != null ? recipe.name : e.title;
            List<Kind> kinds = kinds(recipe, e.title);
            if (kinds.isEmpty() && recipe != null
                    && IN_METHOD.matcher(recipe.method.toLowerCase(Locale.US)).find()) {
                kinds.add(new Kind("for " + dish, 1, null, null));
            }
            for (Kind k : kinds) {
                if (!Dates.plusDays(night, k.evenings).equals(e.date) || seen.contains(k.what + e.date)) continue;
                seen.add(k.what + e.date);
                out.add(new Need(k.what, dish, e.date, e.meal, night));
            }
        }
        return out;
    }

    /** The first evening from this one that has something to soak, within two weeks; or null. */
    public static String nextNight(Store store, String from) {
        for (int i = 0; i < 14; i++) {
            String night = Dates.plusDays(from, i);
            if (!on(store, night).isEmpty()) return night;
        }
        return null;
    }

    /** "rajma", "rajma and chickpeas", "rajma, chickpeas and sabudana". */
    public static String list(List<Need> needs) {
        List<String> names = new ArrayList<String>();
        for (Need n : needs) if (!names.contains(n.what)) names.add(n.what);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) out.append(i == names.size() - 1 ? " and " : ", ");
            out.append(names.get(i));
        }
        return out.toString();
    }

    /** "Soak rajma and chickpeas" */
    public static String title(List<Need> needs) {
        return "Soak " + list(needs);
    }

    /** "For tomorrow's lunch: Rajma", one line each, as read on the evening they belong to. */
    public static String detail(List<Need> needs) {
        StringBuilder out = new StringBuilder();
        for (Need n : needs) {
            String day = n.date.equals(Dates.plusDays(n.night, 1)) ? "tomorrow's" : Dates.label(n.date, "EEEE") + "'s";
            String meal = n.meal.equals("B") ? "breakfast" : n.meal.equals("L") ? "lunch"
                    : n.meal.equals("D") ? "dinner" : "snack";
            if (out.length() > 0) out.append('\n');
            out.append("For ").append(day).append(' ').append(meal).append(": ").append(n.dish);
        }
        return out.toString();
    }
}
