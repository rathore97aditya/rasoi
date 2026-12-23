package app.rasoi.core;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * A small client for a shop's "MCP" server: JSON-RPC over HTTP, the answer either plain JSON or a
 * stream of events. In Spring terms this is the RestTemplate; {@link Zepto} is the service on top.
 */
public final class Mcp {
    /** How Rasoi names itself. It never passes itself off as another app. */
    static final String AGENT = "Rasoi/0.5 (Android; personal app)";
    private static final String VERSION = "2025-06-18";

    /** The server turned the request away; 401 means the sign-in is no longer good. */
    public static final class Refused extends IOException {
        public final int code;

        public Refused(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    private final String url, token;
    private String session = "", version = VERSION;
    private int ids;

    public Mcp(String url, String token) {
        this.url = url;
        this.token = token;
    }

    public void start() throws IOException, JSONException {
        JSONObject params = new JSONObject().put("protocolVersion", VERSION)
                .put("capabilities", new JSONObject())
                .put("clientInfo", new JSONObject().put("name", "Rasoi").put("version", "0.5"));
        JSONObject result = request("initialize", params);
        version = result.optString("protocolVersion", VERSION);
        post(new JSONObject().put("jsonrpc", "2.0").put("method", "notifications/initialized"), -1);
    }

    /** Every tool the server offers, with the arguments each one takes. */
    public JSONArray tools() throws IOException, JSONException {
        JSONArray all = new JSONArray();
        String cursor = "";
        for (int page = 0; page < 10; page++) {
            JSONObject params = new JSONObject();
            if (!cursor.isEmpty()) params.put("cursor", cursor);
            JSONObject result = request("tools/list", params);
            JSONArray some = result.optJSONArray("tools");
            for (int i = 0; some != null && i < some.length(); i++) all.put(some.get(i));
            cursor = result.isNull("nextCursor") ? "" : result.optString("nextCursor", "");
            if (cursor.isEmpty()) break;
        }
        return all;
    }

    public JSONObject call(String tool, JSONObject arguments) throws IOException, JSONException {
        return request("tools/call", new JSONObject().put("name", tool).put("arguments", arguments));
    }

    private JSONObject request(String method, JSONObject params) throws IOException, JSONException {
        int id = ++ids;
        JSONObject answer = post(new JSONObject().put("jsonrpc", "2.0").put("id", id)
                .put("method", method).put("params", params), id);
        JSONObject error = answer.optJSONObject("error");
        if (error != null) throw new IOException(error.optString("message", "The shop's server said no"));
        JSONObject result = answer.optJSONObject("result");
        if (result == null) throw new IOException("Empty answer to " + method);
        return result;
    }

    /** id < 0 is a notification: nothing comes back. */
    private JSONObject post(JSONObject body, int id) throws IOException, JSONException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Accept", "application/json, text/event-stream");
            c.setRequestProperty("User-Agent", AGENT);
            c.setRequestProperty("Authorization", "Bearer " + token);
            if (!session.isEmpty()) c.setRequestProperty("Mcp-Session-Id", session);
            if (body.has("method") && !"initialize".equals(body.optString("method"))) {
                c.setRequestProperty("MCP-Protocol-Version", version);
            }
            // Streaming the body means Android can never quietly send a request a second time,
            // which for an order would be a second order.
            byte[] sent = body.toString().getBytes("UTF-8");
            c.setFixedLengthStreamingMode(sent.length);
            try (OutputStream out = c.getOutputStream()) {
                out.write(sent);
            }
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) throw new Refused(code, "The shop's server answered " + code);
            String given = c.getHeaderField("Mcp-Session-Id");
            if (given != null) session = given;
            if (id < 0) return new JSONObject();
            String type = c.getContentType();
            try (InputStream in = c.getInputStream()) {
                if (type != null && type.contains("text/event-stream")) return event(in, id);
                return new JSONObject(all(in));
            }
        } finally {
            c.disconnect();
        }
    }

    /** Reads events until the one answering this request; the server may hold the stream open. */
    private static JSONObject event(InputStream in, int id) throws IOException, JSONException {
        BufferedReader lines = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        StringBuilder data = new StringBuilder();
        for (String line; ; ) {
            line = lines.readLine();
            if (line == null || line.isEmpty()) {
                if (data.length() > 0) {
                    JSONObject o = new JSONObject(data.toString());
                    if (o.optInt("id", -1) == id) return o;
                    data.setLength(0);
                }
                if (line == null) throw new IOException("The answer stopped early");
            } else if (line.startsWith("data:")) {
                if (data.length() > 0) data.append('\n');
                data.append(line.substring(line.startsWith("data: ") ? 6 : 5));
                if (data.length() > 4000000) throw new IOException("The answer is too long");
            }
        }
    }

    static String all(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        for (int n; (n = in.read(chunk)) > 0; ) {
            buf.write(chunk, 0, n);
            if (buf.size() > 4000000) throw new IOException("The answer is too long");
        }
        return buf.toString("UTF-8");
    }
}
