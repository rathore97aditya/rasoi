package app.rasoi;

import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import app.rasoi.core.Update;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Checks GitHub for a newer build, offers it in a popup, downloads it and hands it to Android's
 * installer. Android checks the signing key and asks you to confirm.
 *
 * A popup appears only for a version newer than the one installed.
 */
final class Updater {
    /** The updater of the open screen, so InstallReceiver can report back. */
    static Updater current;
    /** PendingIntent.FLAG_MUTABLE: the installer has to add its answer to the intent. */
    private static final int MUTABLE = 0x02000000;

    private final MainActivity activity;
    private final Handler handler = new Handler();

    /** "owner/name", set when GitHub builds the app. Empty in a local build. */
    final String repo;
    final int versionCode;
    final String versionName;

    private Update available;
    /** The version already offered since the app was opened, so "Later" is respected. */
    private int offered;
    private boolean checking;
    private boolean downloading;
    private boolean resumed;
    private AlertDialog dialog;

    Updater(MainActivity activity) {
        this.activity = activity;
        String r = "";
        int code = 0;
        String name = "";
        try {
            PackageManager pm = activity.getPackageManager();
            Bundle meta = pm.getApplicationInfo(activity.getPackageName(), PackageManager.GET_META_DATA).metaData;
            if (meta != null && meta.getString("updateRepo") != null) r = meta.getString("updateRepo");
            PackageInfo info = pm.getPackageInfo(activity.getPackageName(), 0);
            code = info.versionCode;
            name = info.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            name = "unknown";
        }
        repo = r;
        versionCode = code;
        versionName = name;
    }

    boolean enabled() {
        return !repo.isEmpty();
    }

    void reopened() {
        offered = 0;
    }

    void resume() {
        resumed = true;
        current = this;
        check(false);
    }

    void pause() {
        resumed = false;
    }

    void close() {
        if (dialog != null) dialog.dismiss();
        if (current == this) current = null;
    }

    /** Quiet unless there is news; asked = the person tapped the version line. */
    void check(final boolean asked) {
        if (!enabled() || checking || downloading) return;
        checking = true;
        if (asked) activity.toast("Checking...");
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
                        checking = false;
                        if (failed != null) {
                            if (asked) activity.toast("Could not check: " + failed);
                            return;
                        }
                        available = update.newerThan(versionCode) ? update : null;
                        if (asked) {
                            offered = 0;
                            if (available == null) activity.toast("You have the latest version");
                        }
                        offer();
                    }
                });
            }
        }).start();
    }

    /** Waits until the screen is free, so it never covers a half-filled form. */
    void offer() {
        final Update update = available;
        if (update == null || downloading || !resumed || offered == update.versionCode
                || !activity.hasWindowFocus() || activity.tour != null) {
            return;
        }
        offered = update.versionCode;
        String news = update.notes.isEmpty() ? "" : "\n\nWhat's new: " + update.notes;
        dialog = new AlertDialog.Builder(activity)
                .setTitle("Update available")
                .setMessage("Rasoi " + update.versionName + " (you have " + versionName + ")" + news)
                .setPositiveButton("Update", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { install(update); }
                })
                .setNegativeButton("Later", null)
                .show();
    }

    private void install(final Update update) {
        if (downloading) return;
        downloading = true;

        Ui ui = activity.ui;
        LinearLayout body = ui.column();
        body.setPadding(ui.dp(24), ui.dp(12), ui.dp(24), ui.dp(16));
        final TextView text = ui.text("Downloading...", 15, Ui.TEXT);
        final ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setIndeterminate(true);
        body.addView(text);
        body.addView(bar, Ui.match());
        dialog = new AlertDialog.Builder(activity)
                .setTitle("Updating Rasoi")
                .setView(body)
                .setCancelable(false)
                .show();

        new Thread(new Runnable() {
            public void run() {
                String error = null;
                try {
                    byte[] apk = Update.get(update.apkUrl, new Update.Progress() {
                        public void at(final int percent) {
                            handler.post(new Runnable() {
                                public void run() {
                                    bar.setIndeterminate(false);
                                    bar.setProgress(percent);
                                    text.setText("Downloading... " + percent + "%");
                                }
                            });
                        }
                    });
                    update.verify(apk);
                    hand(apk);
                } catch (Exception e) {
                    error = e.getMessage();
                }
                final String failed = error;
                handler.post(new Runnable() {
                    public void run() {
                        downloading = false;
                        if (dialog != null) dialog.dismiss();
                        if (failed != null) failed(failed);
                    }
                });
            }
        }).start();
    }

    void failed(String why) {
        final Update update = available;
        if (!resumed || update == null) {
            activity.toast("Could not update: " + why);
            return;
        }
        dialog = new AlertDialog.Builder(activity)
                .setTitle("Update did not finish")
                .setMessage(why)
                .setPositiveButton("Try again", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { install(update); }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void hand(byte[] apk) throws IOException {
        PackageInstaller installer = activity.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(activity.getPackageName());
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (OutputStream out = session.openWrite("rasoi.apk", 0, apk.length)) {
                out.write(apk);
                session.fsync(out);
            }
            Intent result = new Intent(activity.getApplicationContext(), InstallReceiver.class);
            session.commit(PendingIntent.getBroadcast(activity.getApplicationContext(), id, result,
                    PendingIntent.FLAG_UPDATE_CURRENT | MUTABLE).getIntentSender());
        }
    }
}
