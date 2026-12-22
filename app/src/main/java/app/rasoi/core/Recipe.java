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
    /** Served with a main (roti, rice), never suggested as a meal on its own. */
    public boolean side;

    /** For recipes saved before the side tick box existed. */
    static boolean looksLikeSide(String name) {
        return name.trim().matches("(?i)((plain|steamed|jeera) )?(roti|chapati|phulka|rice)( \\(.*\\))?");
    }
}
