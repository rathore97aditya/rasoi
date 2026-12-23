import app.rasoi.core.MoreRecipes;
import app.rasoi.core.Photos;
import app.rasoi.core.Recipe;
import app.rasoi.core.Seed;
import app.rasoi.core.Store;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * The pictures of the built-in dishes, kept with our releases so that phones download each one once.
 * Fetches from Wikimedia Commons only what the list does not have yet, names each file by its content,
 * and rewrites the list the app ships with: key, file, name, credit, page.
 * A published release cannot be added to, so each batch of new pictures goes in a release of its own.
 * Run by the Photos workflow: java FetchPhotos app/src/main/assets/photos.tsv out tag [already-fetched]
 */
public class FetchPhotos {
    public static void main(String[] args) throws Exception {
        File list = new File(args[0]), out = new File(args[1]);
        out.mkdirs();
        Map<String, String> have = new HashMap<String, String>();
        if (list.exists()) {
            for (String line : Files.readAllLines(list.toPath(), StandardCharsets.UTF_8)) {
                have.put(line.substring(0, line.indexOf('\t')), line);
            }
        }
        String tag = args[2];
        Map<String, String[]> ready = new HashMap<String, String[]>();
        if (args.length > 3 && new File(args[3], "credits.tsv").exists()) {
            for (String line : Files.readAllLines(new File(args[3], "credits.tsv").toPath(), StandardCharsets.UTF_8)) {
                String[] p = line.split("\t");
                ready.put(p[0], p);
            }
        }
        Store store = new Store();
        Seed.apply(store);
        Seed.addSides(store);
        MoreRecipes.add(store);
        TreeMap<String, String> lines = new TreeMap<String, String>();
        List<String> missed = new ArrayList<String>();
        for (Recipe r : store.recipes()) {
            String pick = Photos.pick(r.name), key = Photos.key(r.name);
            if (pick != null) key = key + "~" + Integer.toHexString(pick.hashCode());
            if (have.containsKey(key)) {
                lines.put(key, have.get(key));
                continue;
            }
            try {
                if (ready.containsKey(key)) {
                    File file = new File(args[3], key + ".jpg");
                    lines.put(key, entry(ready.get(key), Files.readAllBytes(file.toPath()), out, tag));
                    continue;
                }
                File fetched = new File(out, key + ".jpg");
                String line = fetchOne(r.name, out);
                if (line == null) {
                    missed.add(r.name);
                } else {
                    lines.put(key, entry(line.split("\t"), Files.readAllBytes(fetched.toPath()), out, tag));
                    fetched.delete();
                }
            } catch (Exception e) {
                missed.add(r.name + " (" + e.getMessage() + ")");
            }
        }
        list.getParentFile().mkdirs();
        Files.write(list.toPath(), lines.values(), StandardCharsets.UTF_8);
        System.out.println("Listed " + lines.size() + ", missed " + missed);
    }

    /** Writes the picture under a name made from its content, and returns its line of the list. */
    static String entry(String[] p, byte[] picture, File out, String tag) throws Exception {
        StringBuilder name = new StringBuilder();
        byte[] sum = MessageDigest.getInstance("SHA-256").digest(picture);
        for (int i = 0; i < 8; i++) name.append(String.format("%02x", sum[i] & 0xff));
        name.append(".jpg");
        Files.write(new File(out, name.toString()).toPath(), picture);
        return p[0] + "\t" + tag + "/" + name + "\t" + p[1] + "\t" + p[2] + "\t" + p[3];
    }

    /** "key, name, credit, page" separated by tabs, or null if there is no picture we can credit. */
    static String fetchOne(String name, File out) throws Exception {
        String pick = Photos.pick(name);
        String key = Photos.key(name);
        if (pick != null) key = key + "~" + Integer.toHexString(pick.hashCode());
        Photos.Found found = null;
        String credit = "";
        if (pick != null) {
            String answer = text(Photos.pickUrl(pick));
            found = Photos.parsePick(answer, pick);
            if (found != null) credit = Photos.pickCredit(answer, pick);
        }
        if (credit.isEmpty()) {
            String title = Photos.title(name);
            found = Photos.parse(text(Photos.titleUrl(title != null ? title : name)));
            if (found == null) found = Photos.parse(text(Photos.searchUrl(name + " food")));
            if (found != null && !found.file.isEmpty()) {
                credit = Photos.parseCredit(text(Photos.creditUrl(found.file)));
            }
        }
        if (found == null || credit.isEmpty()) return null;
        BufferedImage in = ImageIO.read(new ByteArrayInputStream(get(found.url)));
        if (in == null) return null;
        double scale = Math.min(1.0, 500.0 / Math.max(in.getWidth(), in.getHeight()));
        int w = (int) Math.round(in.getWidth() * scale), h = (int) Math.round(in.getHeight() * scale);
        BufferedImage small = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = small.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(in, 0, 0, w, h, java.awt.Color.WHITE, null);
        g.dispose();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        ImageWriteParam how = writer.getDefaultWriteParam();
        how.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        how.setCompressionQuality(0.78f);
        try (ImageOutputStream file = ImageIO.createImageOutputStream(new File(out, key + ".jpg"))) {
            writer.setOutput(file);
            writer.write(null, new IIOImage(small, null, null), how);
        }
        String page = "https://commons.wikimedia.org/wiki/File:"
                + URLEncoder.encode(found.file.replace(' ', '_'), "UTF-8");
        return key + "\t" + name + "\t" + credit.replace('\t', ' ') + "\t" + page;
    }

    static String text(String url) throws Exception {
        return new String(get(url), "UTF-8");
    }

    static byte[] get(String url) throws Exception {
        for (int attempt = 0; ; attempt++) {
            Thread.sleep(1500);
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", "RasoiApp/0.5 (Android home recipe app)");
            int code = c.getResponseCode();
            if (code == 200) {
                try (InputStream in = c.getInputStream()) {
                    return in.readAllBytes();
                }
            }
            if (code != 429 || attempt == 6) throw new IOException("HTTP " + code);
            Thread.sleep(1000L * Math.min(60, Math.max(5, c.getHeaderFieldInt("Retry-After", 10))));
        }
    }
}
