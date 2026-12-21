package app.rasoi.core;

/** One dish in one meal slot. Either recipeId or title is set (title = "Eating out" etc.). */
public final class PlanEntry {
    public String id;
    public String date = "";
    public String meal = "B";
    public String recipeId = "";
    public String title = "";
    public int servings = 2;
}
