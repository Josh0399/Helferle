package dev.josh.helferle.feature.cookbook.importer

import dev.josh.helferle.feature.cookbook.domain.DEFAULT_SERVINGS
import dev.josh.helferle.feature.cookbook.domain.Ingredient
import dev.josh.helferle.feature.cookbook.domain.Nutrition
import dev.josh.helferle.feature.cookbook.domain.RecipeDraft
import dev.josh.helferle.feature.cookbook.domain.RecipeUnit
import dev.josh.helferle.feature.cookbook.domain.SERVINGS_RANGE
import dev.josh.helferle.feature.cookbook.domain.validated
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.math.roundToInt

// Most recipe sites describe their recipe for search engines as schema.org data in the page (JSON-LD). Reading it needs
// no AI and sends nothing anywhere (ADR 0041).

private val LD_BLOCK =
    Regex(
        "<script[^>]*type\\s*=\\s*[\"']application/ld\\+json[\"'][^>]*>(.*?)</script\\s*>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
private val LENIENT = Json { isLenient = true }

private const val KJ_PER_KCAL = 4.184
private const val MINUTES_PER_HOUR = 60
private const val MINUTES_PER_DAY = 24 * 60
private const val HALF_MINUTE = 30

/**
 * The recipe a page describes as JSON-LD, or null if it has none that is usable: it needs a name and at least an
 * ingredient or a step. The result passed the same rules as an edited recipe.
 */
fun recipeFromHtml(html: String): RecipeDraft? =
    LD_BLOCK
        .findAll(html)
        .mapNotNull { block -> runCatching { LENIENT.parseToJsonElement(block.groupValues[1].trim()) }.getOrNull() }
        .mapNotNull(::findRecipe)
        .mapNotNull { runCatching { toDraft(it) }.getOrNull() }
        .firstOrNull()

private fun findRecipe(element: JsonElement): JsonObject? =
    when (element) {
        is JsonArray -> {
            element.firstNotNullOfOrNull(::findRecipe)
        }

        is JsonObject -> {
            if (isRecipe(element)) {
                element
            } else {
                listOf("@graph", "mainEntity", "mainEntityOfPage").firstNotNullOfOrNull { key ->
                    element[key]?.let(::findRecipe)
                }
            }
        }

        else -> {
            null
        }
    }

private fun isRecipe(node: JsonObject): Boolean {
    val type = node["@type"]
    val names = if (type is JsonArray) type.mapNotNull { text(it) } else listOfNotNull(text(type))
    return names.any { it.substringAfterLast('/').equals("Recipe", ignoreCase = true) }
}

private fun toDraft(node: JsonObject): RecipeDraft? {
    val steps = steps(node["recipeInstructions"])
    val ingredients = list(node["recipeIngredient"] ?: node["ingredients"]).map(::parseIngredientLine)
    if (ingredients.isEmpty() && steps.isEmpty()) return null
    val draft =
        RecipeDraft(
            name = text(node["name"]).orEmpty(),
            servings = servings(node["recipeYield"]),
            minutes = minutes(node),
            steps = steps,
            nutrition = nutrition(node["nutrition"] as? JsonObject),
            ingredients = ingredients,
        )
    return draft.validated()
}

private fun text(element: JsonElement?): String? =
    (element as? JsonPrimitive)?.contentOrNull?.let(::plainText)?.takeIf { it.isNotEmpty() }

/** One text or a list of texts, as the page wrote it. */
private fun list(element: JsonElement?): List<String> =
    when (element) {
        is JsonArray -> element.flatMap(::list)
        else -> listOfNotNull(text(element))
    }

private val STEP_NUMBER = Regex("^\\d+\\s*[.)]\\s+")

/** Instructions are a text, a list of texts, steps (HowToStep) or sections of steps (HowToSection). */
private fun steps(element: JsonElement?): List<String> =
    when (element) {
        null -> {
            emptyList()
        }

        is JsonArray -> {
            element.flatMap(::steps)
        }

        is JsonObject -> {
            val inner = element["itemListElement"]
            if (inner !=
                null
            ) {
                steps(inner)
            } else {
                listOfNotNull(text(element["text"] ?: element["name"])).map(::unnumbered)
            }
        }

        is JsonPrimitive -> {
            // One long text may hold several lines, which are the steps.
            val raw = element.contentOrNull.orEmpty().replace(Regex("(?i)<br\\s*/?>|</p>|</li>"), "\n")
            raw
                .lines()
                .map { plainText(it) }
                .filter { it.isNotEmpty() }
                .map(::unnumbered)
        }
    }

private fun unnumbered(step: String): String = step.replace(STEP_NUMBER, "")

private val DIGITS = Regex("\\d+")

private fun servings(element: JsonElement?): Int {
    val number = list(element).firstNotNullOfOrNull { DIGITS.find(it)?.value?.toIntOrNull() }
    return number?.takeIf { it in SERVINGS_RANGE } ?: DEFAULT_SERVINGS
}

private val DURATION = Regex("^P(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?$", RegexOption.IGNORE_CASE)

/** Minutes of an ISO 8601 duration such as PT1H30M, or null. */
internal fun durationMinutes(text: String?): Int? {
    val match = DURATION.find(text?.trim().orEmpty()) ?: return null

    fun part(index: Int) = match.groupValues[index].toIntOrNull() ?: 0
    val seconds = part(4)
    val total =
        part(1) * MINUTES_PER_DAY + part(2) * MINUTES_PER_HOUR + part(3) + if (seconds >= HALF_MINUTE) 1 else 0
    return total.takeIf { it > 0 }
}

/** The total time, or preparing plus cooking. */
private fun minutes(node: JsonObject): Int? =
    durationMinutes(text(node["totalTime"]))
        ?: listOf("prepTime", "cookTime")
            .mapNotNull { durationMinutes(text(node[it])) }
            .takeIf { it.isNotEmpty() }
            ?.sum()

private val NUMBER = Regex("\\d+(?:[.,]\\d+)?")

private fun firstNumber(text: String?): Double? =
    text?.let {
        NUMBER
            .find(it)
            ?.value
            ?.replace(',', '.')
            ?.toDoubleOrNull()
    }

private fun nutrition(node: JsonObject?): Nutrition {
    if (node == null) return Nutrition()
    val calories = text(node["calories"])
    val kcal =
        firstNumber(calories)?.let { value ->
            // Some sites give kilojoules.
            if (calories!!.contains("kj", ignoreCase = true) && !calories.contains("kcal", ignoreCase = true)) {
                value / KJ_PER_KCAL
            } else {
                value
            }
        }

    fun grams(key: String) = firstNumber(text(node[key]))?.roundToInt()
    return Nutrition(
        kcal = kcal?.roundToInt(),
        protein = grams("proteinContent"),
        carbs = grams("carbohydrateContent"),
        fat = grams("fatContent"),
    )
}

// Ingredient lines ---------------------------------------------------------------------------------------------

private val FRACTIONS = mapOf('½' to 0.5, '¼' to 0.25, '¾' to 0.75, '⅓' to 1.0 / 3, '⅔' to 2.0 / 3, '⅛' to 0.125)
private val MIXED = Regex("^(\\d+)\\s+(\\d+)/(\\d+)")
private val FRACTION = Regex("^(\\d+)/(\\d+)")
private val WITH_SYMBOL = Regex("^(\\d+)?\\s?([½¼¾⅓⅔⅛])")
private val DECIMAL = Regex("^\\d+(?:[.,]\\d+)?")
private val RANGE_END = Regex("^\\s*[-–]\\s*\\d+(?:[.,]\\d+)?(?:\\s+\\d+/\\d+|/\\d+)?")
private val APPROX = Regex("^(?:ca\\.?|etwa|circa|about|approx\\.?)\\s+", RegexOption.IGNORE_CASE)
private val UNIT_WORD = Regex("^([A-Za-zÄÖÜäöüß]+\\.?)(?=\\s|$)")

private val UNITS =
    mapOf(
        "g" to RecipeUnit.G,
        "gr" to RecipeUnit.G,
        "gramm" to RecipeUnit.G,
        "gram" to RecipeUnit.G,
        "grams" to RecipeUnit.G,
        "kg" to RecipeUnit.KG,
        "kilo" to RecipeUnit.KG,
        "ml" to RecipeUnit.ML,
        "l" to RecipeUnit.L,
        "liter" to RecipeUnit.L,
        "litre" to RecipeUnit.L,
        "el" to RecipeUnit.TABLESPOON,
        "essl" to RecipeUnit.TABLESPOON,
        "esslöffel" to RecipeUnit.TABLESPOON,
        "tbsp" to RecipeUnit.TABLESPOON,
        "tablespoon" to RecipeUnit.TABLESPOON,
        "tablespoons" to RecipeUnit.TABLESPOON,
        "tl" to RecipeUnit.TEASPOON,
        "teel" to RecipeUnit.TEASPOON,
        "teelöffel" to RecipeUnit.TEASPOON,
        "tsp" to RecipeUnit.TEASPOON,
        "teaspoon" to RecipeUnit.TEASPOON,
        "teaspoons" to RecipeUnit.TEASPOON,
        "prise" to RecipeUnit.PINCH,
        "prisen" to RecipeUnit.PINCH,
        "pinch" to RecipeUnit.PINCH,
        "pck" to RecipeUnit.PACK,
        "pckg" to RecipeUnit.PACK,
        "pkg" to RecipeUnit.PACK,
        "päckchen" to RecipeUnit.PACK,
        "packung" to RecipeUnit.PACK,
        "pack" to RecipeUnit.PACK,
        "package" to RecipeUnit.PACK,
        "stk" to RecipeUnit.PCS,
        "stück" to RecipeUnit.PCS,
        "pcs" to RecipeUnit.PCS,
        "piece" to RecipeUnit.PCS,
        "pieces" to RecipeUnit.PCS,
    )

/** A number at the start of [text] and how many characters it takes, for "2", "1,5", "1/2", "1 1/2" and "1½". */
private fun leadingNumber(text: String): Pair<Double, Int>? {
    MIXED.find(text)?.let {
        val (whole, top, bottom) = it.destructured
        val divisor = bottom.toDouble()
        if (divisor > 0) return whole.toDouble() + top.toDouble() / divisor to it.value.length
    }
    FRACTION.find(text)?.let {
        val (top, bottom) = it.destructured
        val divisor = bottom.toDouble()
        if (divisor > 0) return top.toDouble() / divisor to it.value.length
    }
    WITH_SYMBOL.find(text)?.let {
        val whole = it.groupValues[1].toDoubleOrNull() ?: 0.0
        return whole + (FRACTIONS[it.groupValues[2].single()] ?: 0.0) to it.value.length
    }
    return DECIMAL.find(text)?.let { it.value.replace(',', '.').toDouble() to it.value.length }
}

/**
 * One line such as "200 g Mehl", "2 EL Öl", "1 1/2 cups sugar" or "Salz" as an ingredient. A range ("2-3") takes its
 * first number. A word after the number that is not one of the app's units stays in the name ("2 Zwiebeln" is 2 pieces
 * of "Zwiebeln"), so nothing is lost or turned into a wrong unit. A line without a number has no amount.
 */
internal fun parseIngredientLine(line: String): Ingredient {
    val whole = plainText(line)
    var rest = whole.replace(APPROX, "")
    val (amount, used) = leadingNumber(rest) ?: return Ingredient(whole)
    rest = rest.substring(used)
    RANGE_END.find(rest)?.let { rest = rest.substring(it.value.length) }
    rest = rest.trimStart()
    var unit = RecipeUnit.PCS
    UNIT_WORD.find(rest)?.let { word ->
        val known = UNITS[word.groupValues[1].trimEnd('.').lowercase()]
        if (known != null) {
            unit = known
            rest = rest.substring(word.value.length).trimStart()
        }
    }
    val name = rest.replace(Regex("^(?:von|of)\\s+", RegexOption.IGNORE_CASE), "").trim().trimStart('-', ' ')
    if (name.isEmpty() || amount <= 0) return Ingredient(whole)
    return Ingredient(name, amount, unit)
}
