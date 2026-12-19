package dev.josh.helferle.feature.cookbook.importer

private const val LONG_STEP = 260
private const val CHUNK = 200
private const val SHORT_WORD = 2

private val LEADING_MARK =
    Regex("^\\s*(?:(?:schritt|step)\\s*\\d+\\s*[:.)-]?|\\d{1,2}\\s*[.)]|[-•*–▪●]+)\\s*", RegexOption.IGNORE_CASE)
private val INLINE_NUMBER = Regex("(?:^|\\s)(\\d{1,2})\\s*[.)]\\s+(?=\\p{Lu})")

/**
 * Cleans up recipe steps that came as one block of text: one step per line, without numbers or bullets. Inline numbering
 * ("1. Mix. 2. Bake.") is split, and a very long paragraph is cut at sentence ends into pieces of about two or three
 * sentences. Short steps that are already fine are only trimmed.
 */
fun normalizeSteps(raw: List<String>): List<String> =
    raw
        .flatMap { it.replace("\r", "\n").split('\n') }
        .flatMap(::splitInlineNumbers)
        .map { it.replace(LEADING_MARK, "").replace(Regex("\\s+"), " ").trim() }
        .filter { it.isNotEmpty() }
        .flatMap(::splitLong)

/** "1. Mix. 2. Bake." is two steps, but only if the numbers count up, so "bake at 180. Then..." stays whole. */
private fun splitInlineNumbers(line: String): List<String> {
    val marks = INLINE_NUMBER.findAll(line).toList()
    if (marks.size < 2 || marks.first().groupValues[1] != "1") return listOf(line)
    val counting = marks.map { it.groupValues[1].toInt() }.zipWithNext().all { (a, b) -> b == a + 1 }
    if (!counting) return listOf(line)
    val starts = marks.map { it.range.first }
    val pieces = mutableListOf<String>()
    if (starts.first() > 0) pieces += line.substring(0, starts.first())
    starts.forEachIndexed { index, start ->
        pieces += line.substring(start, starts.getOrElse(index + 1) { line.length })
    }
    return pieces
}

private fun splitLong(step: String): List<String> {
    if (step.length <= LONG_STEP) return listOf(step)
    val result = mutableListOf<String>()
    var current = StringBuilder()
    for (sentence in sentences(step)) {
        if (current.isNotEmpty() && current.length + sentence.length > CHUNK) {
            result += current.toString().trim()
            current = StringBuilder()
        }
        if (current.isNotEmpty()) current.append(' ')
        current.append(sentence)
    }
    if (current.isNotEmpty()) result += current.toString().trim()
    return result
}

/** Cuts after . ! ? when a capital letter follows, but not after a number or an abbreviation such as "z. B.". */
private fun sentences(text: String): List<String> {
    val parts = mutableListOf<String>()
    var start = 0
    for (i in text.indices) {
        val c = text[i]
        if (c != '.' && c != '!' && c != '?') continue
        val next = text.getOrNull(i + 1)
        val afterNext = text.getOrNull(i + 2)
        if (next != ' ' || afterNext == null || !afterNext.isUpperCase()) continue
        val word = text.substring(start, i).substringAfterLast(' ')
        if (c == '.' && (word.all { it.isDigit() } || word.length <= SHORT_WORD)) continue
        parts += text.substring(start, i + 1).trim()
        start = i + 1
    }
    if (start < text.length) parts += text.substring(start).trim()
    return parts.filter { it.isNotEmpty() }
}
