package dev.josh.helferle.feature.food.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.cookbook.domain.CookbookUseCases
import dev.josh.helferle.feature.cookbook.domain.Recipe
import dev.josh.helferle.feature.food.domain.EntryDraft
import dev.josh.helferle.feature.food.domain.Food
import dev.josh.helferle.feature.food.domain.FoodDraft
import dev.josh.helferle.feature.food.domain.FoodEntry
import dev.josh.helferle.feature.food.domain.FoodSource
import dev.josh.helferle.feature.food.domain.FoodUseCases
import dev.josh.helferle.feature.food.domain.Goals
import dev.josh.helferle.feature.food.domain.Meal
import dev.josh.helferle.feature.food.domain.MealTemplate
import dev.josh.helferle.feature.food.domain.TemplateItem
import dev.josh.helferle.feature.food.domain.firstOfMonth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

// Keeps the database flows alive during short pauses such as screen rotation.
private const val STOP_TIMEOUT_MS = 5_000L

/** State and actions of all food screens. */
class FoodViewModel(
    private val food: FoodUseCases,
    cookbook: CookbookUseCases,
    val today: () -> LocalDate,
) : ViewModel() {
    val foods: StateFlow<List<Food>> = food.observeFoods().state(emptyList())

    val trash: StateFlow<List<Food>> = food.observeTrash().state(emptyList())

    val recipes: StateFlow<List<Recipe>> = cookbook.observeRecipes().state(emptyList())

    val goals: StateFlow<Goals> = food.observeGoals().state(Goals())

    val templates: StateFlow<List<MealTemplate>> = food.observeTemplates().state(emptyList())

    private val draftLines = MutableStateFlow<List<EntryDraft>>(emptyList())

    /**
     * The products of a meal that is being put together in the Add sheet, not logged yet. Kept here, so a rotation
     * does not lose it; the sheet clears it when it closes.
     */
    val mealDraft: StateFlow<List<EntryDraft>> = draftLines.asStateFlow()

    fun addToDraft(draft: EntryDraft) {
        draftLines.update { it + draft }
    }

    fun removeFromDraft(index: Int) {
        draftLines.update { lines -> lines.filterIndexed { i, _ -> i != index } }
    }

    fun clearDraft() {
        draftLines.value = emptyList()
    }

    /** Logs the whole draft in one go and empties it. [onDone] gets the new ids. */
    fun logDraft(onDone: (List<String>) -> Unit = {}) {
        val lines = draftLines.value
        if (lines.isEmpty()) return
        draftLines.value = emptyList()
        perform { onDone(food.log(lines)) }
    }

    fun saveTemplate(
        name: String,
        items: List<TemplateItem>,
        onSaved: () -> Unit = {},
    ) = perform {
        food.saveTemplate(name, items)
        onSaved()
    }

    fun deleteTemplate(id: String) = perform { food.deleteTemplate(id) }

    fun restoreTemplate(id: String) = perform { food.restoreTemplate(id) }

    /** Logs all [drafts] or, if one is invalid, none. */
    fun log(drafts: List<EntryDraft>) = perform { food.log(drafts) }

    private val shownMonth = MutableStateFlow(firstOfMonth(today()))

    /** The first day of the month the calendar shows. Kept here, so it survives opening a day. */
    val month: StateFlow<LocalDate> = shownMonth.asStateFlow()

    fun changeMonth(by: Int) {
        shownMonth.value = shownMonth.value.plus(DatePeriod(months = by))
    }

    fun entries(
        first: LocalDate,
        last: LocalDate,
    ): Flow<List<FoodEntry>> = food.observeRange(first, last)

    fun log(draft: EntryDraft) = perform { food.log(draft) }

    fun changeEntry(
        entry: FoodEntry,
        meal: Meal,
        amount: Double,
    ) = perform { food.changeEntry(entry, meal, amount) }

    fun deleteEntries(ids: List<String>) = perform { food.deleteEntries(ids) }

    fun restoreEntry(id: String) = perform { food.restoreEntry(id) }

    fun copyFromDayBefore(
        day: LocalDate,
        meal: Meal,
        onDone: (List<String>) -> Unit,
    ) = perform { food.copyFromDayBefore(day, meal)?.let(onDone) }

    suspend fun lastAmount(source: FoodSource): Double? = food.lastAmount(source)

    fun addFood(
        draft: FoodDraft,
        onSaved: (Food) -> Unit = {},
    ) = perform { onSaved(Food(food.addFood(draft), draft)) }

    fun updateFood(
        id: String,
        draft: FoodDraft,
    ) = perform { food.updateFood(id, draft) }

    fun deleteFood(id: String) = perform { food.deleteFood(id) }

    fun restoreFood(id: String) = perform { food.restoreFood(id) }

    fun deleteFoodForever(id: String) = perform { food.deleteFoodForever(id) }

    fun emptyTrash() = perform { food.emptyTrash() }

    fun saveGoals(goals: Goals) = perform { food.saveGoals(goals) }

    private fun <T> Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), initial)

    private fun perform(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
