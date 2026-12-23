package app.rasoi.core;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * Past orders from Zepto's own server. This class only ever reads: {@link #read} refuses any tool
 * that is not on its list, so nothing here can fill a cart or place an order.
 */
public final class Zepto {
    private Zepto() { }

    public static final String SERVER = "https://mcp.zepto.co.in/mcp";

    static final String[] READ_ONLY = {"list_order_history", "get_order_detail", "get_past_order_items",
            "search_products", "view_cart", "get_payment_methods", "list_saved_addresses"};

    /** One past order, as far as the answer could be understood. */
    public static final class Order {
        public final String id;
        /** "9 Aug · Delivered · ₹160", whichever parts are known. */
        public final String label;
        /** As the server sent it; the detail request picks its argument from here. */
        final JSONObject raw;

        Order(String id, String label, JSONObject raw) {
            this.id = id;
            this.label = label;
            this.raw = raw;
        }
    }

    static JSONObject tool(JSONArray tools, String name) {
        for (int i = 0; i < tools.length(); i++) {
            JSONObject t = tools.optJSONObject(i);
            if (t != null && name.equals(t.optString("name"))) return t;
        }
        return null;
    }

    static JSONObject read(Mcp mcp, String name, JSONObject args) throws IOException, JSONException {
        for (String allowed : READ_ONLY) if (allowed.equals(name)) return mcp.call(name, args);
        throw new IOException("Rasoi does not use " + name);
    }

    public static List<Order> orders(Mcp mcp, JSONArray tools) throws IOException, JSONException {
        JSONObject list = tool(tools, "list_order_history");
        if (list == null) throw new IOException("Zepto no longer offers past orders this way");
        JSONObject result = read(mcp, "list_order_history", args(list, null, ""));
        if (result.optBoolean("isError")) throw new IOException(shortText(result));
        return orders(body(result));
    }

    /**
     * What was in one order. The order's detail is asked first, as only it gives pack sizes; the
     * list of past orders has just names and counts, which will do if the detail cannot be had.
     */
    public static List<Invoice.Line> items(Mcp mcp, JSONArray tools, Order order, Collection<String> known)
            throws IOException, JSONException {
        List<Invoice.Line> brief = lines(order.raw, known);
        JSONObject detail = tool(tools, "get_order_detail");
        String why = "Zepto no longer shows what an order held";
        if (detail != null) {
            try {
                JSONObject result = read(mcp, "get_order_detail", args(detail, order.raw, ""));
                if (!result.optBoolean("isError")) {
                    List<Invoice.Line> full = lines(body(result), known);
                    if (!full.isEmpty() || brief.isEmpty()) return full;
                }
                why = shortText(result);
            } catch (Mcp.Refused e) {
                throw e;
            } catch (IOException e) {
                why = e.getMessage();
            }
        }
        if (brief.isEmpty()) throw new IOException(why);
        return brief;
    }

    // ---- making sense of an answer ----

    /** The structured part of an answer if it has one, else the JSON inside its text, else the text. */
    static Object body(JSONObject result) {
        Object structured = result.opt("structuredContent");
        if (structured instanceof JSONObject || structured instanceof JSONArray) return structured;
        String text = text(result);
        int brace = text.indexOf('{'), square = text.indexOf('[');
        int from = brace < 0 ? square : square < 0 ? brace : Math.min(brace, square);
        if (from >= 0) {
            try {
                Object o = new JSONTokener(text.substring(from)).nextValue();
                if (o instanceof JSONObject || o instanceof JSONArray) return o;
            } catch (JSONException e) {
                // Words that happen to contain a bracket.
            }
        }
        return text;
    }

    static String text(JSONObject result) {
        StringBuilder s = new StringBuilder();
        JSONArray content = result.optJSONArray("content");
        for (int i = 0; content != null && i < content.length(); i++) {
            JSONObject c = content.optJSONObject(i);
            if (c != null && "text".equals(c.optString("type"))) s.append(c.optString("text")).append('\n');
        }
        return s.toString().trim();
    }

    private static String shortText(JSONObject result) {
        String t = text(result).replaceAll("\\s+", " ");
        return t.isEmpty() ? "Zepto could not answer that" : t.length() > 160 ? t.substring(0, 160) : t;
    }

    private static final String[] IDS = {"orderId", "order_id", "id", "code", "orderCode", "order_code"};
    private static final String[] WHEN = {"placedTime", "placedAt", "placed_time", "orderDate", "order_date",
            "createdAt", "created_at", "date"};
    private static final String[] STATUS = {"formattedStatus", "orderStatus", "order_status", "status"};
    private static final String[] TOTAL = {"grandTotalAmount", "totalAmount", "grandTotal", "total"};
    private static final String[] NAMES = {"productName", "product_name", "itemName", "item_name", "name",
            "title"};
    // What arrived comes before what was asked for, so that a missing item is not put At home.
    private static final String[] COUNT = {"quantityFulfilled", "quantityOrdered", "quantity", "qty",
            "orderedQuantity", "count"};
    private static final String[] PACK = {"formattedPacksize", "packSize", "packsize", "pack_size",
            "unitOfMeasure", "weight", "variant"};

    private static String first(JSONObject o, String[] keys) {
        for (String k : keys) {
            Object v = o.opt(k);
            if (v instanceof String && !((String) v).trim().isEmpty()) return ((String) v).trim();
            if (v instanceof Number) return v.toString();
        }
        return "";
    }

    static List<Order> orders(Object body) {
        List<Order> out = new ArrayList<Order>();
        collectOrders(body, out, 0);
        return out;
    }

    private static void collectOrders(Object o, List<Order> out, int depth) {
        if (depth > 6 || out.size() >= 30) return;
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) collectOrders(a.opt(i), out, depth + 1);
        } else if (o instanceof JSONObject) {
            JSONObject x = (JSONObject) o;
            String id = first(x, IDS);
            boolean order = !id.isEmpty() && (!first(x, WHEN).isEmpty() || !first(x, STATUS).isEmpty()
                    || !first(x, TOTAL).isEmpty()) && first(x, NAMES).isEmpty();
            if (order) {
                for (Order have : out) if (have.id.equals(id)) return;
                out.add(new Order(id, label(x), x));
                return;
            }
            Iterator<?> keys = x.keys();
            while (keys.hasNext()) collectOrders(x.opt((String) keys.next()), out, depth + 1);
        }
    }

    static String label(JSONObject x) {
        List<String> parts = new ArrayList<String>();
        String when = first(x, WHEN);
        if (when.matches("\\d{4}-\\d{2}-\\d{2}.*")) {
            String[] months = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
            int month = Integer.parseInt(when.substring(5, 7));
            if (month >= 1 && month <= 12) {
                when = Integer.parseInt(when.substring(8, 10)) + " " + months[month - 1];
            }
        } else if (when.length() > 24 || when.matches("\\d+")) {
            when = "";
        }
        if (!when.isEmpty()) parts.add(when);
        String status = first(x, STATUS).replace('_', ' ').toLowerCase(Locale.US);
        if (!status.isEmpty()) parts.add(Character.toUpperCase(status.charAt(0)) + status.substring(1));
        // Zepto's "...Amount" figures are in paise. Other totals are left out rather than guessed.
        for (String key : new String[] {"grandTotalAmount", "totalAmount"}) {
            if (x.opt(key) instanceof Number) {
                parts.add("₹" + Math.round(x.optDouble(key) / 100));
                break;
            }
        }
        // The list of past orders carries no date, so what was in it tells them apart.
        JSONArray held = x.optJSONArray("productsNamesAndCounts");
        JSONObject top = held == null ? null : held.optJSONObject(0);
        String name = top == null ? "" : first(top, NAMES).split("\\|")[0].trim();
        if (!name.isEmpty()) {
            if (name.length() > 28) name = name.substring(0, 27).trim() + "…";
            parts.add(held.length() > 1 ? name + " +" + (held.length() - 1) : name);
        }
        if (parts.isEmpty()) parts.add("Order " + first(x, IDS));
        StringBuilder s = new StringBuilder();
        for (String p : parts) s.append(s.length() == 0 ? "" : " · ").append(p);
        return s.toString();
    }

    static List<Invoice.Line> lines(Object body, Collection<String> known) {
        List<Invoice.Line> out = new ArrayList<Invoice.Line>();
        if (body instanceof String) {
            textLines((String) body, known, out);
        } else {
            collectItems(body, known, out, 0);
        }
        return Invoice.merge(out);
    }

    private static void collectItems(Object o, Collection<String> known, List<Invoice.Line> out, int depth) {
        if (depth > 8 || out.size() >= 80) return;
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) collectItems(a.opt(i), known, out, depth + 1);
        } else if (o instanceof JSONObject) {
            JSONObject x = (JSONObject) o;
            // Some answers keep the name and pack one level down, under "product".
            JSONObject product = x.optJSONObject("product");
            String name = first(x, NAMES);
            if (name.isEmpty() && product != null) name = first(product, NAMES);
            String count = first(x, COUNT);
            if (!name.isEmpty() && !count.isEmpty()) {
                String pack = first(x, PACK);
                if (pack.isEmpty() && product != null) pack = first(product, PACK);
                double n = 1;
                try {
                    n = Double.parseDouble(count);
                } catch (NumberFormatException e) {
                    // "2 units" and the like count as one.
                }
                if (n > 0) out.add(Invoice.product(name, pack, n, known));
                return;
            }
            Iterator<?> keys = x.keys();
            while (keys.hasNext()) collectItems(x.opt((String) keys.next()), known, out, depth + 1);
        }
    }

    private static final Pattern ROW = Pattern.compile(
            "(?im)^\\s*(?:[-•*]|\\d{1,2}[.)])\\s+\\**(.+?)\\**\\s*(?:[x×]\\s*(\\d{1,2})\\b|\\bqty\\s*:?\\s*(\\d{1,2})\\b)");

    private static void textLines(String text, Collection<String> known, List<Invoice.Line> out) {
        Matcher m = ROW.matcher(text);
        while (m.find() && out.size() < 80) {
            String name = m.group(1).replaceAll("[\\s,:|(–-]+$", "");
            String n = m.group(2) != null ? m.group(2) : m.group(3);
            if (!name.isEmpty()) out.add(Invoice.product(name, "", Integer.parseInt(n), known));
        }
    }

    /** Fills only the arguments a tool says it needs, from the order in hand or a search word. */
    static JSONObject args(JSONObject tool, JSONObject order, String query) throws JSONException {
        JSONObject out = new JSONObject();
        JSONObject schema = tool.optJSONObject("inputSchema");
        JSONObject props = schema == null ? null : schema.optJSONObject("properties");
        JSONArray required = schema == null ? null : schema.optJSONArray("required");
        if (props == null) return out;
        Iterator<?> keys = props.keys();
        while (keys.hasNext()) {
            String key = (String) keys.next();
            boolean needed = false;
            for (int i = 0; required != null && i < required.length(); i++) needed |= key.equals(required.optString(i));
            String k = key.toLowerCase(Locale.US).replace("_", "");
            if (order != null && (k.equals("id") || k.startsWith("order"))) {
                String value = order.has(key) ? order.optString(key)
                        : k.contains("code") && order.has("code") ? order.optString("code") : first(order, IDS);
                out.put(key, value);
                continue;
            }
            if (!needed) continue;
            JSONObject p = props.optJSONObject(key);
            String type = p == null ? "" : p.optString("type");
            JSONArray options = p == null ? null : p.optJSONArray("enum");
            if (options != null && options.length() > 0) out.put(key, options.get(0));
            else if (type.equals("integer") || type.equals("number")) out.put(key, k.contains("page") && !k.contains("size") ? 1 : 10);
            else if (type.equals("boolean")) out.put(key, false);
            else if (type.equals("array")) out.put(key, new JSONArray().put(query));
            else out.put(key, query);
        }
        return out;
    }

    // ---- what was already brought in ----

    public static boolean imported(Store store, String order) {
        return store.data("zorder:" + order) != null;
    }

    public static void markImported(Store store, String order) throws JSONException {
        store.put("zorder:" + order, "zorder", new JSONObject().put("on", Dates.today()), false);
    }
}
