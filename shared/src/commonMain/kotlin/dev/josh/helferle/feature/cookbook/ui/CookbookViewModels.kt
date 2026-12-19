package dev.josh.helferle.feature.cookbook.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.cookbook.domain.CookbookUseCases
import dev.josh.helferle.feature.cookbook.domain.Recipe
import dev.josh.helferle.feature.cookbook.domain.RecipeDraft
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// Keeps the database flows alive during short pauses such as screen rotation.
private const val STOP_TIMEOUT_MS = 5_000L

data class CookbookUiState(
    val recipes: List<Recipe> = emptyList(),
    val trash: List<Recipe> = emptyList(),
    val loading: Boolean = true,
)

/** All recipes, for the list and for the reading view. */
class CookbookViewModel(
    private val cookbook: CookbookUseCases,
) : ViewModel() {
    val state: StateFlow<CookbookUiState> =
        combine(cookbook.observeRecipes(), cookbook.observeTrash()) { recipes, trash ->
            CookbookUiState(recipes = recipes, trash = trash, loading = false)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CookbookUiState())

    fun delete(id: String) = perform { cookbook.delete(id) }

    fun restore(id: String) = perform { cookbook.restore(id) }

    fun deleteForever(id: String) = perform { cookbook.deleteForever(id) }

    fun emptyTrash() = perform { cookbook.emptyTrash() }

    private fun perform(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

/** Recipes whose name or one of whose ingredients contains [query]. */
fun List<Recipe>.matching(query: String): List<Recipe> {
    val wanted = query.trim()
    if (wanted.isEmpty()) return this
    return filter { recipe ->
        recipe.name.contains(wanted, ignoreCase = true) ||
            recipe.ingredients.any { it.name.contains(wanted, ignoreCase = true) }
    }
}

/**
 * The recipe form that is open. One editing session runs from [begin] to [end]; the form lives here
 * and not in the screen, so it survives rotation.
 */
class RecipeEditorViewModel(
    private val cookbook: CookbookUseCases,
    private val suggester: IngredientSuggester = IngredientSuggester.None,
) : ViewModel() {
    private class Session(
        val recipeId: String?,
    )

    private var session: Session? = null
    private var loading: Job? = null
    private var initial = RecipeForm()
    private var nextKey = 0

    /** Null while an existing recipe is being loaded. */
    var form by mutableStateOf<RecipeForm?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var saving by mutableStateOf(false)
        private set

    val changed: Boolean get() = form != null && form != initial

    /** Opens the form for [id], or an empty one for a new recipe. Does nothing while that session is running. */
    fun begin(id: String?) {
        if (session != null && session?.recipeId == id) return
        end()
        session = Session(id)
        if (id == null) {
            start(RecipeForm(ingredients = listOf(IngredientRow(newKey()))))
        } else {
            loading = viewModelScope.launch { start(cookbook.find(id)?.toForm(::newKey) ?: RecipeForm()) }
        }
    }

    /**
     * Opens the form for a recipe that was read from a page or a picture (ADR 0041). It is new and not saved yet. The
     * saved state counts as blank, so leaving the form asks before the import is thrown away.
     */
    fun beginWith(draft: RecipeDraft) {
        end()
        session = Session(null)
        initial = RecipeForm()
        form = draft.toForm(::newKey)
    }

    /** Known foods for the ingredient row that is being typed in: the row's key and its suggestions. */
    var suggestions by mutableStateOf<Pair<String, List<IngredientSuggestion>>?>(null)
        private set
    private var suggesting: Job? = null

    /** Called when the name of a row is typed: looks for known foods, a newer call replaces an older one. */
    fun typed(
        key: String,
        text: String,
    ) {
        suggesting?.cancel()
        if (text.isBlank()) {
            suggestions = null
            return
        }
        suggesting =
            viewModelScope.launch {
                val found = suggester.suggest(text).filterNot { it.name.equals(text.trim(), ignoreCase = true) }
                suggestions = if (found.isEmpty()) null else key to found
            }
    }

    fun clearSuggestions() {
        suggesting?.cancel()
        suggestions = null
    }

    /** Puts the name of a suggested food into the row. The amount and unit stay as the user typed them. */
    fun pick(
        key: String,
        suggestion: IngredientSuggestion,
    ) {
        clearSuggestions()
        edit { form ->
            form.copy(
                ingredients = form.ingredients.map { if (it.key == key) it.copy(name = suggestion.name) else it },
            )
        }
    }

    fun end() {
        clearSuggestions()
        loading?.cancel()
        session = null
        form = null
        error = null
        saving = false
    }

    fun edit(change: (RecipeForm) -> RecipeForm) {
        form = form?.let(change)
        error = null
    }

    fun addIngredient() = edit { it.copy(ingredients = it.ingredients + IngredientRow(newKey())) }

    fun moveIngredient(
        from: Any?,
        to: Any?,
    ) = edit { current ->
        val rows = current.ingredients.toMutableList()
        val start = rows.indexOfFirst { it.key == from }
        val target = rows.indexOfFirst { it.key == to }
        if (start < 0 || target < 0) return@edit current
        rows.add(target, rows.removeAt(start))
        current.copy(ingredients = rows)
    }

    fun save(onSaved: () -> Unit) {
        val running = session ?: return
        val current = form ?: return
        if (saving) return
        val draft =
            try {
                current.toDraft()
            } catch (e: IllegalArgumentException) {
                error = e.message
                return
            }
        saving = true
        viewModelScope.launch {
            val id = running.recipeId
            if (id == null) cookbook.add(draft) else cookbook.update(id, draft)
            if (session === running) {
                end()
                onSaved()
            }
        }
    }

    private fun start(loaded: RecipeForm) {
        initial = loaded
        form = loaded
    }

    private fun newKey(): String = "row-${nextKey++}"
}
