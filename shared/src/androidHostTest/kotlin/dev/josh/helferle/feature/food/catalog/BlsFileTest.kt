package dev.josh.helferle.feature.food.catalog

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Guards the file that ships in the app: it is made by `tools/bls-to-csv.ps1` and must stay readable. */
class BlsFileTest {
    private val csv = File("src/commonMain/composeResources/files/bls.csv").readText()
    private val catalog = BlsCatalog.parse(csv)

    @Test
    fun theWholeFileIsReadable() {
        val lines = csv.lines().filter { it.isNotBlank() }
        assertEquals(lines.size, catalog.size, "A line of bls.csv is malformed")
        assertTrue(catalog.size > 7000)
    }

    @Test
    fun everyday_foodsAreFoundByTheNamePeopleType() {
        assertEquals("Hafer Flocken", catalog.search("haferflocken", 5).first().name)
        assertTrue(catalog.search("apfel", 5).isNotEmpty())
        assertTrue(catalog.search("grütze", 5).any { it.name.contains("ü") }, "Umlauts were lost in the file")
    }

    @Test
    fun valuesAreSane() {
        val oats = catalog.search("haferflocken", 1).single().per100
        assertEquals(348.0, oats.kcal)
        assertTrue(oats.protein!! in 10.0..16.0)
    }
}
