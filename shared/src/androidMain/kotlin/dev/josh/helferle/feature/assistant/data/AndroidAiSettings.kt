package dev.josh.helferle.feature.assistant.data

import android.content.Context
import dev.josh.helferle.feature.assistant.domain.AiSettings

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

    override var apiKey: String?
        get() = prefs.getString(API_KEY, null)
        set(value) = prefs.edit().putString(API_KEY, value).apply()

    private companion object {
        const val ENABLED = "ai_enabled"
        const val API_KEY = "api_key"
    }
}
