package app.rasoi.core;

/** A pantry item (what is at home) or a hand-added grocery item. */
public final class Item {
    public String id;
    /** For the pantry, qty is what is left after cooking. */
    public Ingredient ingredient;
    public boolean done;
    /** Pantry only: typed without an amount, so always in stock. */
    public boolean staple;
    /** Version of the typed amount; cooking entries count against this version. */
    long stamp;

    public Item(String id, Ingredient ingredient, boolean done) {
        this.id = id;
        this.ingredient = ingredient;
        this.done = done;
    }

    public boolean usedUp() {
        return !staple && ingredient.qty <= 0;
    }
}
