package dev.josh.helferle.feature.food.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.feature.food.domain.EntryDraft
import dev.josh.helferle.feature.food.domain.Food
import dev.josh.helferle.feature.food.domain.FoodDraft
import dev.josh.helferle.feature.food.domain.FoodEntry
import dev.josh.helferle.feature.food.domain.FoodRepository
import dev.josh.helferle.feature.food.domain.FoodSource
import dev.josh.helferle.feature.food.domain.FoodUnit
import dev.josh.helferle.feature.food.domain.FoodValues
import dev.josh.helferle.feature.food.domain.Goals
import dev.josh.helferle.feature.food.domain.Meal
import dev.josh.helferle.feature.food.domain.MealTemplate
import dev.josh.helferle.feature.food.domain.SourceType
import dev.josh.helferle.feature.food.domain.TemplateItem
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

class SqlDelightFoodRepository(
    database: HelferleDatabase,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : FoodRepository {
    private val queries = database.foodQueries
    private val templates = database.mealTemplateQueries

    override fun observeFoods(): Flow<List<Food>> = queries.selectActiveFoods(::mapFood).asFlow().mapToList(dispatcher)

    override fun observeDeletedFoods(): Flow<List<Food>> =
        queries.selectDeletedFoods(::mapFood).asFlow().mapToList(dispatcher)

    override suspend fun insertFood(
        food: Food,
        now: Long,
    ) = write {
        with(food.draft) {
            queries.insertFood(
                food.id,
                name,
                brand,
                unit.code,
                per100.kcal,
                per100.protein,
                per100.carbs,
                per100.fat,
                servingName,
                servingAmount,
                barcode,
                now,
                now,
            )
        }
    }

    override suspend fun updateFood(
        food: Food,
        now: Long,
    ) = write {
        with(food.draft) {
            queries.updateFood(
                name = name,
                brand = brand,
                base_unit = unit.code,
                kcal_100 = per100.kcal,
                protein_100 = per100.protein,
                carbs_100 = per100.carbs,
                fat_100 = per100.fat,
                serving_name = servingName,
                serving_amount = servingAmount,
                barcode = barcode,
                updated_at = now,
                id = food.id,
            )
        }
    }

    override suspend fun softDeleteFood(
        id: String,
        now: Long,
    ) = write { queries.softDeleteFood(now = now, id = id) }

    override suspend fun restoreFood(
        id: String,
        now: Long,
    ) = write { queries.restoreFood(now = now, id = id) }

    override suspend fun deleteFoodForever(id: String) = write { queries.deleteTrashedFood(id) }

    override suspend fun emptyTrash() = write { queries.deleteAllTrashedFoods() }

    override fun observeEntries(
        first: LocalDate,
        last: LocalDate,
    ): Flow<List<FoodEntry>> =
        queries
            .selectEntriesBetween(first.toString(), last.toString(), ::mapEntry)
            .asFlow()
            .mapToList(dispatcher)

    override suspend fun lastEntryFrom(source: FoodSource): FoodEntry? =
        withContext(dispatcher) {
            queries.selectLastEntryFromSource(source.type.code, source.id, ::mapEntry).executeAsOneOrNull()
        }

    override suspend fun insertEntries(
        entries: List<FoodEntry>,
        now: Long,
    ) = write {
        entries.forEach { entry ->
            with(entry.draft) {
                queries.insertEntry(
                    entry.id,
                    day.toString(),
                    meal.code,
                    source?.type?.code,
                    source?.id,
                    name,
                    amount,
                    unit.code,
                    values.kcal,
                    values.protein,
                    values.carbs,
                    values.fat,
                    if (estimated) 1L else 0L,
                    now,
                    now,
                )
            }
        }
    }

    override suspend fun updateEntry(
        entry: FoodEntry,
        now: Long,
    ) = write {
        with(entry.draft) {
            queries.updateEntry(
                meal = meal.code,
                amount = amount,
                kcal = values.kcal,
                protein = values.protein,
                carbs = values.carbs,
                fat = values.fat,
                updated_at = now,
                id = entry.id,
            )
        }
    }

    override suspend fun softDeleteEntries(
        ids: List<String>,
        now: Long,
    ) = write { ids.forEach { queries.softDeleteEntry(now = now, id = it) } }

    override suspend fun restoreEntry(
        id: String,
        now: Long,
    ) = write { queries.restoreEntry(now = now, id = id) }

    override fun observeGoals(): Flow<Goals> =
        queries
            .selectGoal { _, kcal, protein, carbs, fat, _ ->
                Goals(kcal?.toInt(), protein?.toInt(), carbs?.toInt(), fat?.toInt())
            }.asFlow()
            .mapToOneOrNull(dispatcher)
            .map { it ?: Goals() }

    override suspend fun saveGoals(
        goals: Goals,
        now: Long,
    ) = write {
        queries.upsertGoal(
            goals.kcal?.toLong(),
            goals.protein?.toLong(),
            goals.carbs?.toLong(),
            goals.fat?.toLong(),
            now,
        )
    }

    override fun observeTemplates(): Flow<List<MealTemplate>> =
        combine(
            templates.selectActiveTemplates().asFlow().mapToList(dispatcher),
            templates.selectItemsOfActiveTemplates(::mapTemplateItem).asFlow().mapToList(dispatcher),
        ) { rows, items ->
            val byTemplate = items.groupBy({ it.first }, { it.second })
            rows.map { MealTemplate(it.id, it.name, byTemplate[it.id].orEmpty()) }
        }

    override suspend fun insertTemplate(
        template: MealTemplate,
        now: Long,
    ) = withContext(dispatcher) {
        templates.transaction {
            templates.insertTemplate(template.id, template.name, now, now)
            template.items.forEachIndexed { index, item ->
                templates.insertTemplateItem(
                    id = RandomIdGenerator.newId(),
                    template_id = template.id,
                    sort_key = index.toLong(),
                    source_type = item.source?.type?.code,
                    source_id = item.source?.id,
                    name = item.name,
                    amount = item.amount,
                    unit = item.unit.code,
                    kcal = item.values.kcal,
                    protein = item.values.protein,
                    carbs = item.values.carbs,
                    fat = item.values.fat,
                    estimated = if (item.estimated) 1L else 0L,
                    created_at = now,
                    updated_at = now,
                )
            }
        }
    }

    override suspend fun softDeleteTemplate(
        id: String,
        now: Long,
    ) = withContext(dispatcher) { templates.softDeleteTemplate(now = now, id = id).let { } }

    override suspend fun restoreTemplate(
        id: String,
        now: Long,
    ) = withContext(dispatcher) { templates.restoreTemplate(now = now, id = id).let { } }

    private suspend fun write(block: () -> Unit) = withContext(dispatcher) { queries.transaction { block() } }
}

@Suppress("LongParameterList")
private fun mapTemplateItem(
    id: String,
    templateId: String,
    sortKey: Long,
    sourceType: String?,
    sourceId: String?,
    name: String,
    amount: Double,
    unit: String,
    kcal: Double,
    protein: Double?,
    carbs: Double?,
    fat: Double?,
    estimated: Long,
    createdAt: Long,
    updatedAt: Long,
    deletedAt: Long?,
): Pair<String, TemplateItem> {
    val type = SourceType.fromCode(sourceType)
    return templateId to
        TemplateItem(
            name = name,
            amount = amount,
            unit = FoodUnit.fromCode(unit),
            values = FoodValues(kcal, protein, carbs, fat),
            source = if (type != null && sourceId != null) FoodSource(type, sourceId) else null,
            estimated = estimated != 0L,
        )
}

private fun mapFood(
    id: String,
    name: String,
    brand: String?,
    baseUnit: String,
    kcal: Double,
    protein: Double?,
    carbs: Double?,
    fat: Double?,
    servingName: String?,
    servingAmount: Double?,
    createdAt: Long,
    updatedAt: Long,
    deletedAt: Long?,
    barcode: String?,
): Food =
    Food(
        id,
        FoodDraft(
            name,
            FoodValues(kcal, protein, carbs, fat),
            FoodUnit.fromCode(baseUnit),
            brand,
            servingName,
            servingAmount,
            barcode,
        ),
    )

private fun mapEntry(
    id: String,
    day: String,
    meal: String,
    sourceType: String?,
    sourceId: String?,
    name: String,
    amount: Double,
    unit: String,
    kcal: Double,
    protein: Double?,
    carbs: Double?,
    fat: Double?,
    estimated: Long,
    createdAt: Long,
    updatedAt: Long,
    deletedAt: Long?,
): FoodEntry {
    val type = SourceType.fromCode(sourceType)
    return FoodEntry(
        id,
        EntryDraft(
            day = LocalDate.parse(day),
            meal = Meal.fromCode(meal),
            name = name,
            amount = amount,
            unit = FoodUnit.fromCode(unit),
            values = FoodValues(kcal, protein, carbs, fat),
            source = if (type != null && sourceId != null) FoodSource(type, sourceId) else null,
            estimated = estimated != 0L,
        ),
    )
}
