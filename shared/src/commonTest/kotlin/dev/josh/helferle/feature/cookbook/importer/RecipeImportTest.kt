package dev.josh.helferle.feature.cookbook.importer

import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmRequest
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.domain.ToolCall
import dev.josh.helferle.feature.cookbook.domain.RecipeUnit
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** An AI that must not be asked. */
private object NoLlm : LlmProvider {
    override suspend fun reply(request: LlmRequest): LlmResult = error("The AI must not be called here")
}

// Only made-up pages and recipes here.
class RecipeImportTest {
    private fun page(json: String) =
        """<html><head><script type="application/ld+json">$json</script></head><body>x</body></html>"""

    @Test
    fun readsARecipeFromJsonLd() {
        val html =
            page(
                """{"@context":"https://schema.org","@type":"Recipe","name":"Test Soup &amp; Bread",
                "recipeYield":"4 servings","totalTime":"PT1H15M",
                "recipeIngredient":["200 g Mehl","2 EL Öl","1 1/2 cups sugar","Salz","3-4 Zwiebeln"],
                "recipeInstructions":[{"@type":"HowToStep","text":"1. Mix."},
                  {"@type":"HowToSection","itemListElement":[{"@type":"HowToStep","text":"Bake."}]}],
                "nutrition":{"calories":"350 kcal","proteinContent":"12 g","carbohydrateContent":"40.4 g","fatContent":"9 g"}}""",
            )
        val draft = assertNotNull(recipeFromHtml(html))
        assertEquals("Test Soup & Bread", draft.name)
        assertEquals(4, draft.servings)
        assertEquals(75, draft.minutes)
        assertEquals(listOf("Mix.", "Bake."), draft.steps)
        assertEquals(350, draft.nutrition.kcal)
        assertEquals(40, draft.nutrition.carbs)
        val ingredients = draft.ingredients
        assertEquals(Triple("Mehl", 200.0, RecipeUnit.G), ingredients[0].let { Triple(it.name, it.amount, it.unit) })
        assertEquals(RecipeUnit.TABLESPOON, ingredients[1].unit)
        // An unknown unit stays in the name instead of becoming a wrong unit.
        assertEquals("cups sugar", ingredients[2].name)
        assertEquals(1.5, ingredients[2].amount)
        assertNull(ingredients[3].amount)
        assertEquals(3.0, ingredients[4].amount)
    }

    @Test
    fun findsTheRecipeInAGraphAndInTypeLists() {
        val html =
            page(
                """{"@graph":[{"@type":"WebSite","name":"x"},{"@type":["Recipe","Thing"],"name":"R","recipeIngredient":["1 Ei"]}]}""",
            )
        assertEquals("R", recipeFromHtml(html)?.name)
    }

    @Test
    fun ignoresPagesWithoutUsableRecipeData() {
        assertNull(recipeFromHtml("<html><body>nothing</body></html>"))
        assertNull(recipeFromHtml(page("{ broken json")))
        assertNull(recipeFromHtml(page("""{"@type":"Recipe","name":"Empty"}""")))
    }

    @Test
    fun oneBlockOfTextBecomesSeparateSteps() {
        // Inline numbering, counting up.
        assertEquals(
            listOf("Mix the flour.", "Bake for 20 minutes."),
            normalizeSteps(listOf("1. Mix the flour. 2. Bake for 20 minutes.")),
        )
        // Lines with numbers, bullets and "Schritt".
        assertEquals(
            listOf("Mix.", "Bake.", "Eat."),
            normalizeSteps(listOf("Schritt 1: Mix.\n- Bake.\r\n3) Eat.")),
        )
        // Numbers that do not count from 1 are no step list.
        assertEquals(listOf("Heat to 180. Then wait."), normalizeSteps(listOf("Heat to 180. Then wait.")))
    }

    @Test
    fun aLongParagraphIsCutAtSentenceEnds() {
        val sentence = "Rühre den Teig gut durch und lasse ihn zugedeckt gehen. "
        val steps = normalizeSteps(listOf(sentence.repeat(12).trim()))
        assertTrue(steps.size > 2)
        assertTrue(steps.all { it.length <= 300 && it.endsWith(".") })
        // Abbreviations do not end a sentence.
        assertEquals(1, normalizeSteps(listOf("Mix z. B. flour and sugar.")).size)
    }

    @Test
    fun jsonLdInstructionsAsOneStringAreSplit() {
        val html =
            page(
                """{"@type":"Recipe","name":"R","recipeIngredient":["1 Ei"],
                "recipeInstructions":"1. Crack the egg. 2. Fry it. 3. Serve."}""",
            )
        assertEquals(listOf("Crack the egg.", "Fry it.", "Serve."), recipeFromHtml(html)?.steps)
    }

    @Test
    fun durationsAreRead() {
        assertEquals(90, durationMinutes("PT1H30M"))
        assertEquals(1440, durationMinutes("P1D"))
        assertNull(durationMinutes("soon"))
    }

    @Test
    fun cleansPageText() {
        val html =
            "<nav>Menu</nav><script>var a=1;</script><h1>Soup</h1><p>Zutaten &amp; mehr</p><footer>Imprint</footer>"
        val text = cleanPageText(html)
        assertTrue("Soup" in text && "Zutaten & mehr" in text)
        assertTrue("Menu" !in text && "var a" !in text && "Imprint" !in text)
        assertTrue(cleanPageText("a".repeat(100) + " Zutaten " + "b".repeat(500), max = 200).length == 200)
    }

    @Test
    fun blocksUnsafeAddresses() {
        listOf(
            "ftp://example.com/a",
            "http://localhost/a",
            "http://127.0.0.1/",
            "http://192.168.1.1/",
            "http://2130706433/",
            "http://[::1]/",
            "http://router/",
            "http://printer.local/",
            "http://user:pw@example.com/",
            "https://example.com:22/",
        ).forEach { url -> assertFailsWith<IllegalArgumentException>(url) { checkFetchableUrl(url) } }
        assertEquals("https://example.com/r", checkFetchableUrl("https://example.com/r"))
        assertEquals("https://example.com/r", checkFetchableUrl("example.com/r"))
    }

    @Test
    fun findsTheLinkInSharedText() {
        assertEquals("https://example.com/r?id=1", linkIn("Look: https://example.com/r?id=1."))
        assertNull(linkIn("no link"))
    }

    private fun fetcher(engine: MockEngine) = KtorPageFetcher(HttpClient(engine) { followRedirects = false })

    @Test
    fun fetchFollowsARedirectAndChecksIt() =
        runTest {
            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/old" -> {
                            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/new"))
                        }

                        "/evil" -> {
                            respond(
                                "",
                                HttpStatusCode.Found,
                                headersOf(HttpHeaders.Location, "http://127.0.0.1/"),
                            )
                        }

                        else -> {
                            respond(
                                "<html>ok</html>",
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "text/html"),
                            )
                        }
                    }
                }
            assertEquals("<html>ok</html>", fetcher(engine).fetch("https://example.com/old"))
            val refused = assertFailsWith<PageFetchException> { fetcher(engine).fetch("https://example.com/evil") }
            assertTrue("not allowed" in refused.message.orEmpty())
        }

    @Test
    fun fetchReportsRefusals() =
        runTest {
            val engine = MockEngine { respond("", HttpStatusCode.NotFound) }
            val e = assertFailsWith<PageFetchException> { fetcher(engine).fetch("https://example.com/x") }
            assertTrue("not found" in e.message.orEmpty())
        }

    @Test
    fun importerUsesPageDataBeforeTheAi() =
        runTest {
            val html = page("""{"@type":"Recipe","name":"R","recipeIngredient":["1 Ei"]}""")
            val importer =
                RecipeImporter(
                    fetcher = { html },
                    reader = ClaudeRecipeReader(NoLlm),
                    aiAllowed = { false },
                )
            val result = importer.fromLink("https://example.com/r")
            assertEquals(ImportSource.PAGE_DATA, (result as ImportResult.Success).source)
        }

    @Test
    fun importerWithoutDataAndWithoutAiExplainsWhy() =
        runTest {
            val importer =
                RecipeImporter(fetcher = {
                    "<html><body>plain</body></html>"
                }, reader = ClaudeRecipeReader(NoLlm), aiAllowed = { false })
            val result = importer.fromLink("https://example.com/r")
            assertTrue("Claude" in (result as ImportResult.Failure).message)
        }

    private fun answering(result: LlmResult) =
        ClaudeRecipeReader(
            object : LlmProvider {
                override suspend fun reply(request: LlmRequest): LlmResult = result
            },
        )

    @Test
    fun readerParsesTheToolAnswer() =
        runTest {
            val input =
                buildJsonObject {
                    put("name", "Pasta")
                    put("servings", 3)
                    putJsonArray("ingredients") {
                        addJsonObject {
                            put("name", "Nudeln")
                            put("amount", 300)
                            put("unit", "g")
                        }
                    }
                    putJsonArray("steps") { add("Cook.") }
                }
            val call = ToolCall("1", "create_recipe", input)
            val found = answering(LlmResult.Success("", listOf(call))).fromText("page") as AiRecipe.Found
            assertEquals("Pasta", found.draft.name)
            assertEquals(3, found.draft.servings)
            assertEquals(
                RecipeUnit.G,
                found.draft.ingredients
                    .single()
                    .unit,
            )
        }

    @Test
    fun readerReportsNoRecipeAndFailures() =
        runTest {
            val empty = ToolCall("1", "create_recipe", buildJsonObject { put("name", "") })
            assertTrue(answering(LlmResult.Success("", listOf(empty))).fromText("x") is AiRecipe.Failed)
            assertTrue(answering(LlmResult.Success("no tool")).fromText("x") is AiRecipe.Failed)
            val failed = answering(LlmResult.Failure(LlmFailure.NETWORK)).fromPictures(listOf(byteArrayOf(1)))
            assertEquals("No connection to the AI.", (failed as AiRecipe.Failed).message)
            assertTrue(answering(LlmResult.Failure(LlmFailure.OTHER)).fromPictures(emptyList()) is AiRecipe.Failed)
        }

    @Test
    fun importerTurnsUnsafeLinksIntoFailures() =
        runTest {
            val importer = RecipeImporter(KtorPageFetcher(), ClaudeRecipeReader(NoLlm), { false })
            assertTrue(importer.fromLink("http://localhost/x") is ImportResult.Failure)
        }
}
