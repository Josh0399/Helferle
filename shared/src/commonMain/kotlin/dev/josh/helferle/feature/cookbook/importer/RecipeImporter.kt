package dev.josh.helferle.feature.cookbook.importer

import dev.josh.helferle.feature.cookbook.domain.RecipeDraft
import kotlinx.coroutines.CancellationException

/** Where an imported recipe was read from, so the user knows how far to trust it. */
enum class ImportSource {
    /** The page's own recipe data. */
    PAGE_DATA,

    /** Claude read the page text or a picture. */
    AI,
}

sealed interface ImportResult {
    data class Success(
        val draft: RecipeDraft,
        val source: ImportSource,
    ) : ImportResult

    /** [message] is for the user. */
    data class Failure(
        val message: String,
    ) : ImportResult
}

/**
 * Turns a link or pictures into a recipe draft (ADR 0041). A link is read without AI whenever the page has recipe data;
 * the AI only steps in when the user allowed it. Nothing is saved here: the user checks the draft in the editor.
 */
class RecipeImporter(
    private val fetcher: PageFetcher,
    private val reader: ClaudeRecipeReader,
    /** True only if the AI is on, a key is saved and the user agreed to reading recipes with it. */
    private val aiAllowed: () -> Boolean,
    private val loadImages: suspend (String) -> List<ByteArray> = { emptyList() },
) {
    val aiAvailable: Boolean get() = aiAllowed()

    suspend fun fromLink(link: String): ImportResult {
        val html =
            try {
                fetcher.fetch(link)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: PageFetchException) {
                return ImportResult.Failure(e.message.orEmpty())
            } catch (e: IllegalArgumentException) {
                return ImportResult.Failure(e.message ?: "This is not a web address.")
            }
        recipeFromHtml(html)?.let { return ImportResult.Success(it, ImportSource.PAGE_DATA) }
        if (!aiAllowed()) {
            return ImportResult.Failure(
                "This page has no recipe data that the app can read. " +
                    "Turn on \"Let Claude read recipes\" to let the AI read the page text.",
            )
        }
        val text = cleanPageText(html)
        if (text.length <
            MIN_TEXT
        ) {
            return ImportResult.Failure("The page has no text to read. It may need a browser to show.")
        }
        return fromAi(reader.fromText(text))
    }

    suspend fun fromPhotos(files: List<String>): ImportResult {
        if (!aiAllowed()) return ImportResult.Failure("Turn on \"Let Claude read recipes\" first.")
        val images =
            try {
                files.flatMap { loadImages(it) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return ImportResult.Failure("The picture could not be opened.")
            }
        return fromAi(reader.fromPictures(images))
    }

    private fun fromAi(answer: AiRecipe): ImportResult =
        when (answer) {
            is AiRecipe.Found -> ImportResult.Success(answer.draft, ImportSource.AI)
            is AiRecipe.Failed -> ImportResult.Failure(answer.message)
        }
}

/** Less than this is a page without content, for example one that builds itself with a script. */
private const val MIN_TEXT = 200

private val LINK = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)

/** The first web address in a text that was shared to the app, without punctuation that ended the sentence. */
fun linkIn(text: String): String? = LINK.find(text)?.value?.trimEnd('.', ',', ')', ';', '!', '?')
