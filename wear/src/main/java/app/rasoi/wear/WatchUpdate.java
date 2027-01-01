package app.rasoi.wear;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import app.rasoi.core.Update;
import java.io.IOException;
import java.io.OutputStream;

/**
 * The watch app's own updates, as the phone app does them: the small version.json beside each
 * release says whether the watch app moved on; the new file is downloaded over the watch's own
 * connection (through the phone when there is no Wi-Fi), checked, and handed to the watch's
 * installer, which asks before it installs.
 */
final class WatchUpdate {
    private WatchUpdate() { }

    /** Fetches a file from the internet. Test builds put made-up files in its place. */
    interface Source {
        byte[] get(String url, Update.Progress progress) throws IOException;
    }

    static Source source = new Source() {
        public byte[] get(String url, Update.Progress progress) throws IOException {
            return Update.get(url, progress);
        }
    };

    private static final long BETWEEN_CHECKS = 6 * 60 * 60 * 1000L;
    /** PendingIntent.FLAG_MUTABLE: the installer has to add its answer to the intent. */
    private static final int MUTABLE = 0x02000000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** What the screen shows about the update, or "" when there is nothing to say. */
    static String status = "";
    /** True while checking, downloading or installing. */
    static boolean busy;
    /** The screen to redraw when something changes. */
    static Runnable changed;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("update", Context.MODE_PRIVATE);
    }

    private static String repo(Context c) {
        try {
            String repo = c.getPackageManager().getApplicationInfo(c.getPackageName(),
                    PackageManager.GET_META_DATA).metaData.getString("updateRepo");
            return repo == null ? "" : repo;
        } catch (Exception e) {
            return "";
        }
    }

    private static PackageInfo installed(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    static String installedName(Context c) {
        return installed(c).versionName;
    }

    /** The newer version last found, or null. */
    static Update available(Context c) {
        String json = prefs(c).getString("latest", "");
        if (json.isEmpty()) return null;
        try {
            Update u = Update.watch(repo(c), json);
            return u != null && u.newerThan(installed(c).versionCode) ? u : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static void say(final String words, final boolean working) {
        MAIN.post(new Runnable() {
            public void run() {
                status = words;
                busy = working;
                if (changed != null) changed.run();
            }
        });
    }

    /** Looks for a newer version. Unasked, at most every few hours and without a word. */
    static void check(Context context, final boolean asked) {
        final Context c = context.getApplicationContext();
        final String repo = repo(c);
        if (busy || repo.isEmpty()) return;
        if (!asked && System.currentTimeMillis() - prefs(c).getLong("checked", 0) < BETWEEN_CHECKS) return;
        busy = true;
        if (asked) say("Checking...", true);
        new Thread(new Runnable() {
            public void run() {
                try {
                    String json = new String(source.get(Update.manifestUrl(repo), null), "UTF-8");
                    Update.watch(repo, json);
                    prefs(c).edit().putString("latest", json)
                            .putLong("checked", System.currentTimeMillis()).apply();
                    say(asked && available(c) == null ? "You have the latest version" : "", false);
                } catch (Exception e) {
                    Log.w("Rasoi", "Could not check for an update", e);
                    say(asked ? "Could not check. Is the watch online?" : "", false);
                }
            }
        }).start();
    }

    /**
     * Downloads and installs. A watch that does not yet let Rasoi install apps is shown the
     * setting for it, where it has one.
     */
    static void install(final Context screen, final Update update) {
        if (busy) return;
        final Context c = screen.getApplicationContext();
        if (!c.getPackageManager().canRequestPackageInstalls()) {
            try {
                screen.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + c.getPackageName())));
                say("Allow Rasoi to install apps, then come back and tap Update.", false);
            } catch (Exception e) {
                say("This watch needs a one-time permission for updates. See the steps in the chat.", false);
            }
            return;
        }
        say("Downloading...", true);
        new Thread(new Runnable() {
            public void run() {
                try {
                    byte[] apk = source.get(update.apkUrl, new Update.Progress() {
                        public void at(int percent) {
                            if (percent % 5 == 0) say("Downloading... " + percent + "%", true);
                        }
                    });
                    update.verify(apk);
                    say("Installing...", true);
                    hand(c, apk);
                    // Free again at once: if the question is swiped away, Update can be tapped again.
                    say("Say yes when the watch asks.", false);
                } catch (Exception e) {
                    Log.w("Rasoi", "Update failed", e);
                    say("Update did not finish: " + e.getMessage(), false);
                }
            }
        }).start();
    }

    private static void hand(Context c, byte[] apk) throws IOException {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (OutputStream out = session.openWrite("rasoi.apk", 0, apk.length)) {
                out.write(apk);
                session.fsync(out);
            }
            Intent result = new Intent(c, InstallReceiver.class);
            session.commit(PendingIntent.getBroadcast(c, id, result,
                    PendingIntent.FLAG_UPDATE_CURRENT | MUTABLE).getIntentSender());
        }
    }

    static void failed(String why) {
        say(why, false);
    }
}
