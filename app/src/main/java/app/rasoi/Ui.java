package app.rasoi;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small view builders, so the screens read like a description of what is on them. */
final class Ui {
    /** Read from the colour files, which hold a light and a dark set. */
    static int BACKGROUND, PRIMARY, ON_PRIMARY, TINT, ON_TINT, TEXT, MUTED, CARD, BAR, OUTLINE, RIPPLE;
    /** For marks drawn on top of a photo, in light and dark alike. */
    static final int ON_PHOTO = 0xFFFFFFFF;
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    final Context context;

    Ui(Context context) {
        this.context = context;
        BACKGROUND = context.getColor(R.color.surface);
        PRIMARY = context.getColor(R.color.primary);
        ON_PRIMARY = context.getColor(R.color.on_primary);
        TINT = context.getColor(R.color.tint);
        ON_TINT = context.getColor(R.color.on_tint);
        TEXT = context.getColor(R.color.text);
        MUTED = context.getColor(R.color.muted);
        CARD = context.getColor(R.color.card);
        BAR = context.getColor(R.color.bar);
        OUTLINE = context.getColor(R.color.outline);
        RIPPLE = context.getColor(R.color.ripple);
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
        TextView t = medium(s, 16, TEXT);
        t.setPadding(0, dp(18), 0, dp(8));
        return t;
    }

    TextView medium(String s, int sp, int color) {
        TextView t = text(s, sp, color);
        t.setTypeface(MEDIUM);
        return t;
    }

    GradientDrawable fill(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    /** The background with the press ripple on top, clipped to the same corners. */
    Drawable pressable(Drawable background, int radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(RIPPLE), background, fill(0xFFFFFFFF, radiusDp));
    }

    ImageView icon(int drawable, int color) {
        ImageView v = new ImageView(context);
        v.setImageResource(drawable);
        v.setColorFilter(color);
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        return v;
    }

    /** A round button that is only an icon, 44dp to touch. */
    ImageView iconButton(int drawable, String description, View.OnClickListener click) {
        ImageView v = icon(drawable, TEXT);
        v.setBackground(pressable(fill(CARD, 22), 22));
        v.setMinimumWidth(dp(44));
        v.setMinimumHeight(dp(44));
        v.setPadding(dp(10), dp(10), dp(10), dp(10));
        v.setContentDescription(description);
        v.setOnClickListener(click);
        v.setFocusable(true);
        return v;
    }

    TextView button(String label, boolean solid, View.OnClickListener click) {
        TextView t = medium(label, 14, solid ? ON_PRIMARY : ON_TINT);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(44));
        t.setMinWidth(dp(44));
        t.setPadding(dp(16), dp(8), dp(16), dp(8));
        t.setBackground(pressable(fill(solid ? PRIMARY : TINT, 22), 22));
        t.setOnClickListener(click);
        t.setFocusable(true);
        return t;
    }

    /** A pill with an icon before its label: filled, or only outlined. */
    LinearLayout iconButton(int drawable, String label, boolean solid, View.OnClickListener click) {
        LinearLayout b = row();
        b.setGravity(Gravity.CENTER);
        b.setMinimumHeight(dp(48));
        b.setPadding(dp(12), dp(8), dp(14), dp(8));
        GradientDrawable back = fill(solid ? PRIMARY : BACKGROUND, 24);
        if (!solid) back.setStroke(dp(1), OUTLINE);
        b.setBackground(pressable(back, 24));
        ImageView mark = icon(drawable, solid ? ON_PRIMARY : PRIMARY);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(18), dp(18));
        p.setMargins(0, 0, dp(8), 0);
        b.addView(mark, p);
        b.addView(medium(label, 14, solid ? ON_PRIMARY : PRIMARY));
        b.setOnClickListener(click);
        b.setFocusable(true);
        return b;
    }

    LinearLayout card() {
        LinearLayout l = column();
        l.setBackground(fill(CARD, 20));
        l.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams p = match();
        p.setMargins(0, 0, 0, dp(10));
        l.setLayoutParams(p);
        return l;
    }

    /** The white "ADD +" pill on a picture card. */
    TextView addPill(View.OnClickListener click) {
        TextView t = medium("ADD +", 13, PRIMARY);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(34));
        GradientDrawable d = fill(BACKGROUND, 9);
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
        TextView t = text(label.replace(" packet", " pkt").replace(" bunch", " bn"), 12, ON_PRIMARY);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(1);
        row.addView(t, weight());
        row.addView(stepButton("+", more));
        return row;
    }

    private TextView stepButton(String sign, View.OnClickListener click) {
        TextView t = text(sign, 18, ON_PRIMARY);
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
