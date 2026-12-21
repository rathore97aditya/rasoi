package app.rasoi;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import app.rasoi.core.Update;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Checks GitHub for a newer build and hands it to Android's installer. Android checks that the
 * new APK is signed with the same key, and asks you to confirm.
 */
final class Updater {
    private static final long CHECK_EVERY = 60 * 60 * 1000L;
    /** PendingIntent.FLAG_MUTABLE: the installer has to add its answer to the intent. */
    private static final int MUTABLE = 0x02000000;

    private final Context context;
    private final SharedPreferences prefs;
    private final Handler handler = new Handler();
    private final Runnable changed;

    /** "owner/name", set when GitHub builds the app. Empty in a local build. */
    final String repo;
    final int versionCode;
    final String versionName;

    /** Non-null when a newer version is published. */
    Update available;
    String status = "";
    private boolean busy;

    Updater(Context context, SharedPreferences prefs, Runnable changed) {
        this.context = context.getApplicationContext();
        this.prefs = prefs;
        this.changed = changed;
        String r = "";
        int code = 0;
        String name = "";
        try {
            PackageManager pm = context.getPackageManager();
            Bundle meta = pm.getApplicationInfo(context.getPackageName(), PackageManager.GET_META_DATA).metaData;
            if (meta != null && meta.getString("updateRepo") != null) r = meta.getString("updateRepo");
            PackageInfo info = pm.getPackageInfo(context.getPackageName(), 0);
            code = info.versionCode;
            name = info.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            status = "Could not read the app version";
        }
        repo = r;
        versionCode = code;
        versionName = name;
    }

    boolean enabled() {
        return !repo.isEmpty();
    }

    /** Quiet unless there is news; asked = the person tapped "Check for updates". */
    void check(final boolean asked) {
        if (!enabled() || busy) return;
        long now = System.currentTimeMillis();
        if (!asked && available == null && now - prefs.getLong("updateChecked", 0) < CHECK_EVERY) return;
        busy = true;
        if (asked) show("Checking...");
        new Thread(new Runnable() {
            public void run() {
                Update found = null;
                String error = null;
                try {
                    found = Update.parse(repo, new String(Update.get(Update.manifestUrl(repo)), "UTF-8"));
                } catch (Exception e) {
                    error = e.getMessage();
                }
                final Update update = found;
                final String failed = error;
                handler.post(new Runnable() {
                    public void run() {
                        busy = false;
                        if (failed != null) {
                            if (asked) show("Could not check: " + failed);
                            return;
                        }
                        prefs.edit().putLong("updateChecked", System.currentTimeMillis()).apply();
                        available = update.newerThan(versionCode) ? update : null;
                        show(available != null ? "" : asked ? "You have the latest version" : status);
                    }
                });
            }
        }).start();
    }

    void install() {
        final Update update = available;
        if (update == null || busy) return;
        busy = true;
        show("Downloading " + update.versionName + "...");
        new Thread(new Runnable() {
            public void run() {
                String result = "Waiting for you to confirm the install";
                try {
                    byte[] apk = Update.get(update.apkUrl);
                    update.verify(apk);
                    hand(apk);
                } catch (Exception e) {
                    result = "Could not update: " + e.getMessage();
                }
                final String text = result;
                handler.post(new Runnable() {
                    public void run() {
                        busy = false;
                        show(text);
                    }
                });
            }
        }).start();
    }

    private void hand(byte[] apk) throws IOException {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (OutputStream out = session.openWrite("rasoi.apk", 0, apk.length)) {
                out.write(apk);
                session.fsync(out);
            }
            Intent result = new Intent(context, InstallReceiver.class);
            session.commit(PendingIntent.getBroadcast(context, id, result,
                    PendingIntent.FLAG_UPDATE_CURRENT | MUTABLE).getIntentSender());
        }
    }

    void show(String s) {
        status = s;
        changed.run();
    }
}
