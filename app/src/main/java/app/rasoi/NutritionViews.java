package app.rasoi;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.rasoi.core.Nutrition;

/** How the estimates look: a line under a dish's picture, and the grid on its recipe. */
final class NutritionViews {
    private NutritionViews() { }

    /**
     * A protein chip and the calories. Side by side where there is room, else one under the other;
     * a dish with no estimate keeps the space, so that names in a row of cards stay level.
     */
    static View strip(MainActivity app, Nutrition.Result result, int roomDp, View.OnClickListener open) {
        Ui ui = app.ui;
        float font = app.getResources().getConfiguration().fontScale;
        boolean beside = roomDp >= 154 * font;
        LinearLayout out = beside ? ui.row() : ui.column();
        out.setPadding(0, ui.dp(6), 0, 0);
        boolean known = result.known();
        long protein = Math.round(result.protein);
        TextView chip = ui.medium("~" + protein + "g protein ›", 12, Ui.ON_TINT);
        chip.setTextSize(11.5f);
        chip.setSingleLine();
        chip.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(4));
        chip.setBackground(ui.pressable(ui.fill(Ui.TINT, 8), 8));
        TextView energy = ui.text("~" + result.energy() + " kcal", 12, Ui.MUTED);
        energy.setTextSize(11.5f);
        energy.setSingleLine();
        energy.setPadding(beside ? ui.dp(6) : ui.dp(2), beside ? 0 : ui.dp(2), 0, 0);
        LinearLayout.LayoutParams own = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        out.addView(chip, own);
        out.addView(energy);
        if (known) {
            chip.setContentDescription("nutrition, about " + protein + " g protein, " + result.energy()
                    + " kcal");
            chip.setFocusable(true);
            chip.setOnClickListener(open);
        } else {
            out.setVisibility(View.INVISIBLE);
        }
        out.setTag("t-facts");
        return out;
    }

    /** Large calories on the left; protein, carbs, fat and fibre in a square beside it. */
    static View grid(MainActivity app, Nutrition.Result result, String whose, View.OnClickListener open) {
        Ui ui = app.ui;
        LinearLayout box = ui.column();
        LinearLayout row = ui.row();
        row.setBaselineAligned(false);

        LinearLayout big = ui.column();
        big.setGravity(Gravity.BOTTOM);
        big.setPadding(ui.dp(14), ui.dp(12), ui.dp(10), ui.dp(12));
        big.setBackground(ui.fill(Ui.TINT, 14));
        big.addView(ui.medium("~" + result.energy(), 32, Ui.ON_TINT));
        big.addView(ui.text("kcal", 13, Ui.ON_TINT));
        row.addView(big, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        LinearLayout square = ui.column();
        double[] grams = {result.protein, result.carbs, result.fat, result.fibre};
        String[] names = {"protein", "carbs", "fat", "fibre"};
        for (int i = 0; i < 4; i += 2) {
            LinearLayout pair = ui.row();
            pair.setGravity(Gravity.TOP); // centred, a cell with a top margin only is cut off below
            for (int j = i; j < i + 2; j++) {
                LinearLayout cell = ui.column();
                cell.setGravity(Gravity.CENTER);
                cell.setMinimumHeight(ui.dp(62));
                GradientDrawable back = ui.fill(Ui.CARD, 14);
                back.setStroke(ui.dp(1), Ui.OUTLINE);
                cell.setBackground(back);
                TextView value = ui.medium("~" + Math.round(grams[j]) + " g", 16, Ui.TEXT);
                TextView name = ui.text(names[j], 12, Ui.MUTED);
                value.setGravity(Gravity.CENTER);
                name.setGravity(Gravity.CENTER);
                cell.addView(value, Ui.match());
                cell.addView(name, Ui.match());
                LinearLayout.LayoutParams p = Ui.weight();
                p.setMargins(ui.dp(6), j < 2 ? 0 : ui.dp(6), 0, 0);
                pair.addView(cell, p);
            }
            square.addView(pair, Ui.match());
        }
        row.addView(square, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f));
        box.addView(row, Ui.match());
        TextView note = ui.text(whose + ". From USDA figures and everyday kitchen measures. Tap for more.",
                12, Ui.MUTED);
        note.setPadding(ui.dp(2), ui.dp(6), ui.dp(2), 0);
        box.addView(note);
        box.setFocusable(true);
        box.setTag("t-grid");
        box.setOnClickListener(open);
        return box;
    }
}
