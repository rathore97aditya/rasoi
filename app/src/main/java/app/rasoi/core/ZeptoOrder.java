package app.rasoi.core;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Building a Zepto order. Everything here up to {@link #place} only searches, fills the connection's
 * own cart and asks for a preview. {@code place} is the one call that orders, and it is sent once:
 * it never tries again by itself.
 *
 * <p>Zepto does not publish what its answers look like, so they are read by the names of their
 * fields, and anything that cannot be read stops the order.
 */
public final class ZeptoOrder {
    private ZeptoOrder() { }

    /** The two ways of paying that move no money at the moment of ordering. */
    public static final String COD = "create_order", ONLINE = "create_online_payment_order";

    public static final class Address {
        public final String id, label, text;

        public Address(String id, String label, String text) {
            this.id = id;
            this.label = label;
            this.text = text;
        }
    }

    public static final class Product {
        public final String variantId, storeId, name, pack;
        /** In rupees; negative when Zepto's answer did not say clearly. */
        public final double price;

        Product(String variantId, String storeId, String name, String pack, double price) {
            this.variantId = variantId;
            this.storeId = storeId;
            this.name = name;
            this.pack = pack;
            this.price = price;
        }

        public String describe() {
            StringBuilder s = new StringBuilder(name);
            if (!pack.isEmpty()) s.append(", ").append(pack);
            if (price >= 0) s.append(" · ").append(rupees(price));
            return s.toString();
        }
    }

    /** An item from the list and what Zepto offered for it, best first. */
    public static final class Match {
        public final String query;
        public final List<Product> products = new ArrayList<Product>();
        /** Which of them is picked, and how many packs; no packs leaves the item out. */
        public int pick, packs = 1;

        public Match(String query) {
            this.query = query;
        }

        public Product product() {
            return products.isEmpty() ? null : products.get(pick);
        }

        public boolean wanted() {
            return packs > 0 && !products.isEmpty();
        }
    }

    /** What the person sees before confirming. */
    public static final class Preview {
        /** Zepto's own words about the order. */
        public final String text;
        /** To pay, in rupees; negative when none could be read. */
        public final double total;

        Preview(String text, double total) {
            this.text = text;
            this.total = total;
        }
    }

    public static final class Placed {
        public final String orderId, text, payLink;

        Placed(String orderId, String text, String payLink) {
            this.orderId = orderId;
            this.text = text;
            this.payLink = payLink;
        }
    }

    public static void note(Store store, String tool, String layout) throws JSONException {
        store.put("zshape:" + tool, "zshape", new JSONObject().put("on", Dates.today()).put("layout", layout),
                false);
    }

    /** Zepto answered and did not place the order. */
    public static final class NotPlaced extends IOException {
        NotPlaced(String why) {
            super(why);
        }
    }

    /** Where each answer's layout is noted, so a wrong guess can be fixed from the sync sheet. */
    public interface Notes {
        void answered(String tool, String layout);
    }

    private static JSONObject call(Mcp mcp, JSONArray tools, String name, JSONObject args, Notes notes)
            throws IOException, JSONException {
        if (Zepto.tool(tools, name) == null) throw new IOException("Zepto does not offer " + name);
        JSONObject result = mcp.call(name, args);
        if (notes != null) notes.answered(name, layout(result));
        return result;
    }

    private static JSONObject checked(JSONObject result) throws IOException {
        if (result.optBoolean("isError")) throw new IOException(words(result));
        return result;
    }

    /** Field names with every word and number blanked: the layout without the contents. */
    static String layout(JSONObject result) {
        try {
            Object body = Zepto.body(result);
            String s = body instanceof String ? ZeptoReport.blank((String) body)
                    : ZeptoReport.shape(body, 0).toString();
            return (result.optBoolean("isError") ? "error " : "") + (s.length() > 3000 ? s.substring(0, 3000) : s);
        } catch (JSONException e) {
            return "unreadable";
        }
    }

    private static String words(JSONObject result) {
        String t = Zepto.text(result).replaceAll("\\s+", " ");
        if (t.isEmpty()) return "Zepto could not do that";
        return t.length() > 300 ? t.substring(0, 300) : t;
    }

    // ---- where to ----

    public static List<Address> addresses(Mcp mcp, JSONArray tools, Notes notes) throws IOException, JSONException {
        JSONObject result = checked(call(mcp, tools, "list_saved_addresses", new JSONObject(), notes));
        Object body = Zepto.body(result);
        List<Address> out = new ArrayList<Address>();
        collectAddresses(body, out, 0);
        if (out.isEmpty()) {
            String text = body instanceof JSONObject ? ((JSONObject) body).optString("summary") : "";
            addressText(text.isEmpty() ? Zepto.text(result) : text, out);
        }
        return out;
    }

    private static void collectAddresses(Object o, List<Address> out, int depth) {
        if (depth > 6 || out.size() >= 40) return;
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) collectAddresses(a.opt(i), out, depth + 1);
        } else if (o instanceof JSONObject) {
            JSONObject x = (JSONObject) o;
            String id = first(x, "addressId", "id");
            String label = first(x, "label", "addressLabel", "tag", "addressType", "name");
            String text = first(x, "formattedAddress", "fullAddress", "addressString", "addressLine", "address",
                    "shortAddress");
            if (!id.isEmpty() && (!text.isEmpty() || !label.isEmpty())) {
                out.add(new Address(id, label.isEmpty() ? "Address" : label, text));
                return;
            }
            Iterator<?> keys = x.keys();
            while (keys.hasNext()) collectAddresses(x.opt((String) keys.next()), out, depth + 1);
        }
    }

    private static final Pattern ROW = Pattern.compile("^\\s*(\\d{1,3})\\.\\s+([^:]+):\\s+(.+)$");
    private static final Pattern ID = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /**
     * The layout Zepto writes: numbered "Label: address" rows, then the numbered ids. A row is matched
     * to its id by number, and only if the label is the same in both places.
     */
    static void addressText(String text, List<Address> out) {
        List<String[]> rows = new ArrayList<String[]>(), ids = new ArrayList<String[]>();
        for (String line : text.split("\n")) {
            Matcher id = ID.matcher(line);
            if (id.find()) {
                Matcher n = Pattern.compile("^\\s*(\\d{1,3})\\.\\s+\"?(.*?)\"?\\s*(?:→|->|:)").matcher(line);
                if (n.find()) ids.add(new String[] {n.group(1), n.group(2), id.group()});
                continue;
            }
            Matcher row = ROW.matcher(line);
            if (row.find()) rows.add(new String[] {row.group(1), row.group(2).trim(), row.group(3).trim()});
        }
        for (String[] id : ids) {
            for (String[] row : rows) {
                if (row[0].equals(id[0]) && row[1].equalsIgnoreCase(id[1].trim())) {
                    out.add(new Address(id[2], row[1], row[2]));
                    break;
                }
            }
        }
    }

    /** Tells Zepto where the order goes, which also picks the store that serves it. */
    public static void choose(Mcp mcp, JSONArray tools, Address address, Notes notes)
            throws IOException, JSONException {
        checked(call(mcp, tools, "select_saved_address", new JSONObject().put("addressId", address.id), notes));
    }

    // ---- what to buy ----

    public static List<Match> search(Mcp mcp, JSONArray tools, List<String> items, Notes notes)
            throws IOException, JSONException {
        List<Match> out = new ArrayList<Match>();
        for (String item : items) {
            // One at a time: each answer then belongs to one item for certain.
            JSONObject result = call(mcp, tools, "search_products", new JSONObject().put("query", item),
                    out.isEmpty() ? notes : null);
            Match m = new Match(item);
            if (!result.optBoolean("isError")) collectProducts(Zepto.body(result), m.products, 0);
            out.add(m);
        }
        return out;
    }

    private static void collectProducts(Object o, List<Product> out, int depth) {
        if (depth > 8 || out.size() >= 6) return;
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) collectProducts(a.opt(i), out, depth + 1);
        } else if (o instanceof JSONObject) {
            JSONObject x = (JSONObject) o;
            JSONObject inner = x.optJSONObject("product"), variant = x.optJSONObject("productVariant");
            String variantId = first(x, "productVariantId", "product_variant_id", "variantId", "pvid");
            if (variantId.isEmpty() && variant != null) variantId = first(variant, "id");
            String storeId = first(x, "storeProductId", "store_product_id", "spid");
            String name = first(x, "productName", "name", "title");
            if (name.isEmpty() && inner != null) name = first(inner, "productName", "name", "title");
            if (!variantId.isEmpty() && !storeId.isEmpty() && !name.isEmpty()) {
                boolean gone = x.optBoolean("outOfStock") || x.optBoolean("isSoldOut")
                        || (x.opt("available") instanceof Boolean && !x.optBoolean("available"))
                        || (x.opt("isAvailable") instanceof Boolean && !x.optBoolean("isAvailable"));
                if (!gone) {
                    String pack = first(x, "formattedPacksize", "packSize", "packsize", "pack_size", "weight");
                    if (pack.isEmpty() && variant != null) pack = first(variant, "formattedPacksize", "packsize");
                    out.add(new Product(variantId, storeId, name, pack, price(x)));
                }
                return;
            }
            Iterator<?> keys = x.keys();
            while (keys.hasNext()) collectProducts(x.opt((String) keys.next()), out, depth + 1);
        }
    }

    /** Zepto counts in paise. A figure too small to be paise is not guessed at. */
    private static double price(JSONObject x) {
        for (String key : new String[] {"discountedSellingPrice", "sellingPrice", "discountedPrice", "price"}) {
            Object v = x.opt(key);
            if (v instanceof Number) {
                double n = ((Number) v).doubleValue();
                return n >= 100 && n == Math.floor(n) ? n / 100 : -1;
            }
        }
        return -1;
    }

    /** Puts exactly these in the connection's cart, replacing what was there, and checks that it did. */
    public static void fill(Mcp mcp, JSONArray tools, String deviceId, List<Match> matches, Notes notes)
            throws IOException, JSONException {
        JSONArray items = new JSONArray();
        for (Match m : matches) {
            if (!m.wanted()) continue;
            Product p = m.product();
            items.put(new JSONObject().put("productVariantId", p.variantId).put("storeProductId", p.storeId)
                    .put("quantity", m.packs).put("name", p.name));
        }
        if (items.length() == 0) throw new IOException("Nothing is picked");
        checked(call(mcp, tools, "update_cart", new JSONObject().put("deviceId", deviceId)
                .put("cartItems", items).put("replaceCart", true), notes));
        JSONObject cart = checked(call(mcp, tools, "view_cart", new JSONObject(), notes));
        List<String> wrong = differences(Zepto.body(cart), matches);
        if (!wrong.isEmpty()) {
            throw new IOException("Zepto's cart does not match what you picked (" + wrong.get(0) + "), so "
                    + "Rasoi stopped. Nothing was ordered.");
        }
    }

    static List<String> differences(Object cart, List<Match> matches) {
        List<String> wrong = new ArrayList<String>();
        JSONArray held = cart instanceof JSONObject ? ((JSONObject) cart).optJSONArray("items") : null;
        if (held == null) {
            wrong.add("the cart could not be read");
            return wrong;
        }
        int expected = 0;
        for (Match m : matches) {
            if (!m.wanted()) continue;
            expected++;
            boolean found = false;
            for (int i = 0; i < held.length(); i++) {
                JSONObject x = held.optJSONObject(i);
                if (x == null) continue;
                String id = first(x, "productVariantId", "product_variant_id", "variantId", "pvid");
                if (id.equals(m.product().variantId) && x.optInt("quantity", -1) == m.packs) found = true;
            }
            if (!found) wrong.add(m.query);
        }
        if (held.length() > expected) wrong.add("it holds extra items");
        return wrong;
    }

    // ---- paying and ordering ----

    /** Zepto's answer about ways to pay, and which of the two Rasoi can use it did not rule out. */
    public static final class Payments {
        public final String text;
        public final List<String> offered = new ArrayList<String>();

        Payments(String text) {
            this.text = text;
        }
    }

    public static Payments payments(Mcp mcp, JSONArray tools, Notes notes) throws IOException, JSONException {
        JSONObject result = checked(call(mcp, tools, "get_payment_methods", new JSONObject(), notes));
        Payments p = new Payments(readable(result));
        List<String> off = new ArrayList<String>();
        ruledOut(Zepto.body(result), off, 0);
        for (String way : new String[] {COD, ONLINE}) {
            if (Zepto.tool(tools, way) != null && !off.contains(way)) p.offered.add(way);
        }
        return p;
    }

    private static void ruledOut(Object o, List<String> off, int depth) {
        if (depth > 6) return;
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) ruledOut(a.opt(i), off, depth + 1);
        } else if (o instanceof JSONObject) {
            JSONObject x = (JSONObject) o;
            boolean no = (x.opt("available") instanceof Boolean && !x.optBoolean("available"))
                    || (x.opt("isAvailable") instanceof Boolean && !x.optBoolean("isAvailable"))
                    || (x.opt("enabled") instanceof Boolean && !x.optBoolean("enabled"));
            String kind = first(x, "type", "method", "id", "code", "name").toLowerCase(Locale.US);
            if (no && (kind.equals("cod") || kind.contains("cash on"))) off.add(COD);
            if (no && kind.contains("online")) off.add(ONLINE);
            Iterator<?> keys = x.keys();
            while (keys.hasNext()) {
                String k = (String) keys.next();
                Object v = x.opt(k);
                if (k.equalsIgnoreCase("cod") && v instanceof JSONObject) {
                    JSONObject c = (JSONObject) v;
                    if (c.opt("available") instanceof Boolean && !c.optBoolean("available")) off.add(COD);
                }
                ruledOut(v, off, depth + 1);
            }
        }
    }

    private static JSONObject order(Address to, boolean confirm) throws JSONException {
        // Zepto Cash is left alone: nothing but what is on the screen is spent.
        return new JSONObject().put("confirmOrder", confirm).put("userAddressId", to.id);
    }

    public static Preview preview(Mcp mcp, JSONArray tools, String way, Address to, Notes notes)
            throws IOException, JSONException {
        JSONObject result = checked(call(mcp, tools, only(way), order(to, false), notes));
        return new Preview(readable(result), total(result));
    }

    /** Zepto's words about the money, taken apart for the screen; no line is dropped. */
    public static final class Bill {
        /** Label and amount, like "Handling fee" and "₹5", in Zepto's order. */
        public final List<String[]> lines = new ArrayList<String[]>();
        /** Every other line that is not empty, as Zepto wrote it. */
        public final List<String> rest = new ArrayList<String>();
    }

    private static final Pattern BILL = Pattern.compile("^(?:[-*•]\\s+)?\\**\\s*([^:₹*]*\\p{L}[^:₹*]*?)\\s*\\**\\s*:"
            + "\\s*\\**\\s*([-−–+]?)\\s*(?:₹|Rs\\.?|INR)\\s*([-−–]?)\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)\\s*\\**$",
            Pattern.CASE_INSENSITIVE);

    /** Only a line that is nothing but "Label: ₹amount" becomes a bill line; for showing, never for deciding. */
    public static Bill bill(String text) {
        Bill out = new Bill();
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            Matcher m = BILL.matcher(line);
            if (!m.matches()) {
                out.rest.add(line);
                continue;
            }
            String label = m.group(1), sign = m.group(2).isEmpty() ? m.group(3) : m.group(2);
            out.lines.add(new String[] {label.substring(0, 1).toUpperCase(Locale.US) + label.substring(1),
                    (sign.isEmpty() || sign.equals("+") ? sign : "−") + "₹" + m.group(4)});
        }
        return out;
    }

    private static String only(String way) throws IOException {
        if (!COD.equals(way) && !ONLINE.equals(way)) throw new IOException("Rasoi does not use " + way);
        return way;
    }

    /** Orders. Sent once; whoever calls this must not call it again without the person's say. */
    public static Placed place(Mcp mcp, JSONArray tools, String way, Address to, Notes notes)
            throws IOException, JSONException {
        JSONObject result = call(mcp, tools, only(way), order(to, true), notes);
        if (result.optBoolean("isError")) throw new NotPlaced(words(result));
        Object body = Zepto.body(result);
        String id = find(body, 0, "orderId", "order_id", "orderNumber", "orderCode");
        String text = readable(result);
        if (id.isEmpty()) {
            Matcher m = Pattern.compile("(?i)order\\s*(?:id|number|no\\.?|code)\\s*[:#]?\\s*([A-Za-z0-9-]{5,})")
                    .matcher(text);
            if (m.find()) id = m.group(1);
        }
        // No order number means it is not known whether there is an order.
        if (id.isEmpty()) throw new IOException("Zepto's answer had no order number: " + words(result));
        Matcher link = Pattern.compile("(?:https|upi)://[^\\s\"')\\]<>]+").matcher(
                find(body, 0, "paymentLink", "payment_link", "paymentUrl", "payment_url", "shortUrl")
                        + " " + Zepto.text(result));
        return new Placed(id, text, COD.equals(way) || !link.find() ? "" : link.group());
    }

    private static final String[] TOTALS = {"grandTotalAmount", "toPayAmount", "payableAmount", "grandTotal",
            "toPay", "totalPayable", "totalAmount"};
    private static final Pattern SAID = Pattern.compile("(?i)(?:grand total|to pay|total payable|total amount|"
            + "amount payable|order total|\\btotal)\\**\\s*[:=-]?\\s*\\**\\s*(?:₹|Rs\\.?|INR)\\s*([\\d,]+(?:\\.\\d{1,2})?)");

    /** Words win over fields, as they carry their own rupee sign; fields are in paise. */
    static double total(JSONObject result) {
        Matcher m = SAID.matcher(Zepto.text(result));
        double last = -1;
        while (m.find()) {
            // "Item total" is not what is to be paid.
            String before = Zepto.text(result).substring(Math.max(0, m.start() - 8), m.start()).toLowerCase(Locale.US);
            if (before.contains("item") || before.contains("sub")) continue;
            last = Double.parseDouble(m.group(1).replace(",", ""));
        }
        if (last > 0) return last;
        Object body = Zepto.body(result);
        if (body instanceof String) return -1;
        for (String key : TOTALS) {
            String v = find(body, 0, key);
            if (v.matches("\\d{3,9}")) return Double.parseDouble(v) / 100;
        }
        return -1;
    }

    private static String find(Object o, int depth, String... keys) {
        if (depth > 6) return "";
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) {
                String v = find(a.opt(i), depth + 1, keys);
                if (!v.isEmpty()) return v;
            }
        } else if (o instanceof JSONObject) {
            JSONObject x = (JSONObject) o;
            String v = first(x, keys);
            if (!v.isEmpty()) return v;
            Iterator<?> all = x.keys();
            while (all.hasNext()) {
                v = find(x.opt((String) all.next()), depth + 1, keys);
                if (!v.isEmpty()) return v;
            }
        }
        return "";
    }

    /** An answer as lines a person can read, without ids. */
    static String readable(JSONObject result) {
        String text = Zepto.text(result);
        Object body = Zepto.body(result);
        if (!text.isEmpty() && !text.startsWith("{") && !text.startsWith("[")) {
            return text.length() > 2500 ? text.substring(0, 2500) : text;
        }
        StringBuilder out = new StringBuilder();
        lines(body, "", out, 0);
        return out.toString().trim();
    }

    private static void lines(Object o, String name, StringBuilder out, int depth) {
        if (depth > 6 || out.length() > 2500) return;
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) lines(a.opt(i), name, out, depth + 1);
        } else if (o instanceof JSONObject) {
            Iterator<?> keys = ((JSONObject) o).keys();
            while (keys.hasNext()) {
                String k = (String) keys.next();
                if (k.toLowerCase(Locale.US).endsWith("id")) continue;
                lines(((JSONObject) o).opt(k), k, out, depth + 1);
            }
        } else if (o != null && o != JSONObject.NULL) {
            String v = String.valueOf(o);
            if (v.isEmpty() || ID.matcher(v).matches()) return;
            // Money fields are in paise.
            if (o instanceof Number && name.matches("(?i).*(amount|price|total|fee|charge)s?$")) {
                v = rupees(((Number) o).doubleValue() / 100);
            }
            String words = name.replaceAll("([a-z])([A-Z])", "$1 $2").replace('_', ' ').toLowerCase(Locale.US);
            out.append(words.isEmpty() ? "" : words + ": ").append(v).append('\n');
        }
    }

    public static String rupees(double r) {
        return r == Math.rint(r) ? "₹" + (long) r : "₹" + String.format(Locale.US, "%.2f", r);
    }

    private static String first(JSONObject o, String... keys) {
        for (String k : keys) {
            Object v = o.opt(k);
            if (v instanceof String && !((String) v).trim().isEmpty()) return ((String) v).trim();
            if (v instanceof Number) return v.toString();
        }
        return "";
    }
}
