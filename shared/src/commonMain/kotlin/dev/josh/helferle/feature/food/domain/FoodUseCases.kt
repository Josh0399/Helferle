package dev.josh.helferle.feature.food.domain

import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

interface FoodRepository {
    /** Foods that are not in the trash, by name. */
    fun observeFoods(): Flow<List<Food>>

    fun observeDeletedFoods(): Flow<List<Food>>

    suspend fun insertFood(
        food: Food,
        now: Long,
    )

    suspend fun updateFood(
        food: Food,
        now: Long,
    )

    suspend fun softDeleteFood(
        id: String,
        now: Long,
    )

    suspend fun restoreFood(
        id: String,
        now: Long,
    )

    /** Only touches a food that is in the trash. */
    suspend fun deleteFoodForever(id: String)

    suspend fun emptyTrash()

    /** Entries that are not deleted, from [first] to [last] inclusive, in the order they were logged. */
    fun observeEntries(
        first: LocalDate,
        last: LocalDate,
    ): Flow<List<FoodEntry>>

    suspend fun lastEntryFrom(source: FoodSource): FoodEntry?

    /** All or nothing. */
    suspend fun insertEntries(
        entries: List<FoodEntry>,
        now: Long,
    )

    suspend fun updateEntry(
        entry: FoodEntry,
        now: Long,
    )

    suspend fun softDeleteEntries(
        ids: List<String>,
        now: Long,
    )

    suspend fun restoreEntry(
        id: String,
        now: Long,
    )

    fun observeGoals(): Flow<Goals>

    suspend fun saveGoals(
        goals: Goals,
        now: Long,
    )

    /** Templates that are not deleted, by name, each with its items in order. */
    fun observeTemplates(): Flow<List<MealTemplate>>

    /** The template and all its items, or nothing. */
    suspend fun insertTemplate(
        template: MealTemplate,
        now: Long,
    )

    suspend fun softDeleteTemplate(
        id: String,
        now: Long,
    )

    suspend fun restoreTemplate(
        id: String,
        now: Long,
    )
}

/** Everything that can be done with the food tracker. The UI and the AI call these (ADR 0005). */
class FoodUseCases(
    private val repository: FoodRepository,
    private val ids: IdGenerator,
    private val time: TimeProvider,
) {
    private val copying = Mutex()

    fun observeFoods(): Flow<List<Food>> = repository.observeFoods()

    fun observeTrash(): Flow<List<Food>> = repository.observeDeletedFoods()

    /** Returns the new food's id. */
    suspend fun addFood(draft: FoodDraft): String {
        val food = Food(ids.newId(), draft.validated())
        repository.insertFood(food, time.nowMillis())
        return food.id
    }

    suspend fun updateFood(
        id: String,
        draft: FoodDraft,
    ) = repository.updateFood(Food(id, draft.validated()), time.nowMillis())

    suspend fun deleteFood(id: String) = repository.softDeleteFood(id, time.nowMillis())

    suspend fun restoreFood(id: String) = repository.restoreFood(id, time.nowMillis())

    suspend fun deleteFoodForever(id: String) = repository.deleteFoodForever(id)

    suspend fun emptyTrash() = repository.emptyTrash()

    fun observeDay(day: LocalDate): Flow<List<FoodEntry>> = repository.observeEntries(day, day)

    fun observeRange(
        first: LocalDate,
        last: LocalDate,
    ): Flow<List<FoodEntry>> = repository.observeEntries(first, last)

    /** Logs all [drafts] or, if one is invalid, none. Returns the new ids. */
    suspend fun log(drafts: List<EntryDraft>): List<String> {
        val entries = drafts.map { FoodEntry(ids.newId(), it.validated()) }
        repository.insertEntries(entries, time.nowMillis())
        return entries.map { it.id }
    }

    suspend fun log(draft: EntryDraft): String = log(listOf(draft)).single()

    /** Moves the entry to [meal] and scales its stored values to [amount]. */
    suspend fun changeEntry(
        entry: FoodEntry,
        meal: Meal,
        amount: Double,
    ) {
        val old = entry.draft
        val changed = old.copy(meal = meal, amount = amount, values = old.values * (amount / old.amount))
        repository.updateEntry(entry.copy(draft = changed.validated()), time.nowMillis())
    }

    suspend fun deleteEntries(ids: List<String>) = repository.softDeleteEntries(ids, time.nowMillis())

    suspend fun restoreEntry(id: String) = repository.restoreEntry(id, time.nowMillis())

    /** The amount logged last time from this food or recipe, to prefill the input. */
    suspend fun lastAmount(source: FoodSource): Double? = repository.lastEntryFrom(source)?.draft?.amount

    /**
     * Copies what was eaten for [meal] on the day before [day]. Returns the new ids, empty if there was nothing to
     * copy, and null if [meal] already has entries on [day], as after a double tap.
     */
    suspend fun copyFromDayBefore(
        day: LocalDate,
        meal: Meal,
    ): List<String>? =
        copying.withLock {
            if (observeDay(day).first().any { it.draft.meal == meal }) return@withLock null
            val before =
                observeDay(day.plus(DatePeriod(days = -1))).first().filter { it.draft.meal == meal }
            if (before.isEmpty()) emptyList() else log(before.map { it.draft.copy(day = day) })
        }

    fun observeGoals(): Flow<Goals> = repository.observeGoals()

    suspend fun saveGoals(goals: Goals) = repository.saveGoals(goals.validated(), time.nowMillis())

    fun observeTemplates(): Flow<List<MealTemplate>> = repository.observeTemplates()

    /** Saves a group of products as one meal template. Returns its id. */
    suspend fun saveTemplate(
        name: String,
        items: List<TemplateItem>,
    ): String {
        val (cleanTitle, checked) = validatedTemplate(name, items)
        val template = MealTemplate(ids.newId(), cleanTitle, checked)
        repository.insertTemplate(template, time.nowMillis())
        return template.id
    }

    suspend fun deleteTemplate(id: String) = repository.softDeleteTemplate(id, time.nowMillis())

    suspend fun restoreTemplate(id: String) = repository.restoreTemplate(id, time.nowMillis())
}
