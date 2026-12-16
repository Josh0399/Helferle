package dev.josh.helferle.feature.shopping.receipt

sealed interface AnalyzeResult {
    data class Read(
        val receipt: ParsedReceipt,
    ) : AnalyzeResult

    /** [reason] is a sentence for the user. */
    data class Failed(
        val reason: String,
    ) : AnalyzeResult
}

/**
 * Reads a receipt picture with an AI model instead of the on-device text recognition. This sends the picture off
 * the device, so it only ever runs when the user switched it on for the import (ADR 0029).
 */
interface ReceiptAnalyzer {
    /** Whether AI is switched on and has a key. */
    val available: Boolean

    /**
     * Reads the receipt. With [fileInto] (the user's groups, may be empty) the same request also suggests how to
     * file each line. Null means read only, which is a much shorter answer.
     */
    suspend fun analyze(
        file: String,
        fileInto: List<String>?,
    ): AnalyzeResult
}

object NoReceiptAnalyzer : ReceiptAnalyzer {
    override val available = false

    override suspend fun analyze(
        file: String,
        fileInto: List<String>?,
    ): AnalyzeResult = AnalyzeResult.Failed("AI is off.")
}
