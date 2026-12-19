package dev.josh.helferle.feature.food

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.food.data.SqlDelightFoodRepository
import dev.josh.helferle.feature.food.domain.EntryDraft
import dev.josh.helferle.feature.food.domain.FoodDraft
import dev.josh.helferle.feature.food.domain.FoodSource
import dev.josh.helferle.feature.food.domain.FoodUnit
import dev.josh.helferle.feature.food.domain.FoodUseCases
import dev.josh.helferle.feature.food.domain.FoodValues
import dev.josh.helferle.feature.food.domain.Goals
import dev.josh.helferle.feature.food.domain.Meal
import dev.josh.helferle.feature.food.domain.SourceType
import dev.josh.helferle.feature.food.domain.TopFood
import dev.josh.helferle.feature.food.domain.average
import dev.josh.helferle.feature.food.domain.monthCells
import dev.josh.helferle.feature.food.domain.templateTotal
import dev.josh.helferle.feature.food.domain.toTemplateItem
import dev.josh.helferle.feature.food.domain.topFoods
import dev.josh.helferle.feature.food.domain.total
import dev.josh.helferle.feature.food.domain.totalsByDay
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FoodUseCasesTest {
    private var now = 1_000L
    private val database =
        HelferleDatabase(
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { HelferleDatabase.Schema.create(it) },
        )
    private val food = FoodUseCases(SqlDelightFoodRepository(database), RandomIdGenerator, TimeProvider { now++ })

    private val today = LocalDate(2026, 12, 17)
    private val yesterday = LocalDate(2026, 12, 16)
    private val skyr = FoodDraft("Skyr", FoodValues(kcal = 64.0, protein = 11.0, carbs = 4.0, fat = 0.5))

    private fun entry(
        name: String = "Skyr",
        kcal: Double = 100.0,
        day: LocalDate = today,
        meal: Meal = Meal.BREAKFAST,
    ) = EntryDraft(day, meal, name, amount = 150.0, unit = FoodUnit.G, values = FoodValues(kcal))

    @Test
    fun valuesAreScaledFromPer100() {
        assertEquals(FoodValues(160.0, 27.5, 10.0, 1.25), skyr.valuesFor(250.0))
    }

    @Test
    fun anUnknownMacroStaysUnknown() {
        assertNull((FoodValues(100.0) + FoodValues(50.0)).protein)
        assertEquals(5.0, (FoodValues(100.0, protein = 5.0) + FoodValues(50.0)).protein)
    }

    @Test
    fun anEntryKeepsItsValuesWhenTheFoodIsChangedAndDeleted() =
        runTest {
            val id = food.addFood(skyr)
            food.log(entry(kcal = 96.0).copy(source = FoodSource(SourceType.FOOD, id)))

            food.updateFood(id, skyr.copy(per100 = FoodValues(999.0)))
            food.deleteFood(id)
            food.deleteFoodForever(id)

            assertEquals(
                96.0,
                food
                    .observeDay(today)
                    .first()
                    .total()
                    .kcal,
            )
        }

    @Test
    fun changingTheAmountScalesTheStoredValues() =
        runTest {
            food.log(entry(kcal = 90.0))

            food.changeEntry(food.observeDay(today).first().single(), Meal.DINNER, 300.0)

            val changed =
                food
                    .observeDay(today)
                    .first()
                    .single()
                    .draft
            assertEquals(Meal.DINNER, changed.meal)
            assertEquals(180.0, changed.values.kcal)
        }

    @Test
    fun oneInvalidEntryLogsNothing() =
        runTest {
            assertFailsWith<IllegalArgumentException> { food.log(listOf(entry(), entry().copy(amount = 0.0))) }
            assertTrue(food.observeDay(today).first().isEmpty())
        }

    @Test
    fun aDeletedEntryComesBack() =
        runTest {
            val id = food.log(entry())

            food.deleteEntries(listOf(id))
            assertTrue(food.observeDay(today).first().isEmpty())

            food.restoreEntry(id)
            assertEquals(listOf(id), food.observeDay(today).first().map { it.id })
        }

    @Test
    fun aRangeIncludesBothEnds() =
        runTest {
            food.log(listOf(entry(day = yesterday), entry(day = today), entry(day = LocalDate(2026, 12, 18))))

            val days = food.observeRange(yesterday, today).first().map { it.draft.day }
            assertEquals(listOf(yesterday, today), days)
        }

    @Test
    fun theAverageOnlyCountsTrackedDays() =
        runTest {
            food.log(listOf(entry(kcal = 500.0), entry(kcal = 1500.0), entry(kcal = 1000.0, day = yesterday)))

            val totals = food.observeRange(LocalDate(2026, 12, 1), today).first().totalsByDay()
            assertEquals(1500.0, totals.average()?.kcal)
            assertNull(emptyMap<LocalDate, FoodValues>().average())
        }

    @Test
    fun topFoodsIgnoreCase() =
        runTest {
            food.log(listOf(entry("Skyr"), entry("skyr"), entry("Apple")))

            assertEquals(listOf(TopFood("skyr", 2), TopFood("Apple", 1)), food.observeDay(today).first().topFoods())
        }

    @Test
    fun theLastAmountOfASourceIsRemembered() =
        runTest {
            val source = FoodSource(SourceType.FOOD, "f")
            assertNull(food.lastAmount(source))

            food.log(entry().copy(source = source, amount = 200.0))
            food.log(entry().copy(source = source, amount = 250.0))

            assertEquals(250.0, food.lastAmount(source))
        }

    @Test
    fun onlyTheAskedMealIsCopiedFromTheDayBefore() =
        runTest {
            food.log(listOf(entry("Oats", day = yesterday), entry("Pizza", day = yesterday, meal = Meal.DINNER)))

            food.copyFromDayBefore(today, Meal.BREAKFAST)

            assertEquals(listOf("Oats"), food.observeDay(today).first().map { it.draft.name })
            assertEquals(emptyList(), food.copyFromDayBefore(today, Meal.LUNCH))
        }

    @Test
    fun aFoodKeepsItsBarcodeAndADoubtfulOneIsDropped() =
        runTest {
            food.addFood(FoodDraft("Nutella", FoodValues(539.0), barcode = " 3017620422003 "))
            food.addFood(FoodDraft("Mystery", FoodValues(100.0), barcode = "12ab"))

            val barcodes = food.observeFoods().first().associate { it.draft.name to it.draft.barcode }

            assertEquals(mapOf("Nutella" to "3017620422003", "Mystery" to null), barcodes)
        }

    @Test
    fun aSecondCopyOfTheSameMealDoesNothing() =
        runTest {
            food.log(listOf(entry("Oats", day = yesterday)))

            val results = List(2) { async { food.copyFromDayBefore(today, Meal.BREAKFAST) } }.awaitAll()

            assertEquals(1, results.count { it == null })
            assertEquals(listOf("Oats"), food.observeDay(today).first().map { it.draft.name })
        }

    @Test
    fun goalsStartEmptyAndAreReplaced() =
        runTest {
            assertEquals(Goals(), food.observeGoals().first())

            food.saveGoals(Goals(kcal = 2500, protein = 160))
            food.saveGoals(Goals(kcal = 2300))

            assertEquals(Goals(kcal = 2300), food.observeGoals().first())
        }

    @Test
    fun aMonthIsLaidOutFromMonday() {
        // December 2026 starts on a Tuesday.
        val cells = monthCells(today)
        assertNull(cells[0])
        assertEquals(LocalDate(2026, 12, 1), cells[1])
        assertEquals(0, cells.size % 7)
        assertEquals(31, cells.count { it != null })
    }

    private fun oats(id: String? = null) =
        entry("Oats", 150.0).copy(amount = 50.0, source = id?.let { FoodSource(SourceType.FOOD, it) })

    private fun milk() = entry("Milk", 100.0).copy(amount = 200.0, unit = FoodUnit.ML, values = FoodValues(100.0, 7.0))

    @Test
    fun aMealTemplateKeepsItsProductsInOrderAndLogsThemAgain() =
        runTest {
            val id = food.saveTemplate("  Oats   with milk ", listOf(oats().toTemplateItem(), milk().toTemplateItem()))

            val saved = food.observeTemplates().first().single()
            assertEquals(id, saved.id)
            assertEquals("Oats with milk", saved.name)
            assertEquals(listOf("Oats", "Milk"), saved.items.map { it.name })
            assertEquals(FoodValues(250.0, 7.0), saved.items.templateTotal())

            // Logging it again, with the milk halved: the values follow the amount.
            val lines =
                saved.items.map {
                    it.toEntry(
                        yesterday,
                        Meal.LUNCH,
                        it.amount / (if (it.name == "Milk") 2 else 1),
                    )
                }
            food.log(lines)
            val logged = food.observeDay(yesterday).first().map { it.draft }
            assertEquals(listOf(150.0, 50.0), logged.map { it.values.kcal })
            assertEquals(listOf(Meal.LUNCH, Meal.LUNCH), logged.map { it.meal })
        }

    @Test
    fun aDeletedMealTemplateIsGoneAndComesBack() =
        runTest {
            val id = food.saveTemplate("Snack", listOf(oats().toTemplateItem()))
            food.saveTemplate("Apple", listOf(entry("Apple", 50.0).toTemplateItem()))

            food.deleteTemplate(id)
            assertEquals(listOf("Apple"), food.observeTemplates().first().map { it.name })

            food.restoreTemplate(id)
            assertEquals(listOf("Apple", "Snack"), food.observeTemplates().first().map { it.name })
            assertEquals(
                1,
                food
                    .observeTemplates()
                    .first()
                    .last()
                    .items.size,
            )
        }

    @Test
    fun aMealTemplateNeedsANameAndValidProducts() =
        runTest {
            assertFailsWith<IllegalArgumentException> { food.saveTemplate("  ", listOf(oats().toTemplateItem())) }
            assertFailsWith<IllegalArgumentException> { food.saveTemplate("Empty", emptyList()) }
            assertFailsWith<IllegalArgumentException> {
                food.saveTemplate("Bad", listOf(oats().copy(amount = 0.0).toTemplateItem()))
            }
            assertTrue(food.observeTemplates().first().isEmpty())
        }
}
