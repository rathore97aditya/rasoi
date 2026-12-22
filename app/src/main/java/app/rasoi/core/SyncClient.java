package app.rasoi.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Talks to the small Apps Script web app that sits on top of a Google Sheet. */
public final class SyncClient {
    private SyncClient() { }

    /** Request body: every local record, plus this and next week's grocery lists for the readable tab. */
    public static String request(Store store, String key, String monday) throws JSONException {
        JSONArray grocery = new JSONArray();
        for (String week : new String[] {monday, Dates.plusDays(monday, 7)}) {
            for (GroceryPlanner.Line l : GroceryPlanner.build(store, week)) {
                grocery.put(new JSONArray().put(week).put(l.category).put(l.name).put(l.amount())
                        .put(l.ticked ? "yes" : ""));
            }
        }
        // What was ticked off has gone into the kitchen; keep it on the sheet as bought.
        for (Basket.Got g : Basket.ticked(store, monday)) {
            if (!g.id.startsWith("got:") || g.id.startsWith("got:x:")) continue;
            grocery.put(new JSONArray().put(monday).put(GroceryPlanner.category(g.name)).put(g.name)
                    .put(g.amount).put("yes"));
        }
        for (Item x : store.extras()) {
            grocery.put(new JSONArray().put("by hand").put(GroceryPlanner.category(x.ingredient.name))
                    .put(x.ingredient.name)
                    .put(Units.format(Units.toBase(x.ingredient.qty, x.ingredient.unit), Units.base(x.ingredient.unit)))
                    .put(x.done ? "yes" : ""));
        }
        return new JSONObject().put("key", key).put("records", store.toArray()).put("grocery", grocery).toString();
    }

    /** Merges the server's answer. Returns how many records changed on this phone. */
    public static int apply(Store store, String response) throws IOException, JSONException {
        if (response.trim().startsWith("<")) {
            throw new IOException("Got a web page, not data. In the script's deployment set "
                    + "\"Who has access\" to Anyone and use the /exec link.");
        }
        JSONObject o = new JSONObject(response);
        if (!o.optBoolean("ok")) throw new IOException(o.optString("error", "Sync failed"));
        return store.merge(o.getJSONArray("records"));
    }

    /** Apps Script answers a POST with a redirect that has to be fetched with GET. */
    public static String post(String url, String body) throws IOException {
        HttpURLConnection c = open(new URL(url));
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        try (OutputStream out = c.getOutputStream()) {
            out.write(body.getBytes("UTF-8"));
        }
        for (int hop = 0; hop < 5; hop++) {
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String next = c.getHeaderField("Location");
                if (next == null) throw new IOException("Redirect without a target");
                URL target = new URL(c.getURL(), next);
                c.disconnect();
                c = open(target);
                continue;
            }
            if (code != 200) throw new IOException("Server answered " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                for (int n; (n = in.read(chunk)) > 0; ) buf.write(chunk, 0, n);
                return buf.toString("UTF-8");
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    private static HttpURLConnection open(URL url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        return c;
    }
}
