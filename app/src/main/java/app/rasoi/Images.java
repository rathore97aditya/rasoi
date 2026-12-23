package app.rasoi;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.media.ExifInterface;
import android.net.Uri;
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
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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
    private final ExecutorService worker = Executors.newFixedThreadPool(2);
    /** Views waiting for each name still being fetched. Touched on the main thread only. */
    private final Map<String, List<ImageView>> waiting = new HashMap<String, List<ImageView>>();
    private final LruCache<String, Bitmap> memory = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };
    /** After a failed connection, leave it a minute instead of retrying on every redraw. */
    private volatile long offlineUntil;
    /** Set during the tour: only pictures already on the phone, nothing is asked of the web. */
    volatile boolean offline;

    Images(Context context, Ui ui) {
        this.context = context.getApplicationContext();
        this.ui = ui;
        folder = new File(this.context.getFilesDir(), "photos");
        folder.mkdirs();
        prefs = this.context.getSharedPreferences("photos", Context.MODE_PRIVATE);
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
        ImageView photo = new ImageView(context);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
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

    /** The web copy to show: the current one, else the one this phone had before it. */
    private File shown(String name) {
        File now = web(webKey(name));
        return now.exists() ? now : web(Photos.key(name));
    }

    boolean hasOwn(String name) {
        return own(Photos.key(name)).exists();
    }

    /** "Artist, licence" for a photo from the web, or empty. */
    String credit(String name) {
        if (own(Photos.key(name)).exists() || !shown(name).exists()) return "";
        String kept = shown(name).equals(web(webKey(name))) ? webKey(name) : Photos.key(name);
        return prefs.getString("credit:" + kept, "");
    }

    /** One line for every web photo on this phone, for the credits list. */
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
        java.util.Collections.sort(out);
        return out;
    }

    private void into(ImageView view, final String name) {
        final String key = Photos.key(name);
        view.setTag(key);
        if (key.isEmpty()) return;
        Bitmap ready = memory.get(key);
        if (ready != null) {
            view.setImageBitmap(ready);
            return;
        }
        List<ImageView> queue = waiting.get(key);
        if (queue != null) {
            queue.add(view);
            return;
        }
        final String web = webKey(name);
        final boolean ask = !offline && fromWeb() && System.currentTimeMillis() >= offlineUntil
                && System.currentTimeMillis() - prefs.getLong("none:" + web, 0) >= ASK_AGAIN;
        if (!ask && !own(key).exists() && !shown(name).exists()) return;
        queue = new ArrayList<ImageView>();
        queue.add(view);
        waiting.put(key, queue);
        worker.execute(new Runnable() {
            public void run() {
                Bitmap found = null;
                try {
                    if (ask && !own(key).exists() && !web(web).exists()
                            && System.currentTimeMillis() >= offlineUntil) {
                        // A long list asks for many pictures at once, and the server says to slow down.
                        for (int attempt = 0; ; attempt++) {
                            try {
                                download(name, web);
                                break;
                            } catch (Busy busy) {
                                if (attempt == 4) throw busy;
                                SystemClock.sleep(busy.seconds * 1000L);
                            }
                        }
                    }
                } catch (IOException e) {
                    Log.w("Rasoi", "No picture for " + name + ": " + e);
                    offlineUntil = System.currentTimeMillis() + 60000;
                } catch (Exception e) {
                    // An answer we could not read; the old picture or the emoji stays.
                }
                try {
                    File file = own(key).exists() ? own(key) : shown(name);
                    if (file.exists()) found = decode(file, 500);
                } catch (Exception e) {
                    // A file we could not read; the emoji stays.
                }
                final Bitmap b = found;
                main.post(new Runnable() {
                    public void run() {
                        List<ImageView> views = waiting.remove(key);
                        if (b == null || views == null) return;
                        memory.put(key, b);
                        for (ImageView v : views) if (key.equals(v.getTag())) v.setImageBitmap(b);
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
        // The picture a phone had before this pick is not needed any more.
        String old = Photos.key(name);
        if (!old.equals(key)) {
            web(old).delete();
            prefs.edit().remove("credit:" + old).remove("name:" + old).remove("page:" + old).apply();
        }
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
