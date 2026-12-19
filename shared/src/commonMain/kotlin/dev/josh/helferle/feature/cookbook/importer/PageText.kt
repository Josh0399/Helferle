package dev.josh.helferle.feature.cookbook.importer

/** What goes to the AI is cut to this many characters, to save tokens. */
const val MAX_PAGE_TEXT = 20_000

private const val CONTEXT_BEFORE_INGREDIENTS = 2_000

private val DROPPED_BLOCKS =
    Regex(
        "<(script|style|nav|header|footer|aside|noscript|svg|form|iframe|template|button|select)\\b[^>]*>.*?</\\1\\s*>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
private val COMMENTS = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
private val LINE_BREAKS =
    Regex("<\\s*(br|/p|/div|/li|/tr|/h[1-6]|/section|/article|/ul|/ol|/table)\\b[^>]*>", RegexOption.IGNORE_CASE)
private val TAGS = Regex("<[^>]+>")
private val SPACES = Regex("[ \\t\\u00A0]+")
private val BLANK_LINES = Regex("\\n\\s*\\n+")
private val INGREDIENT_HINT = Regex("zutaten|ingredients", RegexOption.IGNORE_CASE)

/**
 * The readable text of a page: no scripts, styles, menus, headers, footers or side bars, and no markup. If the text is
 * longer than [max], the part around the ingredient list is kept, because that is where the recipe is.
 */
fun cleanPageText(
    html: String,
    max: Int = MAX_PAGE_TEXT,
): String {
    val text =
        html
            .replace(COMMENTS, " ")
            .replace(DROPPED_BLOCKS, " ")
            .replace(LINE_BREAKS, "\n")
            .replace(TAGS, " ")
            .let(::decodeEntities)
            .replace(SPACES, " ")
            .lines()
            .joinToString("\n") { it.trim() }
            .replace(BLANK_LINES, "\n")
            .trim()
    if (text.length <= max) return text
    val hint = INGREDIENT_HINT.find(text)?.range?.first ?: 0
    val start = (hint - CONTEXT_BEFORE_INGREDIENTS).coerceIn(0, text.length - max)
    return text.substring(start, start + max)
}

/** The text of a snippet of HTML as one line: markup removed, entities decoded, spaces collapsed. */
fun plainText(html: String): String =
    decodeEntities(html.replace(LINE_BREAKS, " ").replace(TAGS, " ")).replace(Regex("\\s+"), " ").trim()

private val NAMED_ENTITIES =
    mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "deg" to "°",
        "frac12" to "½",
        "frac14" to "¼",
        "frac34" to "¾",
        "ndash" to "–",
        "mdash" to "—",
        "auml" to "ä",
        "ouml" to "ö",
        "uuml" to "ü",
        "Auml" to "Ä",
        "Ouml" to "Ö",
        "Uuml" to "Ü",
        "szlig" to "ß",
        "eacute" to "é",
        "egrave" to "è",
        "hellip" to "…",
    )
private val ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z0-9]+);")

internal fun decodeEntities(text: String): String =
    ENTITY.replace(text) { match ->
        val body = match.groupValues[1]
        when {
            body.startsWith("#x") || body.startsWith("#X") -> codePoint(body.drop(2).toIntOrNull(HEX))
            body.startsWith("#") -> codePoint(body.drop(1).toIntOrNull())
            else -> NAMED_ENTITIES[body]
        } ?: match.value
    }

private const val HEX = 16
private const val MAX_BMP = 0xFFFF

/** Only characters of the basic plane; anything else stays as it was written. */
private fun codePoint(code: Int?): String? = code?.takeIf { it in 1..MAX_BMP }?.toChar()?.toString()
