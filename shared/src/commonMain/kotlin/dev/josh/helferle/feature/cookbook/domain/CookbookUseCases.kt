package dev.josh.helferle.feature.cookbook.domain

import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

interface RecipeRepository {
    /** Recipes that are not in the trash, by name. */
    fun observeActive(): Flow<List<Recipe>>

    fun observeDeleted(): Flow<List<Recipe>>

    suspend fun insert(
        id: String,
        draft: RecipeDraft,
        now: Long,
    )

    /** Replaces the recipe's fields and its whole ingredient list. */
    suspend fun update(
        id: String,
        draft: RecipeDraft,
        now: Long,
    )

    suspend fun softDelete(
        id: String,
        now: Long,
    )

    suspend fun restore(
        id: String,
        now: Long,
    )

    /** Only touches a recipe that is in the trash. */
    suspend fun deleteForever(id: String)

    suspend fun emptyTrash()
}

/** Everything that can be done with recipes. The UI calls these, and so will the AI (ADR 0005). */
class CookbookUseCases(
    private val repository: RecipeRepository,
    private val ids: IdGenerator,
    private val time: TimeProvider,
) {
    fun observeRecipes(): Flow<List<Recipe>> = repository.observeActive()

    fun observeTrash(): Flow<List<Recipe>> = repository.observeDeleted()

    suspend fun find(id: String): Recipe? = repository.observeActive().first().firstOrNull { it.id == id }

    /** Returns the new recipe's id. */
    suspend fun add(draft: RecipeDraft): String {
        val id = ids.newId()
        repository.insert(id, draft.validated(), time.nowMillis())
        return id
    }

    suspend fun update(
        id: String,
        draft: RecipeDraft,
    ) = repository.update(id, draft.validated(), time.nowMillis())

    suspend fun delete(id: String) = repository.softDelete(id, time.nowMillis())

    suspend fun restore(id: String) = repository.restore(id, time.nowMillis())

    suspend fun deleteForever(id: String) = repository.deleteForever(id)

    suspend fun emptyTrash() = repository.emptyTrash()
}
