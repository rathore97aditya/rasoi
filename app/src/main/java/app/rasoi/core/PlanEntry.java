package app.rasoi.core;

/** One dish in one meal slot. Either recipeId or title is set (title = "Eating out" etc.). */
public final class PlanEntry {
    public String id;
    public String date = "";
    public String meal = "B";
    public String recipeId = "";
    public String title = "";
    public int servings = 2;
    /** For a typed dish only: it goes with the main one. A recipe says this about itself. */
    public boolean side;
    /** For leftovers, a typed dish: the id of the planned dish they come from, and its recipe or "". */
    public String leftoverOf = "", leftoverRecipe = "";

    public boolean isLeftovers() {
        return !leftoverOf.isEmpty();
    }

    /** The recipe that is on the plate, cooked for this meal or an earlier one; or "". */
    public String onPlate() {
        return isLeftovers() ? leftoverRecipe : recipeId;
    }

    public boolean isSide(Recipe recipe) {
        return recipe != null ? recipe.underSides() : side && !Recipe.looksLikeSide(title);
    }
}
