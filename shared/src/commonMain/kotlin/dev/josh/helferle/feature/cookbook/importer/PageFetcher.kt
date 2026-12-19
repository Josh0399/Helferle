package dev.josh.helferle.feature.cookbook.importer

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.io.readByteArray

/** Why a page could not be loaded. The [message] is meant for the user. */
class PageFetchException(
    message: String,
    /** True if a second try may work, as after an answer of the 5xx kind. */
    val retryable: Boolean = false,
) : Exception(message)

/** Loads the HTML of a web page. Behind an interface, so a headless browser can replace it later (ADR 0041). */
fun interface PageFetcher {
    /** Returns the HTML, or throws [PageFetchException]. */
    suspend fun fetch(url: String): String
}

/** Pages are small. Anything bigger is cut off, so a huge file cannot fill the memory. */
internal const val MAX_PAGE_BYTES = 3_000_000L
private const val MAX_REDIRECTS = 5
private const val CONNECT_TIMEOUT_MS = 8_000L
private const val REQUEST_TIMEOUT_MS = 20_000L
private const val RETRY_DELAY_MS = 800L
private const val CACHE_MS = 15 * 60_000L
private const val CACHE_SIZE = 8

/**
 * Plain HTTP and nothing else: no script runs, so pages that build themselves in the browser come back without a
 * recipe. Every address, also each redirect, goes through [checkFetchableUrl]. The user's data is not sent: the User-Agent
 * is generic. One retry for a network error or a 5xx answer, and the last pages are kept for 15 minutes, so a second
 * try (for example after the AI step failed) does not load the page again.
 */
class KtorPageFetcher(
    private val client: HttpClient =
        HttpClient {
            // Redirects are followed by hand, because each target has to pass the address check.
            followRedirects = false
            install(HttpTimeout) {
                connectTimeoutMillis = CONNECT_TIMEOUT_MS
                requestTimeoutMillis = REQUEST_TIMEOUT_MS
            }
        },
    private val now: () -> Long = { 0L },
) : PageFetcher {
    private class Cached(
        val at: Long,
        val html: String,
    )

    private val cache = LinkedHashMap<String, Cached>()

    override suspend fun fetch(url: String): String {
        val first = checkFetchableUrl(url)
        cache[first]?.takeIf { now() - it.at < CACHE_MS }?.let { return it.html }
        val html = loadWithRetry(first)
        cache[first] = Cached(now(), html)
        while (cache.size > CACHE_SIZE) cache.remove(cache.keys.first())
        return html
    }

    private suspend fun loadWithRetry(url: String): String =
        try {
            load(url)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: PageFetchException) {
            // A refusal (403, 404, not a page) will not change on a second try.
            if (e.retryable) retry(url) else throw e
        } catch (_: Exception) {
            retry(url)
        }

    private suspend fun retry(url: String): String {
        delay(RETRY_DELAY_MS)
        return try {
            load(url)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: PageFetchException) {
            throw e
        } catch (_: Exception) {
            throw PageFetchException("The page could not be reached. Check your connection and the link.")
        }
    }

    private suspend fun load(start: String): String {
        var current = start
        repeat(MAX_REDIRECTS + 1) {
            val response =
                client.get(current) {
                    header(HttpHeaders.UserAgent, USER_AGENT)
                    header(HttpHeaders.Accept, "text/html,application/xhtml+xml")
                }
            val status = response.status
            if (status in REDIRECTS) {
                val location =
                    response.headers[HttpHeaders.Location]
                        ?: throw PageFetchException("The page sent you somewhere that does not exist.")
                // A relative target is resolved against the current address.
                current =
                    try {
                        checkFetchableUrl(resolve(current, location))
                    } catch (e: IllegalArgumentException) {
                        // Not retried: a refusal does not change on a second try.
                        throw PageFetchException("The page sent you to an address that is not allowed. ${e.message}")
                    }
                return@repeat
            }
            if (!status.isSuccess()) throw statusFailure(status)
            return readHtml(response)
        }
        throw PageFetchException("The page sent you around in circles.")
    }

    private suspend fun readHtml(response: HttpResponse): String {
        val type = response.contentType()
        val isPage =
            type == null ||
                type.contentType == "text" ||
                type.contentSubtype.contains("html") ||
                type.contentSubtype.contains("xml")
        if (!isPage) throw PageFetchException("This link is not a web page.")
        val bytes = response.bodyAsChannel().readBuffer(MAX_PAGE_BYTES).readByteArray()
        return bytes.decodeToString()
    }

    private fun statusFailure(status: HttpStatusCode): PageFetchException =
        when {
            status == HttpStatusCode.Forbidden || status == HttpStatusCode.Unauthorized ||
                status.value == STATUS_TOO_MANY -> {
                PageFetchException("The site does not let apps read this page (${status.value}).")
            }

            status == HttpStatusCode.NotFound || status == HttpStatusCode.Gone -> {
                PageFetchException("The page was not found (${status.value}). Check the link.")
            }

            status.value >= SERVER_ERRORS -> {
                PageFetchException("The site has a problem right now (${status.value}).", retryable = true)
            }

            else -> {
                PageFetchException("The page could not be loaded (${status.value}).")
            }
        }
}

private val REDIRECTS =
    listOf(
        HttpStatusCode.MovedPermanently,
        HttpStatusCode.Found,
        HttpStatusCode.SeeOther,
        HttpStatusCode.TemporaryRedirect,
        HttpStatusCode.PermanentRedirect,
    )

private const val STATUS_TOO_MANY = 429
private const val SERVER_ERRORS = 500

/** Generic on purpose: nothing about the user, the device or this project goes out (like ADR 0036). */
internal const val USER_AGENT = "PersonalRecipeImport/1.0"

private fun resolve(
    base: String,
    location: String,
): String =
    if (location.startsWith("http://", ignoreCase = true) || location.startsWith("https://", ignoreCase = true)) {
        location
    } else {
        val url = Url(base)
        val origin = "${url.protocol.name}://${url.host}${if (url.specifiedPort != 0) ":${url.specifiedPort}" else ""}"
        if (location.startsWith("/")) origin + location else "$origin/${location.trimStart('/')}"
    }

private val ALLOWED_PORTS = setOf(80, 443, 8080, 8443)

/**
 * The address a page may be loaded from, normalised, or [IllegalArgumentException] with a message for the user.
 * Only http and https, no login in the address, no IP addresses, no local or single-word host names (so the router,
 * the phone's own services or the company network cannot be reached through a link) and only the usual web ports.
 * Not covered: a public name that points to a private address by DNS (see ADR 0041).
 */
fun checkFetchableUrl(raw: String): String {
    val text = raw.trim().let { if (it.contains("://")) it else "https://$it" }
    val url = runCatching { Url(text) }.getOrNull() ?: throw IllegalArgumentException("This is not a web address.")
    val scheme = url.protocol.name
    require(scheme == "http" || scheme == "https") { "Only http and https links can be loaded." }
    require(url.user == null && url.password == null) { "Links with a login in them are not loaded." }
    val host = url.host.lowercase().trim('.')
    require(host.isNotEmpty()) { "This is not a web address." }
    require(!host.contains(':') && !host.startsWith("[")) { "Links to an IP address are not loaded." }
    val labels = host.split('.')
    // A top level domain always has a letter: all-number hosts are IP addresses in some form (also 2130706433, 0x7f.1).
    require(labels.size >= 2 && labels.last().any(Char::isLetter) && !labels.last().startsWith("0x")) {
        if (labels.size < 2) "Local or internal addresses are not loaded." else "Links to an IP address are not loaded."
    }
    require(INTERNAL_SUFFIXES.none { host == it || host.endsWith(".$it") }) {
        "Local or internal addresses are not loaded."
    }
    val port = url.port
    require(port in ALLOWED_PORTS) { "Only the usual web ports are allowed." }
    return text
}

private val INTERNAL_SUFFIXES = listOf("localhost", "local", "internal", "lan", "home", "home.arpa", "intranet", "corp")
