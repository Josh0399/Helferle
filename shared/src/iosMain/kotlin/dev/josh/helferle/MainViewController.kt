package dev.josh.helferle

import androidx.compose.ui.window.ComposeUIViewController
import dev.josh.helferle.core.database.IosDriverFactory
import dev.josh.helferle.core.database.createDatabase

// One database per app process, created on first use (like MainActivity's lazy).
private val database by lazy { createDatabase(IosDriverFactory()) }

@Suppress("ktlint:standard:function-naming")
fun MainViewController() = ComposeUIViewController { App(database) }
