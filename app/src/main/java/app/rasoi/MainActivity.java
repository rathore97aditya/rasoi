package app.rasoi;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import app.rasoi.core.Dates;
import app.rasoi.core.Seed;
import app.rasoi.core.Store;
import app.rasoi.core.SyncClient;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * The only Activity. It owns the data, the navigation and the sync; each tab is drawn
 * by its own class. Every change goes through changed(): save, redraw, sync soon.
 */
public class MainActivity extends Activity {
    private static final String[] TABS = {"Week", "Grocery", "Recipes", "Pantry", "Sync"};

    Store store;
    Ui ui;
    /** Monday of the week on screen. */
    String week;
    /** Half-typed text survives a redraw. */
    String groceryDraft = "";
    String pantryDraft = "";

    private int tab;
    private ScrollView scroll;
    private File file;
    SharedPreferences prefs;
    private final Handler handler = new Handler();
    Updater updater;
    ScanFlow scan;
    static final int PANTRY = 3;
    private boolean syncing;
    private boolean syncAgain;
    private boolean unsynced;
    private Runnable onSyncStatus;

    private static final long EVERY = 5 * 60 * 1000L;

    /** While the app is on screen: pick up the other phone's changes and new versions. */
    private final Runnable periodic = new Runnable() {
        public void run() {
            sync(false);
            updater.check(false);
            handler.postDelayed(this, EVERY);
        }
    };

    private final Runnable delayedSync = new Runnable() {
        public void run() { sync(false); }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("rasoi", Context.MODE_PRIVATE);
        keepCrashReports();
        ui = new Ui(this);
        week = Dates.weekStart(Dates.today());
        if (state != null) {
            tab = state.getInt("tab", 0);
            week = state.getString("week", week);
        }
        file = new File(getFilesDir(), "rasoi.json");
        loadData();
        updater = new Updater(this);
        scan = new ScanFlow(this);
        if (state != null) scan.cameraUri = state.getString("camera", "");
        build();
        showLastCrash();
        // Coming back from the recent apps list must not read the same pictures again.
        if (state == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) {
            scan.onShared(getIntent());
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
        out.putString("week", week);
        out.putString("camera", scan.cameraUri);
    }

    /** Pictures shared while Rasoi is already open. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        scan.onShared(intent);
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        scan.onResult(code, result, data);
    }

    @Override
    protected void onStart() {
        super.onStart();
        updater.reopened();
    }

    @Override
    protected void onResume() {
        super.onResume();
        sync(false);
        updater.resume();
        handler.postDelayed(periodic, EVERY);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(periodic);
        updater.pause();
        if (unsynced) {
            handler.removeCallbacks(delayedSync);
            sync(false);
        }
    }

    @Override
    protected void onDestroy() {
        updater.close();
        super.onDestroy();
    }

    /** A dialog was closed, so a waiting update may be offered now. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && updater != null) updater.offer();
    }

    /** Folding and unfolding lands here: redraw for the new width. */
    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        build();
    }

    @Override
    public void onBackPressed() {
        if (tab != 0) {
            open(0);
        } else {
            super.onBackPressed();
        }
    }

    boolean wide() {
        return getResources().getConfiguration().screenWidthDp >= 600;
    }

    // ---- data ----

    private void loadData() {
        store = new Store();
        if (file.exists()) {
            try {
                store.load(read(file));
                return;
            } catch (Exception e) {
                // Keep the unreadable file for recovery instead of writing over it.
                File kept = new File(getFilesDir(), "rasoi.broken-" + System.currentTimeMillis() + ".json");
                file.renameTo(kept);
                Log.e("Rasoi", "Could not read data", e);
                message("Saved data could not be read", "A copy was kept and the app started fresh. "
                        + "If sync is set up, your data will come back from the sheet.");
                store = new Store();
            }
        }
        try {
            Seed.apply(store);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        save();
    }

    private static String read(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            for (int n; (n = in.read(chunk)) > 0; ) buf.write(chunk, 0, n);
            return buf.toString("UTF-8");
        }
    }

    /** Write to a temp file and rename, so a crash cannot leave half a database. */
    private void save() {
        try {
            File tmp = new File(file.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(store.save().getBytes("UTF-8"));
                out.getFD().sync();
            }
            if (!tmp.renameTo(file)) throw new IOException("rename failed");
        } catch (Exception e) {
            Log.e("Rasoi", "Could not save", e);
            toast("Could not save: " + e.getMessage());
        }
    }

    void changed() {
        save();
        unsynced = true;
        redraw();
        handler.removeCallbacks(delayedSync);
        handler.postDelayed(delayedSync, 4000);
    }

    // ---- sync ----

    void onSyncStatus(Runnable listener) {
        onSyncStatus = listener;
    }

    private void status(String s) {
        prefs.edit().putString("status", s).apply();
        if (onSyncStatus != null) onSyncStatus.run();
    }

    void sync(final boolean askedFor) {
        final String url = prefs.getString("url", "");
        final String key = prefs.getString("key", "");
        if (url.isEmpty() || key.isEmpty()) return;
        if (syncing) {
            syncAgain = true;
            return;
        }
        final String body;
        try {
            body = SyncClient.request(store, key, Dates.weekStart(Dates.today()));
        } catch (Exception e) {
            status("Could not sync: " + e.getMessage());
            return;
        }
        syncing = true;
        unsynced = false;
        status("Syncing...");
        new Thread(new Runnable() {
            public void run() {
                String response = null;
                Exception error = null;
                try {
                    response = SyncClient.post(url, body);
                } catch (Exception e) {
                    error = e;
                }
                final String r = response;
                final Exception failed = error;
                handler.post(new Runnable() {
                    public void run() { syncDone(r, failed, askedFor); }
                });
            }
        }).start();
    }

    private void syncDone(String response, Exception error, boolean askedFor) {
        syncing = false;
        int incoming = 0;
        if (error == null) {
            try {
                incoming = SyncClient.apply(store, response);
            } catch (Exception e) {
                error = e;
            }
        }
        if (error != null) {
            unsynced = true;
            syncAgain = false;
            status("Could not sync: " + error.getMessage());
            if (askedFor) toast("Could not sync");
            return;
        }
        status("Synced at " + new java.text.SimpleDateFormat("d MMM, h:mm a", java.util.Locale.ENGLISH)
                .format(new java.util.Date()));
        if (incoming > 0) {
            save();
            if (!isDestroyed()) redraw();
        }
        // News from the other phone changes the grocery list, so send the list once more.
        if (syncAgain || incoming > 0) {
            syncAgain = false;
            handler.removeCallbacks(delayedSync);
            handler.postDelayed(delayedSync, 1500);
        }
    }

    // ---- screen ----

    private void build() {
        LinearLayout root = ui.column();
        root.setBackgroundColor(Ui.BACKGROUND);
        root.setFitsSystemWindows(true);

        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout nav = ui.row();
        nav.setBackgroundColor(Ui.CARD);
        nav.setPadding(ui.dp(2), ui.dp(4), ui.dp(2), ui.dp(4));
        for (int i = 0; i < TABS.length; i++) {
            final int index = i;
            TextView item = ui.text(TABS[i], 13, i == tab ? Ui.PRIMARY : Ui.MUTED);
            item.setGravity(Gravity.CENTER);
            item.setSingleLine();
            item.setMinHeight(ui.dp(48));
            if (i == tab) {
                item.setTypeface(Typeface.DEFAULT_BOLD);
                item.setBackground(ui.fill(Ui.TINT, 24));
            }
            item.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { open(index); }
            });
            nav.addView(item, Ui.weight());
        }
        root.addView(nav, Ui.match());
        setContentView(root);
        fill();
    }

    void open(int index) {
        hideKeyboard();
        tab = index;
        build();
    }

    void redraw() {
        final int y = scroll.getScrollY();
        final ScrollView current = scroll;
        fill();
        current.post(new Runnable() {
            public void run() { current.scrollTo(0, y); }
        });
    }

    private void fill() {
        onSyncStatus = null;
        LinearLayout page = ui.column();
        int side = ui.dp(wide() ? 24 : 12);
        page.setPadding(side, ui.dp(8), side, ui.dp(24));
        // Focus sits on the page, so the keyboard does not pop up by itself.
        page.setFocusableInTouchMode(true);
        switch (tab) {
            case 0: new WeekScreen(this).draw(page); break;
            case 1: new GroceryScreen(this).draw(page); break;
            case 2: new RecipeScreen(this).draw(page); break;
            case 3: new PantryScreen(this).draw(page); break;
            default: new SyncScreen(this).draw(page); break;
        }
        scroll.removeAllViews();
        scroll.addView(page);
    }

    /** The arrows and date range at the top of the Week and Grocery tabs. */
    void weekSwitcher(LinearLayout page) {
        LinearLayout row = ui.row();
        row.addView(ui.button("<", false, new View.OnClickListener() {
            public void onClick(View v) { week = Dates.plusDays(week, -7); build(); }
        }));
        boolean current = week.equals(Dates.weekStart(Dates.today()));
        TextView label = ui.text(Dates.label(week, "d MMM") + " to " + Dates.label(Dates.plusDays(week, 6), "d MMM")
                + (current ? "\nThis week" : "\nTap for this week"), 14, Ui.TEXT);
        label.setGravity(Gravity.CENTER);
        label.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { week = Dates.weekStart(Dates.today()); build(); }
        });
        row.addView(label, Ui.weight());
        row.addView(ui.button(">", false, new View.OnClickListener() {
            public void onClick(View v) { week = Dates.plusDays(week, 7); build(); }
        }));
        page.addView(row, Ui.match());
    }

    // ---- small helpers ----

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    void message(String title, String body) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton("OK", null).show();
    }

    void confirm(String title, String action, final Runnable yes) {
        new AlertDialog.Builder(this).setTitle(title)
                .setPositiveButton(action, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { yes.run(); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    void share(String subject, String text) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, subject);
        send.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(send, subject));
    }

    void hideKeyboard() {
        View v = getCurrentFocus();
        if (v == null) return;
        InputMethodManager m = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        m.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    // ---- if the app ever crashes, keep the reason so it can be shared ----

    private void keepCrashReports() {
        final Thread.UncaughtExceptionHandler system = Thread.getDefaultUncaughtExceptionHandler();
        final SharedPreferences p = prefs;
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                StringWriter s = new StringWriter();
                e.printStackTrace(new PrintWriter(s));
                p.edit().putString("crash", s.toString()).commit();
                if (system != null) system.uncaughtException(t, e);
            }
        });
    }

    private void showLastCrash() {
        final String crash = prefs.getString("crash", null);
        if (crash == null) return;
        prefs.edit().remove("crash").apply();
        new AlertDialog.Builder(this).setTitle("The app closed last time")
                .setMessage("Share the details with Claude to get it fixed.")
                .setPositiveButton("Share details", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { share("Rasoi crash", crash); }
                })
                .setNegativeButton("Ignore", null).show();
    }
}
