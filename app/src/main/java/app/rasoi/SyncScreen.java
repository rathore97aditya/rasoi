package app.rasoi;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.rasoi.core.Changelog;
import app.rasoi.core.Dates;
import app.rasoi.core.Household;
import java.util.List;

/** Where the two phones are pointed at the same Google Sheet. */
final class SyncScreen {
    private static final String CODE = "rasoi:";
    private static final String SHARED = "shared";

    private final MainActivity app;
    private final Ui ui;

    SyncScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    void draw(LinearLayout page) {
        // The tour shows the screen as it looks once set up, without your link, key or status.
        final boolean demo = app.tour != null;
        final boolean setUp = demo || !app.prefs.getString("url", "").isEmpty()
                && !app.prefs.getString("key", "").isEmpty();
        final TextView status = ui.text(demo ? "Synced a minute ago"
                : app.prefs.getString("status", "Not set up yet"), 13, Ui.MUTED);
        page.addView(ui.header("Sync", status), Ui.match());
        if (!demo) app.onSyncStatus(new Runnable() {
            public void run() { status.setText(app.prefs.getString("status", "")); }
        });

        if (setUp && !app.editSync) {
            LinearLayout.LayoutParams p = Ui.match();
            p.setMargins(0, ui.dp(8), 0, ui.dp(8));
            View now = ui.button("Sync now", true, new View.OnClickListener() {
                public void onClick(View v) { app.sync(true); }
            });
            now.setTag("t-sync");
            page.addView(now, p);
            page.addView(ui.option("Set up another device", "Send it the setup code",
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            app.share("Rasoi setup code", CODE + app.prefs.getString("url", "") + "#"
                                    + app.prefs.getString("key", ""));
                        }
                    }));
            page.addView(ui.option("Sheet link and key", "Saved on this device", new View.OnClickListener() {
                public void onClick(View v) {
                    app.editSync = true;
                    app.redraw();
                }
            }));
        } else {
            setup(page);
        }

        household(page);
        if (TargetsScreen.shown(app)) {
            page.addView(ui.option("Your targets and Samsung Health", "Calories and protein, on this phone only",
                    new View.OnClickListener() {
                        public void onClick(View v) { new TargetsScreen(app).open(); }
                    }));
        }
        page.addView(ui.option("What's new", "What changed in each version", new View.OnClickListener() {
            public void onClick(View v) { whatsNew(); }
        }));
        page.addView(ui.option("Soak reminders", demo ? "At 9:00 pm the evening before" : Reminders.status(app),
                new View.OnClickListener() {
                    public void onClick(View v) { Reminders.settings(app); }
                }));
        page.addView(ui.option("Home screen widget", "Next meal and what to soak", new View.OnClickListener() {
            public void onClick(View v) {
                if (!Newer.pinWidget(app)) {
                    app.message("Add the widget", "Touch and hold an empty spot on the Home screen, tap Widgets, "
                            + "then pick Rasoi.");
                }
            }
        }));
        page.addView(ui.option("Zepto", !demo && ZeptoScreen.connected(app)
                ? "Connected on this device. See past orders" : "Bring past orders into At home",
                new View.OnClickListener() {
                    public void onClick(View v) { new ZeptoScreen(app).open(); }
                }));
        boolean hasKey = !ScanFlow.geminiKey(app).isEmpty();
        View bill = ui.option("Bill reading", hasKey ? "A Gemini key is saved on this device"
                : "On this device. Add a free Gemini key to use Gemini too", new View.OnClickListener() {
            public void onClick(View v) { ScanFlow.keyDialog(app, null); }
        });
        bill.setTag("t-bill");
        page.addView(bill);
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
        View version = ui.option("Version " + app.updater.versionName, app.updater.enabled()
                ? "Updates are offered automatically. Tap to check now" : "Hand build, no updates",
                new View.OnClickListener() {
                    public void onClick(View v) { app.updater.check(true); }
                });
        version.setTag("t-version");
        page.addView(version);
        page.addView(ui.option("Take the tour", "How everything works, on sample data", new View.OnClickListener() {
            public void onClick(View v) { Tour.menu(app); }
        }));
    }

    /** The two people who eat, and which of them holds this phone. */
    private void household(LinearLayout page) {
        final List<Household.Person> people = Household.people(app.store);
        String detail = "Add two names to set portions";
        if (!people.isEmpty()) {
            String me = app.me();
            detail = people.get(0).name + " and " + people.get(1).name;
            boolean known = SHARED.equals(me);
            if (known) detail += ". This device is shared";
            for (Household.Person p : people) {
                if (!p.id.equals(me)) continue;
                detail += ". This device is " + p.name + "'s";
                known = true;
            }
            if (!known) detail += ". Tap to say whose device this is";
        }
        View row = ui.option("Who eats", detail, new View.OnClickListener() {
            public void onClick(View v) {
                if (people.isEmpty()) names(people);
                else owner(people);
            }
        });
        row.setTag("t-names");
        page.addView(row);
    }

    /** Every release and what it changed, newest first. */
    private void whatsNew() {
        String text;
        try {
            java.io.InputStream in = app.getResources().openRawResource(R.raw.changelog);
            java.util.Scanner all = new java.util.Scanner(in, "UTF-8").useDelimiter("\\A");
            text = all.hasNext() ? all.next() : "";
            all.close();
        } catch (android.content.res.Resources.NotFoundException e) {
            text = "";
        }
        LinearLayout body = ui.column();
        body.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), ui.dp(12));
        for (Changelog.Release r : Changelog.read(text)) {
            TextView head = ui.medium("Version " + r.version
                    + (r.day.isEmpty() ? "" : "  ·  " + Dates.label(r.day, "d MMM yyyy")),
                    14, Ui.PRIMARY);
            head.setPadding(0, ui.dp(14), 0, ui.dp(2));
            body.addView(head);
            for (String change : r.changes) {
                TextView line = ui.text("•  " + change, 14, Ui.TEXT);
                line.setPadding(0, ui.dp(3), 0, 0);
                body.addView(line);
            }
        }
        if (body.getChildCount() == 0) body.addView(ui.text("No list in this copy of Rasoi.", 14, Ui.MUTED));
        android.widget.ScrollView scroll = new android.widget.ScrollView(app);
        scroll.addView(body);
        new AlertDialog.Builder(app).setTitle("What's new").setView(scroll).setPositiveButton("Close", null).show();
    }

    private void owner(final List<Household.Person> people) {
        String[] choices = {"This device is " + people.get(0).name + "'s",
                "This device is " + people.get(1).name + "'s", "Shared by both, like a tablet",
                "Change the names"};
        new AlertDialog.Builder(app).setTitle("Who eats").setItems(choices, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                if (which == 3) {
                    names(people);
                    return;
                }
                // Shared: nobody is "You" here, both are shown by name.
                app.prefs.edit().putString("me", which == 2 ? SHARED : people.get(which).id).apply();
                app.redraw();
            }
        }).show();
    }

    /** The first box is the person holding this phone when the names are first typed. */
    private void names(final List<Household.Person> people) {
        final boolean fresh = people.isEmpty();
        LinearLayout form = ui.column();
        form.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), 0);
        final EditText first = ui.input(fresh ? "Your name" : "First name", fresh ? "" : people.get(0).name);
        final EditText second = ui.input(fresh ? "Who else eats" : "Second name", fresh ? "" : people.get(1).name);
        for (EditText e : new EditText[] {first, second}) {
            e.setSingleLine();
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            form.addView(e, Ui.match());
        }
        new AlertDialog.Builder(app).setTitle("Who eats").setView(form)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String a = first.getText().toString().trim(), b = second.getText().toString().trim();
                        if (a.isEmpty() || b.isEmpty()) {
                            app.toast("Both names are needed");
                            return;
                        }
                        try {
                            Household.setNames(app.store, a, b);
                        } catch (org.json.JSONException e) {
                            throw new IllegalStateException(e);
                        }
                        if (fresh) app.prefs.edit().putString("me", Household.people(app.store).get(0).id).apply();
                        app.changed();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** The link and key boxes, shown until they are saved and when asked for again. */
    private void setup(LinearLayout page) {
        page.addView(ui.text("Every device uses the same link and key. On another one, paste the setup "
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
