package app.rasoi.core;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Which picture goes with a dish or a grocery. The starting dishes have a file picked by hand on
 * Wikimedia Commons; other names are looked up on Wikipedia, limited to free-licence files. An
 * emoji stands in until a picture has arrived, or when there is none.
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
            {"masoor dal", "Lentil"}, {"urad dal", "Vigna mungo"}, {"cream", "Cream"},
            {"salad", "Salad"}, {"fruit", "Fruit"},
            {"avocado toast", "Avocado toast"}, {"falafel and hummus wrap", "Falafel"},
            {"rajma burger", "Veggie burger"}, {"paneer sandwich", "Cheese sandwich"}, {"aloo sandwich", "Vada pav"},
            {"mushroom and cheese sandwich", "Cheese sandwich"}, {"grilled cheese", "Cheese sandwich"},
            {"paneer sub", "Cheese sandwich"}, {"paneer tikka salad", "Paneer tikka"},
            {"chhole salad", "Chana masala"}, {"kale chane", "Ghugni"}, {"moong dal cheela", "Pesarattu"},
            {"uttapam", "Uttapam"}, {"appe", "Paniyaram"}, {"dum aloo sabzi", "Dum aloo"},
            {"bhindi", "Bhindi fry"}, {"baingan bharta", "Baingan bharta"}, {"biryani pulao", "Tehri (dish)"},
            {"kali masoor dal", "Dal makhani"}, {"bambino vermicelli", "Seviyan"},
            {"aglio olio", "Spaghetti aglio e olio"}, {"mix sauce pasta", "Arrabbiata sauce"},
            {"white sauce pasta", "Fettuccine Alfredo"}, {"red sauce pasta", "Arrabbiata sauce"},
            {"soya chaap", "Soya chaap"}, {"oats khichdi", "Khichdi"},
            {"paneer butter masala", "Paneer makhani"}, {"chilli paneer fried rice", "Paneer"},
            {"aloo pyaaz lachha paratha", "Paratha"}, {"paneer tikka wrap", "Paneer tikka"},
            {"high-protein aloo tikki chaat", "Aloo tikki"}, {"soya keema sabzi", "Textured vegetable protein"},
            {"peanut butter and bread", "Peanut butter and jelly sandwich"}, {"kala chana soup", "Chana masala"},
            {"chowmein", "Vermicelli"}, {"momos", "Momo (food)"}, {"high-protein apple salad", "Waldorf salad"},
            {"butter garlic potato fries (air fryer)", "French fries"}, {"tamatar ka bharta", "Tomato chutney"},
            {"creamy coriander soya", "Textured vegetable protein"}, {"mushroom yakhni", "Matar paneer"},
            {"mushroom matar sabzi", "Matar paneer"}, {"hot and sour soup", "Hot and sour soup"},
            {"mexican lasagna", "Quesadilla"}, {"one pot ragda chaat", "Ragda pattice"},
            {"manchurian and rice", "Cauliflower"}, {"chia seed pudding", "Chia seed"},
            {"quesadilla", "Quesadilla"}, {"butter garlic soya chunks", "Textured vegetable protein"},
            {"tomato basil soup with grilled cheese", "Tomato soup"}, {"rajma chawal", "Rajma"},
            {"quinoa pulao", "Tehri (dish)"}, {"sprouts chana salad", "Sprouting"},
            {"moong dal masala baati", "Dal bati churma"}, {"fruit custard with makhane", "Custard"},
            {"fruit and yogurt protein bowl", "Fruit salad"}};

    /**
     * One picture per starting dish, each chosen by looking at it. All are free-licence files on
     * Wikimedia Commons. The phone fetches a 500 pixel wide copy, so nothing is added to the app.
     */
    private static final String[][] PICKS = {
            {"poha", "Poha, a snack made of flattened rice.jpg"},
            {"vegetable upma", "Upma South India.JPG"},
            {"besan chilla", "Gram flour Chilla (Besan ka Cheela).JPG"},
            {"aloo paratha with curd", "Aloor paratha.jpg"},
            {"idli or dosa (ready batter)", "Idli at Udupi Upahar, Wilson Garden, Bangalore (2025-09-19).jpg"},
            {"fruit and curd oats", "Muesli, Fresh Fruit, Honey & Yogurt (9646801012).jpg"},
            {"dal tadka", "Dal tadka with hot chilli.jpg"},
            {"rajma", "Rajmamasala.jpg"},
            {"chole", "Choleindia.jpg"},
            {"jeera rice", "Jeera Rice (only).jpg"},
            {"roti", "Ruti (\u09b0\u09c1\u099f\u09bf).jpg"},
            {"paneer bhurji", "Paneer Bhurji.jpg"},
            {"aloo gobi", "Aloo gobi.jpg"},
            {"moong dal khichdi", "MoongDal Khichdi.jpg"},
            {"curd rice", "Curd rice in ICH Bhopal.jpg"},
            {"chowmein", "Vegetable Chow Mein in Shillong.jpg"},
            {"manchurian and rice", "Gobi manchurian.jpg"},
            {"soya chaap", "Soya Chaap with curry.jpg"},
            {"kala chana soup", "Black Chick peas soup (Kala Chana curry).jpg"},
            {"hot and sour soup", "Hot & sour veg soup.jpg"},
            {"mexican lasagna", "Eggplant Lasagna (Vegitarian) (6 of 6).jpg"},
            {"quinoa pulao", "Quinoa con verduras - Quinoa with vegetables (4977323782).jpg"},
            {"mushroom yakhni", "Mushroom Curry 4.jpg"},
            {"white sauce pasta", "White Sauce Pasta with Vegetables.jpg"},
            {"mix sauce pasta", "Vegan mushroom penne - Pasta integral con champi\u00f1ones (6166219212).jpg"},
            {"aloo sandwich", "Vegetable Sandwich 2.jpg"},
            {"paneer sandwich", "Homemade Indian vegetarian paneer and vegetable brown bread sandwiches on a steel plate 02.jpg"},
            {"paneer sub", "Homemade Indian vegetarian paneer and vegetable brown bread sandwiches on a steel plate 01.jpg"},
            {"mushroom and cheese sandwich", "Grilled vegetable cheese club sandwich drizzled with mayonnaise, served with potato chips, green chutney, and ketchup in Vidisha, India 02.jpg"},
            {"falafel and hummus wrap", "Falafel & Hummus Wrap - Lavash 2024-08-19.jpg"},
            {"paneer tikka wrap", "Vegetable Wrap (toasted) - The naan hut 2023-12-22.jpg"},
            {"chia seed pudding", "Chia Seed Pudding in a cup.jpg"},
            {"soya keema sabzi", "Nutrela Soya Chunks Curry.jpg"},
            {"butter garlic soya chunks", "Soya Chunks Je Bhaji.jpg"},
            {"creamy coriander soya", "Soya chunks takkali curry.jpg"},
            {"chilli paneer fried rice", "Vegetable Fried Rice 2.jpg"},
            {"biryani pulao", "Homemade Indian vegetarian vegetable pulao garnished with coriander on a steel plate in Hyderabad, India.jpg"},
            {"herb rice with paneer steak", "Paneer tikka with fried rice and hara chatni.jpg"},
            {"chhole salad", "Colorful healthy Chickpea Salad - 49859083608.jpg"},
            {"bambino vermicelli", "Traditional Vermicelli Upma (Semiya Upma) with Fresh Vegetables.jpg"},
            {"quesadilla", "Mexican vegetarian quesadillas with bell peppers inside 20261202 171801 (1).jpg"},
    };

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

    /** The file picked for this name on Wikimedia Commons, or null. */
    public static String pick(String name) {
        String key = key(name);
        for (String[] p : PICKS) if (key(p[0]).equals(key)) return p[1];
        return null;
    }

    /** Asks for a phone-sized copy of one Commons file, with who took it and its licence. */
    public static String pickUrl(String file) {
        return COMMONS + "&prop=imageinfo&iiprop=url%7Cextmetadata&iiurlwidth=500"
                + "&iiextmetadatafilter=Artist%7CLicenseShortName&titles=" + encode("File:" + file);
    }

    /** The answer to {@link #pickUrl}, or null if the file is gone. */
    public static Found parsePick(String json, String file) throws JSONException {
        JSONObject page = firstPage(json);
        JSONArray info = page == null ? null : page.optJSONArray("imageinfo");
        if (info == null || info.length() == 0) return null;
        String url = info.getJSONObject(0).optString("thumburl");
        if (!wikimedia(url)) return null;
        return new Found(url, file);
    }

    /** The credit for a picked file, with the author filled in where Commons names them only in words. */
    public static String pickCredit(String json, String file) throws JSONException {
        String credit = parseCredit(json);
        if (file.equals("Aloo gobi.jpg") && !credit.isEmpty() && credit.indexOf(", ") < 0) {
            return "Paul Goyette, " + credit;
        }
        return credit;
    }

    /** Originals live on one Wikimedia server and resized copies on another. */
    private static boolean wikimedia(String url) {
        return url.startsWith("https://upload.wikimedia.org/") || url.startsWith("https://thumb.wikimedia.org/");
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
        // Only Wikimedia's own image servers, whatever the answer says.
        if (!wikimedia(url)) return null;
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
            {"🍎", "apple", "fruit"}, {"🥗", "salad"}, {"🥭", "mango"}, {"🍊", "orange"}, {"🍇", "grape"}, {"🍉", "watermelon"},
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
