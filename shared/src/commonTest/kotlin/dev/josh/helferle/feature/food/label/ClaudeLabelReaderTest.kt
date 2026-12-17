package dev.josh.helferle.feature.food.label

import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmRequest
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.domain.ToolCall
import dev.josh.helferle.feature.food.domain.FoodUnit
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals

class ClaudeLabelReaderTest {
    private var calls = 0
    private var allowed = true
    private var answer: LlmResult =
        LlmResult.Success(
            text = "",
            toolCalls =
                listOf(
                    ToolCall(
                        "1",
                        "report_label",
                        buildJsonObject {
                            put("kcal", 999)
                            put("protein", 11)
                            put("carbs", 4)
                            put("fat", -1)
                            put("unit", "g")
                        },
                    ),
                ),
        )
    private val llm =
        object : LlmProvider {
            override suspend fun reply(request: LlmRequest): LlmResult {
                calls++
                return answer
            }
        }
    private val reader = ClaudeLabelReader(llm, { listOf(byteArrayOf(1)) }) { allowed }

    private fun read(vararg rows: String) = ReadLabel({ rows.toList() }, reader)

    @Test
    fun theAiWinsAndThePhoneFillsWhatItLeavesOut() =
        runTest {
            val reading = read("pro 100 g", "Brennwert 64 kcal", "Fett 2 g", "Eiweiß 40 g")("photo")
            assertEquals(LabelValues(999.0, 11.0, 4.0, 2.0, FoodUnit.G), reading.values)
        }

    @Test
    fun aCompleteLabelIsNotSent() =
        runTest {
            read("pro 100 g", "64 kcal", "Fett 1 g", "Kohlenhydrate 4 g", "Eiweiß 11 g")("photo")
            assertEquals(0, calls)
        }

    @Test
    fun theAiWinsWhenThePhoneValuesDoNotFitTheCalories() =
        runTest {
            val reading = read("pro 100 g", "64 kcal", "Fett 39 g", "Kohlenhydrate 4 g", "Eiweiß 11 g")("photo")
            assertEquals(1, calls)
            assertEquals(999.0, reading.values.kcal)
        }

    @Test
    fun withTheSwitchOffNothingIsSent() =
        runTest {
            allowed = false
            read("pro 100 g", "Brennwert 64 kcal")("photo")
            assertEquals(0, calls)
        }

    @Test
    fun aFailureKeepsThePhoneValues() =
        runTest {
            answer = LlmResult.Failure(LlmFailure.NETWORK)
            val reading = read("pro 100 g", "Brennwert 64 kcal")("photo")
            assertEquals(LabelValues(kcal = 64.0, unit = FoodUnit.G), reading.values)
            assertEquals("The AI could not help. Check the values and type what is missing.", reading.message)
        }
}
