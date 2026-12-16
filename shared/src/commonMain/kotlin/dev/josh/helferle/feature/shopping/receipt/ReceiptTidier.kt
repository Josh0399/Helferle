package dev.josh.helferle.feature.shopping.receipt

import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PriceUnit

/** Where a receipt line goes on the review screen (ADR 0026). */
enum class LineBucket {
    /** Saved as printed. */
    KEEP,

    /** Saved with a cleaned-up name, a group and maybe a pack size. */
    TIDY,

    /** Not saved. */
    DROP,
}

/** What the tidier sees of a line: the printed name, the unit and the price. Nothing else leaves the phone. */
data class TidyInput(
    val index: Int,
    val name: String,
    val unit: PriceUnit,
    val unitCents: Int,
)

/** The proposal for one line. [name], [group] and [packSize] only matter for [LineBucket.TIDY]. */
data class TidyProposal(
    val index: Int,
    val bucket: LineBucket,
    val name: String = "",
    val group: String = "",
    val packSize: PackSize? = null,
)

sealed interface TidyResult {
    data class Sorted(
        val proposals: List<TidyProposal>,
    ) : TidyResult

    /** AI is switched off or has no key (the default). Nothing was sent, and nothing needs saying. */
    data object Off : TidyResult

    /** The AI was asked but could not help: a short reason for the user. The lines then stay as printed. */
    data class Unavailable(
        val reason: String,
    ) : TidyResult
}

/**
 * Proposes how to file the lines of a receipt. It only reads and proposes; the user confirms and saving goes
 * through the normal use case (principle 3). [knownGroups] are the groups the user already has, so a proposal
 * can reuse them.
 */
interface ReceiptTidier {
    suspend fun sort(
        lines: List<TidyInput>,
        knownGroups: List<String>,
    ): TidyResult
}

/** The tidier used when AI is not wired in: every line stays as printed. */
object NoReceiptTidier : ReceiptTidier {
    override suspend fun sort(
        lines: List<TidyInput>,
        knownGroups: List<String>,
    ): TidyResult = TidyResult.Off
}
