package app.rasoi;

import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.util.ArrayList;
import java.util.List;

/**
 * A long list inside a ScrollView that only makes what is near the screen, so that it opens at once
 * however many recipes there are; more is made as you scroll.
 */
final class LazyList {
    interface Block {
        View make();
    }

    private final ScrollView scroll;
    private final LinearLayout holder;
    private final int atLeast;
    private List<Block> blocks = new ArrayList<Block>();
    private int built;

    private final Runnable more = new Runnable() {
        public void run() {
            View page = scroll.getChildAt(0);
            if (page == null || !holder.isAttachedToWindow() || built >= blocks.size()) return;
            if (page.getHeight() - scroll.getScrollY() < 2 * scroll.getHeight()) add(3);
        }
    };

    /** {@code atLeast}: no block of the list is shorter than this, in pixels, bar a heading. */
    LazyList(final ScrollView scroll, final LinearLayout holder, int atLeast) {
        this.scroll = scroll;
        this.holder = holder;
        this.atLeast = atLeast;
        final ViewTreeObserver.OnScrollChangedListener scrolled = new ViewTreeObserver.OnScrollChangedListener() {
            public void onScrollChanged() {
                // Not while the screen is being drawn: blocks are added right after.
                holder.removeCallbacks(more);
                holder.post(more);
            }
        };
        holder.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) {
                scroll.getViewTreeObserver().addOnScrollChangedListener(scrolled);
            }

            public void onViewDetachedFromWindow(View v) {
                scroll.getViewTreeObserver().removeOnScrollChangedListener(scrolled);
            }
        });
        // Also after each change of height: a tall screen may still have room, with nothing to scroll.
        holder.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if (bottom - top != oldBottom - oldTop) holder.post(more);
            }
        });
    }

    void show(List<Block> next) {
        holder.removeAllViews();
        blocks = next;
        built = 0;
        // Enough to fill the screen, and to reach the place a redraw goes back to.
        int screen = scroll.getResources().getDisplayMetrics().heightPixels;
        add((scroll.getScrollY() + screen) / atLeast + 2);
    }

    private void add(int count) {
        for (int i = 0; i < count && built < blocks.size(); i++) {
            holder.addView(blocks.get(built++).make(), Ui.match());
        }
    }
}
