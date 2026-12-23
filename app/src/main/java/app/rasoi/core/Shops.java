package app.rasoi.core;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * The shops an item can be looked up in. Only their search addresses: nothing here signs in,
 * reads a page or touches a cart.
 */
public final class Shops {
    private Shops() { }

    public static final class Shop {
        public final String id, name;
        private final String web, app;
        /** The shop's Android apps, tried in turn before the browser. */
        public final String[] apps;

        private Shop(String id, String name, String web, String app, String... apps) {
            this.id = id;
            this.name = name;
            this.web = web;
            this.app = app;
            this.apps = apps;
        }

        /** The search in a browser. */
        public String url(String item) {
            return fill(web, item);
        }

        /** The search as handed to the shop's own app. */
        public String appUrl(String item) {
            return fill(app, item);
        }

        private static String fill(String template, String item) {
            try {
                return template.replace("%s", URLEncoder.encode(item.trim(), "UTF-8").replace("+", "%20"));
            } catch (UnsupportedEncodingException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private static final String ZEPTO = "https://www.zepto.com/search?query=%s";
    private static final String BLINKIT = "https://blinkit.com/s/?q=%s";
    // Amazon Now has its own pages under /tez, apart from Fresh and the main store.
    private static final String NOW = "https://www.amazon.in/tez/browse/search?qcbrand=qqfsWw9RkO&searchKeyword=%s";

    public static final Shop[] ALL = {
        new Shop("zepto", "Zepto", ZEPTO, ZEPTO, "com.zeptoconsumerapp"),
        new Shop("blinkit", "Blinkit", BLINKIT, BLINKIT, "com.grofers.customerapp"),
        // The web address stayed in the browser on a phone; the app takes its own kind of address.
        new Shop("instamart", "Instamart", "https://www.swiggy.com/instamart/search?custom_back=true&query=%s",
                "swiggy://stores/instamart/search?custom_back=true&query=%s",
                "in.swiggy.android", "in.swiggy.android.instamart"),
        new Shop("amazon", "Amazon Now", NOW, NOW, "in.amazon.mShop.android.shopping"),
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
