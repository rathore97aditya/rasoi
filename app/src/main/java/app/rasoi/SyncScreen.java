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
        page.addView(ui.heading("Sync through your Google Sheet"));
        page.addView(ui.text("Both phones use the same link and key. Follow SETUP.md once to create them. "
                + "On the second phone, paste the setup code into the link box.", 13, Ui.MUTED));

        final EditText url = ui.input("Web app link (ends in /exec)", app.prefs.getString("url", ""));
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        page.addView(url, Ui.match());
        final EditText key = ui.input("Secret key", app.prefs.getString("key", ""));
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        page.addView(key, Ui.match());

        final TextView status = ui.text(app.prefs.getString("status", "Not set up yet"), 14, Ui.TEXT);
        status.setPadding(0, ui.dp(10), 0, ui.dp(10));

        page.addView(ui.button("Save and sync now", true, new View.OnClickListener() {
            public void onClick(View v) {
                String link = url.getText().toString().trim();
                String secret = key.getText().toString().trim();
                if (link.startsWith(CODE) && link.indexOf('#') > 0) {
                    secret = link.substring(link.indexOf('#') + 1);
                    link = link.substring(CODE.length(), link.indexOf('#'));
                    url.setText(link);
                    key.setText(secret);
                }
                if (!link.isEmpty() && !link.startsWith("https://")) {
                    url.setError("The link starts with https://");
                    return;
                }
                app.prefs.edit().putString("url", link).putString("key", secret).apply();
                app.hideKeyboard();
                if (link.isEmpty() || secret.isEmpty()) status.setText("Sync is off");
                else app.sync(true);
            }
        }), Ui.match());
        page.addView(status);

        page.addView(ui.button("Send setup code to the other phone", false, new View.OnClickListener() {
            public void onClick(View v) {
                String link = app.prefs.getString("url", "");
                String secret = app.prefs.getString("key", "");
                if (link.isEmpty() || secret.isEmpty()) app.toast("Save the link and key first");
                else app.share("Rasoi setup code", CODE + link + "#" + secret);
            }
        }), Ui.match());

        page.addView(ui.heading("Bill reading"));
        boolean hasKey = !ScanFlow.geminiKey(app).isEmpty();
        page.addView(ui.text("Reading on this phone needs no setup. Gemini needs a free key on each phone "
                + "that uses it. " + (hasKey ? "A key is saved on this phone." : "No key on this phone."),
                13, Ui.MUTED));
        page.addView(ui.button(hasKey ? "Change or remove Gemini key" : "Add Gemini key", false,
                new View.OnClickListener() {
                    public void onClick(View v) { ScanFlow.keyDialog(app, null); }
                }), Ui.match());

        page.addView(ui.heading("Food photos"));
        final boolean web = app.images.fromWeb();
        page.addView(ui.text("Pictures come from Wikipedia (free-licence photos only) and are kept on this "
                + "phone. To fetch one, the dish or grocery name is sent to Wikipedia. Your own photos stay on "
                + "this phone and are not synced.", 13, Ui.MUTED));
        page.addView(ui.button(web ? "Stop fetching photos" : "Fetch photos again", false, new View.OnClickListener() {
            public void onClick(View v) {
                app.images.setFromWeb(!web);
                app.redraw();
            }
        }), Ui.match());
        LinearLayout.LayoutParams cp = Ui.match();
        cp.setMargins(0, ui.dp(8), 0, 0);
        page.addView(ui.button("Photo credits", false, new View.OnClickListener() {
            public void onClick(View v) {
                StringBuilder all = new StringBuilder();
                for (String line : app.images.credits()) all.append(line).append("\n\n");
                app.message("Photo credits", all.length() == 0 ? "No photos from the web yet."
                        : "From Wikimedia Commons.\n\n" + all.toString().trim());
            }
        }), cp);

        TextView version = ui.text("Version " + app.updater.versionName + (app.updater.enabled()
                ? "  ·  Updates are offered automatically. Tap to check now." : "  ·  Hand build, no updates."),
                13, Ui.MUTED);
        version.setPadding(0, ui.dp(24), 0, ui.dp(12));
        version.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { app.updater.check(true); }
        });
        page.addView(version, Ui.match());

        app.onSyncStatus(new Runnable() {
            public void run() { status.setText(app.prefs.getString("status", "")); }
        });
    }
}
