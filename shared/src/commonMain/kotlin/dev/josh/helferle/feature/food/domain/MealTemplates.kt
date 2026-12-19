package dev.josh.helferle.feature.food.domain

import dev.josh.helferle.feature.shopping.domain.cleanName
import kotlinx.datetime.LocalDate

const val MAX_TEMPLATE_ITEMS = 60
const val MAX_TEMPLATE_NAME = 80

/** One product of a [MealTemplate], with the amount and the values for exactly that amount. */
data class TemplateItem(
    val name: String,
    val amount: Double,
    val unit: FoodUnit,
    val values: FoodValues,
    val source: FoodSource? = null,
    val estimated: Boolean = false,
) {
    /** The entry to log. A different [amount] scales the values in proportion. */
    fun toEntry(
        day: LocalDate,
        meal: Meal,
        amount: Double = this.amount,
    ): EntryDraft = EntryDraft(day, meal, name, amount, unit, values * (amount / this.amount), source, estimated)
}

/** A saved group of products, for example "Oats with milk and fruit". Logging it adds one line per item. */
data class MealTemplate(
    val id: String,
    val name: String,
    val items: List<TemplateItem>,
)

fun EntryDraft.toTemplateItem(): TemplateItem = TemplateItem(name, amount, unit, values, source, estimated)

fun List<TemplateItem>.templateTotal(): FoodValues = fold(FoodValues(0.0)) { sum, item -> sum + item.values }

fun List<EntryDraft>.draftTotal(): FoodValues = fold(FoodValues(0.0)) { sum, draft -> sum + draft.values }

/** Checks the name and every item with the rules of a logged entry. */
fun validatedTemplate(
    name: String,
    items: List<TemplateItem>,
): Pair<String, List<TemplateItem>> {
    val cleanTitle = cleanName(name)
    require(cleanTitle.isNotEmpty()) { "A meal needs a name" }
    require(cleanTitle.length <= MAX_TEMPLATE_NAME) { "This name is too long" }
    require(items.size in 1..MAX_TEMPLATE_ITEMS) { "A meal needs between 1 and $MAX_TEMPLATE_ITEMS products" }
    val checked =
        items.map {
            val entry = it.toEntry(LocalDate(2000, 1, 1), Meal.SNACK).validated()
            TemplateItem(entry.name, entry.amount, entry.unit, entry.values, entry.source, entry.estimated)
        }
    return cleanTitle to checked
}
