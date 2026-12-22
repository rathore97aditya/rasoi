package app.rasoi;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import app.rasoi.core.Ingredient;
import app.rasoi.core.IngredientParser;
import app.rasoi.core.Recipe;

/** The recipe book: list, read, add, edit, delete. */
final class RecipeScreen {
    private final MainActivity app;
    private final Ui ui;

    RecipeScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    private static String meals(Recipe r) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            if (!r.meals.contains("BLD".substring(i, i + 1))) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(WeekScreen.MEAL_NAMES[i]);
        }
        return sb.toString();
    }

    void draw(LinearLayout page) {
        page.addView(ui.button("New recipe", true, new View.OnClickListener() {
            public void onClick(View v) { edit(new Recipe()); }
        }), Ui.match());
        page.addView(ui.heading(app.store.recipes().size() + " recipes"));
        for (final Recipe r : app.store.recipes()) {
            LinearLayout card = ui.card();
            TextView name = ui.text(r.name, 16, Ui.TEXT);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(name);
            card.addView(ui.text(meals(r) + "  ·  " + r.ingredients.size() + " ingredients", 13, Ui.MUTED));
            card.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { view(r.id); }
            });
            page.addView(card);
        }
    }

    void view(String id) {
        final Recipe r = app.store.recipe(id);
        if (r == null) return;
        StringBuilder body = new StringBuilder(meals(r) + "  ·  serves " + r.servings + "\n\nIngredients\n");
        for (Ingredient i : r.ingredients) body.append("• ").append(IngredientParser.format(i)).append('\n');
        if (!r.method.isEmpty()) body.append("\nMethod\n").append(r.method);
        new AlertDialog.Builder(app).setTitle(r.name).setMessage(body.toString())
                .setPositiveButton("Edit", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { edit(r); }
                })
                .setNeutralButton("Delete", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        app.confirm("Delete " + r.name + "?", "Delete", new Runnable() {
                            public void run() {
                                app.store.delete(r.id);
                                app.changed();
                            }
                        });
                    }
                })
                .setNegativeButton("Close", null).show();
    }

    private void edit(final Recipe r) {
        LinearLayout form = ui.column();
        form.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), ui.dp(4));
        final EditText name = ui.input("Name", r.name);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        form.addView(name, Ui.match());

        LinearLayout row = ui.row();
        final CheckBox[] boxes = new CheckBox[3];
        for (int i = 0; i < 3; i++) {
            boxes[i] = new CheckBox(app);
            boxes[i].setText(WeekScreen.MEAL_NAMES[i]);
            boxes[i].setTextSize(12);
            boxes[i].setChecked(r.meals.contains("BLD".substring(i, i + 1)));
            row.addView(boxes[i], Ui.weight());
        }
        form.addView(row, Ui.match());

        final CheckBox side = new CheckBox(app);
        side.setText("Side dish, served with a main (like roti or rice)");
        side.setTextSize(13);
        side.setChecked(r.side);
        form.addView(side, Ui.match());

        form.addView(ui.text("Serves", 13, Ui.MUTED));
        final EditText servings = ui.input("2", String.valueOf(r.servings));
        servings.setInputType(InputType.TYPE_CLASS_NUMBER);
        form.addView(servings, Ui.match());

        form.addView(ui.text("Ingredients, one per line (200 g paneer, 2 onion, salt)", 13, Ui.MUTED));
        StringBuilder lines = new StringBuilder();
        for (Ingredient i : r.ingredients) lines.append(IngredientParser.format(i)).append('\n');
        final EditText ingredients = multiline(lines.toString(), 5);
        form.addView(ingredients, Ui.match());

        form.addView(ui.text("Method", 13, Ui.MUTED));
        final EditText method = multiline(r.method, 3);
        form.addView(method, Ui.match());

        ScrollView scroll = new ScrollView(app);
        scroll.addView(form);
        final AlertDialog dialog = new AlertDialog.Builder(app)
                .setTitle(r.id == null ? "New recipe" : "Edit recipe")
                .setView(scroll)
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null)
                .create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        // Set after show() so a missing name does not close the form and lose the typing.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                r.name = name.getText().toString().trim();
                if (r.name.isEmpty()) {
                    name.setError("Give it a name");
                    return;
                }
                String meals = "";
                for (int i = 0; i < 3; i++) if (boxes[i].isChecked()) meals += "BLD".charAt(i);
                r.meals = meals.isEmpty() ? "BLD" : meals;
                r.side = side.isChecked();
                try {
                    r.servings = Math.max(1, Integer.parseInt(servings.getText().toString().trim()));
                } catch (NumberFormatException e) {
                    r.servings = 2;
                }
                r.ingredients = IngredientParser.parseAll(ingredients.getText().toString());
                r.method = method.getText().toString().trim();
                try {
                    app.store.saveRecipe(r);
                } catch (org.json.JSONException e) {
                    throw new IllegalStateException(e);
                }
                dialog.dismiss();
                app.changed();
            }
        });
    }

    private EditText multiline(String value, int lines) {
        EditText e = ui.input("", value);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setMinLines(lines);
        e.setGravity(android.view.Gravity.TOP);
        return e;
    }
}
