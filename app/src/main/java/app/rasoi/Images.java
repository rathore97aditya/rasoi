package app.rasoi;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Rect;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import app.rasoi.core.Photos;
import app.rasoi.core.Videos;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pictures for dishes and groceries: your own photo if you chose one, else a free-licence one from
 * Wikimedia kept on the phone, else an emoji. Nothing here is synced or needed for the app to work.
 */
final class Images {
    /** Wikimedia asks every app to say what it is. No personal details in it. */
    private static final String AGENT = "RasoiApp/0.5 (Android home recipe app)";
    /** A name Wikipedia had no picture for is not asked about again for a week. */
    private static final long ASK_AGAIN = 7L * 24 * 60 * 60 * 1000;

    private final Context context;
    private final Ui ui;
    private final File folder;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Reads pictures already on the phone. Never used for the web, so these show at once. */
    private final ExecutorService disk = Executors.newFixedThreadPool(2);
    /** Downloads, two at a time, so a slow or busy server holds up nothing else. */
    private final ExecutorService net = Executors.newFixedThreadPool(2);
    /** Views waiting for a picture on the phone to be read. These three: main thread only. */
    private final Map<String, List<ImageView>> waiting = new HashMap<String, List<ImageView>>();
    /** Pictures still to download, in the order they were first asked for. */
    private final List<Job> queued = new ArrayList<Job>();
    private final Map<String, Job> jobs = new HashMap<String, Job>();
    private int downloading;
    /** When the server says "too many requests", everything waits until this. */
    private volatile long slowUntil;
    /** The built-in dishes' pictures, kept on our own dish-photos branch: file, name, credit and page by key. */
    private final Map<String, String[]> pack = new HashMap<String, String[]>();
    private final String packUrl;
    private final LruCache<String, Bitmap> memory = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };
    /** Set during the tour: only pictures already on the phone, nothing is asked of the web. */
    volatile boolean offline;

    Images(Context context, Ui ui) {
        this.context = context.getApplicationContext();
        this.ui = ui;
        folder = new File(this.context.getFilesDir(), "photos");
        folder.mkdirs();
        prefs = this.context.getSharedPreferences("photos", Context.MODE_PRIVATE);
        packUrl = packAddress();
        readPack();
    }

    /** The list ships in the app; each picture is downloaded once, when first needed, and kept. */
    private void readPack() {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                context.getAssets().open("photos.tsv"), "UTF-8"))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] part = line.split("\t");
                if (part.length == 5) pack.put(part[0], part);
            }
        } catch (IOException e) {
            Log.w("Rasoi", "The list of pictures could not be read: " + e);
        }
    }

    private String packAddress() {
        try {
            Bundle meta = context.getPackageManager()
                    .getApplicationInfo(context.getPackageName(), PackageManager.GET_META_DATA).metaData;
            String repo = meta == null ? null : meta.getString("updateRepo");
            if (repo != null && !repo.isEmpty()) return "https://raw.githubusercontent.com/" + repo + "/dish-photos/";
        } catch (PackageManager.NameNotFoundException e) {
            // Our own package is always there.
        }
        return null;
    }

    /** True if the picture came from our pack; false to ask Wikimedia instead. */
    private boolean fromPack(String name, String key) {
        String[] entry = pack.get(key);
        if (entry == null || packUrl == null) return false;
        File part = new File(folder, "web-" + key + ".part");
        try {
            byte[] data = fetch(packUrl + entry[1]);
            if (!named(data, entry[1])) throw new IOException("not the picture the list names");
            try (OutputStream out = new FileOutputStream(part)) {
                out.write(data);
            }
            prefs.edit().putString("credit:" + key, entry[3]).putString("name:" + key, name)
                    .putString("page:" + key, entry[4]).apply();
            if (part.renameTo(web(key))) {
                forgetOld(name, key);
                return true;
            }
        } catch (IOException e) {
            Log.w("Rasoi", "Not in the pack yet, asking Wikimedia for " + name + ": " + e);
        }
        part.delete();
        return false;
    }

    /** Each file is named after its content, so a cut or changed download is noticed. */
    private static boolean named(byte[] data, String file) {
        try {
            byte[] sum = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder name = new StringBuilder();
            for (int i = 0; i < 8; i++) name.append(String.format(Locale.US, "%02x", sum[i] & 0xff));
            return file.equals(name + ".jpg");
        } catch (NoSuchAlgorithmException e) {
            return false;
        }
    }

    /** The picture a phone had before this pick is not needed any more. */
    private void forgetOld(String name, String key) {
        String old = Photos.key(name);
        if (old.equals(key)) return;
        web(old).delete();
        prefs.edit().remove("credit:" + old).remove("name:" + old).remove("page:" + old).apply();
    }

    boolean fromWeb() {
        return prefs.getBoolean("web", true);
    }

    void setFromWeb(boolean on) {
        prefs.edit().putBoolean("web", on).apply();
    }

    /** A rounded square with the emoji underneath and the photo, when there is one, on top. */
    View tile(String name, int radiusDp) {
        return tile(name, radiusDp, true);
    }

    /** {@code look} false keeps the emoji: for typed words that are not a dish or grocery yet. */
    View tile(String name, int radiusDp, boolean look) {
        return frame(name, radiusDp, look, false);
    }

    /**
     * A tile for a dish's own picture, shown large: all of it is in view, and a blurred copy of
     * it fills whatever room its shape leaves.
     */
    View whole(String name, int radiusDp) {
        return frame(name, radiusDp, true, true);
    }

    /** The front picture of a {@link #whole} tile, which gives the one behind a soft copy. */
    private static final class Whole extends ImageView {
        private final ImageView behind;

        Whole(Context context, ImageView behind) {
            super(context);
            this.behind = behind;
            setScaleType(ScaleType.FIT_CENTER);
        }

        @Override
        public void setImageBitmap(Bitmap b) {
            super.setImageBitmap(b);
            behind.setImageBitmap(b == null ? null : soft(b));
        }
    }

    /** A very small, blurred copy: stretched over a large space it reads as a soft wash. */
    private static Bitmap soft(Bitmap from) {
        int w = 40, h = Math.max(8, Math.min(80, Math.round(40f * from.getHeight() / from.getWidth())));
        Bitmap small = Bitmap.createScaledBitmap(from, w, h, true).copy(Bitmap.Config.ARGB_8888, true);
        int[] px = new int[w * h], out = new int[w * h];
        small.getPixels(px, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 3; pass++) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int r = 0, g = 0, b = 0, n = 0;
                    for (int dy = -2; dy <= 2; dy++) {
                        for (int dx = -2; dx <= 2; dx++) {
                            int i = Math.max(0, Math.min(h - 1, y + dy)) * w + Math.max(0, Math.min(w - 1, x + dx));
                            r += px[i] >> 16 & 0xff;
                            g += px[i] >> 8 & 0xff;
                            b += px[i] & 0xff;
                            n++;
                        }
                    }
                    out[y * w + x] = 0xff000000 | r / n << 16 | g / n << 8 | b / n;
                }
            }
            System.arraycopy(out, 0, px, 0, px.length);
        }
        small.setPixels(px, 0, w, 0, 0, w, h);
        // Stretched in two steps, so the last one does not show the small picture's squares.
        return Bitmap.createScaledBitmap(small, w * 4, h * 4, true);
    }

    private View frame(String name, int radiusDp, boolean look, boolean whole) {
        FrameLayout frame = new FrameLayout(context);
        frame.setBackground(ui.fill(Ui.TINT, radiusDp));
        final int radius = ui.dp(radiusDp);
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        frame.setClipToOutline(true);
        TextView emoji = ui.text(Photos.emoji(name), radiusDp >= 14 ? 32 : 20, Ui.TEXT);
        emoji.setGravity(Gravity.CENTER);
        frame.addView(emoji, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        ImageView photo;
        if (whole) {
            ImageView behind = new ImageView(context);
            behind.setScaleType(ImageView.ScaleType.CENTER_CROP);
            behind.setColorFilter(0x40000000, android.graphics.PorterDuff.Mode.SRC_ATOP);
            behind.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            frame.addView(behind, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
            photo = new Whole(context, behind);
        } else {
            photo = new ImageView(context);
            photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        }
        photo.setContentDescription(name);
        frame.addView(photo, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        if (look) into(photo, name);
        return frame;
    }

    private File own(String key) {
        return new File(folder, "own-" + key + ".jpg");
    }

    private File web(String key) {
        return new File(folder, "web-" + key + ".img");
    }

    /**
     * What the web copy of a name is kept under. A hand-picked file is part of it, so a new pick
     * replaces the picture a phone already has.
     */
    private static String webKey(String name) {
        String key = Photos.key(name), pick = Photos.pick(name);
        return pick == null ? key : key + "~" + Integer.toHexString(pick.hashCode());
    }

    /**
     * What shows for a name: your own photo, else the downloaded copy, else the copy this phone had
     * before the pick changed. Null if there is none.
     */
    private String source(String name) {
        String key = Photos.key(name), web = webKey(name);
        if (own(key).exists()) return own(key).getPath();
        if (web(web).exists()) return web(web).getPath();
        return web(key).exists() ? web(key).getPath() : null;
    }

    boolean hasOwn(String name) {
        return own(Photos.key(name)).exists();
    }

    /** "Artist, licence" for a photo from the web, or empty. */
    String credit(String name) {
        String key = Photos.key(name), web = webKey(name);
        if (own(key).exists()) return "";
        if (web(web).exists()) return prefs.getString("credit:" + web, "");
        return web(key).exists() ? prefs.getString("credit:" + key, "") : "";
    }

    /** One line for every web photo in the app or on this phone, for the credits list. */
    List<String> credits() {
        List<String> out = new ArrayList<String>();
        for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
            if (!e.getKey().startsWith("credit:")) continue;
            String key = e.getKey().substring(7);
            if (web(key).exists()) {
                out.add(prefs.getString("name:" + key, key) + ": " + e.getValue() + "\n"
                        + prefs.getString("page:" + key, ""));
            }
        }
        Collections.sort(out);
        return out;
    }

    private void into(ImageView view, final String name) {
        final String key = Photos.key(name);
        view.setTag(key);
        if (key.isEmpty()) return;
        Bitmap ready = memory.get(key);
        if (ready != null) view.setImageBitmap(ready);
        else if (source(name) != null) read(view, name, key);
        if (wanted(name)) fetchLater(view, name);
    }

    /** Whether the web has something to add: a picture this phone lacks or an older pick. */
    private boolean wanted(String name) {
        String key = Photos.key(name), web = webKey(name);
        if (offline || !fromWeb() || own(key).exists() || web(web).exists()) return false;
        // A picture we ship is asked for even if Wikipedia had none when the dish was new.
        return (packUrl != null && pack.containsKey(web))
                || System.currentTimeMillis() - prefs.getLong("none:" + web, 0) >= ASK_AGAIN;
    }

    /** Puts the picture already on the phone into the view, and any other view of the same name. */
    private void read(ImageView view, final String name, final String key) {
        List<ImageView> queue = waiting.get(key);
        if (queue != null) {
            queue.add(view);
            return;
        }
        queue = new ArrayList<ImageView>();
        queue.add(view);
        waiting.put(key, queue);
        final String from = source(name);
        disk.execute(new Runnable() {
            public void run() {
                final Bitmap b = picture(from);
                main.post(new Runnable() {
                    public void run() {
                        show(key, b, waiting.remove(key));
                    }
                });
            }
        });
    }

    private void show(String key, Bitmap b, List<ImageView> views) {
        if (b == null || views == null) return;
        memory.put(key, b);
        for (ImageView v : views) if (key.equals(v.getTag())) v.setImageBitmap(b);
    }

    private Bitmap picture(String from) {
        try {
            if (from == null) return null;
            return decode(new File(from), 500);
        } catch (Exception e) {
            // A file we could not read; the emoji stays.
            return null;
        }
    }

    private static final class Job {
        final String name, key;
        final List<ImageView> views = new ArrayList<ImageView>();
        int tries;

        Job(String name, String key) {
            this.name = name;
            this.key = key;
        }
    }

    private void fetchLater(ImageView view, String name) {
        String key = Photos.key(name);
        Job job = jobs.get(key);
        if (job == null) {
            job = new Job(name, key);
            jobs.put(key, job);
            queued.add(job);
            // A moment later, when the screen is laid out and what is on it is known.
            main.postDelayed(pump, 150);
        }
        job.views.add(view);
    }

    private final Runnable pump = new Runnable() {
        public void run() {
            while (downloading < 2 && !queued.isEmpty()) start(next());
        }
    };

    /**
     * What is on screen comes first: an open recipe's picture, else the top-most card you can see,
     * else whatever has waited longest.
     */
    private Job next() {
        Rect seen = new Rect();
        for (int i = 0; i < queued.size(); i++) {
            for (ImageView v : queued.get(i).views) {
                View frame = (View) v.getParent();
                if (frame != null && frame.isShown() && frame.hasWindowFocus()
                        && frame.getGlobalVisibleRect(seen)) return queued.remove(i);
            }
        }
        return queued.remove(0);
    }

    private void start(final Job job) {
        downloading++;
        final String web = webKey(job.name);
        net.execute(new Runnable() {
            public void run() {
                boolean again = false;
                try {
                    long wait = slowUntil - System.currentTimeMillis();
                    if (wait > 0) SystemClock.sleep(wait);
                    if (!web(web).exists() && !fromPack(job.name, web)) download(job.name, web);
                } catch (Busy busy) {
                    slowUntil = System.currentTimeMillis() + busy.seconds * 1000L;
                    again = ++job.tries < 30;
                } catch (IOException e) {
                    Log.w("Rasoi", "No picture for " + job.name + ": " + e);
                    slowUntil = System.currentTimeMillis() + 10000;
                    again = ++job.tries < 3;
                } catch (Exception e) {
                    // An answer we could not read; the old picture or the emoji stays.
                }
                final Bitmap b = web(web).exists() ? picture(web(web).getPath()) : null;
                final boolean retry = again && b == null;
                main.post(new Runnable() {
                    public void run() {
                        downloading--;
                        if (retry) queued.add(job);
                        else {
                            jobs.remove(job.key);
                            show(job.key, b, job.views);
                        }
                        pump.run();
                    }
                });
            }
        });
    }

    private void download(String name, String key) throws Exception {
        Photos.Found found = null;
        String credit = "";
        String pick = Photos.pick(name);
        if (pick != null) {
            String answer = text(Photos.pickUrl(pick));
            found = Photos.parsePick(answer, pick);
            if (found != null) credit = Photos.pickCredit(answer, pick);
        }
        // No pick, or the picked file is gone: the article with that very name, else a search.
        if (credit.isEmpty()) {
            String title = Photos.title(name);
            found = Photos.parse(text(Photos.titleUrl(title != null ? title : name)));
            if (found == null) found = Photos.parse(text(Photos.searchUrl(name + " food")));
            if (found != null && !found.file.isEmpty()) {
                credit = Photos.parseCredit(text(Photos.creditUrl(found.file)));
            }
        }
        // A photo we cannot credit is not used.
        if (found == null || credit.isEmpty()) {
            prefs.edit().putLong("none:" + key, System.currentTimeMillis()).apply();
            return;
        }
        File part = new File(folder, "web-" + key + ".part");
        try (OutputStream out = new FileOutputStream(part)) {
            out.write(fetch(found.url));
        }
        prefs.edit().putString("credit:" + key, credit).putString("name:" + key, name)
                .putString("page:" + key, "https://commons.wikimedia.org/wiki/File:" + Uri.encode(found.file)).apply();
        if (!part.renameTo(web(key))) {
            part.delete();
            return;
        }
        forgetOld(name, key);
    }

    private static String text(String url) throws IOException {
        return new String(fetch(url), "UTF-8");
    }

    /** "Too many requests": how long to wait before asking again. */
    private static final class Busy extends IOException {
        final int seconds;

        Busy(int retryAfter) {
            super("HTTP 429, retry after " + retryAfter);
            seconds = Math.max(2, Math.min(retryAfter, 30));
        }
    }

    private static byte[] fetch(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            c.setRequestProperty("User-Agent", AGENT);
            int code = c.getResponseCode();
            if (code == 429) throw new Busy(c.getHeaderFieldInt("Retry-After", 5));
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                for (int n; (n = in.read(chunk)) > 0; ) {
                    out.write(chunk, 0, n);
                    if (out.size() > 4000000) throw new IOException("too large");
                }
                return out.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }

    interface Loaded {
        /** The picture, or null if it could not be fetched. Called on the main thread. */
        void done(Bitmap picture);
    }

    /** A picture from a web address, kept only in memory. Its own thread, so it never waits in a queue. */
    void load(final String url, final Loaded loaded) {
        Bitmap ready = memory.get(url);
        if (ready != null) {
            loaded.done(ready);
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                Bitmap found = null;
                try {
                    byte[] data = fetch(url);
                    found = BitmapFactory.decodeByteArray(data, 0, data.length);
                } catch (IOException e) {
                    // Offline, or the video is gone. The caller says so.
                }
                final Bitmap b = found;
                main.post(new Runnable() {
                    public void run() {
                        if (b != null) memory.put(url, b);
                        loaded.done(b);
                    }
                });
            }
        }).start();
    }

    /**
     * A pin's picture, found by following a short link and asking Pinterest about the pin. Null if
     * any step fails; the pin can still be opened.
     */
    void loadPin(final String link, final Loaded loaded) {
        Bitmap ready = memory.get(link);
        if (ready != null) {
            loaded.done(ready);
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                Bitmap found = null;
                try {
                    String about = Videos.pinAbout(Videos.shortPin(link) ? follow(link) : link);
                    if (!about.isEmpty()) {
                        String picture = Videos.pinPicture(text(about));
                        if (!picture.isEmpty()) {
                            byte[] data = fetch(picture);
                            found = BitmapFactory.decodeByteArray(data, 0, data.length);
                        }
                    }
                } catch (IOException e) {
                    Log.w("Rasoi", "No picture for that pin: " + e);
                }
                final Bitmap b = found;
                main.post(new Runnable() {
                    public void run() {
                        if (b != null) memory.put(link, b);
                        loaded.done(b);
                    }
                });
            }
        }).start();
    }

    /** The pin a pin.it link leads to, or "". Only Pinterest's own addresses are visited. */
    private static String follow(String link) throws IOException {
        URL at = new URL(link);
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection c = (HttpURLConnection) at.openConnection();
            String next;
            try {
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(8000);
                c.setReadTimeout(12000);
                c.setRequestProperty("User-Agent", AGENT);
                next = c.getResponseCode() / 100 == 3 ? c.getHeaderField("Location") : null;
            } finally {
                c.disconnect();
            }
            if (next == null) return "";
            at = new URL(at, next);
            String pin = Videos.pin(at.toString());
            if (!pin.isEmpty() && !Videos.shortPin(pin)) return pin;
            String host = at.getHost();
            if (!at.getProtocol().equals("https") || !(host.equals("pin.it") || host.equals("pinterest.com")
                    || host.endsWith(".pinterest.com"))) return "";
        }
        return "";
    }

    /** At about {@code size} pixels on the short side, the right way up. */
    private static Bitmap decode(File file, int size) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), o);
        int sample = 1;
        while (Math.min(o.outWidth, o.outHeight) / (sample * 2) >= size) sample *= 2;
        o.inJustDecodeBounds = false;
        o.inSampleSize = sample;
        return BitmapFactory.decodeFile(file.getPath(), o);
    }

    /** Keeps a small upright copy of a picture you chose. Call off the main thread. */
    void keepOwn(Uri picture, String name) throws IOException {
        Bitmap b = read(picture, 800);
        try (OutputStream out = new FileOutputStream(own(Photos.key(name)))) {
            b.compress(Bitmap.CompressFormat.JPEG, 85, out);
        }
    }

    /**
     * A screenshot shrunk until it fits in one cell of the sync sheet, as base64. About 270 by 600
     * pixels for a phone screen. Call off the main thread.
     */
    String cover(Uri picture, int limit) throws IOException {
        Bitmap b = read(picture, 300);
        for (int side = 600; side >= 200; side -= 100) {
            float scale = Math.min(1f, side / (float) Math.max(b.getWidth(), b.getHeight()));
            Bitmap small = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * scale)),
                    Math.max(1, Math.round(b.getHeight() * scale)), true);
            for (int quality = 75; quality >= 45; quality -= 15) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                small.compress(Bitmap.CompressFormat.JPEG, quality, out);
                String text = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
                if (text.length() <= limit) return text;
            }
        }
        throw new IOException("That picture could not be made small enough");
    }

    /** A chosen picture, the right way up, at about {@code size} pixels on its short side. */
    private Bitmap read(Uri picture, int size) throws IOException {
        File part = File.createTempFile("pick", null, context.getCacheDir());
        try {
            try (InputStream in = context.getContentResolver().openInputStream(picture);
                 OutputStream out = new FileOutputStream(part)) {
                if (in == null) throw new IOException("Could not open that picture");
                byte[] chunk = new byte[16384];
                long total = 0;
                for (int n; (n = in.read(chunk)) > 0; ) {
                    out.write(chunk, 0, n);
                    total += n;
                    if (total > 30000000L) throw new IOException("That picture is too large");
                }
            }
            Bitmap b = decode(part, size);
            if (b == null) throw new IOException("That file is not a picture");
            int turn = 0;
            try {
                ExifInterface exif = new ExifInterface(part.getPath());
                int how = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
                turn = how == 6 ? 90 : how == 3 ? 180 : how == 8 ? 270 : 0;
            } catch (IOException e) {
                // No rotation information.
            }
            if (turn != 0) {
                Matrix m = new Matrix();
                m.postRotate(turn);
                b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            }
            return b;
        } finally {
            part.delete();
        }
    }

    void forgetOwn(String name) {
        own(Photos.key(name)).delete();
        changed(name);
    }

    /** Drop the copy in memory so the next draw reads the new file. */
    void changed(String name) {
        memory.remove(Photos.key(name));
    }
}
