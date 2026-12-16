package dev.josh.helferle.feature.shopping

import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmRequest
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.domain.ToolCall
import dev.josh.helferle.feature.shopping.data.ClaudeReceiptAnalyzer
import dev.josh.helferle.feature.shopping.data.parseAnalyzedReceipt
import dev.josh.helferle.feature.shopping.domain.ShopChain
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.AnalyzeResult
import dev.josh.helferle.feature.shopping.receipt.LineBucket
import dev.josh.helferle.feature.shopping.receipt.TidyProposal
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val ANSWER =
    Json
        .parseToJsonElement(
            """
            {"date":"2026-10-24","postal_code":"70771","city":"Musterstadt","chain":"rewe",
             "total_cents":625,"deposit_cents":25,"lines":[
              {"name":"MILCH 3,5%","unit":"piece","quantity":2,"unit_cents":135,"gross_cents":270,"discount_cents":0},
              {"name":"BANANEN","unit":"kg","quantity":0.5,"unit_cents":0,"gross_cents":100,"discount_cents":0},
              {"name":"KAESE","unit":"piece","quantity":1,"unit_cents":280,"gross_cents":280,"discount_cents":50},
              {"name":"","unit":"piece","quantity":1,"unit_cents":99,"gross_cents":99,"discount_cents":0},
              {"name":"UNLESERLICH","unit":"piece","quantity":1,"unit_cents":0,"gross_cents":0,"discount_cents":0}]}
            """,
        ).jsonObject

class ClaudeReceiptAnalyzerTest {
    private var sent: LlmRequest? = null

    private fun analyzer(
        result: LlmResult,
        available: Boolean = true,
        images: List<ByteArray> = listOf(byteArrayOf(1)),
    ) = ClaudeReceiptAnalyzer(
        llm =
            object : LlmProvider {
                override suspend fun reply(request: LlmRequest): LlmResult {
                    sent = request
                    return result
                }
            },
        loadImages = { images },
        isAvailable = { available },
    )

    @Test
    fun theAnswerBecomesABalancedReceipt() {
        val receipt = parseAnalyzedReceipt(ANSWER)

        assertEquals(LocalDate(2026, 10, 24), receipt.boughtOn)
        assertEquals("70771", receipt.postalCode)
        assertEquals("Musterstadt", receipt.city)
        assertEquals(ShopChain.REWE, receipt.chain)
        assertEquals(listOf("MILCH 3,5%", "BANANEN", "KAESE"), receipt.lines.map { it.name })
        assertTrue(receipt.balanced)
    }

    @Test
    fun aMissingUnitPriceIsWorkedOutFromTheAmount() {
        val bananas = parseAnalyzedReceipt(ANSWER).lines[1]

        assertEquals(PriceUnit.KG, bananas.unit)
        assertEquals(200, bananas.unitCents)
    }

    @Test
    fun whatTheModelCouldNotReadStaysEmpty() {
        val receipt =
            parseAnalyzedReceipt(
                Json
                    .parseToJsonElement(
                        """{"date":"","postal_code":"7077","city":"","chain":"other","total_cents":0,"lines":[]}""",
                    ).jsonObject,
            )

        assertNull(receipt.boughtOn)
        assertNull(receipt.postalCode)
        assertNull(receipt.city)
        assertNull(receipt.chain)
        assertNull(receipt.totalCents)
    }

    @Test
    fun thePicturesAreSentWithAForcedTool() =
        runTest {
            val success = LlmResult.Success("", listOf(ToolCall("t1", "report_receipt", ANSWER)))

            assertIs<AnalyzeResult.Read>(analyzer(success).analyze("file", listOf("Milch")))

            val request = sent!!
            assertEquals("report_receipt", request.forceTool)
            assertEquals(1, assertIs<LlmMessage.Pictures>(request.messages.single()).jpegs.size)
        }

    @Test
    fun theLinesComeBackFiled() {
        val input =
            Json
                .parseToJsonElement(
                    """
                    {"lines":[
                     {"name":"SCHI-KAESE-CROIS","gross_cents":79,"bucket":"tidy","clean_name":"Schinken-Käse-Croissant",
                      "group":"Croissant","pack_amount":0,"pack_unit":"none"},
                     {"name":"Tüte","gross_cents":25,"bucket":"drop","clean_name":"","group":""},
                     {"name":"Apfelringe","gross_cents":149}]}
                    """,
                ).jsonObject

        val suggestions = parseAnalyzedReceipt(input).lines.map { it.suggested }

        assertEquals(TidyProposal(0, LineBucket.TIDY, "Schinken-Käse-Croissant", "Croissant", null), suggestions[0])
        assertEquals(LineBucket.DROP, suggestions[1]?.bucket)
        assertNull(suggestions[2])
    }

    @Test
    fun theKnownGroupsGoWithThePicture() =
        runTest {
            analyzer(LlmResult.Success("")).analyze("file", listOf("Milch", "Skyr"))

            val message = assertIs<LlmMessage.Pictures>(sent!!.messages.single())
            assertEquals("Report this receipt. Known groups: Milch, Skyr", message.text)
        }

    @Test
    fun aReadOnlyRequestDoesNotAskForFiling() =
        runTest {
            analyzer(LlmResult.Success("")).analyze("file", null)

            val request = sent!!
            assertEquals(
                "Report this receipt.",
                assertIs<LlmMessage.Pictures>(request.messages.single()).text,
            )
            val schema =
                request.tools
                    .single()
                    .inputSchema
                    .toString()
            assertFalse(schema.contains("bucket"))
            assertFalse(request.system.contains("price book"))
        }

    @Test
    fun whenAiIsOffNothingIsSent() =
        runTest {
            val result = analyzer(LlmResult.Success(""), available = false).analyze("file", listOf("Milch"))

            assertIs<AnalyzeResult.Failed>(result)
            assertNull(sent)
        }

    @Test
    fun aPictureThatCannotBeOpenedIsNotSent() =
        runTest {
            val result = analyzer(LlmResult.Success(""), images = emptyList()).analyze("file", listOf("Milch"))

            assertIs<AnalyzeResult.Failed>(result)
            assertNull(sent)
        }

    @Test
    fun aFailureIsExplained() =
        runTest {
            val result = analyzer(LlmResult.Failure(LlmFailure.NETWORK)).analyze("file", listOf("Milch"))

            assertEquals(AnalyzeResult.Failed("No connection to the AI."), result)
        }
}
