package dev.josh.helferle.feature.shopping.data

import dev.josh.helferle.core.ai.ToolSpec
import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmRequest
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.domain.LlmRole
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PackUnit
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.LineBucket
import dev.josh.helferle.feature.shopping.receipt.ReceiptTidier
import dev.josh.helferle.feature.shopping.receipt.TidyInput
import dev.josh.helferle.feature.shopping.receipt.TidyProposal
import dev.josh.helferle.feature.shopping.receipt.TidyResult
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val TOOL = "sort_receipt_lines"
private const val MAX_GROUPS = 60

private val SYSTEM =
    """
    You sort the lines of a German supermarket receipt for a shopping price book.
    The lines were read from a screenshot or photo, so names can be abbreviated or have small reading errors.
    For every line choose one bucket:
    - keep: the printed name is already a readable product name.
    - tidy: the name is abbreviated or damaged. Give a short, clean German product name (keep the brand and the
      variant, drop pack sizes and percentages from the name), and a group.
    - drop: not a product that should be remembered (deposit, bag fee, a leftover of a discount line).
    A group is a plain German noun for what the product is ("Milch", "Skyr", "Tomaten"). If one of the known groups
    fits, use it exactly. Otherwise make a short generic one, never the printed name or a brand. Leave the group
    empty for keep and drop lines.
    pack_amount and pack_unit (g or ml) say what ONE piece holds, but only when the line or your certain knowledge
    of the product tells you ("Skyr 450g" is 450 g). Never guess: use pack_amount 0 and pack_unit "none" if unsure,
    and for goods sold by weight or volume. Answer by calling the tool once with one entry for every line index.
    """.trimIndent()

private val SPEC =
    ToolSpec(
        name = TOOL,
        description = "Files every receipt line into the bucket keep, tidy or drop.",
        inputSchema =
            buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("lines") {
                        put("type", "array")
                        putJsonObject("items") {
                            put("type", "object")
                            putJsonObject("properties") {
                                putJsonObject("index") { put("type", "integer") }
                                putJsonObject("bucket") {
                                    put("type", "string")
                                    putJsonArray("enum") {
                                        add("keep")
                                        add("tidy")
                                        add("drop")
                                    }
                                }
                                putJsonObject("name") { put("type", "string") }
                                putJsonObject("group") { put("type", "string") }
                                putJsonObject("pack_amount") { put("type", "number") }
                                putJsonObject("pack_unit") {
                                    put("type", "string")
                                    putJsonArray("enum") {
                                        add("g")
                                        add("ml")
                                        add("none")
                                    }
                                }
                            }
                            putJsonArray("required") {
                                listOf("index", "bucket", "name", "group", "pack_amount", "pack_unit").forEach(::add)
                            }
                            put("additionalProperties", false)
                        }
                    }
                }
                putJsonArray("required") { add("lines") }
                put("additionalProperties", false)
            },
    )

/**
 * Asks Claude (the user's own key, only when AI is switched on) to file receipt lines into keep, tidy and drop.
 * It sends the printed names, units, prices and the user's group names, nothing else (ADR 0026).
 * [available] says whether AI is on and a key exists.
 */
class ClaudeReceiptTidier(
    private val llm: LlmProvider,
    private val available: () -> Boolean,
) : ReceiptTidier {
    override suspend fun sort(
        lines: List<TidyInput>,
        knownGroups: List<String>,
    ): TidyResult {
        if (!available()) return TidyResult.Off
        if (lines.isEmpty()) return TidyResult.Sorted(emptyList())
        val result =
            llm.reply(
                LlmRequest(
                    system = SYSTEM,
                    messages = listOf(LlmMessage.Chat(LlmRole.USER, prompt(lines, knownGroups))),
                    tools = listOf(SPEC),
                    forceTool = TOOL,
                ),
            )
        return when (result) {
            is LlmResult.Failure -> {
                TidyResult.Unavailable(failureText(result.kind))
            }

            is LlmResult.Success -> {
                val input = result.toolCalls.firstOrNull { it.name == TOOL }?.input
                if (input == null) {
                    TidyResult.Unavailable("The AI gave no answer, so the lines stay as printed.")
                } else {
                    TidyResult.Sorted(parseProposals(input, lines.size))
                }
            }
        }
    }

    private fun prompt(
        lines: List<TidyInput>,
        knownGroups: List<String>,
    ): String =
        buildString {
            appendLine("Known groups: " + knownGroups.take(MAX_GROUPS).joinToString(", ").ifBlank { "(none yet)" })
            appendLine("Lines (index | printed name | price):")
            lines.forEach { line ->
                val unit = if (line.unit == PriceUnit.PIECE) "piece" else line.unit.label
                appendLine("${line.index} | ${line.name} | ${line.unitCents} cents per $unit")
            }
        }

    private fun failureText(kind: LlmFailure): String =
        when (kind) {
            LlmFailure.NO_KEY, LlmFailure.UNAUTHORIZED -> "The AI key was not accepted, so the lines stay as printed."
            LlmFailure.NETWORK -> "No connection to the AI, so the lines stay as printed."
            LlmFailure.RATE_LIMITED, LlmFailure.OVERLOADED -> "The AI is busy, so the lines stay as printed."
            LlmFailure.REFUSED, LlmFailure.OTHER -> "The AI could not sort this receipt, so the lines stay as printed."
        }
}

/** Reads the tool input. Entries with a bad index or bucket are skipped; the line then stays as printed. */
internal fun parseProposals(
    input: JsonObject,
    lineCount: Int,
): List<TidyProposal> {
    val entries = (input["lines"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    return entries
        .mapNotNull { entry ->
            val index = (entry["index"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            if (index !in 0 until lineCount) return@mapNotNull null
            val bucket =
                when ((entry["bucket"] as? JsonPrimitive)?.contentOrNull) {
                    "keep" -> LineBucket.KEEP
                    "tidy" -> LineBucket.TIDY
                    "drop" -> LineBucket.DROP
                    else -> return@mapNotNull null
                }
            TidyProposal(
                index = index,
                bucket = bucket,
                name = (entry["name"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                group = (entry["group"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                packSize =
                    PackSize.of(
                        (entry["pack_amount"] as? JsonPrimitive)?.doubleOrNull,
                        PackUnit.fromCode((entry["pack_unit"] as? JsonPrimitive)?.contentOrNull),
                    ),
            )
        }.distinctBy { it.index }
}
