package dev.josh.helferle.core.backup

/** Whether the system may copy the app's data to the user's cloud account (ADR 0019). */
interface BackupSettings {
    /** Off by default. */
    var cloudBackup: Boolean
}
