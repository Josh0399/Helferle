package dev.josh.helferle.core.navigation

import kotlinx.datetime.LocalDate

/**
 * One screen of the app. Each route can be written as a short string, so the back stack
 * survives rotation and process death (Compose saves strings without extra setup).
 */
sealed interface Route {
    data object Start : Route

    data object Todo : Route

    data object Settings : Route

    data object Workout : Route

    data object ChatHistory : Route

    data object ShoppingLists : Route

    data object ReceiptImport : Route

    data object Products : Route

    data class ShoppingList(
        val listId: String,
    ) : Route

    data object Cookbook : Route

    data class Recipe(
        val recipeId: String,
    ) : Route

    /** Null [recipeId]: a new recipe. */
    data class RecipeEditor(
        val recipeId: String?,
    ) : Route

    data object Food : Route

    data class FoodDay(
        val day: LocalDate,
    ) : Route

    data object FoodMonth : Route

    data object FoodLibrary : Route

    fun encode(): String =
        when (this) {
            Start -> "start"
            Todo -> "todo"
            Settings -> "settings"
            ChatHistory -> "chats"
            Workout -> "workout"
            ShoppingLists -> "shopping"
            ReceiptImport -> "receipt"
            Products -> "products"
            is ShoppingList -> "$SHOPPING_LIST_PREFIX$listId"
            Cookbook -> "cookbook"
            is Recipe -> "$RECIPE_PREFIX$recipeId"
            is RecipeEditor -> "$RECIPE_EDITOR_PREFIX${recipeId.orEmpty()}"
            Food -> "food"
            is FoodDay -> "$FOOD_DAY_PREFIX$day"
            FoodMonth -> "food-month"
            FoodLibrary -> "food-library"
        }

    companion object {
        private const val SHOPPING_LIST_PREFIX = "shopping/"
        private const val RECIPE_PREFIX = "recipe/"
        private const val RECIPE_EDITOR_PREFIX = "recipe-edit/"
        private const val FOOD_DAY_PREFIX = "food-day/"

        /** Unknown strings (for example from an older app version) fall back to the start screen. */
        fun decode(value: String): Route =
            when {
                value == "todo" -> {
                    Todo
                }

                value == "settings" -> {
                    Settings
                }

                value == "chats" -> {
                    ChatHistory
                }

                value == "workout" -> {
                    Workout
                }

                value == "shopping" -> {
                    ShoppingLists
                }

                value == "receipt" -> {
                    ReceiptImport
                }

                value == "products" -> {
                    Products
                }

                value.startsWith(SHOPPING_LIST_PREFIX) && value.length > SHOPPING_LIST_PREFIX.length -> {
                    ShoppingList(value.removePrefix(SHOPPING_LIST_PREFIX))
                }

                value == "cookbook" -> {
                    Cookbook
                }

                value.startsWith(RECIPE_PREFIX) && value.length > RECIPE_PREFIX.length -> {
                    Recipe(value.removePrefix(RECIPE_PREFIX))
                }

                value.startsWith(RECIPE_EDITOR_PREFIX) -> {
                    RecipeEditor(value.removePrefix(RECIPE_EDITOR_PREFIX).ifEmpty { null })
                }

                value == "food" -> {
                    Food
                }

                value == "food-month" -> {
                    FoodMonth
                }

                value == "food-library" -> {
                    FoodLibrary
                }

                value.startsWith(FOOD_DAY_PREFIX) -> {
                    runCatching { FoodDay(LocalDate.parse(value.removePrefix(FOOD_DAY_PREFIX))) }.getOrDefault(Start)
                }

                else -> {
                    Start
                }
            }
    }
}
