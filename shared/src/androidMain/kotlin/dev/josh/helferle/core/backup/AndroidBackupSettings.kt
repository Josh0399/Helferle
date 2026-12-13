package dev.josh.helferle.core.backup

import android.content.Context

/** Also read by the backup agent, which runs without the rest of the app. */
class AndroidBackupSettings(
    context: Context,
) : BackupSettings {
    private val prefs = context.getSharedPreferences("helferle_backup", Context.MODE_PRIVATE)

    override var cloudBackup: Boolean
        get() = prefs.getBoolean(CLOUD_BACKUP, false)
        set(value) = prefs.edit().putBoolean(CLOUD_BACKUP, value).apply()

    private companion object {
        const val CLOUD_BACKUP = "cloud_backup"
    }
}
