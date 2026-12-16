package dev.josh.helferle.feature.cookbook.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.feature.cookbook.domain.Ingredient
import dev.josh.helferle.feature.cookbook.domain.Nutrition
import dev.josh.helferle.feature.cookbook.domain.Recipe
import dev.josh.helferle.feature.cookbook.domain.RecipeDraft
import dev.josh.helferle.feature.cookbook.domain.RecipeRepository
import dev.josh.helferle.feature.cookbook.domain.RecipeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

class SqlDelightRecipeRepository(
    database: HelferleDatabase,
    private val ids: IdGenerator = RandomIdGenerator,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : RecipeRepository {
    private val queries = database.cookbookQueries

    override fun observeActive(): Flow<List<Recipe>> =
        withIngredients(queries.selectActiveRecipes(::mapRecipe).asFlow().mapToList(dispatcher))

    override fun observeDeleted(): Flow<List<Recipe>> =
        withIngredients(queries.selectDeletedRecipes(::mapRecipe).asFlow().mapToList(dispatcher))

    private fun withIngredients(recipes: Flow<List<Recipe>>): Flow<List<Recipe>> {
        val ingredients =
            queries
                .selectIngredients { _, recipeId, name, amount, unit, _, _, _, _ ->
                    recipeId to Ingredient(name, amount, RecipeUnit.fromCode(unit))
                }.asFlow()
                .mapToList(dispatcher)
        return combine(recipes, ingredients) { rows, all ->
            val byRecipe = all.groupBy({ it.first }, { it.second })
            rows.map { it.copy(ingredients = byRecipe[it.id].orEmpty()) }
        }
    }

    override suspend fun insert(
        id: String,
        draft: RecipeDraft,
        now: Long,
    ) = write {
        queries.insertRecipe(
            id,
            draft.name,
            draft.servings.toLong(),
            draft.minutes?.toLong(),
            draft.steps.joinToString("\n"),
            draft.nutrition.kcal?.toLong(),
            draft.nutrition.protein?.toLong(),
            draft.nutrition.carbs?.toLong(),
            draft.nutrition.fat?.toLong(),
            now,
            now,
        )
        insertIngredients(id, draft.ingredients, now)
    }

    override suspend fun update(
        id: String,
        draft: RecipeDraft,
        now: Long,
    ) = write {
        queries.updateRecipe(
            name = draft.name,
            servings = draft.servings.toLong(),
            minutes = draft.minutes?.toLong(),
            steps = draft.steps.joinToString("\n"),
            kcal = draft.nutrition.kcal?.toLong(),
            protein_g = draft.nutrition.protein?.toLong(),
            carbs_g = draft.nutrition.carbs?.toLong(),
            fat_g = draft.nutrition.fat?.toLong(),
            updated_at = now,
            id = id,
        )
        queries.softDeleteIngredients(now = now, recipe_id = id)
        insertIngredients(id, draft.ingredients, now)
    }

    private fun insertIngredients(
        recipeId: String,
        ingredients: List<Ingredient>,
        now: Long,
    ) = ingredients.forEachIndexed { position, it ->
        queries.insertIngredient(ids.newId(), recipeId, it.name, it.amount, it.unit.code, position.toLong(), now, now)
    }

    override suspend fun softDelete(
        id: String,
        now: Long,
    ) = write { queries.softDeleteRecipe(now, now, id) }

    override suspend fun restore(
        id: String,
        now: Long,
    ) = write { queries.restoreRecipe(now, id) }

    override suspend fun deleteForever(id: String) =
        write {
            queries.deleteTrashedRecipeIngredients(id)
            queries.deleteTrashedRecipe(id)
        }

    override suspend fun emptyTrash() =
        write {
            queries.deleteAllTrashedIngredients()
            queries.deleteAllTrashedRecipes()
        }

    /** One transaction per write, off the main thread: a recipe is never stored without its ingredients. */
    private suspend fun write(block: () -> Unit) = withContext(dispatcher) { queries.transaction { block() } }
}

private fun mapRecipe(
    id: String,
    name: String,
    servings: Long,
    minutes: Long?,
    steps: String,
    kcal: Long?,
    protein: Long?,
    carbs: Long?,
    fat: Long?,
    createdAt: Long,
    updatedAt: Long,
    deletedAt: Long?,
): Recipe =
    Recipe(
        id = id,
        name = name,
        servings = servings.toInt(),
        minutes = minutes?.toInt(),
        steps = steps.lines().filter { it.isNotBlank() },
        nutrition = Nutrition(kcal?.toInt(), protein?.toInt(), carbs?.toInt(), fat?.toInt()),
        ingredients = emptyList(),
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
    )
