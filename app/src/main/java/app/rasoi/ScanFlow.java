package app.rasoi;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.util.Base64;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import app.rasoi.core.GeminiClient;
import app.rasoi.core.Basket;
import app.rasoi.core.GroceryPlanner;
import app.rasoi.core.Ingredient;
import app.rasoi.core.IngredientParser;
import app.rasoi.core.Invoice;
import app.rasoi.core.Names;
import app.rasoi.core.Recipe;
import app.rasoi.core.Shopping;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Getting bought groceries into the pantry: from pictures (shared, picked or taken), by voice or
 * typed. Everything ends in one list you check before it is added.
 */
final class ScanFlow {
    private static final int PICK = 11, CAMERA = 12, SPEAK = 13;
    private static final int MAX_PICTURES = 6;

    private final MainActivity app;
    private final Handler handler = new Handler();
    /** Where the camera was asked to write; kept across a restart of the screen. */
    String cameraUri = "";
    /** Cancelling a read makes its late answer be ignored. */
    private int reading;
    /** True while handling something shared from another app, which may be a reel's screenshot. */
    private boolean fromShare;

    ScanFlow(MainActivity app) {
        this.app = app;
    }

    // ---- where pictures and words come from ----

    void pick() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"image/*", "application/pdf"})
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        start(i, PICK, "No app can pick files");
    }

    /** Needs no permission from Android 10 on. */
    static boolean canTakePhoto() {
        return Build.VERSION.SDK_INT >= 29;
    }

    void takePhoto() {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Images.Media.DISPLAY_NAME, "rasoi-bill-" + System.currentTimeMillis() + ".jpg");
        v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        Uri uri = app.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        if (uri == null) {
            app.toast("Could not start the camera");
            return;
        }
        cameraUri = uri.toString();
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri("", uri));
        if (!start(i, CAMERA, "No camera app found")) removePhoto();
    }

    void speak() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say what you bought, like: 2 kg aloo, 1 kg tamatar");
        start(i, SPEAK, "Voice typing is not available on this phone");
    }

    private boolean start(Intent i, int code, String sorry) {
        try {
            app.startActivityForResult(i, code);
            return true;
        } catch (ActivityNotFoundException e) {
            app.toast(sorry);
            return false;
        }
    }

    private void removePhoto() {
        if (cameraUri.isEmpty()) return;
        try {
            app.getContentResolver().delete(Uri.parse(cameraUri), null, null);
        } catch (RuntimeException e) {
            // Already gone, or the gallery kept it. Nothing to do.
        }
        cameraUri = "";
    }

    void onResult(int code, int result, Intent data) {
        boolean ok = result == Activity.RESULT_OK;
        if (code == CAMERA) {
            if (ok && !cameraUri.isEmpty()) {
                List<Uri> one = new ArrayList<Uri>();
                one.add(Uri.parse(cameraUri));
                chooseReader(one);
            } else {
                removePhoto();
            }
        } else if (code == PICK && ok && data != null) {
            List<Uri> uris = new ArrayList<Uri>();
            ClipData clip = data.getClipData();
            for (int i = 0; clip != null && i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
            if (uris.isEmpty() && data.getData() != null) uris.add(data.getData());
            chooseReader(uris);
        } else if (code == SPEAK && ok && data != null) {
            ArrayList<String> heard = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (heard != null && !heard.isEmpty()) {
                review(Shopping.parseList(heard.get(0), Shopping.known(app.store)), "Heard: " + heard.get(0));
            }
        }
    }

    /** Order screenshots or invoice PDFs shared to Rasoi from another app. */
    @SuppressWarnings("deprecation")
    void onShared(Intent intent) {
        List<Uri> uris = new ArrayList<Uri>();
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            Uri one = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (one != null) uris.add(one);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) {
            ArrayList<Uri> many = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (many != null) uris.addAll(many);
        }
        if (!uris.isEmpty()) {
            fromShare = true;
            chooseReader(uris);
            fromShare = false;
        }
    }

    // ---- reading ----

    private void chooseReader(List<Uri> all) {
        final List<Uri> uris = new ArrayList<Uri>();
        // Only pictures another app handed over properly, never a path into our own files.
        for (Uri u : all) if (u != null && "content".equals(u.getScheme()) && uris.size() < MAX_PICTURES) uris.add(u);
        if (uris.isEmpty()) return;
        boolean onlyPdfs = true;
        for (Uri u : uris) onlyPdfs &= "application/pdf".equals(app.getContentResolver().getType(u));
        if (onlyPdfs) readInvoices(uris);
        else askReader(uris);
    }

    /**
     * Shop invoices carry their own text, which is exact and never leaves the phone. Only when a
     * PDF has no item table we can follow (a scan, say) is there a reader to choose.
     */
    private void readInvoices(final List<Uri> uris) {
        final AlertDialog wait = busy("Reading the invoice...");
        final int mine = reading;
        final List<String> known = Shopping.known(app.store);
        new Thread(new Runnable() {
            public void run() {
                final List<Invoice.Line> found = new ArrayList<Invoice.Line>();
                boolean all = true;
                for (Uri u : uris) {
                    List<Invoice.Line> mineOnly = invoice(u, known);
                    all &= !mineOnly.isEmpty();
                    found.addAll(mineOnly);
                }
                final boolean readable = all;
                handler.post(new Runnable() {
                    public void run() {
                        if (readable) {
                            finish(wait, mine, Invoice.merge(found), null, false);
                        } else if (!app.isDestroyed()) {
                            wait.dismiss();
                            if (mine == reading) askReader(uris);
                        }
                    }
                });
            }
        }).start();
    }

    /** The items of one PDF invoice read from its text, or nothing if it has no table we know. */
    private List<Invoice.Line> invoice(Uri uri, List<String> known) {
        File copy = null;
        try {
            copy = copy(uri);
            return Invoice.read(PdfText.words(app, copy), known);
        } catch (Exception | LinkageError e) {
            // Locked, damaged or unusual. The picture reader gets its turn and reports the problem.
            return new ArrayList<Invoice.Line>();
        } finally {
            if (copy != null) copy.delete();
        }
    }

    private void askReader(final List<Uri> uris) {
        boolean pdf = false;
        for (Uri u : uris) pdf |= "application/pdf".equals(app.getContentResolver().getType(u));
        boolean reels = false;
        for (Recipe r : app.store.recipes()) reels |= !r.reel.isEmpty();
        // One picture shared from outside may be a reel's screenshot rather than a bill.
        final boolean maybeCover = fromShare && reels && !pdf && uris.size() == 1;
        boolean key = !geminiKey(app).isEmpty();
        // With no Gemini key there is nothing to choose: read it here, with no setup at all.
        if (!key && !maybeCover) {
            onPhone(uris);
            return;
        }
        String count = uris.size() == 1 ? (pdf ? "1 PDF" : "1 picture") : uris.size() + " files";
        String warning = pdf
                ? "An invoice usually shows your name, address and phone number, and all of it goes to "
                        + "Google, which can use it to improve its products on the free tier."
                : "The picture goes to Google, which can use it to improve its products on the free tier, "
                        + "so crop out your address.";
        final AlertDialog dialog = new AlertDialog.Builder(app).setTitle("Read " + count)
                .setMessage("This phone: nothing is sent anywhere. It ticks groceries Rasoi knows, lists the "
                        + "rest unticked and remembers your corrections.\n\nGemini: reads more layouts. " + warning)
                .setPositiveButton("Gemini", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { withGemini(uris); }
                })
                .setNeutralButton("This phone", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { onPhone(uris); }
                })
                .setNegativeButton("Cancel", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { removePhoto(); }
                })
                .create();
        if (maybeCover) {
            LinearLayout extra = app.ui.column();
            extra.setPadding(app.ui.dp(20), app.ui.dp(12), app.ui.dp(20), 0);
            extra.addView(app.ui.button("It's a reel's cover picture", false, new View.OnClickListener() {
                public void onClick(View v) {
                    dialog.dismiss();
                    new RecipeScreen(app).attachCover(uris.get(0));
                }
            }), Ui.match());
            dialog.setView(extra);
        }
        dialog.show();
    }

    private AlertDialog busy(String title) {
        final int mine = ++reading;
        ProgressBar spinner = new ProgressBar(app);
        spinner.setPadding(0, app.ui.dp(16), 0, app.ui.dp(8));
        AlertDialog d = new AlertDialog.Builder(app).setTitle(title).setView(spinner).setCancelable(false)
                .setNegativeButton("Cancel", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (reading == mine) reading++;
                    }
                })
                .show();
        return d;
    }

    private void onPhone(final List<Uri> uris) {
        final AlertDialog wait = busy("Reading on this phone...");
        final int mine = reading;
        final List<String> known = Shopping.known(app.store);
        new Thread(new Runnable() {
            public void run() {
                try {
                    final Pages pages = load(uris, known);
                    handler.post(new Runnable() {
                        public void run() { recognise(pages, wait, mine); }
                    });
                } catch (final Exception e) {
                    handler.post(new Runnable() {
                        public void run() { finish(wait, mine, null, e.getMessage(), false); }
                    });
                }
            }
        }).start();
    }

    private void recognise(final Pages pages, final AlertDialog wait, final int mine) {
        if (pages.pictures.isEmpty()) {
            finish(wait, mine, Invoice.merge(pages.invoiceLines), null, pages.cut);
            return;
        }
        PhoneReader.read(pages.pictures, new PhoneReader.Done() {
            public void read(List<List<String>> rowsPerPicture) {
                List<String> known = Shopping.known(app.store);
                List<List<Invoice.Line>> screenshots = new ArrayList<List<Invoice.Line>>();
                // The pages of one PDF are read as one long bill.
                Map<Integer, List<String>> documents = new LinkedHashMap<Integer, List<String>>();
                for (int i = 0; i < rowsPerPicture.size(); i++) {
                    int document = pages.document.get(i);
                    if (document < 0) {
                        screenshots.add(Shopping.readBill(rowsPerPicture.get(i), known, app.store));
                        continue;
                    }
                    if (!documents.containsKey(document)) documents.put(document, new ArrayList<String>());
                    documents.get(document).addAll(rowsPerPicture.get(i));
                }
                List<List<Invoice.Line>> scans = new ArrayList<List<Invoice.Line>>();
                for (List<String> rows : documents.values()) scans.add(Shopping.readBill(rows, known, app.store));
                List<Invoice.Line> all = new ArrayList<Invoice.Line>(pages.invoiceLines);
                all.addAll(Shopping.combineLines(screenshots, scans));
                finish(wait, mine, Invoice.merge(all), null, pages.cut);
            }

            public void failed(String why) {
                finish(wait, mine, null, why, false);
            }
        });
    }

    private static List<Invoice.Line> food(List<Ingredient> items) {
        List<Invoice.Line> out = new ArrayList<Invoice.Line>();
        for (Ingredient i : items) out.add(new Invoice.Line(i, true));
        return out;
    }

    private void withGemini(final List<Uri> uris) {
        final String key = geminiKey(app);
        if (key.isEmpty()) {
            keyDialog(app, new Runnable() {
                public void run() { withGemini(uris); }
            });
            return;
        }
        final AlertDialog wait = busy("Gemini is reading...");
        final int mine = reading;
        final List<String> known = Shopping.known(app.store);
        new Thread(new Runnable() {
            public void run() {
                List<Ingredient> found = null;
                String error = null;
                boolean cut = false;
                try {
                    List<String> jpegs = new ArrayList<String>();
                    Pages pages = load(uris, null);
                    cut = pages.cut;
                    for (Bitmap picture : pages.pictures) {
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        picture.compress(Bitmap.CompressFormat.JPEG, 85, out);
                        jpegs.add(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP));
                    }
                    found = GeminiClient.read(GeminiClient.BASE, key, jpegs, known);
                } catch (Exception e) {
                    error = e.getMessage();
                }
                final List<Ingredient> items = found;
                final String failed = error;
                final boolean some = cut;
                handler.post(new Runnable() {
                    public void run() {
                        finish(wait, mine, items == null ? null : food(items), failed, some);
                    }
                });
            }
        }).start();
    }

    private void finish(AlertDialog wait, int mine, List<Invoice.Line> found, String error, boolean cut) {
        if (app.isDestroyed()) return;
        wait.dismiss();
        removePhoto();
        if (mine != reading) return;
        if (error != null) {
            app.message("Could not read it", error);
        } else if (found == null || found.isEmpty()) {
            app.message("No groceries found", "Try the other reader, or type them in under At home on the Grocery tab.");
        } else {
            boolean unticked = false, unsure = false;
            for (Invoice.Line l : found) {
                unticked |= !l.food;
                unsure |= !l.food && !l.source.isEmpty()
                        && !GroceryPlanner.category(l.item.name).equals("Household");
            }
            show(found, (cut ? "Only the first " + MAX_PICTURES + " pages were read. " : "")
                    + found.size() + (found.size() == 1 ? " item. " : " items. ")
                    + (unsure ? "Names Rasoi does not know start unticked: tick to add, fix the name, and it "
                            + "remembers. " : unticked ? "Fees and things that are not food start unticked. " : "")
                    + "Untick or correct anything that is wrong.");
        }
    }

    /** Pictures ready to read. A PDF gives one per page. */
    private static final class Pages {
        final List<Bitmap> pictures = new ArrayList<Bitmap>();
        /** Which PDF each picture is a page of, or -1 for a picture. */
        final List<Integer> document = new ArrayList<Integer>();
        /** Items already read from a PDF's own text, which needs no picture. */
        final List<Invoice.Line> invoiceLines = new ArrayList<Invoice.Line>();
        boolean cut;
    }

    /** With {@code known} names, a PDF's own text is read if it can be; without, every page is drawn. */
    private Pages load(List<Uri> uris, List<String> known) throws Exception {
        Pages out = new Pages();
        for (int n = 0; n < uris.size(); n++) {
            if (out.pictures.size() >= MAX_PICTURES) {
                out.cut = true;
                break;
            }
            if (isPdf(uris.get(n))) {
                List<Invoice.Line> lines = known == null ? new ArrayList<Invoice.Line>()
                        : invoice(uris.get(n), known);
                if (lines.isEmpty()) render(uris.get(n), n, out);
                else out.invoiceLines.addAll(lines);
            } else {
                out.pictures.add(picture(uris.get(n)));
                out.document.add(-1);
            }
        }
        return out;
    }

    private boolean isPdf(Uri uri) throws IOException {
        try (InputStream in = app.getContentResolver().openInputStream(uri)) {
            byte[] start = new byte[4];
            return in != null && in.read(start) == 4 && "%PDF".equals(new String(start, "US-ASCII"));
        }
    }

    /** A private copy of a shared PDF, which both readers need. The caller deletes it. */
    private File copy(Uri uri) throws IOException {
        File copy = File.createTempFile("bill", ".pdf", app.getCacheDir());
        boolean done = false;
        try {
            try (InputStream in = app.getContentResolver().openInputStream(uri);
                 OutputStream to = new FileOutputStream(copy)) {
                byte[] chunk = new byte[16384];
                long total = 0;
                for (int n; (n = in.read(chunk)) > 0; ) {
                    to.write(chunk, 0, n);
                    total += n;
                    if (total > 20000000L) throw new IOException("That PDF is too large");
                }
            }
            done = true;
            return copy;
        } finally {
            if (!done) copy.delete();
        }
    }

    /** Draws PDF pages with Android's own renderer; the copy it needs is deleted straight after. */
    private void render(Uri uri, int document, Pages out) throws Exception {
        File copy = copy(uri);
        try {
            ParcelFileDescriptor file = ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY);
            PdfRenderer pdf;
            try {
                pdf = new PdfRenderer(file);
            } catch (SecurityException e) {
                file.close();
                throw new IOException("This PDF is locked with a password. Take screenshots of it instead.");
            } catch (IOException e) {
                file.close();
                throw new IOException("This PDF could not be opened");
            }
            try {
                for (int i = 0; i < pdf.getPageCount(); i++) {
                    if (out.pictures.size() >= MAX_PICTURES) {
                        out.cut = true;
                        break;
                    }
                    PdfRenderer.Page page = pdf.openPage(i);
                    // About 1600 pixels wide keeps small invoice print readable.
                    float scale = Math.min(1600f / page.getWidth(), 2400f / page.getHeight());
                    Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(page.getWidth() * scale)),
                            Math.max(1, Math.round(page.getHeight() * scale)), Bitmap.Config.ARGB_8888);
                    b.eraseColor(Color.WHITE); // pages have no background of their own
                    page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    page.close();
                    out.pictures.add(b);
                    out.document.add(document);
                }
            } finally {
                pdf.close(); // closes the file too
            }
        } finally {
            copy.delete();
        }
    }

    /** A picture at a size that is quick to read, the right way up. */
    private Bitmap picture(Uri uri) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = app.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, o);
        }
        int sample = 1;
        // Small print needs pixels: shrink only very large photos, never below 1000 across.
        while ((long) (o.outWidth / sample) * (o.outHeight / sample) > 12500000L
                && Math.min(o.outWidth, o.outHeight) / (sample * 2) >= 1000) {
            sample *= 2;
        }
        o.inJustDecodeBounds = false;
        o.inSampleSize = sample;
        Bitmap b;
        try (InputStream in = app.getContentResolver().openInputStream(uri)) {
            b = BitmapFactory.decodeStream(in, null, o);
        }
        if (b == null) throw new IOException("That file is not a picture");
        int turn = 0;
        try (InputStream in = app.getContentResolver().openInputStream(uri)) {
            // Reading camera rotation from a stream needs Android 7; reflection keeps the hand build working.
            ExifInterface exif = ExifInterface.class.getConstructor(InputStream.class).newInstance(in);
            int how = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
            turn = how == 6 ? 90 : how == 3 ? 180 : how == 8 ? 270 : 0;
        } catch (ReflectiveOperationException e) {
            // No rotation information; use it as it is.
        }
        if (turn == 0) return b;
        Matrix m = new Matrix();
        m.postRotate(turn);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    // ---- check, then add ----

    /** Nothing reaches the pantry before you have seen it here. */
    void review(List<Ingredient> items, String note) {
        show(food(items), note);
    }

    private void show(List<Invoice.Line> items, String note) {
        show(items, note, null);
    }

    /** after runs once the ticked rows have gone in. */
    void show(List<Invoice.Line> items, String note, final Runnable after) {
        if (items.isEmpty()) {
            app.message("Nothing to add", note);
            return;
        }
        Ui ui = app.ui;
        LinearLayout list = ui.column();
        list.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4));
        list.addView(ui.text(note, 13, Ui.MUTED));
        final List<CheckBox> ticks = new ArrayList<CheckBox>();
        final List<EditText> lines = new ArrayList<EditText>();
        List<String> have = new ArrayList<String>();
        for (String name : Shopping.known(app.store)) have.add(GroceryPlanner.normalise(name));
        for (int i = 0; i <= items.size(); i++) {
            LinearLayout row = ui.row();
            CheckBox tick = new CheckBox(app);
            tick.setChecked(i == items.size() || items.get(i).food);
            EditText line = i < items.size() ? ui.input("", IngredientParser.format(items.get(i).item))
                    : ui.input("Add one more", "");
            line.setSingleLine();
            row.addView(tick);
            row.addView(line, Ui.weight());
            list.addView(row, Ui.match());
            if (i < items.size() && items.get(i).food
                    && !have.contains(GroceryPlanner.normalise(items.get(i).item.name))) {
                TextView mark = ui.text("New at home", 11, Ui.MUTED);
                mark.setPadding(ui.dp(40), 0, 0, ui.dp(4));
                list.addView(mark);
            }
            if (i < items.size() && Basket.justTicked(app.store, items.get(i).item.name)) {
                TextView mark = ui.text("Ticked on To buy: this amount replaces the tick", 11, Ui.MUTED);
                mark.setPadding(ui.dp(40), 0, 0, ui.dp(4));
                list.addView(mark);
            }
            ticks.add(tick);
            lines.add(line);
        }
        ScrollView scroll = new ScrollView(app);
        scroll.addView(list);
        AlertDialog d = new AlertDialog.Builder(app).setTitle("Add to At home?").setView(scroll)
                .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        List<Ingredient> chosen = new ArrayList<Ingredient>();
                        List<String> known = Shopping.known(app.store);
                        for (int i = 0; i < lines.size(); i++) {
                            boolean on = ticks.get(i).isChecked();
                            Ingredient x = IngredientParser.parse(lines.get(i).getText().toString());
                            Ingredient fixed = x == null ? null : new Ingredient(Names.canonical(x.name, known),
                                    x.qty > 0 ? x.qty : 1, x.unit);
                            if (i < items.size() && app.tour == null && (fixed != null || !on)) {
                                try {
                                    Shopping.learn(app.store, items.get(i), on, fixed);
                                } catch (org.json.JSONException e) {
                                    throw new IllegalStateException(e);
                                }
                            }
                            if (on && fixed != null) chosen.add(fixed);
                        }
                        add(chosen);
                        if (after != null && !chosen.isEmpty()) after.run();
                    }
                })
                .setNegativeButton("Cancel", null).create();
        d.setCanceledOnTouchOutside(false);
        d.show();
    }

    void add(List<Ingredient> chosen) {
        if (chosen.isEmpty()) return;
        List<String> done;
        try {
            done = Shopping.addToPantry(app.store, chosen);
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
        app.changed();
        app.atHome = true;
        app.open(MainActivity.GROCERY);
        StringBuilder s = new StringBuilder();
        for (String line : done) s.append("• ").append(line).append('\n');
        app.message("Added to At home", s.toString().trim());
    }

    // ---- the Gemini key: typed on the phone, kept on the phone ----

    static String geminiKey(Context c) {
        return c.getSharedPreferences("secrets", Context.MODE_PRIVATE).getString("gemini", "");
    }

    static void keyDialog(final MainActivity app, final Runnable after) {
        final EditText input = app.ui.input("Paste your Gemini API key", "");
        input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final boolean saved = !geminiKey(app).isEmpty();
        AlertDialog.Builder b = new AlertDialog.Builder(app).setTitle("Gemini key")
                .setMessage("It stays on this phone: it is not synced, backed up or put in the app's code.")
                .setView(input)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String key = input.getText().toString().trim();
                        if (key.isEmpty()) return;
                        save(app, key);
                        if (after != null) after.run();
                    }
                })
                .setNeutralButton("Get a free key", null)
                .setNegativeButton(saved ? "Remove key" : "Cancel", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (saved) save(app, "");
                    }
                });
        AlertDialog d = b.show();
        // Set after show() so opening the website does not close this box.
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    app.startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://aistudio.google.com/api-keys")));
                } catch (ActivityNotFoundException e) {
                    app.toast("Open aistudio.google.com in a browser");
                }
            }
        });
    }

    private static void save(MainActivity app, String key) {
        app.getSharedPreferences("secrets", Context.MODE_PRIVATE).edit().putString("gemini", key).apply();
        app.redraw();
    }
}
