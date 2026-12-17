package dev.josh.helferle.feature.food.barcode

import dev.josh.helferle.feature.food.domain.BARCODE_LENGTHS
import dev.josh.helferle.feature.food.domain.FoodUnit
import dev.josh.helferle.feature.food.label.LabelValues
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.math.roundToInt

/**
 * Open Food Facts asks every client for its own User-Agent. The name is generic on purpose: nothing about the
 * user, the device or this project goes out, only the barcode (ADR 0036).
 */
internal const val USER_AGENT = "PersonalFoodTracker/1.0"

private const val FIELDS = "product_name,brands,nutriments,serving_quantity,product_quantity_unit"
private const val KJ_PER_KCAL = 4.184
private const val MAX_KCAL_PER_100 = 1000.0
private const val MAX_GRAMS_PER_100 = 100.0

/** The free Open Food Facts database (ODbL, https://world.openfoodfacts.org/terms-of-use). 15 lookups a minute. */
class OpenFoodFactsLookup(
    private val client: HttpClient = HttpClient(),
    private val baseUrl: String = "https://world.openfoodfacts.org",
) : ProductLookup {
    override suspend fun find(barcode: String): Lookup {
        // Digits only, so nothing else can end up in the address.
        if (barcode.length !in BARCODE_LENGTHS || !barcode.all(Char::isDigit)) return Lookup.NotFound
        return try {
            val response =
                client.get("$baseUrl/api/v2/product/$barcode.json") {
                    parameter("fields", FIELDS)
                    header(HttpHeaders.UserAgent, USER_AGENT)
                }
            when {
                response.status == HttpStatusCode.NotFound -> Lookup.NotFound
                !response.status.isSuccess() -> Lookup.Failed
                else -> parseProduct(barcode, response.bodyAsText())
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Lookup.Failed
        }
    }
}

internal fun parseProduct(
    barcode: String,
    body: String,
): Lookup {
    val root = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return Lookup.Failed
    if ((root["status"] as? JsonPrimitive)?.intOrNull != 1) return Lookup.NotFound
    val product = root["product"] as? JsonObject ?: return Lookup.NotFound
    val nutriments = product["nutriments"] as? JsonObject

    fun number(
        from: JsonObject?,
        key: String,
    ): Double? = (from?.get(key) as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() && it >= 0 }

    fun grams(key: String) = number(nutriments, key)?.takeIf { it <= MAX_GRAMS_PER_100 }
    val kcal =
        (number(nutriments, "energy-kcal_100g") ?: number(nutriments, "energy-kj_100g")?.let { it / KJ_PER_KCAL })
            ?.takeIf { it <= MAX_KCAL_PER_100 }
            ?.let { it.roundToInt().toDouble() }
    val unit =
        if ((product["product_quantity_unit"] as? JsonPrimitive)?.contentOrNull ==
            "ml"
        ) {
            FoodUnit.ML
        } else {
            FoodUnit.G
        }
    return Lookup.Found(
        ScannedProduct(
            barcode = barcode,
            name = text(product["product_name"]),
            // Several brands come as "Ferrero, Nutella": the maker is the first.
            brand = text(product["brands"])?.substringBefore(',')?.trim()?.ifEmpty { null },
            values = LabelValues(kcal, grams("proteins_100g"), grams("carbohydrates_100g"), grams("fat_100g"), unit),
            servingAmount = number(product, "serving_quantity")?.takeIf { it > 0 },
        ),
    )
}

private fun text(element: Any?): String? = (element as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }
