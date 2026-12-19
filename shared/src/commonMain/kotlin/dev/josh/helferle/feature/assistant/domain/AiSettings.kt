package dev.josh.helferle.feature.assistant.domain

const val DEFAULT_MAX_ACTIONS = 5
val MAX_ACTIONS_RANGE = 1..20
const val DEFAULT_TOOL_ROUNDS = 8
val TOOL_ROUNDS_RANGE = 1..12

/**
 * AI settings, stored on the device only and kept out of the database (ADR 0015), so they are
 * never part of a later sync or export. One implementation per platform.
 */
interface AiSettings {
    /** How many changes the AI may make or propose for one message. See [MAX_ACTIONS_RANGE]. */
    var maxActions: Int

    /** How often the AI may call tools before it has to answer. See [TOOL_ROUNDS_RANGE]. */
    var maxToolRounds: Int

    /** Off by default (ADR 0006). */
    var enabled: Boolean

    /** Lets the AI read and change todos and shopping lists. Off by default. */
    var dataAccess: Boolean

    /** Lets the AI read products, prices and shops. Only counts together with [dataAccess]. Off by default. */
    var priceAccess: Boolean

    /** Lets the AI read workouts and training notes. Off by default. */
    var workoutAccess: Boolean

    /** Recipes. Only counts together with [dataAccess]. Off by default. */
    var cookbookAccess: Boolean

    /** Food tracker. Only counts together with [dataAccess]. Off by default. */
    var foodAccess: Boolean

    /** Sends a nutrition label photo to the AI when the phone cannot read all of it. Off by default. */
    var labelAi: Boolean

    /**
     * Sends the text of a web page or the pictures of a recipe to the AI to read it, when the user imports a recipe
     * (ADR 0041). Off by default.
     */
    var recipeAi: Boolean

    /**
     * Looks up scanned barcodes in Open Food Facts. This is not about the AI, but like it, it sends something off
     * the device (the barcode number), so it lives with the other switches of that kind. Off by default (ADR 0036).
     */
    var barcodeLookup: Boolean

    /** Lets the AI change and delete without asking; every change can be undone. Off by default. */
    var autoMode: Boolean

    /** `null` when no key is saved. */
    var apiKey: String?
}
