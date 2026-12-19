package dev.josh.helferle.feature.assistant.data

import android.content.Context
import dev.josh.helferle.feature.assistant.domain.AiSettings
import dev.josh.helferle.feature.assistant.domain.DEFAULT_MAX_ACTIONS
import dev.josh.helferle.feature.assistant.domain.DEFAULT_TOOL_ROUNDS

/**
 * App-private SharedPreferences. Plain text: encryption is postponed (ADR 0007, 0015).
 * The file is excluded from backups in the androidApp XML rules; keep the name in sync.
 */
class AndroidAiSettings(
    context: Context,
) : AiSettings {
    private val prefs = context.getSharedPreferences("helferle_ai", Context.MODE_PRIVATE)

    override var enabled: Boolean
        get() = prefs.getBoolean(ENABLED, false)
        set(value) = prefs.edit().putBoolean(ENABLED, value).apply()

    override var dataAccess: Boolean
        get() = prefs.getBoolean(DATA_ACCESS, false)
        set(value) = prefs.edit().putBoolean(DATA_ACCESS, value).apply()

    override var priceAccess: Boolean
        get() = prefs.getBoolean(PRICE_ACCESS, false)
        set(value) = prefs.edit().putBoolean(PRICE_ACCESS, value).apply()

    override var workoutAccess: Boolean
        get() = prefs.getBoolean(WORKOUT_ACCESS, false)
        set(value) = prefs.edit().putBoolean(WORKOUT_ACCESS, value).apply()

    override var labelAi: Boolean
        get() = prefs.getBoolean(LABEL_AI, false)
        set(value) = prefs.edit().putBoolean(LABEL_AI, value).apply()

    override var recipeAi: Boolean
        get() = prefs.getBoolean(RECIPE_AI, false)
        set(value) = prefs.edit().putBoolean(RECIPE_AI, value).apply()

    override var barcodeLookup: Boolean
        get() = prefs.getBoolean(BARCODE_LOOKUP, false)
        set(value) = prefs.edit().putBoolean(BARCODE_LOOKUP, value).apply()

    override var foodAccess: Boolean
        get() = prefs.getBoolean(FOOD_ACCESS, false)
        set(value) = prefs.edit().putBoolean(FOOD_ACCESS, value).apply()

    override var cookbookAccess: Boolean
        get() = prefs.getBoolean(COOKBOOK_ACCESS, false)
        set(value) = prefs.edit().putBoolean(COOKBOOK_ACCESS, value).apply()

    override var autoMode: Boolean
        get() = prefs.getBoolean(AUTO_MODE, false)
        set(value) = prefs.edit().putBoolean(AUTO_MODE, value).apply()

    override var maxActions: Int
        get() = prefs.getInt(MAX_ACTIONS, DEFAULT_MAX_ACTIONS)
        set(value) = prefs.edit().putInt(MAX_ACTIONS, value).apply()

    override var maxToolRounds: Int
        get() = prefs.getInt(TOOL_ROUNDS, DEFAULT_TOOL_ROUNDS)
        set(value) = prefs.edit().putInt(TOOL_ROUNDS, value).apply()

    override var apiKey: String?
        get() = prefs.getString(API_KEY, null)
        set(value) = prefs.edit().putString(API_KEY, value).apply()

    private companion object {
        const val ENABLED = "ai_enabled"
        const val DATA_ACCESS = "ai_access_todos_shopping"
        const val PRICE_ACCESS = "ai_access_prices"
        const val WORKOUT_ACCESS = "ai_access_workouts"
        const val COOKBOOK_ACCESS = "ai_access_cookbook"
        const val FOOD_ACCESS = "ai_access_food"
        const val LABEL_AI = "ai_read_labels"
        const val RECIPE_AI = "ai_read_recipes"
        const val BARCODE_LOOKUP = "food_barcode_lookup"
        const val AUTO_MODE = "ai_auto_mode"
        const val API_KEY = "api_key"
        const val MAX_ACTIONS = "ai_max_actions"
        const val TOOL_ROUNDS = "ai_tool_rounds"
    }
}
