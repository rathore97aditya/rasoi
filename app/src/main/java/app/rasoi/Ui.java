package app.rasoi;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small view builders, so the screens read like a description of what is on them. */
final class Ui {
    static final int BACKGROUND = 0xFFFBF7F2;
    static final int PRIMARY = 0xFFB4441C;
    static final int TINT = 0xFFF6E6DD;
    static final int TEXT = 0xFF26201C;
    static final int MUTED = 0xFF7A6E66;
    static final int CARD = 0xFFFFFFFF;

    final Context context;

    Ui(Context context) {
        this.context = context;
    }

    int dp(int v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(context);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(context);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    TextView text(String s, int sp, int color) {
        TextView t = new TextView(context);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    TextView heading(String s) {
        TextView t = text(s, 17, TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(14), 0, dp(6));
        return t;
    }

    GradientDrawable fill(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    TextView button(String label, boolean solid, View.OnClickListener click) {
        TextView t = text(label, 15, solid ? CARD : PRIMARY);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(44));
        t.setMinWidth(dp(44));
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        t.setBackground(fill(solid ? PRIMARY : TINT, 22));
        t.setOnClickListener(click);
        t.setFocusable(true);
        return t;
    }

    LinearLayout card() {
        LinearLayout l = column();
        l.setBackground(fill(CARD, 16));
        l.setElevation(dp(1));
        l.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams p = match();
        p.setMargins(0, 0, 0, dp(10));
        l.setLayoutParams(p);
        return l;
    }

    /** The white "ADD +" pill on a picture card. */
    TextView addPill(View.OnClickListener click) {
        TextView t = text("ADD +", 13, PRIMARY);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(34));
        GradientDrawable d = fill(CARD, 9);
        d.setStroke(dp(1), PRIMARY);
        t.setBackground(d);
        t.setOnClickListener(click);
        t.setFocusable(true);
        return t;
    }

    /** "− label +" in one solid pill, which an ADD button turns into. */
    LinearLayout stepper(String label, View.OnClickListener less, View.OnClickListener more) {
        LinearLayout row = row();
        row.setBackground(fill(PRIMARY, 9));
        row.addView(stepButton("−", less));
        // Short forms so an amount fits on a narrow card.
        TextView t = text(label.replace(" packet", " pkt").replace(" bunch", " bn"), 12, CARD);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(1);
        row.addView(t, weight());
        row.addView(stepButton("+", more));
        return row;
    }

    private TextView stepButton(String sign, View.OnClickListener click) {
        TextView t = text(sign, 18, CARD);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(30));
        t.setMinHeight(dp(34));
        t.setOnClickListener(click);
        t.setContentDescription(sign.equals("+") ? "more" : "less");
        t.setFocusable(true);
        return t;
    }

    /** Equal-width cells in rows of {@code columns}; the last row is padded so cells stay aligned. */
    LinearLayout grid(java.util.List<View> cells, int columns) {
        LinearLayout out = column();
        LinearLayout row = null;
        for (int i = 0; i < cells.size() || i % columns != 0; i++) {
            if (i % columns == 0) {
                row = row();
                row.setGravity(Gravity.TOP);
                row.setBaselineAligned(false);
                out.addView(row, match());
            }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            p.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.addView(i < cells.size() ? cells.get(i) : new View(context), p);
        }
        return out;
    }

    EditText input(String hint, String value) {
        EditText e = new EditText(context);
        e.setHint(hint);
        e.setText(value);
        e.setTextSize(16);
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        return e;
    }

    static LinearLayout.LayoutParams match() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    interface Text {
        void changed(String s);
    }

    static void watch(EditText e, final Text listener) {
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) { }
            public void afterTextChanged(Editable s) { listener.changed(s.toString()); }
        });
    }
}
