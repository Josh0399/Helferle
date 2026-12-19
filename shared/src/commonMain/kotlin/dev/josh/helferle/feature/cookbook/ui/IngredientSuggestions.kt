package dev.josh.helferle.feature.cookbook.ui

/** A known food offered while an ingredient name is typed. [hint] is its nutrition per 100 g, as text. */
data class IngredientSuggestion(
    val name: String,
    val hint: String,
)

/**
 * Finds known foods for the text typed in an ingredient row. The cookbook does not know where they come from (own foods,
 * the BLS catalog), `App.kt` connects the two.
 */
fun interface IngredientSuggester {
    suspend fun suggest(query: String): List<IngredientSuggestion>

    companion object {
        val None = IngredientSuggester { emptyList() }
    }
}
