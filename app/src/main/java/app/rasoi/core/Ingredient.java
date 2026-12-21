package app.rasoi.core;

/** qty 0 means "no amount given" (salt, to taste). unit "" means a plain count. */
public final class Ingredient {
    public final String name;
    public final double qty;
    public final String unit;

    public Ingredient(String name, double qty, String unit) {
        this.name = name;
        this.qty = qty;
        this.unit = unit == null ? "" : unit;
    }
}
