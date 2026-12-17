package dev.josh.helferle.feature.food.label

import dev.josh.helferle.core.ai.ToolSpec
import dev.josh.helferle.core.ai.number
import dev.josh.helferle.core.ai.objectSchema
import dev.josh.helferle.core.ai.property
import dev.josh.helferle.core.ai.text
import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmRequest
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.food.domain.FoodUnit
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject

private const val TOOL = "report_label"

private val SYSTEM =
    """
    You read the nutrition label of a food package from a picture and report the values printed for 100 g or 100 ml.
    Never report values per portion, never calculate or guess. A value that is not printed or that you cannot read is
    -1. A printed 0 is 0, and a value printed as "less than" (such as <0,1 g) is 0. Never add decimals that are not
    printed. The g after a number is the unit: never read it as the digit 9 ("3 g" is 3, not 39). Check your reading
    against the calories: about 4 kcal per gram of protein or carbs and 9 per gram of fat.
    If the picture shows no nutrition label, report -1 for everything. Answer by calling the tool once.
    """.trimIndent()

private val SPEC =
    ToolSpec(
        name = TOOL,
        description = "Reports the values of one nutrition label, per 100 g or 100 ml.",
        inputSchema =
            objectSchema(required = listOf("kcal", "protein", "carbs", "fat", "unit")) {
                property("kcal", "number", "Calories in kcal, -1 if unknown.")
                property("protein", "number", "Protein in grams, -1 if unknown.")
                property("carbs", "number", "Carbohydrates in grams, -1 if unknown.")
                property("fat", "number", "Fat in grams, -1 if unknown.")
                property("unit", "string", "What the values are for.", listOf("g", "ml", "unknown"))
            },
    )

/** Sends a label photo to Claude with the user's own key (ADR 0035). */
class ClaudeLabelReader(
    private val llm: LlmProvider,
    private val loadImages: suspend (String) -> List<ByteArray>,
    private val isAvailable: () -> Boolean,
) {
    val available: Boolean get() = isAvailable()

    /** Null if nothing could be asked or there was no usable answer. Sends nothing while not [available]. */
    suspend fun read(file: String): LabelValues? {
        if (!available) return null
        val images =
            try {
                loadImages(file)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return null
            }
        if (images.isEmpty()) return null
        val result =
            llm.reply(
                LlmRequest(
                    system = SYSTEM,
                    messages = listOf(LlmMessage.Pictures(images, "Report this nutrition label.")),
                    tools = listOf(SPEC),
                    forceTool = TOOL,
                ),
            )
        if (result !is LlmResult.Success) return null
        return result.toolCalls
            .firstOrNull { it.name == TOOL }
            ?.input
            ?.let(::parse)
    }

    private fun parse(input: JsonObject): LabelValues {
        fun value(
            name: String,
            max: Double,
        ) = input.number(name)?.takeIf { it in 0.0..max }

        return LabelValues(
            kcal = value("kcal", 1000.0),
            protein = value("protein", 100.0),
            carbs = value("carbs", 100.0),
            fat = value("fat", 100.0),
            unit = listOf(FoodUnit.G, FoodUnit.ML).firstOrNull { it.code == input.text("unit") },
        )
    }
}
