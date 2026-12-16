package dev.josh.helferle.feature.shopping.receipt

import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.domain.ShopChain
import dev.josh.helferle.feature.shopping.domain.ShopDraft
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PriceUnit
import kotlinx.datetime.LocalDate

/** How a line is filed when it is tidied: a clean name, a group and maybe what one piece holds. */
data class Tidy(
    val name: String,
    val group: String = "",
    val packSize: PackSize? = null,
)

/**
 * One line on the review screen. [name] is what the receipt printed. The line sits in a [bucket]: saved as
 * printed, saved as [tidy], or dropped. The user can move it, rename it or fix its price.
 */
data class ReviewLine(
    val name: String,
    val unit: PriceUnit,
    val unitCents: Int,
    /** What the line cost after discounts, only to compare with the total. */
    val netCents: Int,
    val bucket: LineBucket = LineBucket.KEEP,
    val tidy: Tidy? = null,
    /** The name as read from the receipt. It stays when [name] is edited, because aliases are found by it. */
    val printed: String = name,
    /** True when the line was filed by a decision remembered from an earlier receipt. */
    val remembered: Boolean = false,
    /** The filing the AI proposed while reading the picture. Applied like a tidier answer, after the aliases. */
    val suggested: TidyProposal? = null,
) {
    /** A line the AI has not touched: still where the parser put it. */
    val untouched: Boolean get() = bucket == LineBucket.KEEP && tidy == null

    /** The name that will be saved. A line moved to "tidy" without a proposal is saved as printed. */
    val savedName: String get() = if (bucket == LineBucket.TIDY) tidy?.name ?: name else name

    /** Moves the line. Moving to "tidy" without a proposal starts one from the printed name. */
    fun movedTo(target: LineBucket): ReviewLine =
        copy(bucket = target, tidy = if (target == LineBucket.TIDY) tidy ?: Tidy(name) else tidy)

    /** Files the line the way the user filed this printed name before. */
    fun remembering(alias: ReceiptAlias): ReviewLine =
        if (untouched && name == printed) copy(bucket = alias.bucket, tidy = alias.tidy, remembered = true) else this

    /** What saving this line says about its printed name: how to file it next time, or null for "as printed". */
    fun alias(): ReceiptAlias? {
        val key = aliasKey(printed)
        return when {
            bucket == LineBucket.DROP -> {
                ReceiptAlias(key, LineBucket.DROP)
            }

            bucket == LineBucket.TIDY && tidy != null && tidy.name.isNotBlank() -> {
                ReceiptAlias(
                    key,
                    LineBucket.TIDY,
                    tidy,
                )
            }

            savedName.isNotBlank() && savedName.trim() != printed.trim() -> {
                ReceiptAlias(
                    key,
                    LineBucket.TIDY,
                    Tidy(savedName.trim()),
                )
            }

            else -> {
                null
            }
        }
    }

    /** Applies the tidier's proposal. Only lines it has not been given before are changed. */
    fun proposed(proposal: TidyProposal): ReviewLine =
        when {
            !untouched -> {
                this
            }

            proposal.bucket == LineBucket.TIDY && proposal.name.isNotBlank() -> {
                copy(
                    bucket = LineBucket.TIDY,
                    tidy = Tidy(proposal.name.trim(), proposal.group.trim(), proposal.packSize),
                )
            }

            proposal.bucket == LineBucket.DROP -> {
                copy(bucket = LineBucket.DROP)
            }

            else -> {
                this
            }
        }
}

/**
 * A parsed receipt as the user sees it before anything is saved. [difference] is the printed total minus
 * the lines and the deposit: 0 means everything was read correctly.
 */
data class ReceiptReview(
    val boughtOn: LocalDate,
    val dateFound: Boolean,
    val totalCents: Int,
    val totalFound: Boolean,
    val depositCents: Int,
    val shopId: String?,
    val lines: List<ReviewLine>,
    /** The picture the receipt was read from, for the preview. It is not stored. */
    val image: String? = null,
    /** Set when the AI was asked to read the picture and could not, so it was read on the phone. */
    val readNote: String? = null,
    /** The branch printed on the receipt when no shop of the user has its postal code: it can be created on save. */
    val proposedShop: ShopDraft? = null,
    /** True while the user has chosen the proposed shop. Saving then creates it (or reuses one made in the meantime). */
    val createProposed: Boolean = false,
) {
    val difference: Int get() = totalCents - lines.sumOf { it.netCents } - depositCents
    val balanced: Boolean get() = totalFound && difference == 0

    /** What saving this receipt teaches for the next ones. */
    fun aliasChanges(): AliasChanges {
        val learned = lines.filter { it.printed.isNotBlank() }.map { it to it.alias() }
        val remember = learned.mapNotNull { it.second }.associateBy { it.printedName }
        val forget =
            learned
                .filter { (line, alias) ->
                    alias == null && line.remembered
                }.map { aliasKey(it.first.printed) }
        return AliasChanges(remember.values.toList(), forget.toSet() - remember.keys)
    }

    /** What will be saved: lines that are not dropped, with a name and a price. Tidied lines carry group and pack. */
    fun priceRows(): List<ReceiptPriceRow> =
        lines
            .filter { it.bucket != LineBucket.DROP && it.unitCents > 0 && it.savedName.isNotBlank() }
            .map { line ->
                val tidy = line.tidy.takeIf { line.bucket == LineBucket.TIDY }
                ReceiptPriceRow(line.savedName.trim(), tidy?.group.orEmpty(), line.unitCents, line.unit, tidy?.packSize)
            }
}

/**
 * Turns parser output into a review. A missing date becomes [today] and a missing total the sum of the
 * lines, both flagged so the screen can say so. The shop is the one with the receipt's postal code, if exactly one.
 * If the user has none with that code and the chain is known, a new shop is offered, named after the chain and the
 * city, but not chosen: unless the match is certain, a receipt starts without a shop.
 */
fun buildReview(
    parsed: ParsedReceipt,
    shops: List<Shop>,
    today: LocalDate,
): ReceiptReview {
    val byPostalCode = parsed.postalCode?.let { code -> shops.filter { it.postalCode == code } }.orEmpty()
    val proposed =
        parsed.postalCode?.takeIf { byPostalCode.isEmpty() }?.let { code ->
            parsed.chain?.let { chain ->
                ShopDraft(
                    name = listOfNotNull(chain.label, parsed.city).joinToString(" "),
                    chain = chain,
                    postalCode = code,
                )
            }
        }
    return ReceiptReview(
        boughtOn = parsed.boughtOn ?: today,
        dateFound = parsed.boughtOn != null,
        totalCents = parsed.totalCents ?: (parsed.itemsCents + parsed.depositCents),
        totalFound = parsed.totalCents != null,
        depositCents = parsed.depositCents,
        shopId = byPostalCode.singleOrNull()?.id,
        lines = parsed.lines.map { ReviewLine(it.name, it.unit, it.unitCents, it.netCents, suggested = it.suggested) },
        proposedShop = proposed,
    )
}
