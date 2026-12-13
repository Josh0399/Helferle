package dev.josh.helferle.feature.assistant.domain

/**
 * AI settings, stored on the device only and kept out of the database (ADR 0015), so they are
 * never part of a later sync or export. One implementation per platform.
 */
interface AiSettings {
    /** Off by default (ADR 0006). */
    var enabled: Boolean

    /** Lets the AI read and change todos. Off by default. */
    var dataAccess: Boolean

    /** Lets the AI add, edit and complete without asking. Deletes always ask. Off by default. */
    var autoMode: Boolean

    /** `null` when no key is saved. */
    var apiKey: String?
}
