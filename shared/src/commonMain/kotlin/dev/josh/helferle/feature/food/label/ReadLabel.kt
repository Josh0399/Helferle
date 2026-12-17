package dev.josh.helferle.feature.food.label

import kotlinx.coroutines.CancellationException

data class LabelReading(
    val values: LabelValues,
    /** Something the user should know, or null. */
    val message: String? = null,
)

/** Reads a label photo: the phone first, and the AI only for what is still missing and only if it is allowed. */
class ReadLabel(
    private val readRows: suspend (String) -> List<String>,
    private val ai: ClaudeLabelReader,
) {
    suspend operator fun invoke(file: String): LabelReading {
        val onDevice =
            try {
                parseLabel(readRows(file))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                LabelValues()
            }
        if (onDevice.complete || !ai.available) return LabelReading(onDevice, messageFor(onDevice))
        val fromAi = ai.read(file) ?: return LabelReading(onDevice, "The AI could not help. Type what is missing.")
        val all = onDevice.filledFrom(fromAi)
        return LabelReading(all, messageFor(all))
    }

    private fun messageFor(values: LabelValues): String? =
        when {
            values.empty -> "No values found on the photo. Type them in or try again."
            !values.complete -> "Some values were not found. Type what is missing."
            else -> null
        }
}
