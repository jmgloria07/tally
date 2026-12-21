package app.tally.meal;

import app.tally.common.Numbers;
import java.util.Collection;
import java.util.function.ToDoubleFunction;

/**
 * Calories and macros summed over a set of meals, each rounded to one decimal. The one place a day's totals
 * are added up, so Overview and Nutrition always agree (see N2).
 */
public record MealTotals(double calories, double proteinG, double carbsG, double fatG) {

    public static MealTotals of(Collection<Meal> meals) {
        return new MealTotals(sum(meals, Meal::getCalories), sum(meals, Meal::getProteinG),
                sum(meals, Meal::getCarbsG), sum(meals, Meal::getFatG));
    }

    private static double sum(Collection<Meal> meals, ToDoubleFunction<Meal> field) {
        return Numbers.round1(meals.stream().mapToDouble(field).sum());
    }
}
