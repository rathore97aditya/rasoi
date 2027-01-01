package app.rasoi;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import app.rasoi.core.Dates;
import app.rasoi.core.Notes;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONException;

/** The notes on the week's meals: the mark that shows one, the bubble it opens, and writing it. */
final class MealNotes {
    private static final String[] CODES = {"B", "L", "D", "S"};
    private static final String[] NAMES = {"Breakfast", "Lunch", "Dinner", "Snacks"};

    private final MainActivity app;
    private final Ui ui;

    MealNotes(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    boolean has(String date, String meal) {
        return !Notes.get(app.store, date, meal).isEmpty();
    }

    private static String name(String meal) {
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(meal)) return NAMES[i];
        return meal;
    }

    /** Under an open meal: "+ Note", or the note's own mark once there is one. */
    View line(final String date, final String meal, final String slot) {
        if (!has(date, meal)) {
            TextView add = ui.medium("+ Note", 13, Ui.MUTED);
            add.setGravity(Gravity.CENTER_VERTICAL);
            add.setMinHeight(ui.dp(36));
            add.setMinWidth(ui.dp(72));
            add.setContentDescription("add a note to " + slot);
            add.setFocusable(true);
            add.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { edit(date, meal); }
            });
            return add;
        }
        LinearLayout pill = ui.row();
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setMinimumHeight(ui.dp(36));
        pill.setPadding(ui.dp(12), ui.dp(4), ui.dp(14), ui.dp(4));
        pill.setBackground(ui.pressable(ui.fill(Ui.TINT, 18), 18));
        pill.addView(ui.icon(R.drawable.ic_note, Ui.ON_TINT), new LinearLayout.LayoutParams(ui.dp(16), ui.dp(16)));
        TextView word = ui.medium("Note", 13, Ui.ON_TINT);
        word.setPadding(ui.dp(6), 0, 0, 0);
        pill.addView(word);
        pill.setContentDescription("read the note for " + slot);
        pill.setFocusable(true);
        pill.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { show(v, date, meal); }
        });
        return pill;
    }

    /** On a folded line: a bubble to tap where any of these meals has a note, else null. */
    View mark(final String date, String said, final String... meals) {
        boolean any = false;
        for (String meal : meals) any |= has(date, meal);
        if (!any) return null;
        ImageView bubble = ui.icon(R.drawable.ic_note, Ui.PRIMARY);
        bubble.setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9));
        bubble.setBackground(ui.pressable(ui.fill(Ui.TINT, 18), 18));
        bubble.setContentDescription("read the note for " + said);
        bubble.setFocusable(true);
        bubble.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { show(v, date, meals); }
        });
        return bubble;
    }

    /** The bubble: each note of these meals, with Edit and Remove. */
    private void show(final View from, final String date, String... meals) {
        final LinearLayout words = ui.column();
        words.setPadding(ui.dp(16), ui.dp(10), ui.dp(8), ui.dp(4));
        final ScrollView scroll = new ScrollView(app);
        scroll.addView(words);
        int across = app.getResources().getDisplayMetrics().widthPixels;
        final PopupWindow bubble = new PopupWindow(scroll, Math.min(ui.dp(300), across - ui.dp(32)),
                WindowManager.LayoutParams.WRAP_CONTENT, true);
        GradientDrawable edge = ui.fill(Ui.CARD, 18);
        // So that it stands out from the card behind it, in the dark too.
        edge.setStroke(ui.dp(1), Ui.OUTLINE);
        bubble.setBackgroundDrawable(edge);
        bubble.setElevation(ui.dp(10));
        bubble.setOutsideTouchable(true);

        List<String> noted = new ArrayList<String>();
        for (String meal : meals) if (has(date, meal)) noted.add(meal);
        for (final String meal : noted) {
            words.addView(ui.medium(name(meal) + " · " + Dates.label(date, "EEE, d MMM"), 12, Ui.PRIMARY));
            TextView note = ui.text(Notes.get(app.store, date, meal), 15, Ui.TEXT);
            note.setPadding(0, ui.dp(4), ui.dp(8), 0);
            words.addView(note);
            LinearLayout actions = ui.row();
            actions.setGravity(Gravity.END);
            actions.addView(action("Edit", name(meal), new View.OnClickListener() {
                public void onClick(View v) {
                    bubble.dismiss();
                    edit(date, meal);
                }
            }));
            actions.addView(action("Remove", name(meal), new View.OnClickListener() {
                public void onClick(View v) {
                    bubble.dismiss();
                    remove(date, meal);
                }
            }));
            words.addView(actions, Ui.match());
        }
        // The screen can be redrawn underneath, by a sync or by unfolding the phone.
        final View.OnAttachStateChangeListener gone = new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) { }

            public void onViewDetachedFromWindow(View v) {
                bubble.dismiss();
            }
        };
        from.addOnAttachStateChangeListener(gone);
        bubble.setOnDismissListener(new PopupWindow.OnDismissListener() {
            public void onDismiss() {
                from.removeOnAttachStateChangeListener(gone);
            }
        });
        bubble.showAsDropDown(from, 0, ui.dp(4));
    }

    private TextView action(String label, String meal, View.OnClickListener click) {
        TextView t = ui.medium(label, 14, Ui.PRIMARY);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.dp(40));
        t.setMinWidth(ui.dp(64));
        t.setPadding(ui.dp(10), 0, ui.dp(10), 0);
        t.setBackground(ui.pressable(ui.fill(Ui.CARD, 14), 14));
        t.setContentDescription(label + " the " + meal + " note");
        t.setFocusable(true);
        t.setOnClickListener(click);
        return t;
    }

    private void edit(final String date, final String meal) {
        String now = Notes.get(app.store, date, meal);
        final EditText input = ui.input("e.g. Less spicy, soak overnight", now);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(2);
        input.setMaxLines(5);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(Notes.LONGEST)});
        input.setSelection(input.length());
        FrameLayout box = new FrameLayout(app);
        box.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
        box.addView(input);
        AlertDialog.Builder ask = new AlertDialog.Builder(app)
                .setTitle("Note for " + name(meal) + ", " + Dates.label(date, "EEE d MMM"))
                .setView(box)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { save(date, meal, input.getText().toString()); }
                })
                .setNegativeButton("Cancel", null);
        AlertDialog dialog = ask.create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        input.requestFocus();
        dialog.show();
    }

    private void save(String date, String meal, String words) {
        try {
            Notes.set(app.store, date, meal, words);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        app.changed();
    }

    /** Removed at once, with Undo, like a dish. */
    private void remove(final String date, final String meal) {
        final String was = Notes.get(app.store, date, meal);
        save(date, meal, "");
        app.offerUndo("Note removed", new Runnable() {
            public void run() {
                save(date, meal, was);
            }
        });
    }
}
