package app.rasoi.core;

import java.util.ArrayList;
import java.util.List;

public final class Recipe {
    public String id;
    public String name = "";
    /** Any of "B", "L", "D". */
    public String meals = "";
    public int servings = 2;
    public List<Ingredient> ingredients = new ArrayList<Ingredient>();
    public String method = "";
    /** A YouTube link, or "". */
    public String video = "";
    /** An Instagram reel link, or "". */
    public String reel = "";
    /** A Pinterest pin link, or "". */
    public String pin = "";
    /** Served with a main (roti, rice), never suggested as a meal on its own. */
    public boolean side;

    /**
     * Listed under Sides in a meal, such as curd, salad or fruit. Rice and roti are part of the
     * main course, even though they are never suggested on their own.
     */
    public boolean underSides() {
        return side && !looksLikeSide(name) && !Suggester.hasGrain(this);
    }

    /** For recipes saved before the side tick box existed. */
    static boolean looksLikeSide(String name) {
        return name.trim().matches("(?i)((plain|steamed|jeera) )?(roti|chapati|phulka|rice)( \\(.*\\))?");
    }
}
