package dev.josh.helferle

import androidx.compose.ui.window.ComposeUIViewController
import dev.josh.helferle.core.database.IosDriverFactory
import dev.josh.helferle.core.database.createDatabase
import dev.josh.helferle.feature.assistant.data.IosAiSettings
import dev.josh.helferle.feature.todo.data.IosTodoPreferences

// One database per app process, created on first use (like MainActivity's lazy).
private val database by lazy { createDatabase(IosDriverFactory()) }
private val aiSettings by lazy { IosAiSettings() }

@Suppress("ktlint:standard:function-naming")
fun MainViewController() = ComposeUIViewController { App(database, aiSettings, IosTodoPreferences()) }
