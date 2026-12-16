package dev.josh.helferle.feature.shopping.receipt

import dev.josh.helferle.feature.shopping.price.PriceUnit

/** What makes two receipt lines "the same product" in a batch: the printed name and the unit. */
data class LineKey(
    val name: String,
    val unit: PriceUnit,
)

val ReviewLine.key: LineKey get() = LineKey(aliasKey(printed), unit)

/** One receipt of a batch. Only [included] receipts are saved with the batch. */
data class BatchReceipt(
    val review: ReceiptReview,
    val included: Boolean,
)

/** One row of the combined review: a product as it is decided, and the prices it had on the included receipts. */
data class BatchLine(
    val key: LineKey,
    val line: ReviewLine,
    val count: Int,
    val minCents: Int,
    val maxCents: Int,
)

/**
 * Several receipts reviewed together. The receipts stay as they were read; what the user (or the AI) decides
 * about a product is kept once per [LineKey] in [decisions] and written into the receipts by [applied].
 */
data class BatchReview(
    val receipts: List<BatchReceipt>,
    val decisions: Map<LineKey, ReviewLine>,
) {
    /** Every product of the included receipts once, in the order it first appears. */
    val lines: List<BatchLine> by lazy {
        receipts
            .filter { it.included }
            .flatMap { it.review.lines }
            .groupBy { it.key }
            .map { (key, seen) ->
                BatchLine(
                    key,
                    decisions.getValue(key),
                    seen.size,
                    seen.minOf { it.unitCents },
                    seen.maxOf { it.unitCents },
                )
            }
    }

    /** The receipt with the decisions written into its lines. Prices stay the receipt's own. */
    fun applied(review: ReceiptReview): ReceiptReview =
        review.copy(
            lines =
                review.lines.map { line ->
                    val decision = decisions.getValue(line.key)
                    line.copy(
                        name = decision.name,
                        bucket = decision.bucket,
                        tidy = decision.tidy,
                        remembered = decision.remembered,
                    )
                },
        )

    fun deciding(
        key: LineKey,
        transform: (ReviewLine) -> ReviewLine,
    ): BatchReview {
        val decision = decisions[key] ?: return this
        return copy(decisions = decisions + (key to transform(decision)))
    }

    fun changingReceipts(transform: (index: Int, BatchReceipt) -> BatchReceipt): BatchReview =
        copy(receipts = receipts.mapIndexed(transform))

    companion object {
        /**
         * A batch over [reviews], oldest first, so the price a product starts with is its latest one. A receipt
         * that does not add up or has no date needs a closer look, so it starts unticked.
         */
        fun of(reviews: List<ReceiptReview>): BatchReview {
            val sorted = reviews.sortedBy { it.boughtOn }
            return BatchReview(
                receipts = sorted.map { BatchReceipt(it, included = it.balanced && it.dateFound) },
                decisions =
                    sorted.flatMap { it.lines }.groupBy { it.key }.mapValues { (_, seen) ->
                        seen.last().copy(
                            name = seen.first().name,
                            printed = seen.first().printed,
                            // Not every receipt has to be read by the AI, so the newest line may have none.
                            suggested = seen.asReversed().firstNotNullOfOrNull { it.suggested },
                        )
                    },
            )
        }
    }
}
