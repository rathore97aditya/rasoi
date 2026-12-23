package app.rasoi.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.security.SecureRandom;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Signing in to a shop the standard way (OAuth with PKCE): the shop's own page asks for the number
 * and OTP, and hands this app a token. The app never sees either one. The token stays on this phone.
 */
public final class ShopAuth {
    private final String server;

    /** server is the shop's MCP address, such as https://mcp.zepto.co.in/mcp. */
    public ShopAuth(String server) {
        this.server = server;
    }

    /**
     * Where to sign in and where to swap the code for a token, as the shop publishes them.
     * Only addresses on the shop's own domain are followed.
     */
    public JSONObject discover() throws IOException, JSONException {
        URI at = URI.create(server);
        String origin = at.getScheme() + "://" + at.getAuthority();
        String issuer = origin;
        JSONArray scopes = null;
        JSONObject resource = tryGet(origin + "/.well-known/oauth-protected-resource" + at.getPath());
        if (resource == null) resource = tryGet(origin + "/.well-known/oauth-protected-resource");
        if (resource != null) {
            JSONArray servers = resource.optJSONArray("authorization_servers");
            if (servers != null && servers.length() > 0) issuer = servers.getString(0);
            scopes = resource.optJSONArray("scopes_supported");
        }
        trust(issuer);
        URI iss = URI.create(issuer);
        String base = iss.getScheme() + "://" + iss.getAuthority();
        String path = iss.getPath() == null || iss.getPath().equals("/") ? "" : iss.getPath();
        JSONObject meta = tryGet(base + "/.well-known/oauth-authorization-server" + path);
        if (meta == null) meta = tryGet(base + path + "/.well-known/openid-configuration");
        if (meta == null) throw new IOException("Could not find the shop's sign-in page");
        trust(meta.getString("authorization_endpoint"));
        trust(meta.getString("token_endpoint"));
        trust(meta.getString("registration_endpoint"));
        if (scopes == null) scopes = meta.optJSONArray("scopes_supported");
        StringBuilder scope = new StringBuilder();
        for (int i = 0; scopes != null && i < scopes.length(); i++) {
            scope.append(i == 0 ? "" : " ").append(scopes.getString(i));
        }
        return meta.put("rasoi_scope", scope.toString());
    }

    /**
     * Where the browser comes back to on this phone. "localhost" rather than 127.0.0.1: the shop lists
     * both as allowed, but its server has been reported to answer 403 to a request holding the number.
     */
    public static String redirect(int port) {
        return "http://localhost:" + port + "/callback";
    }

    /** Introduces the app to the shop and returns the id the shop gives it. */
    public String register(JSONObject meta, String redirect) throws IOException, JSONException {
        JSONObject body = new JSONObject().put("client_name", "Rasoi")
                .put("redirect_uris", new JSONArray().put(redirect))
                .put("token_endpoint_auth_method", "none")
                .put("grant_types", new JSONArray().put("authorization_code").put("refresh_token"))
                .put("response_types", new JSONArray().put("code"))
                .put("application_type", "native");
        if (!meta.optString("rasoi_scope").isEmpty()) body.put("scope", meta.getString("rasoi_scope"));
        try {
            return send(meta.getString("registration_endpoint"), "application/json", body.toString())
                    .getString("client_id");
        } catch (Mcp.Refused e) {
            throw new Mcp.Refused(e.code, "The shop would not register Rasoi (" + e.code + "). This is "
                    + "before its sign-in page.");
        }
    }

    public String signInPage(JSONObject meta, String client, String redirect, String state, String verifier)
            throws IOException, JSONException {
        String url = meta.getString("authorization_endpoint");
        url += (url.indexOf('?') < 0 ? "?" : "&") + "response_type=code&client_id=" + enc(client)
                + "&redirect_uri=" + enc(redirect) + "&state=" + enc(state)
                + "&code_challenge=" + challenge(verifier) + "&code_challenge_method=S256"
                + "&resource=" + enc(server);
        if (!meta.optString("rasoi_scope").isEmpty()) url += "&scope=" + enc(meta.getString("rasoi_scope"));
        return url;
    }

    /** Swaps the code from the sign-in page for a token. */
    public JSONObject exchange(String tokenEndpoint, String client, String redirect, String code,
            String verifier) throws IOException, JSONException {
        trust(tokenEndpoint);
        try {
            return send(tokenEndpoint, "application/x-www-form-urlencoded",
                "grant_type=authorization_code&code=" + enc(code) + "&client_id=" + enc(client)
                + "&redirect_uri=" + enc(redirect) + "&code_verifier=" + enc(verifier)
                + "&resource=" + enc(server));
        } catch (Mcp.Refused e) {
            throw new Mcp.Refused(e.code, "You signed in, but the shop would not give Rasoi access ("
                    + e.code + ").");
        }
    }

    public JSONObject refresh(String tokenEndpoint, String client, String refreshToken)
            throws IOException, JSONException {
        trust(tokenEndpoint);
        return send(tokenEndpoint, "application/x-www-form-urlencoded",
                "grant_type=refresh_token&refresh_token=" + enc(refreshToken) + "&client_id=" + enc(client)
                + "&resource=" + enc(server));
    }

    /** A long random word, for the PKCE verifier and the state. */
    public static String random() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return base64(b);
    }

    static String challenge(String verifier) {
        try {
            return base64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes("US-ASCII")));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String base64(byte[] b) {
        String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
        StringBuilder s = new StringBuilder();
        int bits = 0, have = 0;
        for (byte x : b) {
            bits = (bits << 8) | (x & 0xff);
            have += 8;
            while (have >= 6) {
                have -= 6;
                s.append(abc.charAt((bits >> have) & 63));
            }
        }
        if (have > 0) s.append(abc.charAt((bits << (6 - have)) & 63));
        return s.toString();
    }

    /** https on the shop's own domain, or this machine when a test stands in for the shop. */
    void trust(String url) throws IOException {
        URI mine = URI.create(server);
        URI u;
        try {
            u = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new IOException("The shop gave a sign-in address that makes no sense");
        }
        String host = u.getHost() == null ? "" : u.getHost().toLowerCase();
        if ("127.0.0.1".equals(mine.getHost()) && "127.0.0.1".equals(host)) return;
        String own = mine.getHost();
        String domain = own.startsWith("mcp.") ? own.substring(4) : own;
        if ("https".equals(u.getScheme()) && u.getUserInfo() == null
                && (host.equals(domain) || host.endsWith("." + domain))) {
            return;
        }
        throw new IOException("The shop pointed somewhere else to sign in, so Rasoi stopped");
    }

    private JSONObject tryGet(String url) throws IOException {
        HttpURLConnection c = open(url);
        try {
            if (c.getResponseCode() != 200) return null;
            try (InputStream in = c.getInputStream()) {
                return new JSONObject(Mcp.all(in));
            }
        } catch (JSONException e) {
            return null;
        } finally {
            c.disconnect();
        }
    }

    private JSONObject send(String url, String type, String body) throws IOException, JSONException {
        HttpURLConnection c = open(url);
        try {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", type);
            try (OutputStream out = c.getOutputStream()) {
                out.write(body.getBytes("UTF-8"));
            }
            int code = c.getResponseCode();
            if (code != 200 && code != 201) {
                throw new Mcp.Refused(code, "The shop refused the sign-in (" + code + ")");
            }
            try (InputStream in = c.getInputStream()) {
                return new JSONObject(Mcp.all(in));
            }
        } finally {
            c.disconnect();
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", Mcp.AGENT);
        return c;
    }

    private static String enc(String s) throws IOException {
        return URLEncoder.encode(s, "UTF-8");
    }
}
