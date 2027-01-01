package app.rasoi.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import org.json.JSONException;
import org.json.JSONObject;

/** Reads the small version.json published next to each APK in GitHub Releases. */
public final class Update {
    public final int versionCode;
    public final String versionName;
    public final String apkUrl;
    public final String sha256;
    /** One line on what changed; may be empty. */
    public final String notes;

    private static final int MAX_BYTES = 50 * 1024 * 1024;

    private Update(int versionCode, String versionName, String apkUrl, String sha256, String notes) {
        this.versionCode = versionCode;
        this.versionName = versionName;
        this.apkUrl = apkUrl;
        this.sha256 = sha256;
        this.notes = notes;
    }

    /** repo is "owner/name". */
    public static String manifestUrl(String repo) {
        return "https://github.com/" + repo + "/releases/latest/download/version.json";
    }

    /** Only accepts an APK that lives in the same repository's releases. */
    public static Update parse(String repo, String json) throws JSONException, IOException {
        JSONObject o = new JSONObject(json);
        String url = o.getString("apkUrl");
        if (!url.startsWith("https://github.com/" + repo + "/releases/download/") || url.contains("..")) {
            throw new IOException("Update points somewhere unexpected");
        }
        return new Update(o.getInt("versionCode"), o.getString("versionName"), url, o.getString("sha256"), o.optString("notes"));
    }

    /**
     * The watch app's entry in the same file, or null for a release without one. Its number is
     * that of the last release that changed the watch app, so phone-only releases do not ask the
     * watch to download anything.
     */
    public static Update watch(String repo, String json) throws JSONException, IOException {
        JSONObject o = new JSONObject(json);
        if (!o.has("watchCode")) return null;
        String url = o.getString("watchUrl");
        if (!url.startsWith("https://github.com/" + repo + "/releases/download/") || url.contains("..")) {
            throw new IOException("Update points somewhere unexpected");
        }
        return new Update(o.getInt("watchCode"), o.getString("watchName"), url, o.getString("watchSha256"), "");
    }

    public boolean newerThan(int installed) {
        return versionCode > installed;
    }

    public void verify(byte[] apk) throws IOException {
        if (!sha256(apk).equalsIgnoreCase(sha256)) {
            throw new IOException("Download does not match, try again");
        }
    }

    static String sha256(byte[] bytes) throws IOException {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes)) {
                hex.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    /** GitHub redirects downloads to its file host; both ends are https, so this follows along. */
    public static byte[] get(String url) throws IOException {
        return get(url, null);
    }

    public interface Progress {
        void at(int percent);
    }

    public static byte[] get(String url, Progress progress) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setUseCaches(false);
        try {
            int code = c.getResponseCode();
            if (code == 404) throw new IOException("No published version yet");
            if (code != 200) throw new IOException("GitHub answered " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] chunk = new byte[16384];
                int length = c.getContentLength(), last = -1;
                for (int n; (n = in.read(chunk)) > 0; ) {
                    buf.write(chunk, 0, n);
                    if (buf.size() > MAX_BYTES) throw new IOException("Download is too large");
                    int percent = length > 0 ? (int) Math.min(100, buf.size() * 100L / length) : -1;
                    if (progress != null && percent > last) progress.at(last = percent);
                }
                return buf.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }
}
