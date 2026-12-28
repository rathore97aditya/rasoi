import app.rasoi.core.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Sign in and read past orders against test/mock-zepto.js. */
public class ZeptoTest {
    static final String SERVER = "http://127.0.0.1:8766/mcp";
    static int checks;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    static int confirms() throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:8766/called").openConnection();
        String called = new java.util.Scanner(c.getInputStream(), "UTF-8").useDelimiter("\\A").next();
        return called.split(":confirm", -1).length - 1;
    }

    static void ordering(Mcp mcp, JSONArray tools) throws Exception {
        List<ZeptoOrder.Address> places = ZeptoOrder.addresses(mcp, tools, null);
        check(places.size() == 3 && places.get(0).label.equals("Home") && places.get(0).text.startsWith("Flat 9")
                && places.get(1).id.startsWith("22222222"), "addresses read from Zepto's summary");
        ZeptoOrder.Address home = places.get(0);
        final StringBuilder noted = new StringBuilder();
        ZeptoOrder.Notes notes = new ZeptoOrder.Notes() {
            public void answered(String tool, String layout) {
                noted.append(tool).append(' ').append(layout).append('\n');
            }
        };
        ZeptoOrder.choose(mcp, tools, home, notes);
        List<ZeptoOrder.Match> found = ZeptoOrder.search(mcp, tools,
                java.util.Arrays.asList("milk", "onion", "dragonfruit"), notes);
        check(found.size() == 3 && found.get(0).products.size() == 2 && found.get(2).products.isEmpty(),
                "products found, sold out left off");
        check(found.get(0).product().describe().equals("Amul Taaza Toned Milk, 500 ml · ₹29"),
                found.get(0).product().describe());
        check(!found.get(2).wanted(), "nothing to want");
        found.get(0).packs = 2;
        ZeptoOrder.fill(mcp, tools, "device-1", found, notes);
        ZeptoOrder.Payments ways = ZeptoOrder.payments(mcp, tools, notes);
        check(ways.offered.size() == 2, "cash and online");
        ZeptoOrder.Preview preview = ZeptoOrder.preview(mcp, tools, ZeptoOrder.COD, home, notes);
        check(preview.total == 108 && preview.text.contains("Handling fee"), "total to pay, not the item total");
        ZeptoOrder.Bill bill = ZeptoOrder.bill(preview.text);
        check(bill.lines.size() == 3 && bill.lines.get(2)[1].equals(ZeptoOrder.rupees(preview.total))
                && bill.rest.size() == 1, "the preview as bill lines");
        check(confirms() == 0, "a preview orders nothing");
        check(!noted.toString().contains("Amul") && !noted.toString().contains("Made Up")
                && noted.toString().contains("sellingPrice"), "notes keep the layout only");

        ZeptoOrder.Placed placed = ZeptoOrder.place(mcp, tools, ZeptoOrder.COD, home, notes);
        check(placed.orderId.startsWith("ORD") && placed.payLink.isEmpty() && confirms() == 1, "placed once");
        ZeptoOrder.Placed online = ZeptoOrder.place(mcp, tools, ZeptoOrder.ONLINE, home, notes);
        check(online.payLink.equals("https://pay.example/" + online.orderId) && confirms() == 2, online.payLink);

        ZeptoOrder.choose(mcp, tools, places.get(2), null);
        boolean said = false;
        try {
            ZeptoOrder.place(mcp, tools, ZeptoOrder.COD, places.get(2), null);
        } catch (ZeptoOrder.NotPlaced e) {
            said = e.getMessage().contains("closed");
        }
        check(said && confirms() == 3, "a refusal is told apart");

        ZeptoOrder.choose(mcp, tools, places.get(1), null);
        boolean lost = false;
        try {
            ZeptoOrder.place(mcp, tools, ZeptoOrder.COD, places.get(1), null);
        } catch (ZeptoOrder.NotPlaced e) {
            throw new AssertionError("a dropped line is not a refusal");
        } catch (java.io.IOException e) {
            lost = true;
        }
        Thread.sleep(1500);
        check(lost && confirms() == 4, "a dropped line is never sent again: " + confirms());

        boolean kept = false;
        try {
            ZeptoOrder.place(mcp, tools, "create_wallet_order", home, null);
        } catch (java.io.IOException e) {
            kept = e.getMessage().contains("does not use");
        }
        check(kept && confirms() == 4, "wallet is never used");

        ZeptoOrder.choose(mcp, tools, home, null);
        found.get(0).packs = 10;
        ZeptoOrder.fill(mcp, tools, "device-1", found, null);
        check(ZeptoOrder.payments(mcp, tools, null).offered.equals(java.util.Arrays.asList(ZeptoOrder.ONLINE)),
                "cash ruled out by Zepto is not offered");
        boolean stopped = false;
        try {
            ZeptoOrder.fill(mcp, tools, "device-1",
                    ZeptoOrder.search(mcp, tools, java.util.Arrays.asList("onion", "ghost"), null), null);
        } catch (java.io.IOException e) {
            stopped = e.getMessage().contains("ghost");
        }
        check(stopped, "a cart that differs stops the order");
    }

    /** A search answer laid out as Zepto's is (prices in paise); every product is made up. */
    static void prices() throws Exception {
        String answer = "{\"products\":["
                + product("Dairy Chocolate Milkshake", "200 ml", 3500, 9, false)
                + "," + product("Made Up Toned Milk", "1 pack (500 ml)", 2900, 9, false)
                + "," + product("Made Up Toned Milk", "1 L", 5600, 9, false)
                + "," + product("Gone Milk", "1 L", 100, 0, false)
                + "," + product("Paid For Full Cream Milk", "500 ml", 2000, 9, true)
                + "],\"query\":\"milk\"}";
        List<ZeptoPrices.Offer> offers = ZeptoPrices.offers(new JSONObject(answer));
        check(offers.size() == 4 && offers.get(1).price == 29, "paise to rupees, gone ones left out");
        ZeptoPrices.Quote q = ZeptoPrices.pick("milk", 1000, "ml", offers, "");
        check(q.offer.pack.equals("1 L") && q.packs == 1 && q.cost() == 56, "cheapest size of the first match");
        q = ZeptoPrices.pick("milk", 400, "ml", offers, "");
        check(q.offer.pack.equals("1 pack (500 ml)") && q.cost() == 29, q.offer.pack);
        check(ZeptoPrices.fitting("milk", offers).get(2).ad, "advertisements last");
        q = ZeptoPrices.pick("milk", 1000, "ml", offers, "Paid For Full Cream Milk|500 ml");
        check(q.packs == 2 && q.cost() == 40, "the person's own choice, in enough packs");
        check(ZeptoPrices.pick("paneer", 200, "g", offers, "") == null, "nothing that is paneer");

        check(ZeptoPrices.matches("onion", "Fresh Onion") && !ZeptoPrices.matches("onion", "Onion Powder")
                && !ZeptoPrices.matches("onion", "Spring Onion"), "onion");
        check(ZeptoPrices.matches("curd", "Made Up Dahi Pouch") && ZeptoPrices.matches("okra", "Lady Finger")
                && !ZeptoPrices.matches("milk", "Coconut Milk") && ZeptoPrices.matches("peanuts", "Raw Peanuts")
                && ZeptoPrices.matches("chickpeas", "Kabuli Chana")
                && !ZeptoPrices.matches("butter", "Peanut Butter") && !ZeptoPrices.matches("potato", "Potato Chips")
                && ZeptoPrices.matches("potato chips", "Salted Potato Chips"), "other names and other things");

        check(one("onion", 1500, "g", "1 kg") == 2, "weight");
        check(one("onion", 3, "", "500 g") == 1, "three onions from half a kilo");
        check(one("eggs", 12, "", "6 pcs") == 2, "pieces");
        check(one("coriander", 2, "bunch", "100 g") == 2, "bunches by weight");
        check(one("cauliflower", 1, "", "1 pc (400 g - 600 g)") == 1, "one of it");
        check(one("lemon", 4, "", "1 pack (4 pcs)") == 1, "pieces inside a pack");
        check(one("milk", 1000, "ml", "2 x 500 ml") == 1, "a twin pack");
        check(one("tortilla", 8, "", "250 g") == -1, "not guessed");
        check(one("salt", 0, "", "1 kg") == 1, "no amount is one pack");
    }

    static String product(String name, String pack, int paise, int left, boolean ad) {
        return "{\"name\":\"" + name + "\",\"packSize\":\"" + pack + "\",\"price\":" + paise
                + ",\"availableQuantity\":" + left + ",\"isAd\":" + ad + "}";
    }

    static int one(String item, double need, String unit, String pack) {
        return ZeptoPrices.packs(item, need, unit, pack);
    }

    public static void main(String[] args) throws Exception {
        prices();
        ShopAuth auth = new ShopAuth(SERVER);
        JSONObject meta = auth.discover();
        check("tools:read".equals(meta.getString("rasoi_scope")), "scope from the server");
        String redirect = ShopAuth.redirect(5555), verifier = ShopAuth.random(), state = ShopAuth.random();
        String told = "";
        try {
            auth.register(meta, "http://127.0.0.1:5555/callback");
        } catch (Mcp.Refused e) {
            told = e.getMessage();
        }
        check(told.contains("would not register Rasoi (403)"), "names the refused step: " + told);
        String client = auth.register(meta, redirect);
        HttpURLConnection c = (HttpURLConnection) new URL(auth.signInPage(meta, client, redirect, state, verifier))
                .openConnection();
        c.setInstanceFollowRedirects(false);
        String back = c.getHeaderField("Location");
        check(back.startsWith(redirect) && back.contains("state=" + state), "comes back with our state");
        String code = back.substring(back.indexOf("code=") + 5, back.indexOf("&state"));
        JSONObject tokens = auth.exchange(meta.getString("token_endpoint"), client, redirect, code, verifier);
        check("t-1".equals(tokens.getString("access_token")), "token");
        check("t-2".equals(auth.refresh(meta.getString("token_endpoint"), client, "r-1")
                .getString("access_token")), "refresh");

        // A sign-in page on someone else's domain is not followed.
        for (String bad : new String[] {"https://evil.example/authorize", "http://auth.zepto.co.in/a",
                "https://zepto.co.in.evil.example/a", "https://a@auth.zepto.co.in/a"}) {
            boolean stopped = false;
            try {
                new ShopAuth(Zepto.SERVER).exchange(bad, "c", redirect, "x", "y");
            } catch (java.io.IOException e) {
                stopped = e.getMessage().contains("somewhere else");
            }
            check(stopped, "stops at " + bad);
        }

        boolean refused = false;
        try {
            new Mcp(SERVER, "wrong").start();
        } catch (Mcp.Refused e) {
            refused = e.code == 401;
        }
        check(refused, "401 is told apart");

        Mcp mcp = new Mcp(SERVER, "t-1");
        mcp.start();
        JSONArray tools = mcp.tools();
        List<Zepto.Order> orders = Zepto.orders(mcp, tools);
        check(orders.size() == 2, "two orders");
        check(orders.get(0).label.equals("Delivered · ₹412 · Amul Taaza Toned Milk +2"), orders.get(0).label);

        List<Invoice.Line> lines = Zepto.items(mcp, tools, orders.get(0), Shopping.known(new Store()));
        StringBuilder s = new StringBuilder();
        for (Invoice.Line l : lines) {
            s.append(l.food ? "" : "-").append(l.item.name).append(' ').append(l.item.qty).append(l.item.unit).append(';');
        }
        System.out.println(s);
        check(lines.size() == 4, "four rows");
        check(s.toString().contains("milk 1.0l;"), "two half litres make one litre");
        check(s.toString().contains("onion 1.0kg;") && s.toString().contains("atta 5.0kg;"), "sizes");
        check(s.toString().contains("-handling fee"), "a fee starts unticked");
        check(!s.toString().contains("peas"), "what did not arrive is left out");
        // Where the detail cannot be had, the names and counts in the list still do.
        List<Invoice.Line> brief = Zepto.items(mcp, tools, orders.get(1), Shopping.known(new Store()));
        check(brief.size() == 1 && brief.get(0).item.name.equals("tomato") && brief.get(0).item.qty == 2, "from the list");

        Store store = new Store();
        check(!Zepto.imported(store, "o-1"), "not yet");
        Zepto.markImported(store, "o-1");
        check(Zepto.imported(store, "o-1"), "marked");

        String report = ZeptoReport.build(mcp, tools);
        for (String secret : new String[] {"Made Up", "Gurugram", "122001", "9000000001", "Nowhere", "11111111-1111"}) {
            check(!report.contains(secret), "report leaks " + secret);
        }
        check(report.contains("create_order") && report.contains("Amul Gold Milk") && report.contains("IDs:"),
                "report shows tools and layouts");
        ZeptoReport.save(store, report);
        check(store.save().contains("zreport:0"), "saved");

        c = (HttpURLConnection) new URL("http://127.0.0.1:8766/called").openConnection();
        java.util.Scanner in = new java.util.Scanner(c.getInputStream(), "UTF-8").useDelimiter("\\A");
        String called = in.next();
        check(!called.contains("create_order") && !called.contains("cart\"") || called.contains("view_cart"),
                "read only");
        check(!called.contains("create_order") && !called.contains("update_cart"), "never orders or fills a cart");
        ordering(mcp, tools);
        System.out.println("ZeptoTest: " + checks + " checks passed");
    }
}
