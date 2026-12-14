package dev.josh.helferle.core.model

/** One row of a manually ordered list. Only [movable] rows can be dragged or be dropped next to. */
data class Ordered(
    val id: String,
    val sortKey: Double,
    val movable: Boolean,
)

/**
 * The sort keys to write so that [id] comes right after [afterId] (null: to the top). [all] is every row
 * of the list, sorted by key. Usually that is one row: the midpoint between its new neighbours. When no
 * number is left between them, the whole list is renumbered. Empty if there is nothing to move.
 */
fun keysAfterMove(
    all: List<Ordered>,
    id: String,
    afterId: String?,
): Map<String, Double> {
    val moved = all.firstOrNull { it.id == id && it.movable } ?: return emptyMap()
    val others = all.filter { it.id != id }
    val targets = others.filter { it.movable }
    val index = if (afterId == null) 0 else targets.indexOfFirst { it.id == afterId } + 1
    // An unknown anchor: the list changed while dragging.
    if (afterId != null && index == 0) return emptyMap()

    val before = targets.getOrNull(index - 1)
    val after = targets.getOrNull(index)
    val key =
        when {
            before == null && after == null -> return emptyMap()
            before == null -> after!!.sortKey - 1
            after == null -> before.sortKey + 1
            else -> midpoint(before.sortKey, after.sortKey)
        }
    if (key != null) return mapOf(id to key)

    val position = if (before != null) others.indexOf(before) + 1 else others.indexOf(after)
    return others
        .toMutableList()
        .apply { add(position, moved) }
        .mapIndexed { i, row -> row.id to i + 1.0 }
        .toMap()
}

private fun midpoint(
    low: Double,
    high: Double,
): Double? = ((low + high) / 2).takeIf { it > low && it < high }
