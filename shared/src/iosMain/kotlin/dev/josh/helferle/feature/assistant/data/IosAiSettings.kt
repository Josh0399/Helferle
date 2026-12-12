package dev.josh.helferle.feature.assistant.data

import dev.josh.helferle.feature.assistant.domain.AiSettings
import platform.Foundation.NSUserDefaults

/** Not built or tested yet (no Mac). Move the key to the Keychain before an iOS release. */
class IosAiSettings : AiSettings {
    private val defaults = NSUserDefaults.standardUserDefaults

    override var enabled: Boolean
        get() = defaults.boolForKey(ENABLED)
        set(value) = defaults.setBool(value, forKey = ENABLED)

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
        const val API_KEY = "api_key"
    }
}
