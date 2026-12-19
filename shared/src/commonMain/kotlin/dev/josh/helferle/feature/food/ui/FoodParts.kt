package dev.josh.helferle.feature.food.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.josh.helferle.feature.food.domain.FoodEntry
import dev.josh.helferle.feature.food.domain.FoodUnit
import dev.josh.helferle.feature.food.domain.FoodValues
import dev.josh.helferle.feature.food.domain.Goals
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** A typed number with a comma or a point, 0 or more. Null for anything else. */
internal fun parseValue(text: String): Double? =
    text
        .trim()
        .replace(',', '.')
        .toDoubleOrNull()
        ?.takeIf { it >= 0 && it.isFinite() }

/** At most one decimal, and none for whole numbers. */
internal fun formatValue(value: Double): String {
    val tenths = (value * 10).roundToLong()
    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10},${abs(tenths % 10)}"
}

internal fun formatAmount(
    amount: Double,
    unit: FoodUnit,
): String =
    when {
        unit != FoodUnit.PORTION -> "${formatValue(amount)} ${unit.label}"
        amount == 1.0 -> "1 portion"
        else -> "${formatValue(amount)} portions"
    }

internal fun FoodEntry.kcalText(): String =
    (if (draft.estimated) "~" else "") + "${draft.values.kcal.roundToInt()} kcal"

internal fun macroLine(values: FoodValues): String =
    listOfNotNull(
        values.protein?.let { "P ${it.roundToInt()} g" },
        values.carbs?.let { "C ${it.roundToInt()} g" },
        values.fat?.let { "F ${it.roundToInt()} g" },
    ).joinToString("  ·  ")

/** One value of the day with its goal. Without a goal there is no bar. */
@Composable
internal fun GoalBar(
    label: String,
    value: Double,
    goal: Int?,
    unit: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            val target = goal?.let { " / $it" }.orEmpty()
            Text("${value.roundToInt()}$target $unit", style = MaterialTheme.typography.labelLarge)
        }
        if (goal != null) {
            val over = value > goal
            LinearProgressIndicator(
                progress = { (value / goal).toFloat().coerceIn(0f, 1f) },
                color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                drawStopIndicator = {},
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun DayTotals(
    total: FoodValues,
    goals: Goals,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GoalBar("Calories", total.kcal, goals.kcal, "kcal")
        goals.kcal?.let { goal ->
            val left = goal - total.kcal.roundToInt()
            Text(
                text = if (left >= 0) "$left kcal remaining" else "${-left} kcal over",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        GoalBar("Protein", total.protein ?: 0.0, goals.protein, "g")
        GoalBar("Carbs", total.carbs ?: 0.0, goals.carbs, "g")
        GoalBar("Fat", total.fat ?: 0.0, goals.fat, "g")
    }
}

/** "‹  label  ›" to step through days or months. */
@Composable
internal fun Stepper(
    label: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLabelClick: (() -> Unit)? = null,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onPrevious, modifier = Modifier.semantics { contentDescription = "Previous" }) {
            Text("‹", style = MaterialTheme.typography.headlineMedium)
        }
        TextButton(
            onClick = { onLabelClick?.invoke() },
            enabled = onLabelClick != null,
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }
        TextButton(onClick = onNext, modifier = Modifier.semantics { contentDescription = "Next" }) {
            Text("›", style = MaterialTheme.typography.headlineMedium)
        }
    }
}

@Composable
internal fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        trailingIcon = trailingIcon,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}
