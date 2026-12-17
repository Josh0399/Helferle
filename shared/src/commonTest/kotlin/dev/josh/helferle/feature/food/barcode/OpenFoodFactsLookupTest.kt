package dev.josh.helferle.feature.food.barcode

import dev.josh.helferle.feature.food.domain.FoodUnit
import dev.josh.helferle.feature.food.label.LabelValues
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

// A real answer of Open Food Facts, cut down to what matters.
private const val NUTELLA =
    """{"code":"3017620422003","product":{"brands":"Ferrero, Nutella","nutriments":{"carbohydrates_100g":57.5,
    "energy-kcal_100g":539,"energy-kj_100g":2252,"fat_100g":30.9,"proteins_100g":6.3,"salt_100g":0.107},
    "product_name":"Nutella","product_quantity_unit":"g","serving_quantity":15},"status":1,
    "status_verbose":"product found"}"""

class OpenFoodFactsLookupTest {
    private var request: HttpRequestData? = null
    private var calls = 0

    private fun lookup(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ) = OpenFoodFactsLookup(
        HttpClient(
            MockEngine {
                calls++
                request = it
                respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        ),
    )

    @Test
    fun aKnownProduct() =
        runTest {
            val found = assertIs<Lookup.Found>(lookup(NUTELLA).find("3017620422003")).product
            assertEquals("Nutella", found.name)
            assertEquals("Ferrero", found.brand)
            assertEquals(LabelValues(539.0, 6.3, 57.5, 30.9, FoodUnit.G), found.values)
            assertEquals(15.0, found.servingAmount)
            assertNull(describe(found))
        }

    @Test
    fun onlyTheBarcodeAndAGenericAgentAreSent() =
        runTest {
            lookup(NUTELLA).find("3017620422003")
            val sent = request!!
            assertEquals("/api/v2/product/3017620422003.json", sent.url.encodedPath)
            assertEquals(USER_AGENT, sent.headers[HttpHeaders.UserAgent])
            assertEquals(setOf("fields"), sent.url.parameters.names())
            assertTrue("@" !in USER_AGENT)
        }

    @Test
    fun anUnknownBarcodeIsNotAnError() =
        runTest {
            assertEquals(Lookup.NotFound, lookup("""{"code":"4000000000006","status":0}""").find("4000000000006"))
            assertEquals(Lookup.NotFound, lookup("{}", HttpStatusCode.NotFound).find("4000000000006"))
        }

    @Test
    fun aBusyServiceOrGarbageIsAFailure() =
        runTest {
            assertEquals(Lookup.Failed, lookup("slow down", HttpStatusCode.TooManyRequests).find("4000000000006"))
            assertEquals(Lookup.Failed, lookup("<html>").find("4000000000006"))
        }

    @Test
    fun noNetworkIsAFailure() =
        runTest {
            val offline = OpenFoodFactsLookup(HttpClient(MockEngine { error("no network") }))
            assertEquals(Lookup.Failed, offline.find("4000000000006"))
        }

    @Test
    fun aBadBarcodeIsNeverSent() =
        runTest {
            val lookup = lookup(NUTELLA)
            assertEquals(Lookup.NotFound, lookup.find("../../etc"))
            assertEquals(Lookup.NotFound, lookup.find("123"))
            assertEquals(0, calls)
        }

    @Test
    fun kjIsUsedWhenThereIsNoKcal() =
        runTest {
            val body = """{"status":1,"product":{"product_name":"X","nutriments":{"energy-kj_100g":1046}}}"""
            assertEquals(250.0, assertIs<Lookup.Found>(lookup(body).find("4000000000006")).product.values.kcal)
        }

    @Test
    fun absurdValuesAreLeftOut() =
        runTest {
            val body =
                """{"status":1,"product":{"product_name":"X","nutriments":
                {"energy-kcal_100g":5400,"proteins_100g":600,"fat_100g":-3,"carbohydrates_100g":"12.5"}}}"""
            val values = assertIs<Lookup.Found>(lookup(body).find("4000000000006")).product.values
            assertEquals(LabelValues(carbs = 12.5, unit = FoodUnit.G), values)
        }

    @Test
    fun aProductWithoutNutritionSaysSo() =
        runTest {
            val body = """{"status":1,"product":{"product_name":"Mystery bar","brands":"","nutriments":{}}}"""
            val found = assertIs<Lookup.Found>(lookup(body).find("4000000000006")).product
            assertNull(found.brand)
            assertEquals("This product has no nutrition values yet. Type them in or scan the label.", describe(found))
        }

    @Test
    fun aDrinkIsPer100Ml() =
        runTest {
            val body = """{"status":1,"product":{"product_quantity_unit":"ml","nutriments":{"energy-kcal_100g":42}}}"""
            val found = assertIs<Lookup.Found>(lookup(body).find("4000000000006")).product
            assertEquals(FoodUnit.ML, found.values.unit)
        }
}
