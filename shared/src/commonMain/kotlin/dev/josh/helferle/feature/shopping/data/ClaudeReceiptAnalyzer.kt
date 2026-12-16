package dev.josh.helferle.feature.shopping.data

import dev.josh.helferle.core.ai.ToolSpec
import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmRequest
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.shopping.domain.ShopChain
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PackUnit
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.AnalyzeResult
import dev.josh.helferle.feature.shopping.receipt.LineBucket
import dev.josh.helferle.feature.shopping.receipt.ParsedReceipt
import dev.josh.helferle.feature.shopping.receipt.ReceiptAnalyzer
import dev.josh.helferle.feature.shopping.receipt.ReceiptLine
import dev.josh.helferle.feature.shopping.receipt.TidyProposal
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TOOL = "report_receipt"
private const val MAX_GROUPS = 60

// A long receipt is a long answer, and pictures take the model longer than text.
private const val MAX_TOKENS = 16_000
private const val TIMEOUT_MILLIS = 180_000L

private val SYSTEM =
    """
    You read a German supermarket receipt from a picture and report what is printed on it. The pictures are one
    receipt from top to bottom. A long receipt comes in several pictures that overlap a little: report a line that
    shows in two pictures once.
    Rules:
    - All money is in cents as integers: 1,99 is 199.
    - One entry in lines per bought product, in printed order. name is the product name exactly as printed,
      abbreviations included, without price or tax letter. Do not expand or translate it.
    - gross_cents is the line's amount before discounts. discount_cents is what was taken off this product by
      discount lines below it, as a positive number, 0 if none.
    - unit is kg or l for goods sold by weight or volume, otherwise piece. quantity is the number of pieces, kg or
      litres. unit_cents is the regular price of one piece, kg or litre.
    - Deposit (Pfand) and returned bottles (Leergut) are not lines. Report their sum in deposit_cents, negative when
      more was returned than paid.
    - total_cents is the printed amount to pay. Never calculate it from the lines.
    - date is the purchase date as YYYY-MM-DD. postal_code and city are those of the shop.
    - Never guess. What you cannot read is an empty string or 0, and a line without a readable amount is left out.
      If the picture is not a receipt, report no lines.
    Also file every line for a shopping price book, in bucket:
    - keep: the printed name is already a readable product name.
    - tidy: the name is abbreviated. Give clean_name, a short, clean German product name (keep the brand and the
      variant, drop pack sizes and percentages), and a group.
    - drop: not a product that should be remembered (a bag fee, for example).
    A group is a plain German noun for what the product is ("Milch", "Skyr", "Tomaten"). If one of the known groups
    fits, use it exactly. Otherwise make a short generic one, never the printed name or a brand. clean_name and group
    are empty for keep and drop lines. pack_amount and pack_unit (g or ml) say what ONE piece holds, but only when the
    receipt or your certain knowledge of the product tells you. Never guess: use pack_amount 0 and pack_unit "none" if
    unsure, and for goods sold by weight or volume.
    Answer by calling the tool once.
    """.trimIndent()

private fun JsonObjectBuilder.field(
    name: String,
    type: String,
) = putJsonObject(name) { put("type", type) }

private val SPEC =
    ToolSpec(
        name = TOOL,
        description = "Reports the content of one receipt.",
        inputSchema =
            buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    field("date", "string")
                    field("postal_code", "string")
                    field("city", "string")
                    putJsonObject("chain") {
                        put("type", "string")
                        putJsonArray("enum") {
                            ShopChain.entries.forEach { add(it.code) }
                        }
                    }
                    field("total_cents", "integer")
                    field("deposit_cents", "integer")
                    putJsonObject("lines") {
                        put("type", "array")
                        putJsonObject("items") {
                            put("type", "object")
                            putJsonObject("properties") {
                                field("name", "string")
                                putJsonObject("unit") {
                                    put("type", "string")
                                    putJsonArray("enum") {
                                        add("piece")
                                        add("kg")
                                        add("l")
                                    }
                                }
                                field("quantity", "number")
                                field("unit_cents", "integer")
                                field("gross_cents", "integer")
                                field("discount_cents", "integer")
                                putJsonObject("bucket") {
                                    put("type", "string")
                                    putJsonArray("enum") {
                                        add("keep")
                                        add("tidy")
                                        add("drop")
                                    }
                                }
                                field("clean_name", "string")
                                field("group", "string")
                                field("pack_amount", "number")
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
                                listOf(
                                    "name",
                                    "unit",
                                    "quantity",
                                    "unit_cents",
                                    "gross_cents",
                                    "discount_cents",
                                    "bucket",
                                    "clean_name",
                                    "group",
                                    "pack_amount",
                                    "pack_unit",
                                ).forEach(::add)
                            }
                            put("additionalProperties", false)
                        }
                    }
                }
                putJsonArray("required") {
                    listOf("date", "postal_code", "city", "chain", "total_cents", "deposit_cents", "lines")
                        .forEach(::add)
                }
                put("additionalProperties", false)
            },
    )

/**
 * Sends the receipt picture to Claude with the user's own key and turns the answer into the same [ParsedReceipt]
 * the parsers produce, so review, balance check and saving stay as they are (ADR 0029).
 * [loadImages] returns the picture as upright JPEG slices, top to bottom.
 */
class ClaudeReceiptAnalyzer(
    private val llm: LlmProvider,
    private val loadImages: suspend (String) -> List<ByteArray>,
    private val isAvailable: () -> Boolean,
) : ReceiptAnalyzer {
    override val available: Boolean get() = isAvailable()

    override suspend fun analyze(
        file: String,
        knownGroups: List<String>,
    ): AnalyzeResult {
        if (!available) return AnalyzeResult.Failed("AI is off.")
        val images =
            try {
                loadImages(file)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
        if (images.isEmpty()) return AnalyzeResult.Failed("The picture could not be opened for the AI.")
        val result =
            llm.reply(
                LlmRequest(
                    system = SYSTEM,
                    messages =
                        listOf(
                            LlmMessage.Pictures(
                                images,
                                "Report this receipt. Known groups: " +
                                    knownGroups.take(MAX_GROUPS).joinToString(", ").ifBlank { "(none yet)" },
                            ),
                        ),
                    tools = listOf(SPEC),
                    forceTool = TOOL,
                    maxTokens = MAX_TOKENS,
                    timeoutMillis = TIMEOUT_MILLIS,
                ),
            )
        return when (result) {
            is LlmResult.Failure -> {
                AnalyzeResult.Failed(failureText(result.kind))
            }

            is LlmResult.Success -> {
                val input = result.toolCalls.firstOrNull { it.name == TOOL }?.input
                if (input == null) {
                    AnalyzeResult.Failed("The AI gave no complete answer.")
                } else {
                    AnalyzeResult.Read(parseAnalyzedReceipt(input))
                }
            }
        }
    }

    private fun failureText(kind: LlmFailure): String =
        when (kind) {
            LlmFailure.NO_KEY, LlmFailure.UNAUTHORIZED -> "The AI key was not accepted."
            LlmFailure.NETWORK -> "No connection to the AI."
            LlmFailure.RATE_LIMITED, LlmFailure.OVERLOADED -> "The AI is busy."
            LlmFailure.REFUSED, LlmFailure.OTHER -> "The AI could not read this receipt."
        }
}

/** Reads the tool input. A line without a name or an amount is skipped; the balance check then shows the gap. */
internal fun parseAnalyzedReceipt(input: JsonObject): ParsedReceipt {
    fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()

    fun JsonObject.int(name: String) = (this[name] as? JsonPrimitive)?.intOrNull ?: 0

    val lines =
        (input["lines"] as? JsonArray).orEmpty().mapNotNull { element ->
            val line = element as? JsonObject ?: return@mapNotNull null
            val name = line.text("name")
            val gross = line.int("gross_cents")
            if (name.isEmpty() || gross <= 0) return@mapNotNull null
            val quantity = (line["quantity"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 } ?: 1.0
            ReceiptLine(
                name = name,
                quantity = quantity,
                unit =
                    when (line.text("unit")) {
                        "kg" -> PriceUnit.KG
                        "l" -> PriceUnit.L
                        else -> PriceUnit.PIECE
                    },
                unitCents = line.int("unit_cents").takeIf { it > 0 } ?: (gross / quantity).roundToInt(),
                grossCents = gross,
                discountCents = abs(line.int("discount_cents")),
                suggested = line.suggestion(),
            )
        }
    return ParsedReceipt(
        boughtOn = runCatching { LocalDate.parse(input.text("date")) }.getOrNull(),
        postalCode = input.text("postal_code").takeIf { code -> code.length == 5 && code.all(Char::isDigit) },
        totalCents = input.int("total_cents").takeIf { it > 0 },
        lines = lines,
        depositCents = input.int("deposit_cents"),
        city = input.text("city").ifEmpty { null },
        chain = ShopChain.entries.firstOrNull { it.code == input.text("chain") && it != ShopChain.OTHER },
    )
}

/** How the model filed a line, or null if it did not say, so the line is sorted by the tidier instead. */
private fun JsonObject.suggestion(): TidyProposal? {
    fun text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
    val bucket =
        when (text("bucket")) {
            "keep" -> LineBucket.KEEP
            "tidy" -> LineBucket.TIDY
            "drop" -> LineBucket.DROP
            else -> return null
        }
    return TidyProposal(
        index = 0,
        bucket = bucket,
        name = text("clean_name"),
        group = text("group"),
        packSize =
            PackSize.of(
                (this["pack_amount"] as? JsonPrimitive)?.doubleOrNull,
                PackUnit.fromCode(text("pack_unit")),
            ),
    )
}
