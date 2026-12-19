package dev.josh.helferle

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            App(database, aiSettings, todoPreferences, backupSettings, striveFiles, receiptScanner, backgroundWork)
        }
    }
}
