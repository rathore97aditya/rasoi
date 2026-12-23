package app.rasoi.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Going down the list in one shop: which item was last searched, and which comes next. */
public final class Walk {
    public final String shop;
    /** From the first item searched to the end of the list. */
    public final List<String> items;
    public final int at;

    private Walk(String shop, List<String> items, int at) {
        this.shop = shop;
        this.items = items;
        this.at = at;
    }

    public static Walk from(String shop, List<String> list, String first) {
        List<String> rest = new ArrayList<String>();
        int start = list.indexOf(first);
        if (start < 0) rest.add(clean(first));
        else for (int i = start; i < list.size(); i++) rest.add(clean(list.get(i)));
        return new Walk(shop, Collections.unmodifiableList(rest), 0);
    }

    private static String clean(String s) {
        return s.replace('\n', ' ').trim();
    }

    public String item() {
        return items.get(at);
    }

    public boolean more() {
        return at + 1 < items.size();
    }

    public Walk next() {
        return more() ? new Walk(shop, items, at + 1) : this;
    }

    public String title() {
        return more() ? "Next: " + items.get(at + 1) : "Last item: " + item();
    }

    public String text(String shopName) {
        return (at + 1) + " of " + items.size() + ": " + item() + ". Add it in " + shopName + ", then tap Next.";
    }

    public String save() {
        StringBuilder b = new StringBuilder(shop).append('\n').append(at);
        for (String item : items) b.append('\n').append(item);
        return b.toString();
    }

    /** Null when nothing usable was saved. */
    public static Walk load(String saved) {
        if (saved == null) return null;
        String[] parts = saved.split("\n");
        if (parts.length < 3) return null;
        try {
            int at = Integer.parseInt(parts[1]);
            List<String> items = new ArrayList<String>();
            for (int i = 2; i < parts.length; i++) items.add(parts[i]);
            if (at < 0 || at >= items.size()) return null;
            return new Walk(parts[0], Collections.unmodifiableList(items), at);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
