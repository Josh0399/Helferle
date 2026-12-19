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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import dev.josh.helferle.core.backup.BackupSettings
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.feature.assistant.domain.AiSettings
import dev.josh.helferle.feature.assistant.domain.MAX_ACTIONS_RANGE
import dev.josh.helferle.feature.assistant.domain.TOOL_ROUNDS_RANGE
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_add
import helferle.shared.generated.resources.ic_remove
import org.jetbrains.compose.resources.painterResource

private const val PRIVACY_NOTICE =
    "While AI is on, the messages you type in the chat are sent to Anthropic (Claude). " +
        "Your todos, shopping lists, recipes, food diary and workouts are only sent if you allow access below."

private const val ACCESS_NOTICE =
    "The AI can read your todos and shopping lists, including their trash, and suggest changes. " +
        "What it reads to answer you, such as titles, notes, due dates and items, is sent to " +
        "Anthropic (Claude)."

private const val PRICE_NOTICE =
    "The AI can read the products you have bought, what you paid for them, when and at which shop, to estimate " +
        "what a list costs or make one for a budget. It cannot change prices. What it reads to answer you is sent " +
        "to Anthropic (Claude)."

private const val COOKBOOK_NOTICE =
    "The AI can read your recipes, save new ones, change them, move them to the trash and put their ingredients " +
        "on a shopping list. What it reads to answer you, such as names, ingredients and steps, is sent to " +
        "Anthropic (Claude)."

private const val FOOD_NOTICE =
    "The AI can read what you ate, your calorie goals and your saved foods, log food for you, save new foods and " +
        "delete entries. Your saved meals also need access to the cookbook. What it reads to answer you is sent to " +
        "Anthropic (Claude)."

private const val WORKOUT_NOTICE =
    "The AI can read your workouts and training notes, but not change them. What it reads to answer " +
        "you, such as exercises, weights, dates and note texts, is sent to Anthropic (Claude)."

private const val BACKUP_NOTICE =
    "Lets Android save your todos, lists, recipes, food diary, chats and workouts to your Google account, " +
        "so a new phone can restore them. Your API key is never included. Turning it off does not delete " +
        "an existing backup."

/** AI access and limits, the API key, and cloud backup. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSettingsScreen(
    settings: AiSettings,
    backup: BackupSettings?,
    onBack: () -> Unit,
) {
    var enabled by remember { mutableStateOf(settings.enabled) }
    var hasKey by remember { mutableStateOf(settings.apiKey != null) }
    var askToEnable by remember { mutableStateOf(false) }
    var dataAccess by remember { mutableStateOf(settings.dataAccess) }
    var autoMode by remember { mutableStateOf(settings.autoMode) }
    var askForAccess by remember { mutableStateOf(false) }
    var priceAccess by remember { mutableStateOf(settings.priceAccess) }
    var askForPrices by remember { mutableStateOf(false) }
    var cookbookAccess by remember { mutableStateOf(settings.cookbookAccess) }
    var askForCookbook by remember { mutableStateOf(false) }
    var foodAccess by remember { mutableStateOf(settings.foodAccess) }
    var askForFood by remember { mutableStateOf(false) }
    var workoutAccess by remember { mutableStateOf(settings.workoutAccess) }
    var askForWorkouts by remember { mutableStateOf(false) }
    var maxActions by remember { mutableStateOf(settings.maxActions) }
    var maxToolRounds by remember { mutableStateOf(settings.maxToolRounds) }
    var cloudBackup by remember { mutableStateOf(backup?.cloudBackup == true) }
    // Deliberately not saveable: a typed key must not end up in the saved instance state.
    val keyState = remember { TextFieldState() }

    fun setAutoMode(value: Boolean) {
        settings.autoMode = value
        autoMode = value
    }

    fun setPriceAccess(value: Boolean) {
        settings.priceAccess = value
        priceAccess = value
    }

    fun setCookbookAccess(value: Boolean) {
        settings.cookbookAccess = value
        cookbookAccess = value
    }

    fun setFoodAccess(value: Boolean) {
        settings.foodAccess = value
        foodAccess = value
    }

    // Changing a level switches off what depends on it, so nothing comes back unnoticed.
    fun setDataAccess(value: Boolean) {
        settings.dataAccess = value
        dataAccess = value
        setAutoMode(false)
        setPriceAccess(false)
        setCookbookAccess(false)
        setFoodAccess(false)
    }

    fun setWorkoutAccess(value: Boolean) {
        settings.workoutAccess = value
        workoutAccess = value
    }

    fun setEnabled(value: Boolean) {
        settings.enabled = value
        enabled = value
        if (!value) {
            setDataAccess(false)
            setWorkoutAccess(false)
            settings.labelAi = false
            settings.recipeAi = false
        }
    }

    fun setKey(value: String?) {
        settings.apiKey = value
        // Sending label photos was allowed for the old key. A removed or new key asks again.
        settings.labelAi = false
        settings.recipeAi = false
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
            SettingSwitch(
                title = "Access to todos and shopping lists",
                checked = dataAccess,
                enabled = enabled,
                onChange = { if (it) askForAccess = true else setDataAccess(false) },
            )
            SettingSwitch(
                title = "Access to prices",
                checked = priceAccess,
                enabled = dataAccess,
                onChange = { if (it) askForPrices = true else setPriceAccess(false) },
            )
            SettingSwitch(
                title = "Access to cookbook",
                checked = cookbookAccess,
                enabled = dataAccess,
                onChange = { if (it) askForCookbook = true else setCookbookAccess(false) },
            )
            SettingSwitch(
                title = "Access to Mealtracker",
                checked = foodAccess,
                enabled = dataAccess,
                onChange = { if (it) askForFood = true else setFoodAccess(false) },
            )
            SettingSwitch(
                title = "Access to workouts",
                checked = workoutAccess,
                enabled = enabled,
                onChange = { if (it) askForWorkouts = true else setWorkoutAccess(false) },
            )
            SettingSwitch(
                title = "Auto mode",
                checked = autoMode,
                enabled = dataAccess,
                onChange = ::setAutoMode,
            )
            Text(
                "In auto mode the AI changes and deletes entries without asking. You can undo each " +
                    "change, and deleted entries stay in the trash.",
                style = MaterialTheme.typography.bodyMedium,
            )
            NumberSetting(
                title = "Changes per message",
                value = maxActions,
                range = MAX_ACTIONS_RANGE,
                enabled = dataAccess,
                onChange = {
                    settings.maxActions = it
                    maxActions = it
                },
            )
            NumberSetting(
                title = "Tool rounds per message",
                value = maxToolRounds,
                range = TOOL_ROUNDS_RANGE,
                enabled = dataAccess || workoutAccess,
                onChange = {
                    settings.maxToolRounds = it
                    maxToolRounds = it
                },
            )
            Text(
                "More rounds let the AI do longer tasks, and can cost more.",
                style = MaterialTheme.typography.bodyMedium,
            )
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
            if (backup != null) {
                HorizontalDivider()
                SettingSwitch(
                    title = "Cloud backup",
                    checked = cloudBackup,
                    enabled = true,
                    onChange = {
                        backup.cloudBackup = it
                        cloudBackup = it
                    },
                )
                Text(BACKUP_NOTICE, style = MaterialTheme.typography.bodyMedium)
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

    if (askForPrices) {
        AlertDialog(
            onDismissRequest = { askForPrices = false },
            title = { Text("Allow access to your prices?") },
            text = { Text(PRICE_NOTICE) },
            confirmButton = {
                TextButton(onClick = {
                    setPriceAccess(true)
                    askForPrices = false
                }) { Text("Allow") }
            },
            dismissButton = { TextButton(onClick = { askForPrices = false }) { Text("Cancel") } },
        )
    }

    if (askForCookbook) {
        AlertDialog(
            onDismissRequest = { askForCookbook = false },
            title = { Text("Allow access to your cookbook?") },
            text = { Text(COOKBOOK_NOTICE) },
            confirmButton = {
                TextButton(onClick = {
                    setCookbookAccess(true)
                    askForCookbook = false
                }) { Text("Allow") }
            },
            dismissButton = { TextButton(onClick = { askForCookbook = false }) { Text("Cancel") } },
        )
    }

    if (askForFood) {
        AlertDialog(
            onDismissRequest = { askForFood = false },
            title = { Text("Allow access to your Mealtracker?") },
            text = { Text(FOOD_NOTICE) },
            confirmButton = {
                TextButton(onClick = {
                    setFoodAccess(true)
                    askForFood = false
                }) { Text("Allow") }
            },
            dismissButton = { TextButton(onClick = { askForFood = false }) { Text("Cancel") } },
        )
    }

    if (askForWorkouts) {
        AlertDialog(
            onDismissRequest = { askForWorkouts = false },
            title = { Text("Allow access to your workouts?") },
            text = { Text(WORKOUT_NOTICE) },
            confirmButton = {
                TextButton(onClick = {
                    setWorkoutAccess(true)
                    askForWorkouts = false
                }) { Text("Allow") }
            },
            dismissButton = { TextButton(onClick = { askForWorkouts = false }) { Text("Cancel") } },
        )
    }

    if (askForAccess) {
        AlertDialog(
            onDismissRequest = { askForAccess = false },
            title = { Text("Allow access to your lists?") },
            text = { Text(ACCESS_NOTICE) },
            confirmButton = {
                TextButton(onClick = {
                    setDataAccess(true)
                    askForAccess = false
                }) { Text("Allow") }
            },
            dismissButton = { TextButton(onClick = { askForAccess = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}

@Composable
private fun NumberSetting(
    title: String,
    value: Int,
    range: IntRange,
    enabled: Boolean,
    onChange: (Int) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = { onChange(value - 1) }, enabled = enabled && value > range.first) {
            Icon(painter = painterResource(Res.drawable.ic_remove), contentDescription = "Less: $title")
        }
        Text("$value", style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = { onChange(value + 1) }, enabled = enabled && value < range.last) {
            Icon(painter = painterResource(Res.drawable.ic_add), contentDescription = "More: $title")
        }
    }
}
