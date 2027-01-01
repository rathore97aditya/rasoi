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
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import app.rasoi.core.Dates;
import app.rasoi.core.Demo;
import app.rasoi.core.Household;
import app.rasoi.core.NextMeal;
import app.rasoi.core.MoreRecipes;
import app.rasoi.core.Seed;
import app.rasoi.core.Store;
import app.rasoi.core.SyncClient;
import app.rasoi.core.Videos;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The only Activity. It owns the data, the navigation and the sync; each tab is drawn
 * by its own class. Every change goes through changed(): save, redraw, sync soon.
 */
public class MainActivity extends Activity {
    private static final String[] TABS = {"Week", "Grocery", "Recipes", "Sync"};
    private static final int[] ICONS = {R.drawable.ic_week, R.drawable.ic_grocery, R.drawable.ic_recipes,
            R.drawable.ic_sync};
    private static final int PHOTO = 21, COVER = 22;

    Store store;
    Ui ui;
    /** Monday of the week on screen. */
    String week;
    /** The day whose meals are shown large on the Week tab; empty means today. */
    String day = "";
    /** Light or dark, as the screen was last drawn. */
    private int night;
    /** Which half of the Grocery tab is open. */
    boolean atHome;
    /** Whether the ticked-off list under At home is unfolded. */
    boolean showTicked;
    /** The day of the next meal when the app was opened; that day shows its other meals folded. */
    String focusDate = "";
    /** The meals of that day which are unfolded, as "date|B". */
    final Set<String> openMeals = new HashSet<String>();
    private String focusMeal = "";
    /** What the Recipes tab is filtered to: typed words, and "B", "L", "D" or "" for all. */
    String recipeSearch = "";
    String recipeMeal = "";
    /** Which of Healthier (1), Easy (2) and Tasty (4) the recipe list is narrowed to. */
    int recipeTags;
    /** The sync link and key are tucked away once saved, until asked for. */
    boolean editSync;

    private int tab;
    ScrollView scroll;
    /** Where the screen scrolls, above the tabs; the Undo bar sits at its foot. */
    private FrameLayout middle;
    /** Above the page and not scrolling with it: the Recipes tab's search. */
    LinearLayout pinned;
    private View undoBar;
    private File file;
    SharedPreferences prefs;
    private final Handler handler = new Handler();
    Updater updater;
    ScanFlow scan;
    Images images;
    /** The guided tour while it runs; {@link #store} then holds its sample data. */
    Tour tour;
    /** The bottom sheet opened last, so that the tour can point into it and close it. */
    Sheet sheet;
    /** The dish or grocery a photo is being chosen for. */
    private String photoFor = "";
    /** The recipe a reel cover is being chosen for. */
    private String coverFor = "";
    static final int GROCERY = 1;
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
        night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        images = new Images(this, ui);
        week = Dates.weekStart(Dates.today());
        if (state != null) {
            tab = state.getInt("tab", 0);
            week = state.getString("week", week);
            day = state.getString("day", "");
            atHome = state.getBoolean("atHome");
            photoFor = state.getString("photoFor", "");
            coverFor = state.getString("coverFor", "");
        }
        file = new File(getFilesDir(), "rasoi.json");
        loadData();
        open = this;
        refocus();
        // Late on a Sunday the next meal is in the week after.
        if (state == null) week = Dates.weekStart(focusDate);
        updater = new Updater(this);
        scan = new ScanFlow(this);
        if (state != null) scan.cameraUri = state.getString("camera", "");
        build();
        showLastCrash();
        if (state == null && !Intent.ACTION_SEND.equals(getIntent().getAction())
                && !Intent.ACTION_SEND_MULTIPLE.equals(getIntent().getAction())) welcome();
        // Coming back from the recent apps list must not read the same pictures again.
        if (state == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) {
            shared(getIntent());
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        // Recreated in the middle of the tour, the app comes back where you were before it.
        out.putInt("tab", tour == null ? tab : tour.tab);
        out.putString("week", tour == null ? week : tour.week);
        out.putString("day", tour == null ? day : tour.day);
        out.putBoolean("atHome", tour == null ? atHome : tour.atHome);
        out.putString("camera", scan.cameraUri);
        out.putString("photoFor", photoFor);
        out.putString("coverFor", coverFor);
    }

    /** Pictures shared while Rasoi is already open. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (tour != null) tour.end();
        shared(intent);
    }

    /** Text shared to Rasoi is a video or pin link; pictures and PDFs are bills. */
    private void shared(Intent intent) {
        if (Intent.ACTION_SEND.equals(intent.getAction()) && "text/plain".equals(intent.getType())) {
            CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            String link = Videos.link(text == null ? null : text.toString());
            if (link.isEmpty()) link = Videos.reel(text == null ? null : text.toString());
            if (link.isEmpty()) link = Videos.pin(text == null ? null : text.toString());
            if (link.isEmpty()) toast("Rasoi can only take a YouTube, Instagram or Pinterest link");
            else new RecipeScreen(this).attach(link);
            return;
        }
        scan.onShared(intent);
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == PHOTO) {
            if (result == RESULT_OK && data != null && data.getData() != null) keepPhoto(data.getData(), photoFor);
            return;
        }
        if (code == COVER) {
            if (result == RESULT_OK && data != null && data.getData() != null) saveCover(data.getData(), coverFor);
            return;
        }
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
        if (tour == null) reopen();
        sync(false);
        updater.resume();
        WatchLink.catchUp(this);
        WatchLink.push(this);
        // Also picks up what was switched on in Health Connect while away.
        TargetsScreen.refresh(this, false);
        Reminders.schedule(this);
        handler.postDelayed(periodic, EVERY);
    }

    /** Looks up the next meal and folds the rest of its day away. True if it moved on. */
    private boolean refocus() {
        NextMeal next = NextMeal.of(store, Dates.today(), Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
        if (next.date.equals(focusDate) && next.meal.equals(focusMeal)) return false;
        focusDate = next.date;
        focusMeal = next.meal;
        openMeals.clear();
        openMeals.add(focusDate + "|" + focusMeal);
        return true;
    }

    /** Coming back later, or after ticking a meal off, the app shows the meal that is next now. */
    private void reopen() {
        String before = focusDate;
        if (!refocus()) return;
        // Someone looking at another week stays there.
        if (!week.equals(Dates.weekStart(before))) return;
        week = Dates.weekStart(focusDate);
        day = "";
        if (tab == 0) redraw();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(periodic);
        updater.pause();
        Widget.refresh(this);
        if (unsynced) {
            handler.removeCallbacks(delayedSync);
            sync(false);
        }
    }

    @Override
    protected void onDestroy() {
        if (tour != null) tour.dismiss();
        if (open == this) open = null;
        updater.close();
        super.onDestroy();
    }

    /** A dialog was closed, so a waiting update may be offered now. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && updater != null && tour == null) updater.offer();
    }

    /** Folding and unfolding lands here: redraw for the new width. */
    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        // The colours come with the theme, so a switch between light and dark starts the screen again.
        if ((config.uiMode & Configuration.UI_MODE_NIGHT_MASK) != night) {
            recreate();
            return;
        }
        build();
        if (tour != null) tour.again();
    }

    @Override
    public void onBackPressed() {
        if (tab != 0) {
            open(0);
        } else {
            super.onBackPressed();
        }
    }

    /** Your own picture for a dish or grocery, in place of the one from the web. */
    void changePhoto(final String name) {
        if (!images.hasOwn(name)) {
            pickPhoto(name);
            return;
        }
        new AlertDialog.Builder(this).setTitle("Photo of " + name)
                .setItems(new String[] {"Choose another from the phone", "Stop using my photo"},
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int which) {
                                if (which == 0) {
                                    pickPhoto(name);
                                } else {
                                    images.forgetOwn(name);
                                    redraw();
                                }
                            }
                        }).show();
    }

    private void pickPhoto(String name) {
        photoFor = name;
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(i, PHOTO);
        } catch (android.content.ActivityNotFoundException e) {
            toast("No app can pick pictures");
        }
    }

    private void keepPhoto(final android.net.Uri picture, final String name) {
        // Only a picture another app handed over properly, never a path into our own files.
        if (name.isEmpty() || !"content".equals(picture.getScheme())) return;
        new Thread(new Runnable() {
            public void run() {
                String problem = null;
                try {
                    images.keepOwn(picture, name);
                } catch (Exception e) {
                    problem = e.getMessage();
                }
                final String failed = problem;
                handler.post(new Runnable() {
                    public void run() {
                        if (isDestroyed()) return;
                        if (failed != null) {
                            toast("Could not use it: " + failed);
                            return;
                        }
                        images.changed(name);
                        redraw();
                        toast("Photo saved on this phone");
                    }
                });
            }
        }).start();
    }

    /** Your screenshot of the reel, shown before Instagram opens. */
    void pickCover(String recipeId) {
        coverFor = recipeId;
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(i, COVER);
        } catch (android.content.ActivityNotFoundException e) {
            toast("No app can pick pictures");
        }
    }

    void saveCover(final android.net.Uri picture, final String recipeId) {
        if (!"content".equals(picture.getScheme())) return;
        new Thread(new Runnable() {
            public void run() {
                String small = null, problem = null;
                try {
                    small = images.cover(picture, Store.COVER_LIMIT);
                } catch (Exception e) {
                    problem = e.getMessage();
                }
                final String jpg = small, failed = problem;
                handler.post(new Runnable() {
                    public void run() {
                        if (isDestroyed()) return;
                        // Read again: a sync may have changed the recipe in the meantime.
                        app.rasoi.core.Recipe r = store.recipe(recipeId);
                        if (failed != null || r == null || r.reel.isEmpty()) {
                            toast("Could not use it" + (failed == null ? "" : ": " + failed));
                            return;
                        }
                        try {
                            store.saveCover(recipeId, r.reel, jpg);
                        } catch (org.json.JSONException e) {
                            throw new IllegalStateException(e);
                        }
                        changed();
                        new RecipeScreen(MainActivity.this).previewReel(r);
                    }
                });
            }
        }).start();
    }

    /** How many cards of about {@code cardDp} fit across: two on the Fold's cover screen, more when open. */
    int columns(int cardDp) {
        return Math.max(2, Math.min(8, getResources().getConfiguration().screenWidthDp / cardDp));
    }

    /** The widest a panel over the screen gets, so that a tablet does not stretch it edge to edge. */
    static final int PANEL_DP = 640;

    /** How many cards fit across a bottom sheet, which is narrower than a tablet. */
    int sheetColumns(int cardDp) {
        int width = Math.min(PANEL_DP, getResources().getConfiguration().screenWidthDp);
        return Math.max(2, width / cardDp);
    }

    /** A tablet on its side: the tabs move to the left edge, where the thumbs are. */
    boolean rail() {
        return getResources().getConfiguration().screenWidthDp >= 840;
    }

    boolean wide() {
        return getResources().getConfiguration().screenWidthDp >= 600;
    }

    // ---- data ----

    private void loadData() {
        store = new Store();
        if (file.exists()) {
            try {
                store.load(Files.read(file));
                Seed.addSides(store);
                MoreRecipes.add(store);
                save();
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
            MoreRecipes.add(store);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        save();
    }

    /** Write to a temp file and rename, so a crash cannot leave half a database. */
    private void save() {
        try {
            File tmp = new File(file.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write((tour == null ? store : tour.real).save().getBytes("UTF-8"));
                out.getFD().sync();
            }
            if (!tmp.renameTo(file)) throw new IOException("rename failed");
            Widget.refresh(this);
            WatchLink.push(this);
        } catch (Exception e) {
            Log.e("Rasoi", "Could not save", e);
            toast("Could not save: " + e.getMessage());
        }
    }

    void changed() {
        if (tour != null) {
            redraw();
            return;
        }
        save();
        unsynced = true;
        redraw();
        handler.removeCallbacks(delayedSync);
        handler.postDelayed(delayedSync, 4000);
        Reminders.offer(this);
    }

    // ---- changes from outside the screens ----

    /** The app while it exists, so that a change from the watch goes into the data it holds. */
    private static MainActivity open;

    /** A change made from outside the screens, such as a tap on the watch. */
    interface Change {
        /** True if the data changed and needs saving. */
        boolean to(Store store) throws Exception;
    }

    /**
     * Makes the change on the main thread, in the open app if there is one and else in the saved
     * file, and waits for it. False if it could not be made. Not to be called on the main thread.
     */
    static boolean outside(final Context c, final Change change) {
        final CountDownLatch finished = new CountDownLatch(1);
        final boolean[] made = new boolean[1];
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            public void run() {
                try {
                    if (open != null) open.take(change);
                    else takeSaved(c, change);
                    made[0] = true;
                } catch (Exception e) {
                    Log.e("Rasoi", "Change from outside failed", e);
                } finally {
                    finished.countDown();
                }
            }
        });
        try {
            return finished.await(10, TimeUnit.SECONDS) && made[0];
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void take(Change change) throws Exception {
        if (!change.to(tour == null ? store : tour.real)) return;
        save();
        unsynced = true;
        if (tour == null && !isDestroyed()) redraw();
        handler.removeCallbacks(delayedSync);
        handler.postDelayed(delayedSync, 1500);
    }

    private static void takeSaved(Context c, Change change) throws Exception {
        File file = new File(c.getFilesDir(), "rasoi.json");
        if (!file.exists()) return;
        Store store = new Store();
        store.load(Files.read(file));
        if (!change.to(store)) return;
        File tmp = new File(file.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(store.save().getBytes("UTF-8"));
            out.getFD().sync();
        }
        if (!tmp.renameTo(file)) throw new IOException("rename failed");
        Widget.refresh(c);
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
        if (url.isEmpty() || key.isEmpty() || tour != null) return;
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
                // An answer can arrive after the tour has started; it belongs to the real data.
                incoming = SyncClient.apply(tour == null ? store : tour.real, response);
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
            if (!isDestroyed() && tour == null) redraw();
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
        middle = new FrameLayout(this);
        middle.addView(scroll, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        ui.topButton(middle, scroll);
        View plus = plusButton();
        if (plus != null) {
            FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
            fp.setMargins(0, 0, ui.dp(16), ui.dp(14));
            middle.addView(plus, fp);
        }

        boolean rail = rail();
        LinearLayout nav = rail ? ui.column() : ui.row();
        nav.setBackgroundColor(Ui.BAR);
        nav.setPadding(ui.dp(2), ui.dp(8), ui.dp(2), ui.dp(8));
        for (int i = 0; i < TABS.length; i++) {
            if (!rail) {
                nav.addView(navItem(i), Ui.weight());
                continue;
            }
            LinearLayout.LayoutParams p = Ui.match();
            p.setMargins(0, ui.dp(6), 0, ui.dp(6));
            nav.addView(navItem(i), p);
        }
        pinned = ui.column();
        pinned.setFocusableInTouchMode(true);
        LinearLayout content = ui.column();
        content.addView(pinned, Ui.match());
        content.addView(middle, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        if (rail) {
            root.setOrientation(LinearLayout.HORIZONTAL);
            root.addView(nav, new LinearLayout.LayoutParams(ui.dp(88), LinearLayout.LayoutParams.MATCH_PARENT));
            root.addView(content, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        } else {
            root.addView(content, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            root.addView(nav, Ui.match());
        }
        if (undoBar != null) showUndo();
        setContentView(root);
        // Dark icons on the light navigation bar (the flag is from Android 8).
        if (night != Configuration.UI_MODE_NIGHT_YES) {
            View decor = getWindow().getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility() | 0x10);
        }
        fill();
    }

    /** One tab: its icon in a pill that is filled for the open tab, the name underneath. */
    private View navItem(final int index) {
        boolean on = index == tab;
        LinearLayout item = ui.column();
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView icon = ui.icon(ICONS[index], on ? Ui.ON_TINT : Ui.MUTED);
        icon.setBackground(ui.fill(on ? Ui.TINT : Ui.BAR, 16));
        icon.setPadding(0, ui.dp(4), 0, ui.dp(4));
        item.addView(icon, new LinearLayout.LayoutParams(ui.dp(60), ui.dp(32)));
        TextView name = ui.text(TABS[index], 12, on ? Ui.TEXT : Ui.MUTED);
        if (on) name.setTypeface(Ui.MEDIUM);
        name.setPadding(0, ui.dp(3), 0, 0);
        name.setGravity(Gravity.CENTER);
        item.addView(name);
        item.setContentDescription(TABS[index]);
        item.setSelected(on);
        item.setFocusable(true);
        item.setBackground(ui.pressable(ui.fill(Ui.BAR, 16), 16));
        item.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { open(index); }
        });
        return item;
    }

    /** The floating "+" that adds whatever the tab is about, or null where there is nothing to add. */
    private View plusButton() {
        String label = tab == GROCERY ? "Add items" : tab == 2 ? "New recipe" : null;
        if (label == null) return null;
        View b = ui.iconButton(R.drawable.ic_add, label, true, new View.OnClickListener() {
            public void onClick(View v) {
                if (tab == 2) new RecipeScreen(MainActivity.this).add();
                else new AddSheet(MainActivity.this, atHome).show();
            }
        });
        b.setContentDescription(label);
        if (tab == GROCERY) b.setTag("t-add");
        b.setMinimumHeight(ui.dp(56));
        b.setPadding(ui.dp(18), 0, ui.dp(22), 0);
        b.setElevation(ui.dp(6));
        return b;
    }

    void open(int index) {
        hideKeyboard();
        tab = index;
        build();
    }

    private final Runnable hideUndo = new Runnable() {
        public void run() { dropUndo(); }
    };

    /** Says what was removed, with a way back for eight seconds. */
    void offerUndo(String said, final Runnable undo) {
        dropUndo();
        LinearLayout bar = ui.row();
        bar.setBackground(ui.fill(Ui.TEXT, 14));
        bar.setPadding(ui.dp(16), ui.dp(4), ui.dp(6), ui.dp(4));
        bar.setElevation(ui.dp(4));
        bar.setClickable(true);
        TextView what = ui.text(said, 14, Ui.BACKGROUND);
        what.setMaxLines(2);
        bar.addView(what, Ui.weight());
        TextView back = ui.medium("UNDO", 14, Ui.BACKGROUND);
        back.setGravity(Gravity.CENTER);
        back.setMinHeight(ui.dp(44));
        back.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        back.setContentDescription("undo");
        back.setFocusable(true);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                dropUndo();
                undo.run();
            }
        });
        bar.addView(back);
        undoBar = bar;
        showUndo();
        handler.postDelayed(hideUndo, 8000);
    }

    private void showUndo() {
        if (undoBar.getParent() != null) ((ViewGroup) undoBar.getParent()).removeView(undoBar);
        int width = Math.min(PANEL_DP, getResources().getConfiguration().screenWidthDp) - 24;
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ui.dp(width),
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        p.setMargins(0, 0, 0, ui.dp(10));
        middle.addView(undoBar, p);
    }

    void dropUndo() {
        handler.removeCallbacks(hideUndo);
        if (undoBar != null && undoBar.getParent() != null) ((ViewGroup) undoBar.getParent()).removeView(undoBar);
        undoBar = null;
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
        pinned.removeAllViews();
        pinned.setPadding(0, 0, 0, 0);
        // On a tablet the page keeps a comfortable width instead of running edge to edge.
        int across = getResources().getConfiguration().screenWidthDp - (rail() ? 88 : 0);
        int most = tab == 3 ? PANEL_DP : 1200;
        int side = ui.dp(Math.max(wide() ? 24 : 12, (across - most) / 2));
        // Room at the bottom so the floating "+" never covers the last row.
        page.setPadding(side, ui.dp(8), side, ui.dp(96));
        // Focus sits on the page, so the keyboard does not pop up by itself.
        page.setFocusableInTouchMode(true);
        switch (tab) {
            case 0: new WeekScreen(this).draw(page); break;
            case 1: new GroceryScreen(this).draw(page); break;
            case 2: new RecipeScreen(this).draw(page); break;
            default: new SyncScreen(this).draw(page); break;
        }
        scroll.removeAllViews();
        scroll.addView(page);
    }

    // ---- small helpers ----

    /** "You" for the person this phone belongs to, else their name. */
    String who(Household.Person p) {
        return p.id.equals(me()) ? "You" : p.name;
    }

    /** The person this phone belongs to, or "". */
    String me() {
        return tour != null ? Demo.FIRST : prefs.getString("me", "");
    }

    // ---- the tour ----

    int tab() {
        return tab;
    }

    void startTour(int section) {
        dropUndo();
        if (tour == null) Tour.start(this, section);
    }

    /** Puts your own data and place back. */
    void tourDone(Tour done) {
        store = done.real;
        tour = null;
        images.offline = false;
        week = done.week;
        day = done.day;
        focusDate = done.focusDate;
        openMeals.clear();
        openMeals.addAll(done.openMeals);
        atHome = done.atHome;
        showTicked = false;
        open(done.tab);
        sync(false);
    }

    /** Set once per run of the app, so coming back to it does not replay the opening. */
    private static boolean opened;

    /** The opening animation on a fresh start, and after it the first-time offer of the tour. */
    private void welcome() {
        if (opened) {
            offerTour();
            return;
        }
        opened = true;
        Splash.play(this, new Runnable() {
            public void run() {
                if (isFinishing() || isDestroyed() || tour != null) return;
                if (prefs.getBoolean("tourOffered", false)) Reminders.offer(MainActivity.this);
                else offerTour();
            }
        });
    }

    /** Once, the first time this version is opened. */
    private void offerTour() {
        if (prefs.getBoolean("tourOffered", false)) return;
        prefs.edit().putBoolean("tourOffered", true).apply();
        new AlertDialog.Builder(this).setTitle("New: a tour of Rasoi")
                .setMessage("See how everything works, with sample meals. Your own data is not touched. "
                        + "You can replay it any time with ? on the Week tab.")
                .setPositiveButton("Start", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { startTour(-1); }
                })
                .setNegativeButton("Not now", null).show();
    }

    /** The answer to Android's question about notifications. */
    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == ShopWalk.ASK) {
            ShopWalk.answered(this);
            return;
        }
        if (code == TargetsScreen.ASK) {
            TargetsScreen.refresh(this, true);
            redraw();
            return;
        }
        if (code != Reminders.ASK || results.length == 0) return;
        prefs.edit().putBoolean("soakDenied", results[0] != android.content.pm.PackageManager.PERMISSION_GRANTED)
                .apply();
        redraw();
    }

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
