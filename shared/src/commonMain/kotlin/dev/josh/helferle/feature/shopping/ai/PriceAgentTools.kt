package dev.josh.helferle.feature.shopping.ai

import dev.josh.helferle.core.ai.AgentTool
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.ai.agentTool
import dev.josh.helferle.core.ai.number
import dev.josh.helferle.core.ai.objectSchema
import dev.josh.helferle.core.ai.property
import dev.josh.helferle.core.ai.text
import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.domain.ShoppingItem
import dev.josh.helferle.feature.shopping.domain.ShoppingItemDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingUnit
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.domain.cleanName
import dev.josh.helferle.feature.shopping.domain.sameName
import dev.josh.helferle.feature.shopping.domain.validated
import dev.josh.helferle.feature.shopping.price.PriceIndex
import dev.josh.helferle.feature.shopping.price.estimatePrice
import dev.josh.helferle.feature.shopping.price.formatCents
import dev.josh.helferle.feature.shopping.price.listTotal
import dev.josh.helferle.feature.shopping.price.productGroups
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.roundToInt

private const val MAX_PRODUCTS = 120
private const val MAX_ESTIMATED = 100

/**
 * What the AI can know about prices. Read only: a list made from it is written by the shopping tools, with their
 * confirmation and undo. All sums are worked out here with the same estimator the list screen uses, so the model
 * never does the maths and its total is the one the user will see (ADR 0030).
 */
class PriceAgentTools(
    private val shopping: ShoppingUseCases,
) {
    // Not strict: the API allows only a limited number of strict tools per request, and these cannot change anything.
    val tools: List<AgentTool> = listOf(productsTool(), estimateTool())

    val instructions =
        "Prices: they come from the user's past purchases. For a shopping list within a budget, pick items from " +
            "prices_products, check them with prices_estimate and the budget, adjust until they fit, and only then " +
            "add them with shopping_add_items (open the shopping module too), under the same names and amounts you " +
            "estimated. If the items go onto an existing list, pass that list to prices_estimate, so what is already " +
            "on it counts. Never invent or add up prices yourself. An item without a known price (never bought yet) " +
            "still goes on the list when a meal needs it: leave some of the budget free for it and tell the user " +
            "that it is not in the total. Tell the user the estimated total."

    /** The shops a name stands for: the one with exactly this name, else all that contain it ("Lidl"). */
    private suspend fun shopsNamed(name: String): List<Shop> {
        val shops = shopping.observeShops().first()
        val exact = shops.filter { sameName(it.name, name) || sameName(it.label, name) }
        if (exact.isNotEmpty() || name.isBlank()) return exact
        return shops.filter { it.label.contains(name.trim(), ignoreCase = true) }
    }

    private suspend fun unknownShop(): ToolOutcome {
        val known = shopping.observeShops().first().joinToString(", ") { it.label }
        return ToolOutcome.Error("No shop with this name. Known shops: ${known.ifEmpty { "none" }}")
    }

    private fun productsTool() =
        agentTool(
            name = "prices_products",
            description =
                "Products the user has bought, most often bought first, with the last price paid. " +
                    "Use it to choose items for a list or to answer what something costs.",
            strict = false,
            properties = {
                property("search", "string", "Only products whose name or group contains this. Leave out for all.")
                property("shop", "string", "Only prices from this shop. Leave out for all shops.")
            },
        ) { input ->
            val shopIds =
                input.text("shop")?.let { name ->
                    shopsNamed(name).map { it.id }.ifEmpty { return@agentTool unknownShop() }
                }
            val search = input.text("search")?.trim().orEmpty()
            val book = shopping.observePriceBook().first()
            val prices = book.prices.filter { shopIds == null || it.shopId in shopIds }
            val rows =
                productGroups(book.copy(prices = prices))
                    .flatMap { it.products }
                    .filter { it.latest != null }
                    .filter {
                        it.product.name.contains(search, ignoreCase = true) ||
                            it.product.group.contains(search, ignoreCase = true)
                    }.sortedWith(compareByDescending { it.prices.size })
            ToolOutcome.Data(
                buildJsonObject {
                    putJsonArray("shops") {
                        shopping.observeShops().first().forEach {
                            add(
                                kotlinx.serialization.json.JsonPrimitive(it.label),
                            )
                        }
                    }
                    putJsonArray("products") {
                        rows.take(MAX_PRODUCTS).forEach { row ->
                            val latest = row.latest!!
                            addJsonObject {
                                put("name", row.product.name)
                                put("group", row.product.group)
                                put("price", "${formatCents(latest.amountCents)} per ${latest.unit.label}")
                                row.product.packSize?.let { put("pack", "${it.amount.roundToInt()} ${it.unit.code}") }
                                put("times_bought", row.prices.size)
                                put("last_bought", latest.boughtOn.toString())
                            }
                        }
                    }
                    if (rows.size > MAX_PRODUCTS) put("more", rows.size - MAX_PRODUCTS)
                },
            )
        }

    private fun estimateTool() =
        agentTool(
            name = "prices_estimate",
            description =
                "What a shopping list would cost. Give items to price an idea, list to price an existing list, " +
                    "or both to see the list with these items on top. With budget_euros it says whether it fits.",
            strict = false,
            properties = {
                property("list", "string", "Name of an existing list.")
                putJsonObject("items") {
                    put("type", "array")
                    put(
                        "items",
                        objectSchema(required = listOf("name")) {
                            property("name", "string", "Item name without the amount.")
                            property("amount", "number", "How much. Leave out for one.")
                            property("unit", "string", "Leave out for pieces.", ShoppingUnit.entries.map { it.code })
                        },
                    )
                }
                property("shop", "string", "Use this shop's prices. Leave out for the list's shop, or all shops.")
                property("budget_euros", "number", "The most the user wants to spend, in euros.")
            },
        ) { input ->
            val listName = input.text("list")
            val list =
                listName?.let { wanted ->
                    shopping.observeLists().first().firstOrNull { sameName(it.name, wanted) }
                        ?: return@agentTool ToolOutcome.Error("No list with this name. Call shopping_lists.")
                }
            val book = shopping.observePriceBook().first()
            val named =
                input.text("shop")?.let { name -> shopsNamed(name).ifEmpty { return@agentTool unknownShop() } }
            // Of several shops with the name, the list's own one, else the one most is known about.
            val shop =
                if (named == null) {
                    list?.shop
                } else {
                    named.firstOrNull { it.id == list?.shop?.id }
                        ?: named.maxBy { candidate -> book.prices.count { it.shopId == candidate.id } }
                }
            val onList = list?.let { shopping.observeItems(it.id).first() }.orEmpty()
            val items = onList + draftItems(input)
            if (items.isEmpty()) return@agentTool ToolOutcome.Error("Nothing to price: give items or a list")
            require(items.size <= MAX_ESTIMATED) { "At most $MAX_ESTIMATED items" }

            val index = PriceIndex(book)
            val estimates = items.map { it to estimatePrice(it, shop?.id, index) }
            val total = listTotal(estimates.map { it.second })
            ToolOutcome.Data(
                buildJsonObject {
                    putJsonArray("items") {
                        estimates.forEach { (item, estimate) ->
                            addJsonObject {
                                put("name", item.name)
                                if (estimate == null) {
                                    put("price", "unknown")
                                } else {
                                    put("price", formatCents(estimate.lineCents))
                                    estimate.productName?.let { put("based_on", it) }
                                    if (estimate.otherShop) put("from_another_shop", true)
                                }
                            }
                        }
                    }
                    shop?.let { put("shop", it.label) }
                    put("total", formatCents(total.cents))
                    put("items_without_price", total.unknown)
                    input.number("budget_euros")?.let { euros ->
                        val left = (euros * 100).roundToInt() - total.cents
                        if (left >= 0) put("fits_with_left", formatCents(left)) else put("over_by", formatCents(-left))
                    }
                },
            )
        }
}

/** The items the model asks about, as shopping items that exist only for this estimate. */
private fun draftItems(input: JsonObject): List<ShoppingItem> =
    (input["items"] as? JsonArray).orEmpty().mapIndexed { index, element ->
        val entry = element as JsonObject
        val unit =
            entry.text("unit")?.let { code ->
                requireNotNull(ShoppingUnit.entries.firstOrNull { it.code == code }) { "Unknown unit $code" }
            } ?: ShoppingUnit.PCS
        val draft =
            ShoppingItemDraft(cleanName(entry.text("name").orEmpty()), entry.number("amount") ?: 1.0, unit).validated()
        ShoppingItem(
            id = "draft-$index",
            listId = "",
            name = draft.name,
            quantity = draft.quantity,
            unit = draft.unit,
            checkedAt = null,
            createdAt = 0,
            updatedAt = 0,
            deletedAt = null,
        )
    }
