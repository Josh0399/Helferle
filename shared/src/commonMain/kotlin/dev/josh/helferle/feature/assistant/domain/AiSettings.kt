package dev.josh.helferle.feature.assistant.domain

/**
 * AI settings, stored on the device only and kept out of the database (ADR 0015), so they are
 * never part of a later sync or export. One implementation per platform.
 */
interface AiSettings {
    /** Off by default (ADR 0006). */
    var enabled: Boolean

    /** `null` when no key is saved. */
    var apiKey: String?
}
