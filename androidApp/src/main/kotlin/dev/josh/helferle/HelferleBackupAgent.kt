package dev.josh.helferle

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.FullBackupDataOutput
import android.os.Build
import android.os.ParcelFileDescriptor
import dev.josh.helferle.core.backup.AndroidBackupSettings

/**
 * Lets Auto Backup run only if the user turned cloud backup on (ADR 0019). A direct transfer to a new
 * phone is always allowed, because nothing goes to a server. The XML rules still exclude the API key.
 */
class HelferleBackupAgent : BackupAgent() {
    override fun onFullBackup(data: FullBackupDataOutput) {
        val toNewPhone =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                data.transportFlags and FLAG_DEVICE_TO_DEVICE_TRANSFER != 0
        if (toNewPhone || AndroidBackupSettings(this).cloudBackup) super.onFullBackup(data)
    }

    // Only for key-value backup, which is not used (fullBackupOnly in the manifest).
    override fun onBackup(
        oldState: ParcelFileDescriptor?,
        data: BackupDataOutput?,
        newState: ParcelFileDescriptor?,
    ) = Unit

    override fun onRestore(
        data: BackupDataInput?,
        appVersionCode: Int,
        newState: ParcelFileDescriptor?,
    ) = Unit
}
