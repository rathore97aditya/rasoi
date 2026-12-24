package app.rasoi.core;

import java.util.List;

/** What of a recipe is already in the kitchen, going by At home and the basics. */
public final class AtHome {
    private AtHome() { }

    public enum State { HAVE, BASIC, SOME, LOW, MISSING }

    public static final class Mark {
        public final State state;
        /** What At home holds, such as "200 g", when that is worth saying. */
        public final String held;

        Mark(State state, String held) {
            this.state = state;
            this.held = held;
        }

        /** Nothing to go out for. */
        public boolean ready() {
            return state == State.HAVE || state == State.BASIC;
        }
    }

    public static Mark of(Store store, Ingredient wanted, List<Item> pantry) {
        String name = GroceryPlanner.normalise(wanted.name);
        String unit = Units.base(wanted.unit);
        double need = wanted.qty <= 0 ? 0 : Units.toBase(wanted.qty, wanted.unit);
        boolean basic = Staples.basic(name);
        if (basic && Staples.low(store, name)) return new Mark(State.LOW, "");
        double comparable = 0;
        String held = "";
        for (Item item : pantry) {
            Ingredient i = item.ingredient;
            if (!GroceryPlanner.normalise(i.name).equals(name)) continue;
            if (item.staple) return new Mark(State.HAVE, "");
            double qty = Units.toBase(i.qty, i.unit);
            if (qty <= 1e-6) continue;
            String mine = Units.base(i.unit);
            if (held.isEmpty()) held = Units.format(qty, mine);
            double from = Buy.grams(name, mine), to = Buy.grams(name, unit);
            if (mine.equals(unit)) comparable += qty;
            else if (from > 0 && to > 0) comparable += qty * from / to;
        }
        // The grocery list never asks for a basic that was not marked low.
        if (basic) return new Mark(State.BASIC, "");
        if (held.isEmpty()) return new Mark(State.MISSING, "");
        // Amounts that cannot be compared are left for the cook to check.
        boolean enough = need <= 0 || Buy.loose(name) || comparable + 1e-6 >= need;
        return new Mark(enough ? State.HAVE : State.SOME, held);
    }
}
