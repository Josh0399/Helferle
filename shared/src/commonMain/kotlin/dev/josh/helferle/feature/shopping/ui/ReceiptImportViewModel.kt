package dev.josh.helferle.feature.shopping.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.AnalyzeResult
import dev.josh.helferle.feature.shopping.receipt.BatchReview
import dev.josh.helferle.feature.shopping.receipt.LineBucket
import dev.josh.helferle.feature.shopping.receipt.LineKey
import dev.josh.helferle.feature.shopping.receipt.NoReceiptAnalyzer
import dev.josh.helferle.feature.shopping.receipt.NoReceiptTidier
import dev.josh.helferle.feature.shopping.receipt.ParsedReceipt
import dev.josh.helferle.feature.shopping.receipt.ReceiptAnalyzer
import dev.josh.helferle.feature.shopping.receipt.ReceiptImportResult
import dev.josh.helferle.feature.shopping.receipt.ReceiptReview
import dev.josh.helferle.feature.shopping.receipt.ReceiptScanner
import dev.josh.helferle.feature.shopping.receipt.ReceiptTidier
import dev.josh.helferle.feature.shopping.receipt.ReviewLine
import dev.josh.helferle.feature.shopping.receipt.Tidy
import dev.josh.helferle.feature.shopping.receipt.TidyInput
import dev.josh.helferle.feature.shopping.receipt.TidyProposal
import dev.josh.helferle.feature.shopping.receipt.TidyResult
import dev.josh.helferle.feature.shopping.receipt.aliasKey
import dev.josh.helferle.feature.shopping.receipt.buildReview
import dev.josh.helferle.feature.shopping.receipt.key
import dev.josh.helferle.feature.shopping.receipt.parseReceipt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.datetime.LocalDate

private const val STOP_TIMEOUT_MS = 5_000L

/** Lines per AI request. An answer takes about 50 tokens a line and has to fit into the provider's token limit. */
private const val LINES_PER_REQUEST = 50

/** How many pictures the AI reads at the same time. */
private const val PARALLEL_AI_READS = 3

private const val AI_FAILED = "The AI could not sort these lines, so they stay as printed."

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
        /** True when the pictures go to the AI. */
        val ai: Boolean = false,
    ) : ReceiptImportState

    /** [count] receipts were read: the user says whether to review them together or one by one. */
    data class Choose(
        val count: Int,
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
        val skippable: Boolean = count > 1,
    ) : ReceiptImportState

    /** Nothing is saved yet: the user checks the products of all receipts in one go. */
    data class Batch(
        val batch: BatchReview,
        val error: String? = null,
        val sorting: Boolean = false,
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
 * Picks one or more screenshots and reads them all. They are then reviewed one after the other or together
 * (ADR 0027). Either way nothing is stored that the user has not confirmed.
 */
class ReceiptImportViewModel(
    private val scanner: ReceiptScanner,
    private val shopping: ShoppingUseCases,
    private val tidier: ReceiptTidier = NoReceiptTidier,
    private val analyzer: ReceiptAnalyzer = NoReceiptAnalyzer,
    private val today: () -> LocalDate,
) : ViewModel() {
    private val mutableAnalyzeWithAi = MutableStateFlow(false)

    /** Whether the next pictures are read by the AI. Off until the user switches it on. */
    val analyzeWithAi: StateFlow<Boolean> = mutableAnalyzeWithAi.asStateFlow()

    val aiAvailable: Boolean get() = analyzer.available

    fun setAnalyzeWithAi(on: Boolean) {
        mutableAnalyzeWithAi.value = on && analyzer.available
    }

    private val mutableState = MutableStateFlow<ReceiptImportState>(ReceiptImportState.Idle)
    val state: StateFlow<ReceiptImportState> = mutableState.asStateFlow()

    val shops: StateFlow<List<Shop>> =
        shopping.observeShops().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private var queue: List<ReceiptReview> = emptyList()
    private var position = 0
    private var summary = ImportSummary()

    // True for the receipts left over after a batch: their lines were sorted with the batch already.
    private var presorted = false

    private var sortJob: Job? = null
    private var readJob: Job? = null

    // Text recognition holds a full-size picture in memory, so only one runs at a time, also between AI requests.
    private val recognition = Mutex()

    // The pictures of the running import. They are needed for the previews until it is over.
    private var picked: List<String> = emptyList()

    fun filesPicked(files: List<String>) {
        if (files.isEmpty() || mutableState.value is ReceiptImportState.Reading) return
        release()
        picked = files
        val ai = mutableAnalyzeWithAi.value && analyzer.available
        mutableState.value = ReceiptImportState.Reading(0, files.size, ai)
        readJob =
            viewModelScope.launch {
                val shops = shopping.observeShops().first()
                // A single receipt is filed by the request that reads it. Several are only read, and their
                // products are filed together afterwards, each asked about once.
                val fileInto = if (ai && files.size == 1) knownGroups() else null
                val slots = Semaphore(if (ai) PARALLEL_AI_READS else 1)
                var done = 0
                var lastNote: String? = null
                val results =
                    coroutineScope {
                        files
                            .map { file ->
                                async {
                                    slots.withPermit {
                                        try {
                                            val (parsed, note) = read(file, ai, fileInto)
                                            lastNote = note
                                            parsed
                                                .takeIf { it.lines.isNotEmpty() }
                                                ?.let {
                                                    buildReview(
                                                        it,
                                                        shops,
                                                        today(),
                                                    ).copy(image = file, readNote = note)
                                                }
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            null
                                        } finally {
                                            done++
                                            mutableState.update {
                                                if (it is ReceiptImportState.Reading) it.copy(done = done) else it
                                            }
                                        }
                                    }
                                }
                            }.awaitAll()
                    }
                // In the order of the files, however the requests finished.
                val reviews = results.filterNotNull()
                val unreadable = results.size - reviews.size
                if (reviews.isEmpty()) {
                    release()
                    mutableState.value =
                        ReceiptImportState.Failed(
                            if (files.size == 1) {
                                listOfNotNull(lastNote, "No products found. Is this a receipt?").joinToString(" ")
                            } else {
                                "None of the ${files.size} images could be read as a receipt."
                            },
                        )
                    return@launch
                }
                queue = reviews
                position = 0
                presorted = false
                summary = ImportSummary(unreadable = unreadable)
                if (reviews.size > 1) mutableState.value = ReceiptImportState.Choose(reviews.size) else showCurrent()
            }
    }

    /**
     * The receipt in [file]: from the AI if [ai] is set, otherwise from the text recognition on the phone. If the
     * AI fails, the phone reads it and the second value says why.
     */
    private suspend fun read(
        file: String,
        ai: Boolean,
        fileInto: List<String>?,
    ): Pair<ParsedReceipt, String?> {
        var note: String? = null
        if (ai) {
            when (val result = analyzer.analyze(file, fileInto)) {
                is AnalyzeResult.Read -> {
                    if (result.receipt.lines.isNotEmpty()) return result.receipt to null
                    note = "The AI found no products, so this was read on the phone."
                }

                is AnalyzeResult.Failed -> {
                    note = "${result.reason} This was read on the phone instead."
                }
            }
        }
        return recognition.withLock { parseReceipt(scanner.readRows(file)) } to note
    }

    fun reviewOneByOne() {
        if (mutableState.value !is ReceiptImportState.Choose) return
        mutableState.value = ReceiptImportState.Saving
        viewModelScope.launch { showCurrent() }
    }

    fun reviewTogether() {
        if (mutableState.value !is ReceiptImportState.Choose) return
        val batch = BatchReview.of(queue)
        mutableState.value = ReceiptImportState.Batch(batch, sorting = true)
        startSortingBatch(batch)
    }

    fun setShop(shopId: String?) = change { it.copy(shopId = shopId, createProposed = false) }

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
    ) = changeLine(index) { it.edited(name, group, packSize).copy(unitCents = unitCents, unit = unit) }

    fun moveBatchLine(
        key: LineKey,
        bucket: LineBucket,
    ) = changeBatch { batch -> batch.deciding(key) { it.movedTo(bucket) } }

    /** Fixes a product for all receipts of the batch. Prices differ per receipt, so they are not edited here. */
    fun editBatchLine(
        key: LineKey,
        name: String,
        group: String,
        packSize: PackSize?,
    ) = changeBatch { batch -> batch.deciding(key) { it.edited(name, group, packSize) } }

    fun setIncluded(
        index: Int,
        included: Boolean,
    ) = changeBatch { batch ->
        batch.changingReceipts { i, receipt -> if (i == index) receipt.copy(included = included) else receipt }
    }

    fun setBatchShop(
        index: Int,
        shopId: String?,
    ) = changeBatch { batch ->
        batch.changingReceipts { i, receipt ->
            if (i == index) {
                receipt.copy(review = receipt.review.copy(shopId = shopId, createProposed = false))
            } else {
                receipt
            }
        }
    }

    /** Chooses the new branch for receipt [index], and for the other receipts from it that have no shop yet. */
    fun useProposedBatchShop(index: Int) =
        changeBatch { batch ->
            val code =
                batch.receipts
                    .getOrNull(index)
                    ?.review
                    ?.proposedShop
                    ?.postalCode ?: return@changeBatch batch
            batch.changingReceipts { i, receipt ->
                val review = receipt.review
                if (review.proposedShop?.postalCode == code && (i == index || review.shopId == null)) {
                    receipt.copy(review = review.copy(shopId = null, createProposed = true))
                } else {
                    receipt
                }
            }
        }

    /** Saves the receipt on screen, then shows the next one. */
    fun save() {
        val current = mutableState.value as? ReceiptImportState.Review ?: return
        if (current.sorting) return
        val review = current.review
        if (review.priceRows().isEmpty()) return
        mutableState.value = ReceiptImportState.Saving
        viewModelScope.launch {
            try {
                store(review)
                advance()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Storing is one transaction, so a failure leaves the data as it was. The user can try again.
                mutableState.value = current.copy(error = "The receipt could not be saved. Nothing was changed.")
            }
        }
    }

    /** Saves the ticked receipts of the batch. The unticked ones are then reviewed one by one. */
    fun saveBatch() {
        val current = mutableState.value as? ReceiptImportState.Batch ?: return
        val batch = current.batch
        if (current.sorting || batch.receipts.none { it.included }) return
        mutableState.value = ReceiptImportState.Saving
        viewModelScope.launch {
            val (included, left) = batch.receipts.partition { it.included }
            var done = 0
            try {
                for (receipt in included) {
                    store(batch.applied(receipt.review))
                    done++
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Every receipt is its own transaction: the ones before the failure are saved and leave the list.
                mutableState.value =
                    current.copy(
                        batch = batch.copy(receipts = included.drop(done) + left),
                        error =
                            if (done == 0) {
                                "The receipts could not be saved. Nothing was changed."
                            } else {
                                "$done receipts were saved, the rest could not be saved. Try again."
                            },
                    )
                return@launch
            }
            queue = left.map { batch.applied(it.review) }
            position = 0
            presorted = true
            if (queue.isEmpty()) finish() else showCurrent()
        }
    }

    /** Leaves the receipt on screen unsaved and shows the next one. */
    fun skip() {
        if (mutableState.value !is ReceiptImportState.Review) return
        summary = summary.copy(skipped = summary.skipped + 1)
        // Leaves the review state at once, so a second tap cannot skip the next receipt unseen.
        mutableState.value = ReceiptImportState.Saving
        viewModelScope.launch { advance() }
    }

    /**
     * Stops the import. Nothing more is read, sent or saved. Receipts that were already saved one by one stay
     * saved, so then the summary is shown instead of the start. Does nothing while a receipt is being saved.
     */
    fun cancel() {
        when (mutableState.value) {
            is ReceiptImportState.Reading,
            is ReceiptImportState.Choose,
            is ReceiptImportState.Review,
            is ReceiptImportState.Batch,
            -> Unit

            else -> return
        }
        val reading = mutableState.value is ReceiptImportState.Reading
        readJob?.cancel()
        if (!reading && summary.saved > 0) {
            sortJob?.cancel()
            finish()
        } else {
            reset()
        }
    }

    fun reset() {
        sortJob?.cancel()
        queue = emptyList()
        release()
        mutableState.value = ReceiptImportState.Idle
    }

    override fun onCleared() = release()

    private fun finish() {
        release()
        mutableState.value = ReceiptImportState.Done(summary)
    }

    private fun release() {
        if (picked.isNotEmpty()) scanner.release(picked)
        picked = emptyList()
    }

    private suspend fun store(review: ReceiptReview) {
        val rows = review.priceRows()
        if (rows.isEmpty()) {
            summary = summary.copy(skipped = summary.skipped + 1)
            return
        }
        val result =
            shopping.importReceipt(shopIdFor(review), review.boughtOn, review.totalCents, rows, review.aliasChanges())
        when (result) {
            is ReceiptImportResult.Imported -> {
                summary = summary.copy(saved = summary.saved + 1, prices = summary.prices + result.prices)
            }

            ReceiptImportResult.Duplicate -> {
                summary = summary.copy(duplicates = summary.duplicates + 1)
            }
        }
    }

    private suspend fun advance() {
        position++
        if (position < queue.size) showCurrent() else finish()
    }

    /**
     * The shop to store the receipt with. A proposed shop is created now, unless one with its postal code exists
     * by now (made for an earlier receipt of the same batch), so a batch from one new shop creates it once.
     */
    private suspend fun shopIdFor(review: ReceiptReview): String? {
        val proposed = review.proposedShop?.takeIf { review.createProposed } ?: return review.shopId
        val existing = shopping.observeShops().first().firstOrNull { it.postalCode == proposed.postalCode }
        return existing?.id ?: shopping.addShop(proposed)
    }

    /** A shop made since the receipt was read (for an earlier receipt of the batch) is a certain match by now. */
    private fun ReceiptReview.withShopMadeSince(shops: List<Shop>): ReceiptReview {
        val code = proposedShop?.postalCode ?: return this
        val made = shops.singleOrNull { it.postalCode == code } ?: return this
        return copy(shopId = made.id, proposedShop = null, createProposed = false)
    }

    private suspend fun showCurrent() {
        val withShop = queue[position].withShopMadeSince(shopping.observeShops().first())
        // Read now and not with the files: the receipt before this one may just have taught something.
        val review = if (presorted) withShop else withShop.copy(lines = remembered(withShop.lines))
        mutableState.value =
            ReceiptImportState.Review(
                review,
                position + 1,
                queue.size,
                sorting = !presorted,
                skippable = queue.size > 1 || presorted,
            )
        if (!presorted) startSorting(position, review)
    }

    /** Files the lines whose printed name the user has filed before. A failure just leaves them as printed. */
    private suspend fun remembered(lines: List<ReviewLine>): List<ReviewLine> {
        val aliases =
            try {
                shopping.loadReceiptAliases()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return lines
            }
        return lines.map { line -> aliases[aliasKey(line.printed)]?.let(line::remembering) ?: line }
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
                // Remembered lines are already filed, so they are not sent.
                val open = review.lines.withIndex().filter { !it.value.remembered }
                // Lines the AI filed while reading the picture need no second request.
                val (filed, rest) = open.partition { it.value.suggested != null }
                val (answers, note) = askTidier(rest.map { it.value })
                val proposals =
                    filed.associate { it.index to it.value.suggested!! } + answers.mapKeys { rest[it.key].index }
                val current = mutableState.value as? ReceiptImportState.Review ?: return@launch
                if (position != forPosition) return@launch
                val lines = current.review.lines.mapIndexed { i, line -> proposals[i]?.let(line::proposed) ?: line }
                mutableState.value =
                    current.copy(review = current.review.copy(lines = lines), sorting = false, aiNote = note)
            }
    }

    /** The same for a batch: every product is asked about once, however many receipts it is on. */
    private fun startSortingBatch(batch: BatchReview) {
        sortJob?.cancel()
        sortJob =
            viewModelScope.launch {
                val filed = remembered(batch.decisions.values.toList()).associateBy { it.key }
                val before = mutableState.value as? ReceiptImportState.Batch ?: return@launch
                mutableState.value =
                    before.copy(
                        batch =
                            filed.entries.fold(before.batch) { acc, (key, line) ->
                                acc.deciding(key) { if (line.remembered && it.untouched) line else it }
                            },
                    )
                val keys = filed.filterValues { !it.remembered }.keys.toList()
                val (proposals, note) = askTidier(keys.map(batch.decisions::getValue))
                val current = mutableState.value as? ReceiptImportState.Batch ?: return@launch
                val sorted =
                    proposals.entries.fold(current.batch) { acc, (i, proposal) ->
                        acc.deciding(keys[i]) { it.proposed(proposal) }
                    }
                mutableState.value = current.copy(batch = sorted, sorting = false, aiNote = note)
            }
    }

    /**
     * The tidier's proposals by position in [lines], and a note for the user if it failed. Long lists go in
     * several requests; when one fails, what the earlier ones answered is kept.
     */
    private suspend fun askTidier(lines: List<ReviewLine>): Pair<Map<Int, TidyProposal>, String?> {
        val proposals = mutableMapOf<Int, TidyProposal>()
        if (lines.isEmpty()) return proposals to null
        try {
            val groups = knownGroups()
            for (chunk in lines.withIndex().chunked(LINES_PER_REQUEST)) {
                val input = chunk.mapIndexed { i, (_, l) -> TidyInput(i, l.printed, l.unit, l.unitCents) }
                when (val result = tidier.sort(input, groups)) {
                    is TidyResult.Sorted -> {
                        result.proposals.forEach { proposal ->
                            chunk.getOrNull(proposal.index)?.let { proposals[it.index] = proposal }
                        }
                    }

                    is TidyResult.Unavailable -> {
                        return proposals to result.reason
                    }

                    TidyResult.Off -> {
                        return proposals to null
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return proposals to AI_FAILED
        }
        return proposals to null
    }

    /** The user's product groups, as suggestions for the AI. A product that is its own group is no real group. */
    private suspend fun knownGroups(): List<String> =
        shopping
            .observePriceBook()
            .first()
            .products
            .filter { !it.group.equals(it.name, ignoreCase = true) }
            .map { it.group }
            .distinct()

    private fun ReviewLine.edited(
        name: String,
        group: String,
        packSize: PackSize?,
    ): ReviewLine =
        if (bucket == LineBucket.TIDY) {
            copy(tidy = Tidy(name.trim(), group.trim(), packSize))
        } else {
            copy(name = name)
        }

    private fun change(transform: (ReceiptReview) -> ReceiptReview) {
        val current = mutableState.value as? ReceiptImportState.Review ?: return
        mutableState.value = current.copy(review = transform(current.review), error = null)
    }

    private fun changeBatch(transform: (BatchReview) -> BatchReview) {
        val current = mutableState.value as? ReceiptImportState.Batch ?: return
        mutableState.value = current.copy(batch = transform(current.batch), error = null)
    }

    private fun changeLine(
        index: Int,
        transform: (ReviewLine) -> ReviewLine,
    ) = change { review ->
        review.copy(lines = review.lines.mapIndexed { i, line -> if (i == index) transform(line) else line })
    }
}
