package dev.josh.helferle.feature.food.catalog

import dev.josh.helferle.feature.food.domain.FoodValues

/** A generic food of the BLS, with its values per 100 g (ADR 0037). */
data class CatalogFood(
    val code: String,
    val name: String,
    val per100: FoodValues,
)

/**
 * The Bundeslebensmittelschluessel 4.0 (Max Rubner-Institut, CC BY 4.0), cut down to name, kcal, protein, carbs and
 * fat by `tools/bls-to-csv.ps1`. Searched in memory, like the stats: 7,000 short lines are nothing for a phone.
 */
class BlsCatalog private constructor(
    private val entries: List<Entry>,
) {
    private class Entry(
        val food: CatalogFood,
        val words: String,
        val squashed: String,
    )

    val size: Int get() = entries.size

    /** Foods whose name contains every word of [query], best first. A blank query finds nothing. */
    fun search(
        query: String,
        limit: Int,
    ): List<CatalogFood> {
        val tokens = fold(query).split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()
        // "Haferflocken" must find "Hafer Flocken": BLS writes compounds in two words.
        val squashed = tokens.joinToString("")
        return entries
            .mapNotNull { entry ->
                val every = tokens.all { it in entry.words }
                when {
                    !every && squashed !in entry.squashed -> null
                    entry.words.startsWith(tokens.first()) || entry.squashed.startsWith(squashed) -> entry to 0
                    else -> entry to 1
                }
            }.sortedWith(compareBy({ it.second }, { it.first.food.name.length }, { it.first.food.name }))
            .take(limit)
            .map { it.first.food }
    }

    companion object {
        val Empty = BlsCatalog(emptyList())

        /** Lines of `code;name;kcal;protein;carbs;fat`. A line without a valid name or kcal is skipped. */
        fun parse(csv: String): BlsCatalog =
            BlsCatalog(
                csv.lineSequence().mapNotNull(::parseLine).toList(),
            )

        private fun parseLine(line: String): Entry? {
            val parts = line.split(';')
            if (parts.size != 6) return null
            val (code, name) = parts
            val kcal = parts[2].toDoubleOrNull()
            if (code.isBlank() || name.isBlank() || kcal == null || kcal < 0) return null
            val values =
                FoodValues(
                    kcal = kcal,
                    protein = parts[3].toDoubleOrNull()?.takeIf { it >= 0 },
                    carbs = parts[4].toDoubleOrNull()?.takeIf { it >= 0 },
                    fat = parts[5].toDoubleOrNull()?.takeIf { it >= 0 },
                )
            val words = fold(name)
            return Entry(CatalogFood(code, name.trim(), values), words, words.replace(" ", ""))
        }

        /** Lower case, without umlauts and with simple word separators, so "Grütze" matches "grutze". */
        internal fun fold(text: String): String =
            buildString {
                for (char in text.lowercase()) {
                    when (char) {
                        'ä' -> append('a')
                        'ö' -> append('o')
                        'ü' -> append('u')
                        'ß' -> append("ss")
                        ',', '/', '-', '(', ')' -> append(' ')
                        else -> append(char)
                    }
                }
            }.replace(Regex(" +"), " ").trim()
    }
}
