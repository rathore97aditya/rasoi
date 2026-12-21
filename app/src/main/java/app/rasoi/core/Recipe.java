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
}
