package app.rasoi;

import android.app.Dialog;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A panel that comes up from the bottom: a title, something that scrolls, and a fixed footer. */
final class Sheet {
    private final MainActivity app;
    final Dialog dialog;
    final LinearLayout body;
    final LinearLayout footer;
    final ScrollView scroll;

    Sheet(MainActivity app, String title) {
        this.app = app;
        Ui ui = app.ui;
        dialog = new Dialog(app);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = ui.column();
        GradientDrawable back = ui.fill(Ui.BACKGROUND, 0);
        float r = ui.dp(22);
        back.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        root.setBackground(back);

        LinearLayout head = ui.row();
        head.setPadding(ui.dp(18), ui.dp(10), ui.dp(8), ui.dp(4));
        TextView name = ui.text(title, 19, Ui.TEXT);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(name, Ui.weight());
        TextView close = ui.text("✕", 18, Ui.MUTED);
        close.setGravity(Gravity.CENTER);
        close.setMinWidth(ui.dp(48));
        close.setMinHeight(ui.dp(48));
        close.setContentDescription("close");
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { dialog.dismiss(); }
        });
        head.addView(close);
        root.addView(head, Ui.match());

        scroll = new ScrollView(app);
        body = ui.column();
        body.setPadding(ui.dp(10), 0, ui.dp(10), ui.dp(12));
        body.setFocusableInTouchMode(true);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        footer = ui.column();
        footer.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(10));
        root.addView(footer, Ui.match());

        dialog.setContentView(root);
    }

    void show() {
        app.sheet = this;
        dialog.show();
        Window w = dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0));
        w.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        DisplayMetrics screen = dialog.getContext().getResources().getDisplayMetrics();
        int most = app.ui.dp(MainActivity.PANEL_DP);
        w.setLayout(screen.widthPixels > most ? most : ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (screen.heightPixels * 0.88));
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
    }
}
