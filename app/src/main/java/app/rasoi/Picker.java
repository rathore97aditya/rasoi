package app.rasoi;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.rasoi.core.Recipe;
import java.util.ArrayList;
import java.util.List;

/**
 * A panel for choosing a recipe: search and filters that stay at the top, and under them whatever
 * the caller shows when nothing is typed, or else the dishes that match.
 */
final class Picker {
    interface Content {
        /** The list while nothing narrows it. */
        List<LazyList.Block> browse();

        /** The list once something is typed or a tag chosen. */
        List<LazyList.Block> results(Finder finder);
    }

    final MainActivity app;
    final Ui ui;
    final Sheet sheet;
    private Content content;
    private Finder finder;
    private LazyList list;

    Picker(MainActivity app, String title) {
        this.app = app;
        this.ui = app.ui;
        this.sheet = new Sheet(app, title);
        sheet.roomy();
    }

    void show(Content what) {
        content = what;
        finder = new Finder(app, "Search dishes or ingredients", false, "", "", 0, null, new Runnable() {
            public void run() {
                sheet.scroll.scrollTo(0, 0);
                fill();
            }
        });
        sheet.top.setPadding(ui.dp(14), 0, ui.dp(14), ui.dp(8));
        sheet.top.addView(finder.view, Ui.match());
        LinearLayout holder = ui.column();
        sheet.body.addView(holder, Ui.match());
        list = new LazyList(sheet.scroll, holder, ui.dp(68));
        fill();
        sheet.show();
    }

    private void fill() {
        list.show(finder.on() ? content.results(finder) : content.browse());
    }

    // ---- blocks ----

    static LazyList.Block just(final View v) {
        return new LazyList.Block() {
            public View make() { return v; }
        };
    }

    LazyList.Block heading(final String words) {
        return new LazyList.Block() {
            public View make() { return ui.heading(words); }
        };
    }

    LazyList.Block note(final String words) {
        return new LazyList.Block() {
            public View make() {
                TextView t = ui.text(words, 14, Ui.MUTED);
                t.setPadding(ui.dp(4), ui.dp(16), ui.dp(4), ui.dp(8));
                return t;
            }
        };
    }

    interface Pick {
        void picked(Recipe r);
    }

    interface About {
        String of(Recipe r);
    }

    /** Rows of dishes, two to a line where the panel is wide. */
    List<LazyList.Block> rows(final List<Recipe> recipes, final About about, final Pick pick) {
        int width = Math.min(MainActivity.PANEL_DP, app.getResources().getConfiguration().screenWidthDp);
        final int columns = width >= 560 ? 2 : 1;
        List<LazyList.Block> out = new ArrayList<LazyList.Block>();
        for (int from = 0; from < recipes.size(); from += columns) {
            final List<Recipe> line = recipes.subList(from, Math.min(from + columns, recipes.size()));
            out.add(new LazyList.Block() {
                public View make() {
                    List<View> cells = new ArrayList<View>();
                    for (final Recipe r : line) {
                        View.OnClickListener choose = new View.OnClickListener() {
                            public void onClick(View v) { pick.picked(r); }
                        };
                        cells.add(Finder.row(app, r, about.of(r), "+", choose, choose));
                    }
                    return ui.grid(cells, columns);
                }
            });
        }
        return out;
    }

    /** A search over a plain list, with an optional choice of its own above it. */
    static void choose(MainActivity app, String title, final List<Recipe> recipes, final String first,
            final Runnable onFirst, final About about, final Pick pick) {
        final Picker picker = new Picker(app, title);
        final Pick chosen = new Pick() {
            public void picked(Recipe r) {
                picker.sheet.dialog.dismiss();
                pick.picked(r);
            }
        };
        picker.show(new Content() {
            public List<LazyList.Block> browse() {
                List<LazyList.Block> out = new ArrayList<LazyList.Block>();
                if (first != null) {
                    out.add(picker.button(first, new View.OnClickListener() {
                        public void onClick(View v) {
                            picker.sheet.dialog.dismiss();
                            onFirst.run();
                        }
                    }));
                }
                out.addAll(picker.rows(recipes, about, chosen));
                return out;
            }

            public List<LazyList.Block> results(Finder finder) {
                List<Recipe> found = finder.of(recipes);
                List<LazyList.Block> out = picker.rows(found, about, chosen);
                if (found.isEmpty()) out.add(picker.note("No dish matches."));
                return out;
            }
        });
    }

    LazyList.Block button(final String label, final View.OnClickListener click) {
        return new LazyList.Block() {
            public View make() {
                LinearLayout box = ui.column();
                box.setPadding(ui.dp(4), ui.dp(2), ui.dp(4), ui.dp(6));
                box.addView(ui.button(label, false, click), Ui.match());
                return box;
            }
        };
    }
}
