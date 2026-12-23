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

    public static void main(String[] args) throws Exception {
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
        for (String secret : new String[] {"Made Up", "Gurugram", "122001", "9000000001", "abc-123"}) {
            check(!report.contains(secret), "report leaks " + secret);
        }
        check(report.contains("create_order") && report.contains("Amul Gold Milk") && report.contains("AddressId:"),
                "report shows tools and layouts");
        ZeptoReport.save(store, report);
        check(store.save().contains("zreport:0"), "saved");

        c = (HttpURLConnection) new URL("http://127.0.0.1:8766/called").openConnection();
        java.util.Scanner in = new java.util.Scanner(c.getInputStream(), "UTF-8").useDelimiter("\\A");
        String called = in.next();
        check(!called.contains("create_order") && !called.contains("cart\"") || called.contains("view_cart"),
                "read only");
        check(!called.contains("create_order") && !called.contains("update_cart"), "never orders or fills a cart");
        System.out.println("ZeptoTest: " + checks + " checks passed");
    }
}
