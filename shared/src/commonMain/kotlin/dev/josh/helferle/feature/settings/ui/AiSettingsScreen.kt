package dev.josh.helferle.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.feature.assistant.domain.AiSettings

private const val PRIVACY_NOTICE =
    "While AI is on, the messages you type in the chat are sent to Anthropic (Claude). " +
        "Your todos and lists are not sent."

/** Switch AI on or off and manage the API key. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSettingsScreen(
    settings: AiSettings,
    onBack: () -> Unit,
) {
    var enabled by remember { mutableStateOf(settings.enabled) }
    var hasKey by remember { mutableStateOf(settings.apiKey != null) }
    var askToEnable by remember { mutableStateOf(false) }
    // Deliberately not saveable: a typed key must not end up in the saved instance state.
    val keyState = remember { TextFieldState() }

    fun setEnabled(value: Boolean) {
        settings.enabled = value
        enabled = value
    }

    fun setKey(value: String?) {
        settings.apiKey = value
        hasKey = value != null
        keyState.clearText()
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Settings") }, navigationIcon = { BackButton(onBack) }) },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("AI chat", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(checked = enabled, onCheckedChange = { if (it) askToEnable = true else setEnabled(false) })
            }
            Text(PRIVACY_NOTICE, style = MaterialTheme.typography.bodyMedium)
            if (hasKey) {
                Text("An API key is saved on this device.")
                OutlinedButton(onClick = { setKey(null) }) { Text("Remove key") }
            } else {
                OutlinedSecureTextField(
                    state = keyState,
                    label = { Text("Anthropic API key") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { setKey(keyState.text.toString().trim()) }, enabled = keyState.text.isNotBlank()) {
                    Text("Save key")
                }
            }
        }
    }

    if (askToEnable) {
        AlertDialog(
            onDismissRequest = { askToEnable = false },
            title = { Text("Turn on AI?") },
            text = { Text(PRIVACY_NOTICE) },
            confirmButton = {
                TextButton(onClick = {
                    setEnabled(true)
                    askToEnable = false
                }) { Text("Turn on") }
            },
            dismissButton = { TextButton(onClick = { askToEnable = false }) { Text("Cancel") } },
        )
    }
}
