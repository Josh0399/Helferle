package dev.josh.helferle.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.feature.assistant.data.SqlDelightChatRepository
import dev.josh.helferle.feature.assistant.domain.ChatMessage
import dev.josh.helferle.feature.assistant.domain.MessageOrigin
import dev.josh.helferle.feature.cookbook.data.SqlDelightRecipeRepository
import dev.josh.helferle.feature.cookbook.domain.Ingredient
import dev.josh.helferle.feature.cookbook.domain.RecipeDraft
import dev.josh.helferle.feature.cookbook.domain.RecipeUnit
import dev.josh.helferle.feature.food.data.SqlDelightFoodRepository
import dev.josh.helferle.feature.food.domain.EntryDraft
import dev.josh.helferle.feature.food.domain.Food
import dev.josh.helferle.feature.food.domain.FoodDraft
import dev.josh.helferle.feature.food.domain.FoodEntry
import dev.josh.helferle.feature.food.domain.FoodUnit
import dev.josh.helferle.feature.food.domain.FoodValues
import dev.josh.helferle.feature.food.domain.Goals
import dev.josh.helferle.feature.food.domain.Meal
import dev.josh.helferle.feature.food.domain.MealTemplate
import dev.josh.helferle.feature.food.domain.TemplateItem
import dev.josh.helferle.feature.shopping.data.SqlDelightShoppingRepository
import dev.josh.helferle.feature.shopping.domain.ShoppingItemDraft
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PackUnit
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.AliasChanges
import dev.josh.helferle.feature.shopping.receipt.LineBucket
import dev.josh.helferle.feature.shopping.receipt.ReceiptAlias
import dev.josh.helferle.feature.shopping.receipt.ReceiptPriceRow
import dev.josh.helferle.feature.shopping.receipt.Tidy
import dev.josh.helferle.feature.todo.data.SqlDelightTodoRepository
import dev.josh.helferle.feature.workout.data.SqlDelightWorkoutRepository
import dev.josh.helferle.feature.workout.domain.WorkoutRows
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MigrationTest {
    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)

    private fun execute(sql: String) {
        driver.execute(null, sql, 0)
    }

    private fun tableNames(): List<String> =
        driver
            .executeQuery(
                identifier = null,
                sql = "SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name",
                mapper = { cursor ->
                    QueryResult.Value(
                        buildList { while (cursor.next().value) add(cursor.getString(0)!!) },
                    )
                },
                parameters = 0,
            ).value

    /** The schema exactly as version 1 shipped it. */
    private fun createVersion1() {
        execute(
            """
            CREATE TABLE todo_list (
                id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, sort_order INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER
            )
            """.trimIndent(),
        )
        execute(
            """
            CREATE TABLE todo (
                id TEXT NOT NULL PRIMARY KEY, list_id TEXT REFERENCES todo_list(id), title TEXT NOT NULL,
                notes TEXT, due_date TEXT, due_time TEXT, completed_at INTEGER,
                priority INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL, deleted_at INTEGER
            )
            """.trimIndent(),
        )
        execute("CREATE INDEX todo_due ON todo(due_date) WHERE deleted_at IS NULL")
    }

    @Test
    fun version1To2DropsListsAndKeepsTodos() =
        runTest {
            createVersion1()
            execute(
                "INSERT INTO todo (id, list_id, title, notes, due_date, priority, created_at, updated_at) " +
                    "VALUES ('a', NULL, 'Pay rent', 'Before Friday', '2026-12-31', 3, 1, 2)",
            )
            execute(
                "INSERT INTO todo (id, title, created_at, updated_at, deleted_at) " +
                    "VALUES ('b', 'Old idea', 1, 5, 5)",
            )

            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 2)

            assertEquals(listOf("todo"), tableNames())
            HelferleDatabase.Schema.migrate(driver, oldVersion = 2, newVersion = HelferleDatabase.Schema.version)

            val repository = SqlDelightTodoRepository(HelferleDatabase(driver))
            val active = repository.observeActive().first().single()
            assertEquals("Pay rent", active.title)
            assertEquals("Before Friday", active.notes)
            assertEquals(LocalDate(2026, 12, 31), active.dueDate)
            assertEquals(listOf("b"), repository.observeDeleted().first().map { it.id })
        }

    @Test
    fun version2To3AddsShoppingTablesAndKeepsTodos() =
        runTest {
            createVersion1()
            execute("INSERT INTO todo (id, title, created_at, updated_at) VALUES ('a', 'Pay rent', 1, 1)")
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 2)

            HelferleDatabase.Schema.migrate(driver, oldVersion = 2, newVersion = 3)

            assertEquals(listOf("shopping_item", "shopping_list", "todo"), tableNames())
            HelferleDatabase.Schema.migrate(driver, oldVersion = 3, newVersion = HelferleDatabase.Schema.version)
            val database = HelferleDatabase(driver)
            assertEquals(
                "Pay rent",
                SqlDelightTodoRepository(database)
                    .observeActive()
                    .first()
                    .single()
                    .title,
            )

            val shopping = SqlDelightShoppingRepository(database)
            shopping.insertList("l", "Weekly", now = 1)
            shopping.insertItem("i", "l", ShoppingItemDraft("Milk"), now = 2)
            assertEquals(
                1,
                shopping
                    .observeLists()
                    .first()
                    .single()
                    .openCount,
            )
        }

    @Test
    fun version3To5AddsChatTablesAndCardColumns() =
        runTest {
            createVersion1()
            execute("INSERT INTO todo (id, title, created_at, updated_at) VALUES ('a', 'Pay rent', 1, 1)")
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 3)

            HelferleDatabase.Schema.migrate(driver, oldVersion = 3, newVersion = 4)

            assertEquals(
                listOf("chat", "chat_message", "shopping_item", "shopping_list", "todo"),
                tableNames(),
            )
            HelferleDatabase.Schema.migrate(driver, oldVersion = 4, newVersion = HelferleDatabase.Schema.version)
            val database = HelferleDatabase(driver)
            assertEquals(
                "Pay rent",
                SqlDelightTodoRepository(database)
                    .observeActive()
                    .first()
                    .single()
                    .title,
            )

            val chats = SqlDelightChatRepository(database)
            chats.insertChat("c", "Dinner", now = 1)
            chats.insertMessage("c", ChatMessage("m", "Dinner?", true, MessageOrigin.AI), now = 2)
            assertEquals("Dinner?", chats.loadMessages("c").single().text)
        }

    @Test
    fun version5To6KeepsTheOrderOfShoppingItems() =
        runTest {
            createVersion1()
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 5)
            execute("INSERT INTO shopping_list (id, name, created_at, updated_at) VALUES ('l', 'Weekly', 1, 1)")
            listOf("'b', 'l', 'Bread', 3, 3", "'a', 'l', 'Milk', 2, 2").forEach {
                execute("INSERT INTO shopping_item (id, list_id, name, created_at, updated_at) VALUES ($it)")
            }

            HelferleDatabase.Schema.migrate(driver, oldVersion = 5, newVersion = HelferleDatabase.Schema.version)

            val shopping = SqlDelightShoppingRepository(HelferleDatabase(driver))
            assertEquals(listOf("Milk", "Bread"), shopping.observeItems("l").first().map { it.name })
        }

    @Test
    fun version6To7KeepsTheOrderOfTodos() =
        runTest {
            createVersion1()
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 6)
            listOf("'b', 'Second', 3, 3", "'a', 'First', 2, 2").forEach {
                execute("INSERT INTO todo (id, title, created_at, updated_at) VALUES ($it)")
            }

            HelferleDatabase.Schema.migrate(driver, oldVersion = 6, newVersion = 7)

            val repository = SqlDelightTodoRepository(HelferleDatabase(driver))
            assertEquals(listOf("First", "Second"), repository.loadAll().map { it.title })
        }

    @Test
    fun version7To8AddsWorkoutTables() =
        runTest {
            createVersion1()
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 7)

            HelferleDatabase.Schema.migrate(driver, oldVersion = 7, newVersion = 8)

            assertEquals(
                listOf(
                    "workout_exercise",
                    "workout_note",
                    "workout_session",
                    "workout_session_exercise",
                    "workout_set",
                ),
                tableNames().filter { it.startsWith("workout_") },
            )
            val workouts = SqlDelightWorkoutRepository(HelferleDatabase(driver))
            assertEquals(WorkoutRows(), workouts.loadAll())
        }

    @Test
    fun version8To9AddsShopsAndKeepsLists() =
        runTest {
            createVersion1()
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 8)
            execute("INSERT INTO shopping_list (id, name, created_at, updated_at) VALUES ('l', 'Weekly', 1, 1)")

            HelferleDatabase.Schema.migrate(driver, oldVersion = 8, newVersion = 9)

            assertTrue("shop" in tableNames())
            val shopping = SqlDelightShoppingRepository(HelferleDatabase(driver))
            val list = shopping.observeList("l").first()
            assertEquals("Weekly", list?.name)
            assertEquals(null, list?.shop)
        }

    @Test
    fun version9To10AddsPricesAndKeepsItems() =
        runTest {
            createVersion1()
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 9)
            execute("INSERT INTO shopping_list (id, name, created_at, updated_at) VALUES ('l', 'Weekly', 1, 1)")
            execute(
                "INSERT INTO shopping_item (id, list_id, name, created_at, updated_at) VALUES ('i', 'l', 'Milk', 2, 2)",
            )

            HelferleDatabase.Schema.migrate(driver, oldVersion = 9, newVersion = 10)

            assertTrue("product" in tableNames() && "price" in tableNames())
            val shopping = SqlDelightShoppingRepository(HelferleDatabase(driver))
            val item = shopping.observeItems("l").first().single()
            assertEquals("Milk", item.name)
            assertEquals(null, item.productId)
            assertEquals(null, item.customPriceCents)
            shopping.setItemPricing("i", productId = null, customPriceCents = 135, now = 3)
            assertEquals(
                135,
                shopping
                    .observeItems("l")
                    .first()
                    .single()
                    .customPriceCents,
            )
        }

    @Test
    fun version10To11AddsAPriceUnitAndKeepsPrices() =
        runTest {
            createVersion1()
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 10)
            execute(
                "INSERT INTO product (id, name, group_name, created_at, updated_at) VALUES ('p', 'Milch', 'Milch', 1, 1)",
            )
            execute(
                "INSERT INTO price (id, product_id, amount_cents, bought_on, created_at, updated_at) " +
                    "VALUES ('x', 'p', 135, '2026-12-14', 1, 1)",
            )

            HelferleDatabase.Schema.migrate(driver, oldVersion = 10, newVersion = HelferleDatabase.Schema.version)

            val price =
                SqlDelightShoppingRepository(HelferleDatabase(driver))
                    .observePriceBook()
                    .first()
                    .prices
                    .single()
            assertEquals(135, price.amountCents)
            assertEquals(PriceUnit.PIECE, price.unit)
        }

    @Test
    fun version11To12AddsReceiptsAndKeepsPrices() =
        runTest {
            createVersion1()
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 11)
            execute(
                "INSERT INTO product (id, name, group_name, created_at, updated_at) VALUES ('p', 'Milch', 'Milch', 1, 1)",
            )
            execute(
                "INSERT INTO price (id, product_id, amount_cents, bought_on, created_at, updated_at) " +
                    "VALUES ('x', 'p', 135, '2026-12-14', 1, 1)",
            )

            HelferleDatabase.Schema.migrate(driver, oldVersion = 11, newVersion = HelferleDatabase.Schema.version)

            assertTrue("receipt" in tableNames())
            val shopping = SqlDelightShoppingRepository(HelferleDatabase(driver))
            val price =
                shopping
                    .observePriceBook()
                    .first()
                    .prices
                    .single()
            assertEquals(135, price.amountCents)
            assertEquals(null, price.receiptId)
            assertEquals(null, shopping.findReceipt(null, LocalDate(2026, 12, 14), 135))
        }

    @Test
    fun version12To13AddsAnEmptyPackSizeAndKeepsProducts() =
        runTest {
            createVersion1()
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 12)
            execute(
                "INSERT INTO product (id, name, group_name, created_at, updated_at) VALUES ('p', 'Skyr', 'Skyr', 1, 1)",
            )
            execute(
                "INSERT INTO price (id, product_id, amount_cents, bought_on, created_at, updated_at) " +
                    "VALUES ('x', 'p', 229, '2026-12-14', 1, 1)",
            )

            HelferleDatabase.Schema.migrate(driver, oldVersion = 12, newVersion = 13)

            val shopping = SqlDelightShoppingRepository(HelferleDatabase(driver))
            val book = shopping.observePriceBook().first()
            assertEquals("Skyr", book.products.single().name)
            assertEquals(null, book.products.single().packSize)
            assertEquals(229, book.prices.single().amountCents)
            // The new columns work: a receipt row with a pack size is stored on the existing product.
            shopping.insertReceipt(
                "r",
                null,
                LocalDate(2026, 12, 15),
                229,
                listOf(ReceiptPriceRow("skyr", "", 229, PriceUnit.PIECE, PackSize(450.0, PackUnit.G))),
                newId = { "n${counter++}" },
                now = 5,
            )
            assertEquals(
                PackSize(450.0, PackUnit.G),
                shopping
                    .observePriceBook()
                    .first()
                    .products
                    .single()
                    .packSize,
            )
        }

    @Test
    fun version13To14AddsReceiptAliasesAndKeepsReceipts() =
        runTest {
            createVersion1()
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 13)
            execute(
                "INSERT INTO receipt (id, bought_on, total_cents, created_at, updated_at) " +
                    "VALUES ('r', '2026-12-15', 229, 1, 1)",
            )

            HelferleDatabase.Schema.migrate(driver, oldVersion = 13, newVersion = 14)

            val shopping = SqlDelightShoppingRepository(HelferleDatabase(driver))
            assertEquals("r", shopping.findReceipt(null, LocalDate(2026, 12, 15), 229))
            assertEquals(emptyList(), shopping.loadReceiptAliases())
            val alias =
                ReceiptAlias("skyr nat", LineBucket.TIDY, Tidy("Skyr natur", "Skyr", PackSize(450.0, PackUnit.G)))
            shopping.insertReceipt(
                "r2",
                null,
                LocalDate(2026, 12, 16),
                229,
                listOf(ReceiptPriceRow("Skyr natur", "Skyr", 229, PriceUnit.PIECE)),
                newId = { "n${counter++}" },
                now = 5,
                aliases = AliasChanges(remember = listOf(alias)),
            )
            assertEquals(listOf(alias), shopping.loadReceiptAliases())
        }

    @Test
    fun version14To15AddsTheCookbookAndKeepsShoppingLists() =
        runTest {
            createVersion1()
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 14)
            execute("INSERT INTO shopping_list (id, name, created_at, updated_at) VALUES ('l', 'Woche', 1, 1)")

            HelferleDatabase.Schema.migrate(driver, oldVersion = 14, newVersion = 15)

            val database = HelferleDatabase(driver)
            assertEquals(
                "Woche",
                SqlDelightShoppingRepository(database)
                    .observeLists()
                    .first()
                    .single()
                    .name,
            )
            val recipes = SqlDelightRecipeRepository(database)
            val draft = RecipeDraft(name = "Porridge", ingredients = listOf(Ingredient("Milch", 400.0, RecipeUnit.ML)))
            recipes.insert("r", draft, now = 2)
            assertEquals(
                draft,
                recipes
                    .observeActive()
                    .first()
                    .single()
                    .toDraft(),
            )
        }

    @Test
    fun version15To16AddsTheFoodTrackerAndKeepsRecipes() =
        runTest {
            createVersion1()
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 15)
            execute("INSERT INTO recipe (id, name, servings, created_at, updated_at) VALUES ('r', 'Porridge', 2, 1, 1)")

            HelferleDatabase.Schema.migrate(driver, oldVersion = 15, newVersion = 16)

            val database = HelferleDatabase(driver)
            assertEquals(
                "Porridge",
                SqlDelightRecipeRepository(database)
                    .observeActive()
                    .first()
                    .single()
                    .name,
            )
            val food = SqlDelightFoodRepository(database)
            val draft =
                EntryDraft(LocalDate(2026, 12, 17), Meal.LUNCH, "Pizza", 2.0, FoodUnit.PORTION, FoodValues(600.0))
            food.insertEntries(listOf(FoodEntry("e", draft)), now = 2)
            assertEquals(
                draft,
                food
                    .observeEntries(draft.day, draft.day)
                    .first()
                    .single()
                    .draft,
            )
            food.saveGoals(Goals(kcal = 2400), now = 3)
            assertEquals(Goals(kcal = 2400), food.observeGoals().first())
        }

    @Test
    fun version16To17AddsTheBarcodeAndKeepsFoods() =
        runTest {
            createVersion1()
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 16)
            execute(
                "INSERT INTO food (id, name, base_unit, kcal_100, created_at, updated_at) " +
                    "VALUES ('f', 'Skyr', 'g', 64, 1, 1)",
            )

            HelferleDatabase.Schema.migrate(driver, oldVersion = 16, newVersion = 17)

            val food = SqlDelightFoodRepository(HelferleDatabase(driver))
            val old = food.observeFoods().first().single()
            assertEquals(FoodDraft("Skyr", FoodValues(64.0)), old.draft)
            food.updateFood(Food(old.id, old.draft.copy(barcode = "4000000000006")), now = 2)
            assertEquals(
                "4000000000006",
                food
                    .observeFoods()
                    .first()
                    .single()
                    .draft.barcode,
            )
        }

    @Test
    fun version17To18AddsMealTemplatesAndKeepsEntries() =
        runTest {
            createVersion1()
            HelferleDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 17)
            execute(
                "INSERT INTO food_entry (id, day, meal, name, amount, unit, kcal, created_at, updated_at) " +
                    "VALUES ('e', '2026-12-17', 'lunch', 'Skyr', 150, 'g', 96, 1, 1)",
            )

            HelferleDatabase.Schema.migrate(driver, oldVersion = 17, newVersion = 18)

            val food = SqlDelightFoodRepository(HelferleDatabase(driver))
            assertEquals(1, food.observeEntries(LocalDate(2026, 12, 17), LocalDate(2026, 12, 17)).first().size)
            val item = TemplateItem("Skyr", 150.0, FoodUnit.G, FoodValues(96.0, protein = 16.0))
            food.insertTemplate(MealTemplate("t", "Breakfast", listOf(item, item.copy(name = "Oats"))), now = 2)
            val saved = food.observeTemplates().first().single()
            assertEquals(listOf("Skyr", "Oats"), saved.items.map { it.name })
            assertEquals(item, saved.items.first())
        }

    private var counter = 0

    @Test
    fun freshSchemaHasNoListTable() {
        HelferleDatabase.Schema.create(driver)
        assertTrue("todo_list" !in tableNames())
    }
}
