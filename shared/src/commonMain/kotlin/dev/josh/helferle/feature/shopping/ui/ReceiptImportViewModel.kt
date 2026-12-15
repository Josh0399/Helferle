package dev.josh.helferle.feature.shopping.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.LineBucket
import dev.josh.helferle.feature.shopping.receipt.NoReceiptTidier
import dev.josh.helferle.feature.shopping.receipt.ReceiptImportResult
import dev.josh.helferle.feature.shopping.receipt.ReceiptReview
import dev.josh.helferle.feature.shopping.receipt.ReceiptScanner
import dev.josh.helferle.feature.shopping.receipt.ReceiptTidier
import dev.josh.helferle.feature.shopping.receipt.ReviewLine
import dev.josh.helferle.feature.shopping.receipt.Tidy
import dev.josh.helferle.feature.shopping.receipt.TidyInput
import dev.josh.helferle.feature.shopping.receipt.TidyResult
import dev.josh.helferle.feature.shopping.receipt.buildReview
import dev.josh.helferle.feature.shopping.receipt.parseLidlReceipt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

private const val STOP_TIMEOUT_MS = 5_000L

/** What a whole import did, shown at the end. */
data class ImportSummary(
    val saved: Int = 0,
    val prices: Int = 0,
    val duplicates: Int = 0,
    val skipped: Int = 0,
    val unreadable: Int = 0,
)

sealed interface ReceiptImportState {
    data object Idle : ReceiptImportState

    /** [done] of [total] images have been read. */
    data class Reading(
        val done: Int,
        val total: Int,
    ) : ReceiptImportState

    /** Nothing is saved yet: the user checks the lines of receipt [position] of [count] first. */
    data class Review(
        val review: ReceiptReview,
        val position: Int,
        val count: Int,
        val error: String? = null,
        /** True while the AI sorts the lines. Saving waits for it. */
        val sorting: Boolean = false,
        /** Why the AI could not sort this receipt, if it was asked and failed. */
        val aiNote: String? = null,
    ) : ReceiptImportState

    data object Saving : ReceiptImportState

    data class Done(
        val summary: ImportSummary,
    ) : ReceiptImportState

    data class Failed(
        val message: String,
    ) : ReceiptImportState
}

/**
 * Picks one or more screenshots, reads them all, then shows one receipt after the other for review. Every
 * receipt is saved or skipped on its own, so nothing is stored that the user has not seen.
 */
class ReceiptImportViewModel(
    private val scanner: ReceiptScanner,
    private val shopping: ShoppingUseCases,
    private val tidier: ReceiptTidier = NoReceiptTidier,
    private val today: () -> LocalDate,
) : ViewModel() {
    private val mutableState = MutableStateFlow<ReceiptImportState>(ReceiptImportState.Idle)
    val state: StateFlow<ReceiptImportState> = mutableState.asStateFlow()

    val shops: StateFlow<List<Shop>> =
        shopping.observeShops().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private var queue: List<ReceiptReview> = emptyList()
    private var position = 0
    private var summary = ImportSummary()

    // The shop chosen last. A receipt without a shop of its own starts with it, so a batch from one shop is quick.
    private var lastShopId: String? = null

    private var sortJob: Job? = null

    fun filesPicked(files: List<String>) {
        if (files.isEmpty() || mutableState.value is ReceiptImportState.Reading) return
        mutableState.value = ReceiptImportState.Reading(0, files.size)
        viewModelScope.launch {
            val shops = shopping.observeShops().first()
            val reviews = mutableListOf<ReceiptReview>()
            var unreadable = 0
            files.forEachIndexed { index, file ->
                mutableState.value = ReceiptImportState.Reading(index, files.size)
                try {
                    val parsed = parseLidlReceipt(scanner.readRows(file))
                    if (parsed.lines.isEmpty()) unreadable++ else reviews += buildReview(parsed, shops, today())
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    unreadable++
                }
            }
            if (reviews.isEmpty()) {
                mutableState.value =
                    ReceiptImportState.Failed(
                        if (files.size == 1) {
                            "No products found. Is this a Lidl Plus receipt?"
                        } else {
                            "None of the ${files.size} images could be read as a receipt."
                        },
                    )
                return@launch
            }
            queue = reviews
            position = 0
            summary = ImportSummary(unreadable = unreadable)
            showCurrent()
        }
    }

    fun setShop(shopId: String?) {
        lastShopId = shopId
        change { it.copy(shopId = shopId, createProposed = false) }
    }

    /** Chooses the branch printed on the receipt as a new shop. It is only created when the receipt is saved. */
    fun useProposedShop() = change { it.copy(shopId = null, createProposed = it.proposedShop != null) }

    /** Moves a line to another bucket: save as printed, save tidied, or drop. */
    fun moveLine(
        index: Int,
        bucket: LineBucket,
    ) = changeLine(index) { it.movedTo(bucket) }

    /** Fixes a line. For a tidied line the name, group and pack size are the tidied ones. */
    fun editLine(
        index: Int,
        name: String,
        unitCents: Int,
        unit: PriceUnit,
        group: String = "",
        packSize: PackSize? = null,
    ) = changeLine(index) { line ->
        if (line.bucket == LineBucket.TIDY) {
            line.copy(unitCents = unitCents, unit = unit, tidy = Tidy(name.trim(), group.trim(), packSize))
        } else {
            line.copy(name = name, unitCents = unitCents, unit = unit)
        }
    }

    /** Saves the receipt on screen, then shows the next one. */
    fun save() {
        val current = mutableState.value as? ReceiptImportState.Review ?: return
        if (current.sorting) return
        val review = current.review
        val rows = review.priceRows()
        if (rows.isEmpty()) return
        mutableState.value = ReceiptImportState.Saving
        viewModelScope.launch {
            try {
                val shopId = shopIdFor(review)
                when (val result = shopping.importReceipt(shopId, review.boughtOn, review.totalCents, rows)) {
                    is ReceiptImportResult.Imported -> {
                        summary = summary.copy(saved = summary.saved + 1, prices = summary.prices + result.prices)
                    }

                    ReceiptImportResult.Duplicate -> {
                        summary = summary.copy(duplicates = summary.duplicates + 1)
                    }
                }
                advance()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Storing is one transaction, so a failure leaves the data as it was. The user can try again.
                mutableState.value = current.copy(error = "The receipt could not be saved. Nothing was changed.")
            }
        }
    }

    /** Leaves the receipt on screen unsaved and shows the next one. */
    fun skip() {
        if (mutableState.value !is ReceiptImportState.Review) return
        summary = summary.copy(skipped = summary.skipped + 1)
        advance()
    }

    fun reset() {
        sortJob?.cancel()
        queue = emptyList()
        mutableState.value = ReceiptImportState.Idle
    }

    private fun advance() {
        position++
        if (position < queue.size) showCurrent() else mutableState.value = ReceiptImportState.Done(summary)
    }

    /**
     * The shop to store the receipt with. A proposed shop is created now, unless one with its postal code exists
     * by now (made for an earlier receipt of the same batch), so a batch from one new shop creates it once.
     */
    private suspend fun shopIdFor(review: ReceiptReview): String? {
        val proposed = review.proposedShop?.takeIf { review.createProposed } ?: return review.shopId
        val existing = shopping.observeShops().first().firstOrNull { it.postalCode == proposed.postalCode }
        val id = existing?.id ?: shopping.addShop(proposed)
        lastShopId = id
        return id
    }

    private fun showCurrent() {
        val review = queue[position]
        // A shop made for an earlier receipt of this batch is not "new" any more.
        val madeSince =
            review.proposedShop
                ?.takeIf { review.createProposed }
                ?.let { proposed -> shops.value.singleOrNull { it.postalCode == proposed.postalCode } }
        val withShop =
            when {
                madeSince != null -> review.copy(shopId = madeSince.id, createProposed = false)
                review.createProposed -> review
                review.shopId == null && lastShopId != null -> review.copy(shopId = lastShopId)
                else -> review
            }
        mutableState.value = ReceiptImportState.Review(withShop, position + 1, queue.size, sorting = true)
        startSorting(position, withShop)
    }

    /**
     * Asks the tidier to file the lines of the receipt on screen. The answer is applied only if the user is still
     * on that receipt, and only to lines nobody has touched, so a change made meanwhile is never overwritten.
     */
    private fun startSorting(
        forPosition: Int,
        review: ReceiptReview,
    ) {
        sortJob?.cancel()
        sortJob =
            viewModelScope.launch {
                val result =
                    try {
                        // A product that is its own group (the import default) is no real group to suggest.
                        val groups =
                            shopping
                                .observePriceBook()
                                .first()
                                .products
                                .filter { !it.group.equals(it.name, ignoreCase = true) }
                                .map { it.group }
                                .distinct()
                        val lines = review.lines.mapIndexed { i, l -> TidyInput(i, l.name, l.unit, l.unitCents) }
                        tidier.sort(lines, groups)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        TidyResult.Unavailable("The AI could not sort this receipt, so the lines stay as printed.")
                    }
                val current = mutableState.value as? ReceiptImportState.Review ?: return@launch
                if (position != forPosition) return@launch
                val sorted = (result as? TidyResult.Sorted)?.proposals.orEmpty().associateBy { it.index }
                val lines = current.review.lines.mapIndexed { i, line -> sorted[i]?.let(line::proposed) ?: line }
                mutableState.value =
                    current.copy(
                        review = current.review.copy(lines = lines),
                        sorting = false,
                        aiNote = (result as? TidyResult.Unavailable)?.reason,
                    )
            }
    }

    private fun change(transform: (ReceiptReview) -> ReceiptReview) {
        val current = mutableState.value as? ReceiptImportState.Review ?: return
        mutableState.value = current.copy(review = transform(current.review), error = null)
    }

    private fun changeLine(
        index: Int,
        transform: (ReviewLine) -> ReviewLine,
    ) = change { review ->
        review.copy(lines = review.lines.mapIndexed { i, line -> if (i == index) transform(line) else line })
    }
}
