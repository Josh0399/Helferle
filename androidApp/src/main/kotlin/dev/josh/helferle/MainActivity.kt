package dev.josh.helferle

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.josh.helferle.core.backup.AndroidBackupSettings
import dev.josh.helferle.core.database.AndroidDriverFactory
import dev.josh.helferle.core.database.createDatabase
import dev.josh.helferle.feature.assistant.data.AndroidAiSettings
import dev.josh.helferle.feature.shopping.receipt.AndroidReceiptScanner
import dev.josh.helferle.feature.todo.data.AndroidTodoPreferences
import dev.josh.helferle.feature.workout.strive.AndroidStriveFiles

class MainActivity : ComponentActivity() {
    private val database by lazy { createDatabase(AndroidDriverFactory(applicationContext)) }
    private val aiSettings by lazy { AndroidAiSettings(applicationContext) }

    private val todoPreferences by lazy { AndroidTodoPreferences(applicationContext) }
    private val backupSettings by lazy { AndroidBackupSettings(applicationContext) }
    private val striveFiles by lazy { AndroidStriveFiles(applicationContext) }
    private val receiptScanner by lazy { AndroidReceiptScanner(applicationContext) }
    private val backgroundWork by lazy { AndroidBackgroundWork(applicationContext) }

    /** The text another app shared to Helferle (a link from the browser). Taken once by the app. */
    private var sharedText by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A recreated activity (rotation) gets the old intent again: only a first start counts.
        if (savedInstanceState == null) takeShared(intent)

        setContent {
            App(
                database,
                aiSettings,
                todoPreferences,
                backupSettings,
                striveFiles,
                receiptScanner,
                backgroundWork,
                sharedText = sharedText,
                onSharedTextTaken = { sharedText = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeShared(intent)
    }

    private fun takeShared(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            // The intent stays with the activity: clear it, so a later recreation does not import again.
            intent.action = null
        }
    }
}
