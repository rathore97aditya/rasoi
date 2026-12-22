package app.rasoi.core;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What Zepto's server offers and what its answers look like, with personal details hidden. It goes
 * to the household's own sync sheet, so ordering can be built against the real thing instead of a guess.
 */
public final class ZeptoReport {
    private ZeptoReport() { }

    private static final int CHUNK = 18000, TEXT = 2500;
    private static final Pattern PRIVATE = Pattern.compile("(?i)address|phone|mobile|email|latitude|longitude|^lat$|"
            + "^lng$|^lon$|upi|vpa|token|customer|rider|partner|user.?name|receiver|contact|pincode|flat|landmark|"
            + "house|locality|street|directions|qr|link|url|image");

    /** Reads only: see {@link Zepto#read}. A request that fails is reported as such and skipped. */
    public static String build(Mcp mcp, JSONArray tools) throws JSONException {
        JSONArray offered = new JSONArray();
        for (int i = 0; i < tools.length(); i++) {
            JSONObject t = tools.getJSONObject(i);
            String about = t.optString("description");
            offered.put(new JSONObject().put("name", t.optString("name"))
                    .put("description", about.length() > 300 ? about.substring(0, 300) : about)
                    .put("inputSchema", slim(t.opt("inputSchema"), 0)));
        }
        JSONObject samples = new JSONObject();
        JSONObject order = null;
        for (String name : Zepto.READ_ONLY) {
            JSONObject tool = Zepto.tool(tools, name);
            if (tool == null || (name.equals("get_order_detail") && order == null)) continue;
            boolean address = name.equals("list_saved_addresses");
            try {
                JSONObject result = Zepto.read(mcp, name,
                        Zepto.args(tool, name.equals("get_order_detail") ? order : null, "milk"));
                Object body = Zepto.body(result);
                JSONObject sample = new JSONObject().put("isError", result.optBoolean("isError"))
                        .put("structured", result.has("structuredContent"));
                String shown;
                // Addresses are personal through and through: only the layout is kept.
                if (body instanceof String) shown = address ? blank((String) body) : mask((String) body);
                else shown = (address ? shape(body, 0) : mask(body, 0)).toString();
                sample.put("answer", shown.length() > TEXT ? shown.substring(0, TEXT) : shown);
                samples.put(name, sample);
                if (name.equals("list_order_history")) {
                    List<Zepto.Order> found = Zepto.orders(body);
                    if (!found.isEmpty()) order = found.get(0).raw;
                }
            } catch (IOException e) {
                samples.put(name, new JSONObject().put("failed", String.valueOf(e.getMessage())));
            }
        }
        return new JSONObject().put("on", Dates.today()).put("tools", offered).put("samples", samples).toString();
    }

    private static Object slim(Object o, int depth) throws JSONException {
        if (o instanceof JSONObject) {
            JSONObject out = new JSONObject();
            Iterator<?> keys = ((JSONObject) o).keys();
            while (keys.hasNext()) {
                String k = (String) keys.next();
                Object v = ((JSONObject) o).get(k);
                if (depth < 6) out.put(k, slim(v, depth + 1));
            }
            return out;
        }
        if (o instanceof String && ((String) o).length() > 100) return ((String) o).substring(0, 100);
        return o == null ? JSONObject.NULL : o;
    }

    static Object mask(Object o, int depth) throws JSONException {
        if (depth > 8) return "...";
        if (o instanceof JSONObject) {
            JSONObject x = (JSONObject) o, out = new JSONObject();
            Iterator<?> keys = x.keys();
            while (keys.hasNext()) {
                String k = (String) keys.next();
                out.put(k, PRIVATE.matcher(k).find() ? "[hidden]" : mask(x.get(k), depth + 1));
            }
            return out;
        }
        if (o instanceof JSONArray) {
            JSONArray x = (JSONArray) o, out = new JSONArray();
            // Three of a kind are enough to see the layout.
            for (int i = 0; i < x.length() && i < 3; i++) out.put(mask(x.get(i), depth + 1));
            return out;
        }
        return o instanceof String ? mask((String) o) : o;
    }

    /** Hides address lines, emails, UPI ids and long numbers in running text. */
    static String mask(String text) {
        StringBuilder out = new StringBuilder();
        for (String line : text.split("\n")) {
            if (line.matches("(?i).*(address|deliver(ing|y)? to|flat|floor|sector|road|nagar|apartment|tower|pincode).*")) {
                line = blank(line);
            }
            line = line.replaceAll("[\\w.+-]+@[\\w.-]+", "[hidden]").replaceAll("https?://\\S+", "[link]")
                    .replaceAll("upi://\\S+", "[link]").replaceAll("\\+?\\d[\\d ]{8,}\\d", "[number]");
            out.append(line).append('\n');
        }
        return out.toString().trim();
    }

    /** Keeps the layout ("Label: aaa 999") and nothing that was written in it. */
    static String blank(String text) {
        Matcher m = Pattern.compile("[\\p{L}\\p{N}]+").matcher(text);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String word = m.group();
            boolean label = word.matches("[A-Za-z]+") && text.startsWith(":", m.end());
            m.appendReplacement(out, label ? word : word.replaceAll("\\p{L}", "a").replaceAll("\\p{N}", "9"));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static Object shape(Object o, int depth) throws JSONException {
        if (depth > 8) return "...";
        if (o instanceof JSONObject) {
            JSONObject x = (JSONObject) o, out = new JSONObject();
            Iterator<?> keys = x.keys();
            while (keys.hasNext()) {
                String k = (String) keys.next();
                out.put(k, shape(x.get(k), depth + 1));
            }
            return out;
        }
        if (o instanceof JSONArray) {
            JSONArray x = (JSONArray) o, out = new JSONArray();
            if (x.length() > 0) out.put(shape(x.get(0), depth + 1));
            return out;
        }
        return o instanceof String ? blank((String) o) : o instanceof Number ? 0 : o;
    }

    /** Puts the report in the store in pieces small enough for one sheet cell each. */
    public static void save(Store store, String report) throws JSONException {
        List<String> parts = new ArrayList<String>();
        for (int at = 0; at < report.length() && parts.size() < 12; at += CHUNK) {
            parts.add(report.substring(at, Math.min(report.length(), at + CHUNK)));
        }
        for (int i = 0; i < 12; i++) {
            String id = "zreport:" + i;
            if (i < parts.size()) {
                store.put(id, "zreport", new JSONObject().put("part", i).put("of", parts.size())
                        .put("text", parts.get(i)), false);
            } else if (store.data(id) != null) {
                store.put(id, "zreport", new JSONObject(), true);
            }
        }
    }
}
