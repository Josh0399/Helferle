package dev.josh.helferle

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.josh.helferle.core.ai.AgentModule
import dev.josh.helferle.core.ai.AgentToolbox
import dev.josh.helferle.core.background.BackgroundWork
import dev.josh.helferle.core.backup.BackupSettings
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.core.model.SystemTimeProvider
import dev.josh.helferle.core.navigation.Navigator
import dev.josh.helferle.core.navigation.Route
import dev.josh.helferle.core.navigation.rememberNavigator
import dev.josh.helferle.core.ui.FanMenuItem
import dev.josh.helferle.feature.assistant.data.ClaudeProvider
import dev.josh.helferle.feature.assistant.data.SqlDelightChatRepository
import dev.josh.helferle.feature.assistant.domain.ActionUseCases
import dev.josh.helferle.feature.assistant.domain.AgentRunner
import dev.josh.helferle.feature.assistant.domain.AiSettings
import dev.josh.helferle.feature.assistant.domain.ChatUseCases
import dev.josh.helferle.feature.assistant.ui.AssistantViewModel
import dev.josh.helferle.feature.assistant.ui.ChatHistoryScreen
import dev.josh.helferle.feature.assistant.ui.ChatHistoryViewModel
import dev.josh.helferle.feature.assistant.ui.StartScreen
import dev.josh.helferle.feature.cookbook.ai.CookbookAgentTools
import dev.josh.helferle.feature.cookbook.data.SqlDelightRecipeRepository
import dev.josh.helferle.feature.cookbook.domain.CookbookUseCases
import dev.josh.helferle.feature.cookbook.importer.ClaudeRecipeReader
import dev.josh.helferle.feature.cookbook.importer.KtorPageFetcher
import dev.josh.helferle.feature.cookbook.importer.RecipeImporter
import dev.josh.helferle.feature.cookbook.importer.linkIn
import dev.josh.helferle.feature.cookbook.ui.AddToListViewModel
import dev.josh.helferle.feature.cookbook.ui.CookbookScreen
import dev.josh.helferle.feature.cookbook.ui.CookbookViewModel
import dev.josh.helferle.feature.cookbook.ui.RecipeEditorScreen
import dev.josh.helferle.feature.cookbook.ui.RecipeEditorViewModel
import dev.josh.helferle.feature.cookbook.ui.RecipeImportViewModel
import dev.josh.helferle.feature.cookbook.ui.RecipeScreen
import dev.josh.helferle.feature.food.ai.FoodAgentTools
import dev.josh.helferle.feature.food.barcode.OpenFoodFactsLookup
import dev.josh.helferle.feature.food.catalog.BlsResource
import dev.josh.helferle.feature.food.catalog.FoodIngredientSuggester
import dev.josh.helferle.feature.food.data.SqlDelightFoodRepository
import dev.josh.helferle.feature.food.domain.FoodUseCases
import dev.josh.helferle.feature.food.label.ClaudeLabelReader
import dev.josh.helferle.feature.food.label.ReadLabel
import dev.josh.helferle.feature.food.ui.BarcodeScanViewModel
import dev.josh.helferle.feature.food.ui.FoodDashboardScreen
import dev.josh.helferle.feature.food.ui.FoodDayScreen
import dev.josh.helferle.feature.food.ui.FoodLibraryScreen
import dev.josh.helferle.feature.food.ui.FoodMonthScreen
import dev.josh.helferle.feature.food.ui.FoodViewModel
import dev.josh.helferle.feature.food.ui.LabelScanViewModel
import dev.josh.helferle.feature.settings.ui.AiSettingsScreen
import dev.josh.helferle.feature.shopping.ai.PriceAgentTools
import dev.josh.helferle.feature.shopping.ai.ShoppingAgentTools
import dev.josh.helferle.feature.shopping.data.ClaudeReceiptAnalyzer
import dev.josh.helferle.feature.shopping.data.ClaudeReceiptTidier
import dev.josh.helferle.feature.shopping.data.SqlDelightShoppingRepository
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.receipt.ReceiptScanner
import dev.josh.helferle.feature.shopping.ui.ProductsScreen
import dev.josh.helferle.feature.shopping.ui.ProductsViewModel
import dev.josh.helferle.feature.shopping.ui.ReceiptImportScreen
import dev.josh.helferle.feature.shopping.ui.ReceiptImportViewModel
import dev.josh.helferle.feature.shopping.ui.ShoppingListScreen
import dev.josh.helferle.feature.shopping.ui.ShoppingListViewModel
import dev.josh.helferle.feature.shopping.ui.ShoppingListsScreen
import dev.josh.helferle.feature.shopping.ui.ShoppingListsViewModel
import dev.josh.helferle.feature.todo.ai.TodoAgentTools
import dev.josh.helferle.feature.todo.data.SqlDelightTodoRepository
import dev.josh.helferle.feature.todo.domain.TodoPreferences
import dev.josh.helferle.feature.todo.domain.TodoUseCases
import dev.josh.helferle.feature.todo.ui.TodoScreen
import dev.josh.helferle.feature.todo.ui.TodoViewModel
import dev.josh.helferle.feature.workout.ai.WorkoutAgentTools
import dev.josh.helferle.feature.workout.data.SqlDelightWorkoutRepository
import dev.josh.helferle.feature.workout.domain.WorkoutUseCases
import dev.josh.helferle.feature.workout.strive.StriveFiles
import dev.josh.helferle.feature.workout.strive.StriveImport
import dev.josh.helferle.feature.workout.ui.WorkoutImportViewModel
import dev.josh.helferle.feature.workout.ui.WorkoutScreen
import dev.josh.helferle.feature.workout.ui.WorkoutViewModel
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_checklist
import helferle.shared.generated.resources.ic_cookbook
import helferle.shared.generated.resources.ic_fitness
import helferle.shared.generated.resources.ic_food
import helferle.shared.generated.resources.ic_shopping_cart
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.painterResource
import kotlin.time.Clock

/**
 * App root and composition root. Wiring is manual (ADR 0012), like a small hand-written Spring config.
 * Navigation is a hand-written back stack (ADR 0014): the current route picks the screen.
 */
@Composable
fun App(
    database: HelferleDatabase,
    aiSettings: AiSettings,
    todoPreferences: TodoPreferences,
    /** Null where the app cannot control backups (iOS). */
    backupSettings: BackupSettings? = null,
    /** Null where no backup file can be picked yet (iOS). */
    striveFiles: StriveFiles? = null,
    /** Null where receipts cannot be read on the device yet (iOS). */
    receiptScanner: ReceiptScanner? = null,
    /** Keeps the app awake while the AI answers. Does nothing on iOS. */
    backgroundWork: BackgroundWork = BackgroundWork.None,
    /** Text another app shared to this one. A link in it opens the recipe import. */
    sharedText: String? = null,
    onSharedTextTaken: () -> Unit = {},
) {
    MaterialTheme {
        val navigator = rememberNavigator()
        val llm = remember(aiSettings) { ClaudeProvider(apiKey = { aiSettings.apiKey }) }
        val chats =
            remember(
                database,
            ) { ChatUseCases(SqlDelightChatRepository(database), RandomIdGenerator, SystemTimeProvider) }
        val todos =
            remember(
                database,
            ) { TodoUseCases(SqlDelightTodoRepository(database), RandomIdGenerator, SystemTimeProvider) }
        val shopping =
            remember(
                database,
            ) { ShoppingUseCases(SqlDelightShoppingRepository(database), RandomIdGenerator, SystemTimeProvider) }
        val cookbook =
            remember(
                database,
            ) { CookbookUseCases(SqlDelightRecipeRepository(database), RandomIdGenerator, SystemTimeProvider) }
        val food =
            remember(
                database,
            ) { FoodUseCases(SqlDelightFoodRepository(database), RandomIdGenerator, SystemTimeProvider) }

        val workoutRepository = remember(database) { SqlDelightWorkoutRepository(database) }
        val workouts = remember(workoutRepository) { WorkoutUseCases(workoutRepository) }
        // Each module adds its AI tools, handlers and prompt hint here.
        val toolbox =
            remember(todos, shopping, cookbook, food, workouts, aiSettings) {
                val todoTools = TodoAgentTools(todos)
                val cookbookTools = CookbookAgentTools(cookbook, shopping)
                val cookbookAllowed = { aiSettings.dataAccess && aiSettings.cookbookAccess }
                val foodTools =
                    FoodAgentTools(food, cookbook, cookbookAllowed) {
                        Clock.System.todayIn(TimeZone.currentSystemDefault())
                    }
                val priceTools = PriceAgentTools(shopping)
                val shoppingTools = ShoppingAgentTools(shopping)
                val workoutTools = WorkoutAgentTools(workouts)
                AgentToolbox(
                    listOf(
                        AgentModule(
                            name = "todo",
                            summary = "todos with due dates and priorities",
                            tools = todoTools.tools,
                            handlers = todoTools.handlers,
                            instructions = { todoTools.instructions(recipesAsTodos = !cookbookAllowed()) },
                            allowed = { aiSettings.dataAccess },
                        ),
                        AgentModule(
                            name = "shopping",
                            summary = "shopping lists and what was bought before",
                            tools = shoppingTools.tools,
                            handlers = shoppingTools.handlers,
                            instructions = { shoppingTools.instructions },
                            allowed = { aiSettings.dataAccess },
                        ),
                        AgentModule(
                            name = "prices",
                            summary = "what products cost, from past purchases; for budgets and cost estimates",
                            tools = priceTools.tools,
                            instructions = { priceTools.instructions },
                            allowed = { aiSettings.dataAccess && aiSettings.priceAccess },
                        ),
                        AgentModule(
                            name = "cookbook",
                            summary = "saved recipes with ingredients, steps, calories and macros",
                            tools = cookbookTools.tools,
                            handlers = cookbookTools.handlers,
                            instructions = { cookbookTools.instructions },
                            allowed = cookbookAllowed,
                        ),
                        AgentModule(
                            name = "food",
                            summary = "the food diary: what was eaten, calories, macros and daily goals",
                            tools = foodTools.tools,
                            handlers = foodTools.handlers,
                            instructions = { foodTools.instructions() },
                            allowed = { aiSettings.dataAccess && aiSettings.foodAccess },
                        ),
                        AgentModule(
                            name = "workout",
                            summary = "training history, exercises, weights and training notes",
                            tools = workoutTools.tools,
                            instructions = { workoutTools.instructions },
                            allowed = { aiSettings.workoutAccess },
                        ),
                    ),
                )
            }
        // Above the `when`, because the history screen also needs it to reopen a chat.
        val assistant =
            viewModel {
                AssistantViewModel(
                    agent =
                        AgentRunner(llm, toolbox, aiSettings) {
                            Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                        },
                    settings = aiSettings,
                    chats = chats,
                    actions = ActionUseCases(SqlDelightChatRepository(database), toolbox, SystemTimeProvider),
                    background = backgroundWork,
                )
            }
        val foodViewModel =
            @Composable {
                viewModel { FoodViewModel(food, cookbook) { Clock.System.todayIn(TimeZone.currentSystemDefault()) } }
            }
        // Null where no photos can be read (iOS), which hides the Photo buttons.
        val labelScan =
            receiptScanner?.let { scanner ->
                viewModel {
                    LabelScanViewModel(
                        scanner,
                        ReadLabel(
                            scanner::readLabelRows,
                            ClaudeLabelReader(llm, scanner::loadForUpload) {
                                aiSettings.enabled && aiSettings.apiKey != null && aiSettings.labelAi
                            },
                        ),
                    )
                }
            }
        val barcodeScan =
            receiptScanner?.let { scanner ->
                viewModel { BarcodeScanViewModel(scanner, OpenFoodFactsLookup(), aiSettings) }
            }
        // One editor ViewModel for the whole app: an import fills it before the editor screen opens.
        val editorViewModel =
            viewModel {
                RecipeEditorViewModel(
                    cookbook,
                    // Known foods while an ingredient is typed: the own foods first, then the BLS basic foods.
                    FoodIngredientSuggester(ownFoods = { food.observeFoods().first() }, catalog = BlsResource::catalog),
                )
            }
        val recipeImport =
            viewModel {
                RecipeImportViewModel(
                    RecipeImporter(
                        fetcher = KtorPageFetcher(now = { Clock.System.now().toEpochMilliseconds() }),
                        reader = ClaudeRecipeReader(llm),
                        aiAllowed = { aiSettings.enabled && aiSettings.apiKey != null && aiSettings.recipeAi },
                        loadImages = { file -> receiptScanner?.loadForUpload(file).orEmpty() },
                    ),
                    receiptScanner,
                    aiSettings,
                )
            }
        LaunchedEffect(sharedText) {
            val text = sharedText ?: return@LaunchedEffect
            linkIn(text)?.let {
                recipeImport.offerLink(it)
                navigator.navigateOrBackTo(Route.Cookbook)
            }
            onSharedTextTaken()
        }
        when (val route = navigator.current) {
            Route.Food -> {
                FoodDashboardScreen(
                    viewModel = foodViewModel(),
                    aiSettings = aiSettings,
                    canScan = labelScan != null,
                    onBack = navigator::back,
                    onOpenDay = { navigator.navigate(Route.FoodDay(it)) },
                    onOpenMonth = { navigator.navigate(Route.FoodMonth) },
                    onOpenLibrary = { navigator.navigate(Route.FoodLibrary) },
                )
            }

            is Route.FoodDay -> {
                FoodDayScreen(
                    viewModel = foodViewModel(),
                    scan = labelScan,
                    barcodeScan = barcodeScan,
                    day = route.day,
                    onBack = navigator::back,
                    onOpenDashboard = { navigator.navigateOrBackTo(Route.Food) },
                    onChangeDay = { navigator.replace(Route.FoodDay(it)) },
                )
            }

            Route.FoodMonth -> {
                FoodMonthScreen(
                    viewModel = foodViewModel(),
                    onBack = navigator::back,
                    onOpenDay = { navigator.navigate(Route.FoodDay(it)) },
                )
            }

            Route.FoodLibrary -> {
                FoodLibraryScreen(
                    viewModel = foodViewModel(),
                    scan = labelScan,
                    barcodeScan = barcodeScan,
                    onBack = navigator::back,
                )
            }

            Route.Start -> {
                StartScreen(
                    viewModel = assistant,
                    menuItems = toolMenu(navigator),
                    onOpenHistory = { navigator.navigate(Route.ChatHistory) },
                    onOpenSettings = { navigator.navigate(Route.Settings) },
                )
            }

            Route.ChatHistory -> {
                ChatHistoryScreen(
                    viewModel = viewModel { ChatHistoryViewModel(chats) },
                    onBack = navigator::back,
                    onChatDeleted = assistant::chatDeleted,
                    onOpenChat = {
                        assistant.openChat(it)
                        navigator.back()
                    },
                )
            }

            Route.Settings -> {
                AiSettingsScreen(settings = aiSettings, backup = backupSettings, onBack = navigator::back)
            }

            Route.Workout -> {
                val importViewModel =
                    striveFiles?.let { files ->
                        viewModel {
                            WorkoutImportViewModel(
                                StriveImport(files, workoutRepository, RandomIdGenerator, SystemTimeProvider),
                            )
                        }
                    }
                WorkoutScreen(
                    viewModel =
                        viewModel {
                            WorkoutViewModel(workouts) { Clock.System.todayIn(TimeZone.currentSystemDefault()) }
                        },
                    importViewModel = importViewModel,
                    files = striveFiles,
                    onBack = navigator::back,
                )
            }

            Route.Todo -> {
                val todoViewModel =
                    viewModel {
                        TodoViewModel(
                            todos = todos,
                            today = { Clock.System.todayIn(TimeZone.currentSystemDefault()) },
                            preferences = todoPreferences,
                        )
                    }
                TodoScreen(todoViewModel, onBack = navigator::back)
            }

            Route.ShoppingLists -> {
                ShoppingListsScreen(
                    viewModel = viewModel { ShoppingListsViewModel(shopping) },
                    onBack = navigator::back,
                    onOpenList = { navigator.navigate(Route.ShoppingList(it)) },
                    onImportReceipt = receiptScanner?.let { { navigator.navigate(Route.ReceiptImport) } },
                    onOpenProducts = { navigator.navigate(Route.Products) },
                )
            }

            Route.Products -> {
                ProductsScreen(
                    viewModel = viewModel { ProductsViewModel(shopping) },
                    onBack = navigator::back,
                )
            }

            Route.ReceiptImport -> {
                if (receiptScanner == null) {
                    navigator.back()
                } else {
                    ReceiptImportScreen(
                        viewModel =
                            viewModel {
                                ReceiptImportViewModel(
                                    receiptScanner,
                                    shopping,
                                    ClaudeReceiptTidier(llm) { aiSettings.enabled && aiSettings.apiKey != null },
                                    ClaudeReceiptAnalyzer(llm, receiptScanner::loadForUpload) {
                                        aiSettings.enabled && aiSettings.apiKey != null
                                    },
                                ) {
                                    Clock.System.todayIn(TimeZone.currentSystemDefault())
                                }
                            },
                        scanner = receiptScanner,
                        onBack = navigator::back,
                    )
                }
            }

            Route.Cookbook -> {
                CookbookScreen(
                    viewModel = viewModel { CookbookViewModel(cookbook) },
                    onBack = navigator::back,
                    onOpenRecipe = { navigator.navigate(Route.Recipe(it)) },
                    onNewRecipe = { navigator.navigate(Route.RecipeEditor(null)) },
                    importViewModel = recipeImport,
                    onImported = {
                        editorViewModel.beginWith(it)
                        navigator.navigate(Route.RecipeEditor(null))
                    },
                )
            }

            is Route.Recipe -> {
                RecipeScreen(
                    viewModel = viewModel { CookbookViewModel(cookbook) },
                    addToListViewModel = viewModel { AddToListViewModel(shopping) },
                    recipeId = route.recipeId,
                    onBack = navigator::back,
                    onEdit = { navigator.navigate(Route.RecipeEditor(route.recipeId)) },
                )
            }

            is Route.RecipeEditor -> {
                RecipeEditorScreen(
                    viewModel = editorViewModel,
                    recipeId = route.recipeId,
                    onClose = navigator::back,
                )
            }

            is Route.ShoppingList -> {
                ShoppingListScreen(
                    // One ViewModel per list, keyed by its id.
                    viewModel =
                        viewModel(
                            key = "shopping-list-${route.listId}",
                        ) { ShoppingListViewModel(shopping, route.listId) },
                    onBack = navigator::back,
                )
            }
        }
    }
}

/** One entry per tool. New tools are added here in their own roadmap phase. */
@Composable
private fun toolMenu(navigator: Navigator): List<FanMenuItem> =
    listOf(
        FanMenuItem("Todo", painterResource(Res.drawable.ic_checklist)) { navigator.navigate(Route.Todo) },
        FanMenuItem(
            "Shopping",
            painterResource(Res.drawable.ic_shopping_cart),
        ) { navigator.navigate(Route.ShoppingLists) },
        FanMenuItem("Cookbook", painterResource(Res.drawable.ic_cookbook)) { navigator.navigate(Route.Cookbook) },
        FanMenuItem("Mealtracker", painterResource(Res.drawable.ic_food)) {
            navigator.navigate(Route.FoodDay(Clock.System.todayIn(TimeZone.currentSystemDefault())))
        },
        FanMenuItem("Workout", painterResource(Res.drawable.ic_fitness)) { navigator.navigate(Route.Workout) },
    )
