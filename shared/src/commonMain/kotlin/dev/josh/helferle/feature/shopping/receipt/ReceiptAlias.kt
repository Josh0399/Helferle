package dev.josh.helferle.feature.shopping.receipt

/** What the user decided about a printed name on an earlier receipt, applied to the next one (ADR 0027). */
data class ReceiptAlias(
    /** The key, see [aliasKey]. */
    val printedName: String,
    val bucket: LineBucket,
    /** Name, group and pack size for a tidied line, null for a dropped one. */
    val tidy: Tidy? = null,
)

/** What saving a receipt teaches: decisions to remember, and printed names whose decision the user took back. */
data class AliasChanges(
    val remember: List<ReceiptAlias> = emptyList(),
    val forget: Set<String> = emptySet(),
)

private val SPACES = Regex("\\s+")

fun aliasKey(printedName: String): String = printedName.trim().replace(SPACES, " ").lowercase()
