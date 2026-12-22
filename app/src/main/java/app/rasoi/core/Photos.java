package app.rasoi.core;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Which picture goes with a dish or a grocery. Photos come from Wikipedia, limited to free-licence
 * files; an emoji stands in until one has arrived, or when there is none.
 */
public final class Photos {
    private Photos() { }

    private static final String WIKI = "https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2";
    private static final String COMMONS = "https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2";

    /** Names whose Wikipedia article is called something else, or that a search would get wrong. */
    private static final String[][] TITLES = {
            {"poha", "Pohay"}, {"vegetable upma", "Upma"}, {"besan chilla", "Cheela"},
            {"aloo paratha with curd", "Aloo paratha"}, {"idli or dosa (ready batter)", "Idli"},
            {"fruit and curd oats", "Muesli"}, {"dal tadka", "Dal"}, {"rajma", "Rajma"},
            {"chole", "Chana masala"}, {"jeera rice", "Jeera rice"}, {"roti", "Roti"},
            {"paneer bhurji", "Paneer"}, {"aloo gobi", "Aloo gobi"}, {"moong dal khichdi", "Khichdi"},
            {"curd rice", "Curd rice"}, {"okra", "Okra"}, {"brinjal", "Eggplant"}, {"atta", "Atta flour"},
            {"curd", "Dahi (curd)"}, {"oil", "Cooking oil"}, {"besan", "Gram flour"}, {"rava", "Semolina"},
            {"chickpeas", "Chickpea"}, {"coriander", "Coriander"}, {"capsicum", "Bell pepper"},
            {"toor dal", "Pigeon pea"}, {"moong dal", "Mung bean"}, {"green chilli", "Chili pepper"},
            {"chilli powder", "Chili powder"}, {"turmeric powder", "Turmeric"}, {"cumin seeds", "Cumin"},
            {"mustard seeds", "Mustard seed"}, {"peas", "Pea"}, {"eggs", "Egg as food"}, {"corn", "Sweet corn"},
            {"mint", "Mentha"}, {"methi", "Fenugreek"}, {"soya chunks", "Textured vegetable protein"},
            {"idli batter", "Idli"}, {"curry leaves", "Curry tree"}, {"orange", "Orange (fruit)"},
            {"masoor dal", "Lentil"}, {"urad dal", "Vigna mungo"}, {"cream", "Cream"}};

    public static final class Found {
        public final String url, file;

        Found(String url, String file) {
            this.url = url;
            this.file = file;
        }
    }

    /** A safe file name for the thing, the same however it is capitalised or pluralised. */
    public static String key(String name) {
        String n = GroceryPlanner.normalise(name).replaceAll("[^\\p{L}\\p{N}]+", "-").replaceAll("^-|-$", "");
        return n.length() > 60 ? n.substring(0, 60) : n;
    }

    public static String title(String name) {
        String n = name.toLowerCase(Locale.US).trim();
        for (String[] t : TITLES) if (t[0].equals(n)) return t[1];
        return null;
    }

    /** Asks for the article with exactly this name. */
    public static String titleUrl(String title) {
        return WIKI + "&redirects=1&prop=pageimages&piprop=thumbnail%7Cname&pithumbsize=500&pilicense=free"
                + "&titles=" + encode(title);
    }

    /** Asks for the best article for a name we have no title for. */
    public static String searchUrl(String name) {
        return WIKI + "&generator=search&gsrlimit=1&prop=pageimages&piprop=thumbnail%7Cname&pithumbsize=500"
                + "&pilicense=free&gsrsearch=" + encode(name);
    }

    public static Found parse(String json) throws JSONException {
        JSONObject page = firstPage(json);
        if (page == null) return null;
        JSONObject thumbnail = page.optJSONObject("thumbnail");
        if (thumbnail == null) return null;
        String url = thumbnail.optString("source");
        // Only Wikimedia's own image server, whatever the answer says.
        if (!url.startsWith("https://upload.wikimedia.org/")) return null;
        return new Found(url, page.optString("pageimage"));
    }

    /** Who took the picture and under which licence, which the licence asks us to show. */
    public static String creditUrl(String file) {
        return COMMONS + "&prop=imageinfo&iiprop=extmetadata&iiextmetadatafilter=Artist%7CLicenseShortName"
                + "&titles=" + encode("File:" + file);
    }

    public static String parseCredit(String json) throws JSONException {
        JSONObject page = firstPage(json);
        JSONArray info = page == null ? null : page.optJSONArray("imageinfo");
        JSONObject meta = info == null || info.length() == 0 ? null : info.getJSONObject(0).optJSONObject("extmetadata");
        String artist = value(meta, "Artist"), licence = value(meta, "LicenseShortName");
        if (artist.length() > 60) artist = artist.substring(0, 60) + "…";
        if (artist.isEmpty()) return licence;
        return licence.isEmpty() ? artist : artist + ", " + licence;
    }

    private static String value(JSONObject meta, String field) {
        JSONObject o = meta == null ? null : meta.optJSONObject(field);
        if (o == null) return "";
        return o.optString("value").replaceAll("<[^>]*>", " ").replace("&amp;", "&").replaceAll("\\s+", " ").trim();
    }

    private static JSONObject firstPage(String json) throws JSONException {
        JSONObject query = new JSONObject(json).optJSONObject("query");
        JSONArray pages = query == null ? null : query.optJSONArray("pages");
        return pages == null || pages.length() == 0 ? null : pages.getJSONObject(0);
    }

    private static String encode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- the stand-in ----

    private static final String[][] EMOJI = {
            {"🍲", "dal", "curry", "rajma", "chole", "sambar", "soup", "khichdi", "masala gravy"},
            {"🫓", "roti", "chapati", "paratha", "naan", "chilla", "dosa", "parota"},
            {"🍚", "rice", "biryani", "pulao", "poha"}, {"🥣", "upma", "oat", "porridge", "rava", "sooji"},
            {"🥔", "potato", "aloo"}, {"🧅", "onion"}, {"🍅", "tomato"}, {"🧄", "garlic"}, {"🫚", "ginger"},
            {"🌶️", "chilli", "chili"}, {"🫑", "capsicum"}, {"🥕", "carrot"}, {"🥒", "cucumber", "gourd"},
            {"🥬", "spinach", "palak", "cabbage", "methi"}, {"🌿", "coriander", "mint", "curry leaf", "curry leave"},
            {"🥦", "cauliflower", "gobi", "broccoli"}, {"🫛", "peas", "pea", "bean"}, {"🌽", "corn"},
            {"🍆", "brinjal", "eggplant"}, {"🍄", "mushroom"}, {"🍋", "lemon", "lime"}, {"🍌", "banana"},
            {"🍎", "apple"}, {"🥭", "mango"}, {"🍊", "orange"}, {"🍇", "grape"}, {"🍉", "watermelon"},
            {"🥥", "coconut"}, {"🥜", "peanut"}, {"🥛", "milk", "curd", "yogurt", "dahi", "lassi"},
            {"🧀", "cheese", "paneer", "tofu"}, {"🧈", "butter", "ghee"}, {"🍞", "bread"}, {"🥚", "egg"},
            {"🍝", "pasta", "noodle", "macaroni", "spaghetti"}, {"🍯", "honey", "jaggery"}, {"🧂", "salt", "sugar"},
            {"🫗", "oil"}, {"🌾", "atta", "flour", "besan"}, {"🫘", "chickpea", "chana", "soya", "lentil"}};

    public static String emoji(String name) {
        String n = " " + name.toLowerCase(Locale.US).replaceAll("[^\\p{L}]+", " ") + " ";
        for (String[] row : EMOJI) {
            for (int i = 1; i < row.length; i++) {
                if (n.contains(" " + row[i] + " ") || n.contains(" " + row[i] + "s ")
                        || n.contains(" " + row[i] + "es ")) {
                    return row[0];
                }
            }
        }
        return "🍽️";
    }
}
