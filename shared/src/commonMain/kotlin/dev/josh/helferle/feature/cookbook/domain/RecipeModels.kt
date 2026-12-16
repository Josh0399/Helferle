package dev.josh.helferle.feature.cookbook.domain

import dev.josh.helferle.feature.shopping.domain.cleanName

/** Units are stored by [code], like shopping units. The kitchen units only exist in recipes. */
enum class RecipeUnit(
    val code: String,
    val label: String = code,
) {
    G("g"),
    KG("kg"),
    ML("ml"),
    L("l", label = "L"),
    PCS("pcs"),
    PACK("pack"),
    TABLESPOON("tbsp", label = "EL"),
    TEASPOON("tsp", label = "TL"),
    PINCH("pinch", label = "Prise"),
    ;

    companion object {
        /** Unknown codes (for example from a newer app version) fall back to pieces. */
        fun fromCode(code: String): RecipeUnit = entries.firstOrNull { it.code == code } ?: PCS
    }
}

/** One line of the ingredient list. No [amount] means "to taste", like salt. */
data class Ingredient(
    val name: String,
    val amount: Double? = null,
    val unit: RecipeUnit = RecipeUnit.G,
)

/** Per portion. Every value is optional; grams for the three macros. */
data class Nutrition(
    val kcal: Int? = null,
    val protein: Int? = null,
    val carbs: Int? = null,
    val fat: Int? = null,
)

data class Recipe(
    val id: String,
    val name: String,
    /** How many portions the ingredient amounts are for. */
    val servings: Int,
    val minutes: Int?,
    val steps: List<String>,
    val nutrition: Nutrition,
    val ingredients: List<Ingredient>,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
) {
    fun toDraft() = RecipeDraft(name, servings, minutes, steps, nutrition, ingredients)
}

/** What can be edited on a recipe, by the user or later by the AI. */
data class RecipeDraft(
    val name: String,
    val servings: Int = DEFAULT_SERVINGS,
    val minutes: Int? = null,
    val steps: List<String> = emptyList(),
    val nutrition: Nutrition = Nutrition(),
    val ingredients: List<Ingredient> = emptyList(),
)

const val DEFAULT_SERVINGS = 2
val SERVINGS_RANGE = 1..99

/**
 * Trims text, drops empty steps and checks the rules every write must follow. A step is one line,
 * because steps are stored as lines of one text.
 */
fun RecipeDraft.validated(): RecipeDraft {
    val cleanTitle = cleanName(name)
    require(cleanTitle.isNotEmpty()) { "A recipe needs a name" }
    require(
        servings in SERVINGS_RANGE,
    ) { "Portions must be between ${SERVINGS_RANGE.first} and ${SERVINGS_RANGE.last}" }
    require(minutes == null || minutes > 0) { "The time must be more than 0 minutes" }
    with(nutrition) {
        require(listOfNotNull(kcal, protein, carbs, fat).all { it >= 0 }) { "Nutrition values cannot be negative" }
    }
    val cleanIngredients = ingredients.map { it.copy(name = cleanName(it.name)) }
    cleanIngredients.forEach {
        require(it.name.isNotEmpty()) { "Every ingredient needs a name" }
        require(
            it.amount == null || (it.amount > 0 && it.amount.isFinite()),
        ) { "The amount of ${it.name} is not valid" }
    }
    return copy(
        name = cleanTitle,
        steps = steps.flatMap { it.lines() }.map { it.trim() }.filter { it.isNotEmpty() },
        ingredients = cleanIngredients,
    )
}
