package dev.josh.helferle.feature.shopping

import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmRequest
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.domain.ToolCall
import dev.josh.helferle.feature.shopping.data.ClaudeReceiptTidier
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PackUnit
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.LineBucket
import dev.josh.helferle.feature.shopping.receipt.TidyInput
import dev.josh.helferle.feature.shopping.receipt.TidyProposal
import dev.josh.helferle.feature.shopping.receipt.TidyResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ClaudeReceiptTidierTest {
    private val lines =
        listOf(
            TidyInput(0, "Skyr Nat 450g", PriceUnit.PIECE, 229),
            TidyInput(1, "Pfand", PriceUnit.PIECE, 25),
            TidyInput(2, "Milch", PriceUnit.PIECE, 135),
        )

    private class FakeLlm(
        private val result: LlmResult,
    ) : LlmProvider {
        var request: LlmRequest? = null

        override suspend fun reply(request: LlmRequest): LlmResult {
            this.request = request
            return result
        }
    }

    private fun answer(json: String) =
        LlmResult.Success(
            text = "",
            toolCalls = listOf(ToolCall("t", "sort_receipt_lines", Json.parseToJsonElement(json).jsonObject)),
        )

    @Test
    fun readsTheProposalsAndForcesTheTool() =
        runTest {
            val llm =
                FakeLlm(
                    answer(
                        """{"lines":[
                        {"index":0,"bucket":"tidy","name":"Skyr natur","group":"Skyr","pack_amount":450,"pack_unit":"g"},
                        {"index":1,"bucket":"drop","name":"","group":"","pack_amount":0,"pack_unit":"none"},
                        {"index":2,"bucket":"keep","name":"","group":"","pack_amount":0,"pack_unit":"none"}]}""",
                    ),
                )

            val result = ClaudeReceiptTidier(llm) { true }.sort(lines, listOf("Milch", "Käse"))

            assertEquals(
                TidyResult.Sorted(
                    listOf(
                        TidyProposal(0, LineBucket.TIDY, "Skyr natur", "Skyr", PackSize(450.0, PackUnit.G)),
                        TidyProposal(1, LineBucket.DROP),
                        TidyProposal(2, LineBucket.KEEP),
                    ),
                ),
                result,
            )
            val request = llm.request!!
            assertEquals("sort_receipt_lines", request.forceTool)
            val sent = (request.messages.single() as LlmMessage.Chat).text
            assertTrue("Known groups: Milch, Käse" in sent)
            assertTrue("0 | Skyr Nat 450g | 229 cents per piece" in sent)
        }

    @Test
    fun badEntriesAreSkippedSoThoseLinesStayAsPrinted() =
        runTest {
            val llm =
                FakeLlm(
                    answer(
                        """{"lines":[
                        {"index":9,"bucket":"tidy","name":"Nope","group":"","pack_amount":0,"pack_unit":"none"},
                        {"index":0,"bucket":"maybe","name":"","group":"","pack_amount":0,"pack_unit":"none"},
                        {"index":2,"bucket":"tidy","name":"Vollmilch","group":"Milch","pack_amount":-5,"pack_unit":"ml"}]}""",
                    ),
                )

            val result = ClaudeReceiptTidier(llm) { true }.sort(lines, emptyList())

            // Index 9 does not exist, "maybe" is no bucket, and a negative pack size is no pack size.
            assertEquals(
                TidyResult.Sorted(listOf(TidyProposal(2, LineBucket.TIDY, "Vollmilch", "Milch", null))),
                result,
            )
        }

    @Test
    fun withAiOffNothingIsSent() =
        runTest {
            val llm = FakeLlm(answer("""{"lines":[]}"""))

            val result = ClaudeReceiptTidier(llm) { false }.sort(lines, emptyList())

            assertEquals(TidyResult.Off, result)
            assertEquals(null, llm.request)
        }

    @Test
    fun aFailureGivesAReasonAndAnAnswerWithoutTheToolIsUnavailable() =
        runTest {
            val failed =
                ClaudeReceiptTidier(
                    FakeLlm(LlmResult.Failure(LlmFailure.NETWORK)),
                ) { true }.sort(lines, emptyList())
            val silent = ClaudeReceiptTidier(FakeLlm(LlmResult.Success("Sorry"))) { true }.sort(lines, emptyList())

            assertTrue(assertIs<TidyResult.Unavailable>(failed).reason.contains("connection"))
            assertFalse(assertIs<TidyResult.Unavailable>(silent).reason.isBlank())
        }
}
