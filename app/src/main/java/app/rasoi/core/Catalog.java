package app.rasoi.core;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The pantry product list: what an Indian kitchen buys, the names and brands it goes by on a bill,
 * and which shelf it belongs on. Matching is on whole words and the longest name wins, so
 * "tomato ketchup" is ketchup and not tomato.
 */
public final class Catalog {
    private Catalog() { }

    /** Each entry: the name we store, then other ways a bill or a person writes it. */
    private static final String[][] PRODUCE = {
            {"potato"}, {"onion"}, {"tomato", "hybrid tomato"}, {"ginger"}, {"garlic"}, {"green chilli"},
            {"coriander"}, {"lemon"}, {"carrot"}, {"peas"}, {"capsicum"}, {"cauliflower"}, {"cabbage"}, {"spinach"},
            {"okra"}, {"brinjal"}, {"cucumber"}, {"bottle gourd"}, {"methi"}, {"mint"}, {"radish"}, {"pumpkin"},
            {"beetroot"}, {"mushroom"}, {"corn", "baby corn"}, {"banana", "robusta", "yelakki"}, {"apple"},
            {"mango", "safeda", "banganapalli", "banganpalli", "dasheri", "alphonso", "langra", "totapuri", "kesar mango"},
            {"orange"}, {"grapes"}, {"pomegranate"}, {"papaya"}, {"watermelon"}, {"curry leaves"},
            {"sweet potato", "shakarkandi"}, {"drumstick", "sahjan", "drumsticks"}, {"ridge gourd", "torai", "turai"},
            {"bitter gourd", "karela"}, {"ivy gourd", "tindora", "kundru"}, {"tinda"}, {"arbi", "colocasia"},
            {"french beans", "french bean", "farsi"}, {"cluster beans", "gawar"}, {"spring onion"},
            {"raw banana", "kacha kela"}, {"raw mango", "kairi"}, {"lettuce"}, {"broccoli"}, {"zucchini"},
            {"amla", "gooseberry"}, {"guava", "amrood"}, {"pear", "nashpati"}, {"kiwi"}, {"pineapple", "ananas"},
            {"muskmelon", "kharbooja"}, {"litchi", "lychee"}, {"chikoo", "sapota"}, {"strawberry", "strawberries"},
            {"avocado"}, {"moong sprouts", "sprouts"}, {"sweet lime", "mosambi", "mausambi"}, {"coconut", "nariyal"}, {"dragon fruit", "dragonfruit"}, {"basil"}};

    private static final String[][] DAIRY = {
            {"milk", "amul gold", "amul taaza", "full cream milk", "buffalo milk", "cow milk", "double toned milk"},
            {"curd", "masti dahi"}, {"buttermilk", "chaas", "chaach"}, {"lassi"}, {"paneer"},
            {"butter", "amul butter"}, {"ghee"}, {"cheese", "cheese slice", "cheese cube", "mozzarella"},
            {"cream", "fresh cream"}, {"condensed milk", "mithai mate", "milkmaid"}, {"tofu"}, {"khoya", "mawa"},
            {"eggs", "egg"}};

    private static final String[][] GRAINS = {
            {"atta", "aashirvaad", "multigrain atta"}, {"maida"}, {"rava"}, {"besan"}, {"rice", "sona masoori"},
            {"basmati rice", "basmati", "india gate"}, {"brown rice"}, {"poha"}, {"oats"}, {"dalia", "broken wheat"},
            {"sabudana", "sago"}, {"quinoa"}, {"bread", "brown bread", "multigrain bread"}, {"pav", "buns", "pao"},
            {"idli batter"}, {"toor dal"}, {"moong dal"}, {"urad dal"}, {"masoor dal"}, {"chana dal"},
            {"whole moong", "green moong", "sabut moong"}, {"kala chana", "black chana"}, {"chickpeas"}, {"rajma"},
            {"lobia", "cowpeas", "black eyed beans"}, {"soya chunks", "soya bari", "nutrela"},
            {"vermicelli", "sevai", "seviyan"}, {"pasta", "macaroni", "penne", "fusilli", "spaghetti"},
            {"noodles", "maggi"}, {"white peas", "dried peas", "safed matar"}, {"soya chaap", "soy chaap"},
            {"burger bun", "burger buns"}, {"sub roll", "sub rolls", "hot dog buns"}, {"tortilla", "tortillas"},
            {"lasagna sheets"}, {"muesli", "cornflakes", "corn flakes"}, {"sattu"}, {"ragi"}, {"jowar"}, {"bajra"}};

    private static final String[][] BASICS = {
            {"salt", "tata salt"}, {"rock salt", "sendha namak"}, {"black salt", "kala namak"}, {"sugar"},
            {"jaggery"}, {"oil", "fortune", "saffola", "rice bran oil", "canola oil"}, {"olive oil"}, {"coconut oil"},
            {"vinegar"}, {"turmeric powder"}, {"chilli powder", "kashmiri mirch", "deggi mirch"},
            {"coriander powder"}, {"cumin seeds"}, {"mustard seeds"}, {"garam masala"}, {"kitchen king masala",
            "kitchen king"}, {"chaat masala"}, {"pav bhaji masala"}, {"biryani masala"}, {"rajma masala"},
            {"chole masala"}, {"sambar powder"}, {"rasam powder"}, {"hing", "asafoetida"},
            {"black pepper", "kali mirch"}, {"cardamom", "elaichi"}, {"clove", "laung"}, {"cinnamon", "dalchini"},
            {"bay leaf", "tej patta"}, {"fennel seeds", "saunf"}, {"fenugreek seeds", "methi dana"},
            {"ajwain", "carom seeds"}, {"kasuri methi", "kasoori methi"}, {"tamarind", "imli"}, {"honey"},
            {"ketchup", "tomato ketchup", "tomato sauce"}, {"soy sauce", "soya sauce"}, {"chilli sauce"},
            {"chutney", "schezwan chutney", "coconut chutney"}, {"pickle", "achaar", "achar"}, {"jam"},
            {"peanut butter"}, {"mayonnaise", "mayo"}, {"baking soda"}, {"baking powder"}, {"yeast"},
            {"cocoa powder"}, {"custard powder"}, {"chilli flakes", "red chilli flakes"}, {"oregano"},
            {"mixed herbs"}, {"fruit salt", "eno"}, {"dried ginger powder", "saunth"}};

    private static final String[][] SNACKS = {
            {"tea", "chai patti", "tea leaves", "green tea", "red label", "tata tea"},
            {"coffee", "nescafe", "bru coffee"}, {"biscuits", "biscuit", "cookies", "marie gold", "parle g",
            "good day", "oreo"}, {"rusk", "toast rusk"}, {"namkeen", "bhujia", "sev", "mixture"},
            {"chips", "lays", "lay s", "kurkure", "nachos"}, {"chocolate", "dairy milk", "kitkat"}, {"toffee", "candy"},
            {"ice cream", "kulfi"}, {"juice", "real juice", "tropicana"}, {"soft drink", "coca cola", "pepsi", "sprite",
            "thums up", "diet coke"}, {"water", "bisleri", "mineral water"}, {"coconut water"}, {"soda"},
            {"almonds", "badam"}, {"cashews", "kaju", "cashew"}, {"raisins", "kishmish"}, {"dates", "khajoor"},
            {"walnuts", "akhrot"}, {"pistachios", "pista"}, {"makhana", "fox nuts"}, {"peanuts"}, {"papad"},
            {"popcorn"}, {"momos"}, {"frozen peas"}, {"french fries"}, {"veggie fingers"}, {"burger patty"},
            {"cheese bites"}, {"spring roll", "spring rolls"}, {"kebab", "seekh kebab"}, {"parota", "paratha"},
            {"soup"}, {"jalapenos", "jalapeno"}, {"chia seeds", "chia"}, {"chia seed"}, {"protein powder", "whey", "whey protein"}};

    private static final String[][] HOUSEHOLD = {
            {"dishwash", "vim", "dishwash bar", "dishwash liquid"}, {"detergent", "surf excel", "ariel", "tide",
            "washing powder"}, {"soap", "lifebuoy", "dettol", "lux"}, {"shampoo"}, {"toothpaste", "colgate",
            "sensodyne"}, {"toothbrush"}, {"handwash", "hand wash"}, {"floor cleaner", "lizol"},
            {"toilet cleaner", "harpic"}, {"tissues", "tissue", "napkins", "napkin", "kitchen roll"},
            {"garbage bags", "garbage bag"}, {"foil", "aluminium foil"}, {"matchbox"}, {"agarbatti"},
            {"battery", "batteries"}, {"bulb"}, {"face wash"}, {"body wash"}, {"sanitary pads"},
            {"pet food", "dog food", "royal canin", "purepet", "pedigree"}, {"cigarettes", "cigarette", "marlboro",
            "gold flake"}, {"carry bag"}, {"face cream", "moisturizing cream", "body lotion", "micellar water",
            "calamine", "sunscreen", "repair cream", "skin cream"}, {"makeup", "mascara", "eyeliner", "lipstick"}, {"straightener"},
            {"clove cigarettes", "clove packet"}};

    /** Shelves in the order {@link GroceryPlanner#CATEGORIES} lists them. */
    private static final String[][][] SHELVES = {PRODUCE, DAIRY, GRAINS, BASICS, SNACKS, HOUSEHOLD};

    private static final Map<String, Integer> SHELF = new LinkedHashMap<String, Integer>();
    private static final Map<String, String> ALIASES = new LinkedHashMap<String, String>();

    static {
        for (int shelf = 0; shelf < SHELVES.length; shelf++) {
            for (String[] row : SHELVES[shelf]) {
                SHELF.put(row[0], shelf);
                for (String alias : row) ALIASES.put(alias, row[0]);
            }
        }
    }

    /** Every alias -> stored name. */
    static Map<String, String> aliases() {
        return ALIASES;
    }

    /** The shelf of a name the list holds, or -1. */
    static int shelf(String name) {
        Integer shelf = SHELF.get(name);
        return shelf == null ? -1 : shelf;
    }

    /** Soap and dog food are bought, but they are not for the kitchen's stock of food. */
    static boolean household(String name) {
        return shelf(name) == 5;
    }
}
