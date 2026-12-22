package app.rasoi;

import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Where the two phones are pointed at the same Google Sheet. */
final class SyncScreen {
    private static final String CODE = "rasoi:";

    private final MainActivity app;
    private final Ui ui;

    SyncScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    void draw(LinearLayout page) {
        final boolean setUp = !app.prefs.getString("url", "").isEmpty()
                && !app.prefs.getString("key", "").isEmpty();
        final TextView status = ui.text(app.prefs.getString("status", "Not set up yet"), 13, Ui.MUTED);
        page.addView(ui.header("Sync", status), Ui.match());
        app.onSyncStatus(new Runnable() {
            public void run() { status.setText(app.prefs.getString("status", "")); }
        });

        if (setUp && !app.editSync) {
            LinearLayout.LayoutParams p = Ui.match();
            p.setMargins(0, ui.dp(8), 0, ui.dp(8));
            page.addView(ui.button("Sync now", true, new View.OnClickListener() {
                public void onClick(View v) { app.sync(true); }
            }), p);
            page.addView(ui.option("Set up the other phone", "Send it the setup code",
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            app.share("Rasoi setup code", CODE + app.prefs.getString("url", "") + "#"
                                    + app.prefs.getString("key", ""));
                        }
                    }));
            page.addView(ui.option("Sheet link and key", "Saved on this phone", new View.OnClickListener() {
                public void onClick(View v) {
                    app.editSync = true;
                    app.redraw();
                }
            }));
        } else {
            setup(page);
        }

        boolean hasKey = !ScanFlow.geminiKey(app).isEmpty();
        page.addView(ui.option("Bill reading", hasKey ? "A Gemini key is saved on this phone"
                : "On this phone. Add a free Gemini key to use Gemini too", new View.OnClickListener() {
            public void onClick(View v) { ScanFlow.keyDialog(app, null); }
        }));
        final boolean web = app.images.fromWeb();
        page.addView(ui.option("Food photos", web ? "Fetched from Wikipedia. Tap to stop"
                : "Not fetched. Tap to fetch again", new View.OnClickListener() {
            public void onClick(View v) {
                app.images.setFromWeb(!web);
                app.redraw();
            }
        }));
        page.addView(ui.option("Photo credits", "", new View.OnClickListener() {
            public void onClick(View v) {
                StringBuilder all = new StringBuilder();
                for (String line : app.images.credits()) all.append(line).append("\n\n");
                app.message("Photo credits", "To fetch a photo, the dish or grocery name is sent to Wikipedia. "
                        + "Your own photos stay on this phone.\n\n" + (all.length() == 0
                        ? "No photos from the web yet." : "From Wikimedia Commons.\n\n" + all.toString().trim()));
            }
        }));
        page.addView(ui.option("Version " + app.updater.versionName, app.updater.enabled()
                ? "Updates are offered automatically. Tap to check now" : "Hand build, no updates",
                new View.OnClickListener() {
                    public void onClick(View v) { app.updater.check(true); }
                }));
    }

    /** The link and key boxes, shown until they are saved and when asked for again. */
    private void setup(LinearLayout page) {
        page.addView(ui.text("Both phones use the same link and key. On the second phone, paste the setup "
                + "code into the link box.", 13, Ui.MUTED));
        final EditText url = ui.input("Web app link (ends in /exec)", app.prefs.getString("url", ""));
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        page.addView(url, Ui.match());
        final EditText key = ui.input("Secret key", app.prefs.getString("key", ""));
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        page.addView(key, Ui.match());

        LinearLayout.LayoutParams p = Ui.match();
        p.setMargins(0, ui.dp(8), 0, ui.dp(8));
        page.addView(ui.button("Save and sync", true, new View.OnClickListener() {
            public void onClick(View v) {
                String link = url.getText().toString().trim();
                String secret = key.getText().toString().trim();
                if (link.startsWith(CODE) && link.indexOf('#') > 0) {
                    secret = link.substring(link.indexOf('#') + 1);
                    link = link.substring(CODE.length(), link.indexOf('#'));
                }
                if (!link.isEmpty() && !link.startsWith("https://")) {
                    url.setError("The link starts with https://");
                    return;
                }
                app.prefs.edit().putString("url", link).putString("key", secret).apply();
                app.hideKeyboard();
                app.editSync = false;
                app.redraw();
                if (link.isEmpty() || secret.isEmpty()) app.toast("Sync is off");
                else app.sync(true);
            }
        }), p);
    }
}
