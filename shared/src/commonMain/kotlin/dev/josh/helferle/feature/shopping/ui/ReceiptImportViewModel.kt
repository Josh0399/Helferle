package dev.josh.helferle.feature.shopping.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.ReceiptImportResult
import dev.josh.helferle.feature.shopping.receipt.ReceiptReview
import dev.josh.helferle.feature.shopping.receipt.ReceiptScanner
import dev.josh.helferle.feature.shopping.receipt.ReviewLine
import dev.josh.helferle.feature.shopping.receipt.buildReview
import dev.josh.helferle.feature.shopping.receipt.parseLidlReceipt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

private const val STOP_TIMEOUT_MS = 5_000L

sealed interface ReceiptImportState {
    data object Idle : ReceiptImportState

    data object Reading : ReceiptImportState

    /** Nothing is saved yet: the user checks the lines first. */
    data class Review(
        val review: ReceiptReview,
    ) : ReceiptImportState

    data object Saving : ReceiptImportState

    data class Done(
        val result: ReceiptImportResult,
    ) : ReceiptImportState

    data class Failed(
        val message: String,
    ) : ReceiptImportState
}

/** Picks a screenshot, reads it, shows the review and saves what the user confirms. */
class ReceiptImportViewModel(
    private val scanner: ReceiptScanner,
    private val shopping: ShoppingUseCases,
    private val today: () -> LocalDate,
) : ViewModel() {
    private val mutableState = MutableStateFlow<ReceiptImportState>(ReceiptImportState.Idle)
    val state: StateFlow<ReceiptImportState> = mutableState.asStateFlow()

    val shops: StateFlow<List<Shop>> =
        shopping.observeShops().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun filePicked(file: String?) {
        if (file == null || mutableState.value == ReceiptImportState.Reading) return
        mutableState.value = ReceiptImportState.Reading
        viewModelScope.launch {
            mutableState.value =
                try {
                    val parsed = parseLidlReceipt(scanner.readRows(file))
                    if (parsed.lines.isEmpty()) {
                        ReceiptImportState.Failed("No products found. Is this a Lidl Plus receipt?")
                    } else {
                        ReceiptImportState.Review(buildReview(parsed, shopping.observeShops().first(), today()))
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    ReceiptImportState.Failed("The image could not be read. Nothing was saved.")
                }
        }
    }

    fun setShop(shopId: String?) = change { it.copy(shopId = shopId) }

    fun setIncluded(
        index: Int,
        include: Boolean,
    ) = changeLine(index) { it.copy(include = include) }

    fun editLine(
        index: Int,
        name: String,
        unitCents: Int,
        unit: PriceUnit,
    ) = changeLine(index) { it.copy(name = name, unitCents = unitCents, unit = unit) }

    fun save() {
        val review = (mutableState.value as? ReceiptImportState.Review)?.review ?: return
        val rows = review.priceRows()
        if (rows.isEmpty()) return
        mutableState.value = ReceiptImportState.Saving
        viewModelScope.launch {
            mutableState.value =
                try {
                    ReceiptImportState.Done(
                        shopping.importReceipt(review.shopId, review.boughtOn, review.totalCents, rows),
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Storing is one transaction, so a failure leaves the data as it was.
                    ReceiptImportState.Failed("The receipt could not be saved. Nothing was changed.")
                }
        }
    }

    fun reset() {
        mutableState.value = ReceiptImportState.Idle
    }

    private fun change(transform: (ReceiptReview) -> ReceiptReview) {
        val current = mutableState.value as? ReceiptImportState.Review ?: return
        mutableState.value = ReceiptImportState.Review(transform(current.review))
    }

    private fun changeLine(
        index: Int,
        transform: (ReviewLine) -> ReviewLine,
    ) = change { review ->
        review.copy(lines = review.lines.mapIndexed { i, line -> if (i == index) transform(line) else line })
    }
}
