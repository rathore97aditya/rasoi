package app.rasoi.core;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * The shops an item can be looked up in. Only their public search addresses: nothing here signs in,
 * reads a page or touches a cart.
 */
public final class Shops {
    private Shops() { }

    public static final class Shop {
        public final String id, name;
        private final String search;
        /** The shop's Android apps, tried in turn before the browser. */
        public final String[] apps;

        private Shop(String id, String name, String search, String... apps) {
            this.id = id;
            this.name = name;
            this.search = search;
            this.apps = apps;
        }

        public String url(String item) {
            try {
                return search.replace("%s", URLEncoder.encode(item.trim(), "UTF-8").replace("+", "%20"));
            } catch (UnsupportedEncodingException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    public static final Shop[] ALL = {
        new Shop("zepto", "Zepto", "https://www.zepto.com/search?query=%s", "com.zeptoconsumerapp"),
        new Shop("blinkit", "Blinkit", "https://blinkit.com/s/?q=%s", "com.grofers.customerapp"),
        new Shop("instamart", "Instamart", "https://www.swiggy.com/instamart/search?custom_back=true&query=%s",
                "in.swiggy.android.instamart", "in.swiggy.android"),
        // Amazon's grocery search; whether it lands in "Now" depends on the app and the pin code.
        new Shop("amazon", "Amazon Now", "https://www.amazon.in/s?k=%s&i=nowstore",
                "in.amazon.mShop.android.shopping"),
    };

    /** The shops picked, in the usual order, from "zepto,blinkit"; all of them until one is picked. */
    public static List<Shop> picked(String saved) {
        List<Shop> out = new ArrayList<Shop>();
        String list = "," + (saved == null ? "" : saved) + ",";
        for (Shop s : ALL) if (list.contains("," + s.id + ",")) out.add(s);
        if (out.isEmpty()) for (Shop s : ALL) out.add(s);
        return out;
    }
}
