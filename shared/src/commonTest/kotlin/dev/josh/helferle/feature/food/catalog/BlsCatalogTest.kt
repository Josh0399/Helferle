package dev.josh.helferle.feature.food.catalog

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BlsCatalogTest {
    private val catalog =
        BlsCatalog.parse(
            """
            C131000;Hafer ganzes Korn, roh;343;11.38;53.7;7.09
            C133000;Hafer Flocken;348;13.22;53.3;6.65
            C137000;Hafer Grütze;351;15.9;53.3;5.84
            F100000;Apfel roh;54;0.3;;0.4
            F100001;Apfelmus;70;0.2;16;0.1
            B000001;Brot Hafer;250;8;45;3
            X000001;Kaputt;abc;1;2;3
            X000002;;10;1;2;3
            X000003;Zu kurz;10
            """.trimIndent(),
        )

    private fun names(query: String) = catalog.search(query, 10).map { it.name }

    @Test
    fun linesWithoutNameOrKcalAreSkipped() {
        assertEquals(6, catalog.size)
    }

    @Test
    fun aMissingMacroStaysUnknownInsteadOfZero() {
        val apple = catalog.search("apfel roh", 1).single()
        assertEquals(54.0, apple.per100.kcal)
        assertNull(apple.per100.carbs)
    }

    @Test
    fun aCompoundWordFindsTheTwoWordName() {
        assertEquals(listOf("Hafer Flocken"), names("haferflocken"))
    }

    @Test
    fun umlautsAndCaseDoNotMatter() {
        assertEquals(listOf("Hafer Grütze"), names("GRUTZE"))
        assertEquals(listOf("Hafer Grütze"), names("grütze"))
    }

    @Test
    fun everyWordMustBeInTheName() {
        assertEquals(listOf("Hafer ganzes Korn, roh"), names("korn hafer"))
        assertEquals(emptyList(), names("hafer birne"))
    }

    @Test
    fun aNameThatStartsWithTheQueryComesBeforeOneThatOnlyContainsIt() {
        // "Brot Hafer" is shorter, but "Hafer ..." starts with the word that was typed.
        assertEquals("Brot Hafer", names("hafer").last())
        assertTrue(names("hafer").dropLast(1).all { it.startsWith("Hafer") })
    }

    @Test
    fun amongEqualMatchesTheShorterNameComesFirst() {
        assertEquals(listOf("Apfelmus", "Apfel roh"), names("apfel"))
    }

    @Test
    fun aBlankQueryFindsNothingAndTheLimitHolds() {
        assertEquals(emptyList(), names("  "))
        assertEquals(2, catalog.search("hafer", 2).size)
    }
}
