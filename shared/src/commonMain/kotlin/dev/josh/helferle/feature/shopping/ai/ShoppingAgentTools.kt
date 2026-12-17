package dev.josh.helferle.feature.shopping.ai

import dev.josh.helferle.core.ai.ActionHandler
import dev.josh.helferle.core.ai.AgentTool
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.ai.actionHandler
import dev.josh.helferle.core.ai.agentTool
import dev.josh.helferle.core.ai.flag
import dev.josh.helferle.core.ai.number
import dev.josh.helferle.core.ai.objectSchema
import dev.josh.helferle.core.ai.property
import dev.josh.helferle.core.ai.proposedAction
import dev.josh.helferle.core.ai.text
import dev.josh.helferle.feature.shopping.domain.AddedItem
import dev.josh.helferle.feature.shopping.domain.ItemState
import dev.josh.helferle.feature.shopping.domain.ShoppingItem
import dev.josh.helferle.feature.shopping.domain.ShoppingItemDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingList
import dev.josh.helferle.feature.shopping.domain.ShoppingUnit
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.domain.cleanName
import dev.josh.helferle.feature.shopping.domain.formatAmount
import dev.josh.helferle.feature.shopping.domain.formatQuantity
import dev.josh.helferle.feature.shopping.domain.sameName
import dev.josh.helferle.feature.shopping.domain.validated
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val MAX_LISTED = 100
private const val MAX_ITEMS_PER_CALL = 50

private const val ADD = "shopping_add_items"
private const val UPDATE = "shopping_update_item"
private const val CHECK = "shopping_check"
private const val DELETE = "shopping_delete_item"

private val UNIT_CODES = ShoppingUnit.entries.map { it.code }

/** One entry of an add call. */
private data class NewItem(
    val name: String,
    val quantity: Double?,
    val unit: ShoppingUnit?,
)

/**
 * What the AI can do with shopping lists. Everything goes through [ShoppingUseCases] (ADR 0005).
 * "Shopping done", deleting lists and anything permanent are not offered (ADR 0006).
 */
class ShoppingAgentTools(
    private val shopping: ShoppingUseCases,
) {
    val tools: List<AgentTool> =
        listOf(listsTool(), itemsTool(), historyTool(), addTool(), updateTool(), checkTool(), deleteTool())

    val handlers: List<ActionHandler> = listOf(addHandler(), updateHandler(), checkHandler(), deleteHandler())

    val instructions =
        "Shopping lists: add all items for one list in one shopping_add_items call; a name that is " +
            "already on the list raises its amount. shopping_history shows what was bought before: use " +
            "those names when the user clearly means them. To get a deleted item back, add its name " +
            "again. You cannot finish a shopping trip, delete lists or empty the trash."

    private suspend fun lists(): List<ShoppingList> = shopping.observeLists().first()

    private suspend fun listNamed(name: String?): ShoppingList? =
        name?.let { wanted -> lists().firstOrNull { sameName(it.name, wanted) } }

    private suspend fun items(listId: String): List<ShoppingItem> = shopping.observeItems(listId).first()

    private suspend fun find(id: String?): ShoppingItem? =
        lists().firstNotNullOfOrNull { list -> items(list.id).firstOrNull { it.id == id } }

    private suspend fun require(id: String?): ShoppingItem =
        requireNotNull(find(id)) { "This item is not on a list any more" }

    // Tools ------------------------------------------------------------------

    private fun listsTool() =
        agentTool(
            name = "shopping_lists",
            description = "Lists the user's shopping lists, with the shop of each list if it has one.",
            properties = {},
        ) {
            ToolOutcome.Data(
                buildJsonObject {
                    putJsonArray("lists") {
                        lists().forEach { list ->
                            addJsonObject {
                                put("name", list.name)
                                put("open", list.openCount)
                                put("in_cart", list.checkedCount)
                                list.shop?.let { shop ->
                                    put("shop", shop.name)
                                    shop.postalCode?.let { put("postal_code", it) }
                                }
                            }
                        }
                    }
                },
            )
        }

    private fun itemsTool() =
        agentTool(
            name = "shopping_items",
            description = "The items on one shopping list, with their ids. Call it before changing an item.",
            required = listOf("list"),
            properties = { property("list", "string", "Name of the list.") },
        ) { input ->
            val list = listNamed(input.text("list")) ?: return@agentTool unknownList()
            ToolOutcome.Data(
                buildJsonObject {
                    putJsonArray("items") {
                        items(list.id).take(MAX_LISTED).forEach { item ->
                            addJsonObject {
                                put("id", item.id)
                                put("name", item.name)
                                put("amount", item.quantity)
                                put("unit", item.unit.code)
                                if (item.checked) put("checked", true)
                            }
                        }
                    }
                },
            )
        }

    private fun historyTool() =
        agentTool(
            name = "shopping_history",
            description = "Names bought or deleted on one list before, newest first. They are not on the list now.",
            required = listOf("list"),
            properties = { property("list", "string", "Name of the list.") },
        ) { input ->
            val list = listNamed(input.text("list")) ?: return@agentTool unknownList()
            ToolOutcome.Data(
                buildJsonObject {
                    putJsonArray("items") {
                        shopping.observeTrash(list.id).first().take(MAX_LISTED).forEach { item ->
                            addJsonObject {
                                put("name", item.name)
                                put("unit", item.unit.code)
                            }
                        }
                    }
                },
            )
        }

    private fun addTool() =
        agentTool(
            name = ADD,
            description =
                "Puts up to $MAX_ITEMS_PER_CALL items on a shopping list. A list that does not exist yet " +
                    "is created; with no items, only the list is created.",
            required = listOf("list", "items"),
            properties = {
                property("list", "string", "Name of the list.")
                putJsonObject("items") {
                    put("type", "array")
                    put(
                        "items",
                        objectSchema(required = listOf("name")) {
                            property("name", "string", "Item name without the amount.")
                            property("amount", "number", "How much. Leave out for one.")
                            property("unit", "string", "Only if the user says it.", UNIT_CODES)
                        },
                    )
                }
            },
        ) { input ->
            val name = cleanName(input.text("list").orEmpty())
            if (name.isEmpty()) return@agentTool ToolOutcome.Error("list is missing")
            val items = newItems(input)
            val list = listNamed(name)
            if (list == null) {
                val contents = if (items.isEmpty()) "" else ": ${describe(items)}"
                return@agentTool proposedAction(ADD, input, "New list $name$contents")
            }
            if (items.isEmpty()) return@agentTool ToolOutcome.Error("The list exists and there are no items")
            checkUnits(list.id, items)
            proposedAction(ADD, input, "Add to ${list.name}: ${describe(items)}")
        }

    private fun updateTool() =
        agentTool(
            name = UPDATE,
            description = "Changes name, amount or unit of an item. Send only what changes.",
            required = listOf("id"),
            properties = {
                property("id", "string", "Id from shopping_items.")
                property("name", "string", "New name.")
                property("amount", "number", "New amount.")
                property("unit", "string", "New unit.", UNIT_CODES)
            },
        ) { input ->
            val item = find(input.text("id")) ?: return@agentTool unknownId()
            val draft = changed(item, input)
            val newName = if (draft.name != item.name) " → \"${draft.name}\"" else ""
            val amount = formatQuantity(draft.quantity, draft.unit)
            proposedAction(UPDATE, input, "Change \"${item.name}\"$newName ($amount)")
        }

    private fun checkTool() =
        agentTool(
            name = CHECK,
            description = "Checks an item off (it is in the cart), or unchecks it.",
            required = listOf("id", "checked"),
            properties = {
                property("id", "string", "Id from shopping_items.")
                property("checked", "boolean", "True if it is in the cart.")
            },
        ) { input ->
            val item = find(input.text("id")) ?: return@agentTool unknownId()
            val checked = input.flag("checked") ?: return@agentTool ToolOutcome.Error("checked is missing")
            val verb = if (checked) "Check off" else "Uncheck"
            proposedAction(CHECK, input, "$verb \"${item.name}\"")
        }

    private fun deleteTool() =
        agentTool(
            name = DELETE,
            description = "Moves one item to the trash. Adding the name again brings it back.",
            required = listOf("id"),
            properties = { property("id", "string", "Id from shopping_items.") },
        ) { input ->
            val item = find(input.text("id")) ?: return@agentTool unknownId()
            val listName = lists().first { it.id == item.listId }.name
            proposedAction(DELETE, input, "Delete \"${item.name}\" from $listName")
        }

    // Handlers ---------------------------------------------------------------

    private fun addHandler() =
        actionHandler(
            type = ADD,
            apply = { payload ->
                val name = cleanName(payload.text("list").orEmpty())
                val items = newItems(payload)
                val existing = listNamed(name)
                // Checked before writing, so a card never applies only half.
                if (existing != null) checkUnits(existing.id, items)
                val listId = existing?.id ?: shopping.addList(name)
                val added = items.map { shopping.addItem(listId, it.name, it.quantity, it.unit) }
                buildJsonObject {
                    put("list_id", listId)
                    put("created_list", existing == null)
                    putJsonArray("added") { added.forEach { add(toJson(it)) } }
                }
            },
            undo = { _, undoData ->
                val listId = undoData.text("list_id")!!
                (undoData["added"] as JsonArray).reversed().forEach {
                    shopping.undoAddItem(listId, toAddedItem(it as JsonObject))
                }
                if (undoData.flag("created_list") == true) shopping.deleteList(listId)
            },
        )

    private fun updateHandler() =
        actionHandler(
            type = UPDATE,
            apply = { payload ->
                // Merged now, so edits made between proposal and confirmation are kept.
                val item = require(payload.text("id"))
                shopping.updateItem(item.id, changed(item, payload))
                buildJsonObject {
                    put("name", item.name)
                    put("amount", item.quantity)
                    put("unit", item.unit.code)
                }
            },
            undo = { payload, undoData ->
                val item = require(payload.text("id"))
                shopping.updateItem(item.id, changed(item, undoData))
            },
        )

    private fun checkHandler() =
        actionHandler(
            type = CHECK,
            apply = { payload ->
                val item = require(payload.text("id"))
                shopping.setChecked(item.id, payload.flag("checked") == true)
                buildJsonObject { put("checked", item.checked) }
            },
            undo = { payload, undoData ->
                shopping.setChecked(require(payload.text("id")).id, undoData.flag("checked") == true)
            },
        )

    private fun deleteHandler() =
        actionHandler(
            type = DELETE,
            apply = { payload ->
                val item = require(payload.text("id"))
                shopping.deleteItem(item.id)
                buildJsonObject { put("list_id", item.listId) }
            },
            undo = { payload, undoData ->
                shopping.restoreItems(undoData.text("list_id")!!, listOf(payload.text("id")!!))
            },
        )

    // Checks -----------------------------------------------------------------

    /** An amount in another unit cannot be added to an open item. */
    private suspend fun checkUnits(
        listId: String,
        items: List<NewItem>,
    ) {
        val onList = items(listId)
        items.forEach { new ->
            val old = onList.firstOrNull { sameName(it.name, new.name) } ?: return@forEach
            require(new.unit == null || new.unit == old.unit) {
                "${old.name} is already on the list in ${old.unit.code}"
            }
        }
    }

    /** [item] with the fields of [input] applied, checked by the same rules as the UI. */
    private suspend fun changed(
        item: ShoppingItem,
        input: JsonObject,
    ): ShoppingItemDraft {
        val name = input.text("name")?.let(::cleanName) ?: item.name
        if (!sameName(name, item.name)) {
            require(items(item.listId).none { sameName(it.name, name) }) { "$name is already on the list" }
        }
        return ShoppingItemDraft(name, input.number("amount") ?: item.quantity, unit(input) ?: item.unit)
            .validated()
    }
}

// Input --------------------------------------------------------------------

private fun unit(input: JsonObject): ShoppingUnit? =
    input.text("unit")?.let { code ->
        requireNotNull(ShoppingUnit.entries.firstOrNull { it.code == code }) { "Unknown unit $code" }
    }

/** The items of an add call, checked before anything is written. */
private fun newItems(input: JsonObject): List<NewItem> {
    val items =
        (input["items"] as? JsonArray).orEmpty().map { element ->
            val item = element as JsonObject
            NewItem(cleanName(item.text("name").orEmpty()), item.number("amount"), unit(item))
        }
    require(items.size <= MAX_ITEMS_PER_CALL) { "At most $MAX_ITEMS_PER_CALL items per call" }
    items.forEachIndexed { index, item ->
        ShoppingItemDraft(item.name, item.quantity ?: 1.0).validated()
        require(items.take(index).none { sameName(it.name, item.name) }) { "List ${item.name} only once" }
    }
    return items
}

private fun describe(items: List<NewItem>): String =
    items.joinToString(", ") { item ->
        when {
            item.unit != null -> "${item.name} (${formatQuantity(item.quantity ?: 1.0, item.unit)})"
            item.quantity != null -> "${item.name} (${formatAmount(item.quantity)})"
            else -> item.name
        }
    }

// Undo data ----------------------------------------------------------------

internal fun toJson(added: AddedItem): JsonObject =
    buildJsonObject {
        put("id", added.id)
        added.before?.let { before ->
            putJsonObject("before") {
                put("amount", before.quantity)
                put("unit", before.unit.code)
                before.checkedAt?.let { put("checked_at", it) }
                put("trashed", before.trashed)
            }
        }
    }

internal fun toAddedItem(json: JsonObject): AddedItem =
    AddedItem(
        id = json.text("id")!!,
        before =
            (json["before"] as? JsonObject)?.let { before ->
                ItemState(
                    quantity = before.number("amount")!!,
                    unit = ShoppingUnit.fromCode(before.text("unit")!!),
                    checkedAt = before.text("checked_at")?.toLong(),
                    trashed = before.flag("trashed") == true,
                )
            },
    )

private fun unknownList() = ToolOutcome.Error("No list with this name. Call shopping_lists.")

private fun unknownId() = ToolOutcome.Error("No item with this id. Call shopping_items to get the ids.")
