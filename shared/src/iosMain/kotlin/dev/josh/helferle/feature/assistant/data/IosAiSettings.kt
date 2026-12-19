package dev.josh.helferle.feature.assistant.data

import dev.josh.helferle.feature.assistant.domain.AiSettings
import dev.josh.helferle.feature.assistant.domain.DEFAULT_MAX_ACTIONS
import dev.josh.helferle.feature.assistant.domain.DEFAULT_TOOL_ROUNDS
import platform.Foundation.NSUserDefaults

/** Not built or tested yet (no Mac). Move the key to the Keychain before an iOS release. */
class IosAiSettings : AiSettings {
    private val defaults = NSUserDefaults.standardUserDefaults

    override var enabled: Boolean
        get() = defaults.boolForKey(ENABLED)
        set(value) = defaults.setBool(value, forKey = ENABLED)

    override var dataAccess: Boolean
        get() = defaults.boolForKey(DATA_ACCESS)
        set(value) = defaults.setBool(value, forKey = DATA_ACCESS)

    override var priceAccess: Boolean
        get() = defaults.boolForKey(PRICE_ACCESS)
        set(value) = defaults.setBool(value, forKey = PRICE_ACCESS)

    override var workoutAccess: Boolean
        get() = defaults.boolForKey(WORKOUT_ACCESS)
        set(value) = defaults.setBool(value, forKey = WORKOUT_ACCESS)

    override var labelAi: Boolean
        get() = defaults.boolForKey(LABEL_AI)
        set(value) = defaults.setBool(value, forKey = LABEL_AI)

    override var recipeAi: Boolean
        get() = defaults.boolForKey(RECIPE_AI)
        set(value) = defaults.setBool(value, forKey = RECIPE_AI)

    override var barcodeLookup: Boolean
        get() = defaults.boolForKey(BARCODE_LOOKUP)
        set(value) = defaults.setBool(value, forKey = BARCODE_LOOKUP)

    override var foodAccess: Boolean
        get() = defaults.boolForKey(FOOD_ACCESS)
        set(value) = defaults.setBool(value, forKey = FOOD_ACCESS)

    override var cookbookAccess: Boolean
        get() = defaults.boolForKey(COOKBOOK_ACCESS)
        set(value) = defaults.setBool(value, forKey = COOKBOOK_ACCESS)

    override var autoMode: Boolean
        get() = defaults.boolForKey(AUTO_MODE)
        set(value) = defaults.setBool(value, forKey = AUTO_MODE)

    // integerForKey returns 0 when nothing is saved.
    override var maxActions: Int
        get() = defaults.integerForKey(MAX_ACTIONS).toInt().takeIf { it > 0 } ?: DEFAULT_MAX_ACTIONS
        set(value) = defaults.setInteger(value.toLong(), forKey = MAX_ACTIONS)

    override var maxToolRounds: Int
        get() = defaults.integerForKey(TOOL_ROUNDS).toInt().takeIf { it > 0 } ?: DEFAULT_TOOL_ROUNDS
        set(value) = defaults.setInteger(value.toLong(), forKey = TOOL_ROUNDS)

    override var apiKey: String?
        get() = defaults.stringForKey(API_KEY)
        set(value) {
            if (value == null) {
                defaults.removeObjectForKey(API_KEY)
            } else {
                defaults.setObject(value, forKey = API_KEY)
            }
        }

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
