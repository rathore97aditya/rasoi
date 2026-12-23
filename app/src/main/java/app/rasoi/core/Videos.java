package app.rasoi.core;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * YouTube, Instagram and Pinterest links for recipes. Only the video's or pin's id is taken from
 * what was pasted or shared, and the address is rebuilt from it, so a saved link (or one arriving
 * through sync) can only open those three.
 */
public final class Videos {
    private Videos() { }

    private static final Pattern LINK = Pattern.compile(
            "(?i)(?<![\\w.@/-])(?:https?://)?(?:(?:www\\.|m\\.|music\\.)?youtube\\.com/"
            + "(?:watch\\?(?:[^\\s#]*&)?v=|shorts/|live/|embed/)|youtu\\.be/)"
            + "((?-i)[A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])([^\\s]*)");
    private static final Pattern START = Pattern.compile("[?&#]t=(\\d{1,6}s?)(?![\\w])");

    /** The clean link to the first YouTube video mentioned in the text, or "" if there is none. */
    public static String link(String text) {
        if (text == null) return "";
        Matcher m = LINK.matcher(text);
        if (!m.find()) return "";
        String out = "https://www.youtube.com/watch?v=" + m.group(1);
        Matcher start = START.matcher(m.group(0));
        return start.find() ? out + "&t=" + start.group(1) : out;
    }

    /** A reel or post: /reel/, /reels/, /p/ or /tv/, or the "share" form, which has its own codes. */
    private static final Pattern REEL = Pattern.compile(
            "(?i)(?<![\\w.@/-])(?:https?://)?(?:www\\.)?instagram\\.com/"
            + "(?:share/(?:(reel|p)/)?|(?:(?!share/)[A-Za-z0-9_.]{1,30}/)?(reels?|p|tv)/(?!audio/))"
            + "((?-i)[A-Za-z0-9_-]{5,40})(?![A-Za-z0-9_-])");

    /** The clean link to the first Instagram reel or post mentioned in the text, or "". */
    public static String reel(String text) {
        if (text == null) return "";
        Matcher m = REEL.matcher(text);
        if (!m.find()) return "";
        if (m.group(2) == null) {
            String kind = m.group(1) == null ? "" : m.group(1).toLowerCase(java.util.Locale.US) + "/";
            return "https://www.instagram.com/share/" + kind + m.group(3) + "/";
        }
        String kind = m.group(2).toLowerCase(java.util.Locale.US);
        if (kind.equals("reels")) kind = "reel";
        return "https://www.instagram.com/" + kind + "/" + m.group(3) + "/";
    }

    /** A pin's own address, or the short pin.it one that the Pinterest app shares. */
    private static final Pattern PIN = Pattern.compile(
            "(?i)(?<![\\w.@/-])(?:https?://)?(?:"
            + "pin\\.it/((?-i)[A-Za-z0-9]{4,30})(?![A-Za-z0-9_-])"
            + "|(?:[a-z]{2}\\.|www\\.)?pinterest\\.(?:com(?:\\.[a-z]{2})?|co\\.[a-z]{2}|[a-z]{2})"
            + "/pin/(?:[^\\s/?#]*--)?(\\d{6,25})(?![\\w-]))");

    /** The clean link to the first Pinterest pin mentioned in the text, or "". */
    public static String pin(String text) {
        if (text == null) return "";
        Matcher m = PIN.matcher(text);
        if (!m.find()) return "";
        return m.group(1) != null ? "https://pin.it/" + m.group(1)
                : "https://www.pinterest.com/pin/" + m.group(2) + "/";
    }

    /** A short link only says which pin it means once it has been followed. */
    public static boolean shortPin(String link) {
        return pin(link).startsWith("https://pin.it/");
    }

    /** Where Pinterest describes a pin (its title and picture), or "" for anything but a full pin link. */
    public static String pinAbout(String link) {
        String clean = pin(link);
        if (clean.isEmpty() || shortPin(clean)) return "";
        try {
            return "https://www.pinterest.com/oembed.json?url=" + URLEncoder.encode(clean, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The pin's picture from that description, in a phone-sized copy, or "" if there is none on
     * Pinterest's own picture server.
     */
    public static String pinPicture(String json) {
        try {
            String url = new JSONObject(json).optString("thumbnail_url");
            if (!url.startsWith("https://i.pinimg.com/")) return "";
            return url.replace("https://i.pinimg.com/236x/", "https://i.pinimg.com/474x/");
        } catch (JSONException e) {
            return "";
        }
    }

    /** The preview picture YouTube keeps for a saved link, or "" if it is not one. */
    public static String thumbnail(String link) {
        String clean = link(link);
        if (clean.isEmpty()) return "";
        int at = clean.indexOf("v=") + 2;
        return "https://i.ytimg.com/vi/" + clean.substring(at, at + 11) + "/hqdefault.jpg";
    }

    /** YouTube's own search, for a recipe that has no saved video yet. */
    public static String search(String dish) {
        try {
            return "https://www.youtube.com/results?search_query=" + URLEncoder.encode(dish + " recipe", "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
