package dev.josh.helferle.feature.food.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.feature.food.domain.FoodValues
import dev.josh.helferle.feature.food.domain.average
import dev.josh.helferle.feature.food.domain.lastOfMonth
import dev.josh.helferle.feature.food.domain.monthCells
import dev.josh.helferle.feature.food.domain.totalsByDay
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

private val WEEKDAYS = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")

/** A calendar month with the calories of every tracked day. Tapping a day opens it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodMonthScreen(
    viewModel: FoodViewModel,
    onBack: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
) {
    val month by viewModel.month.collectAsStateWithLifecycle()
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    val entriesFlow = remember(viewModel, month) { viewModel.entries(month, lastOfMonth(month)) }
    val entries by entriesFlow.collectAsStateWithLifecycle(emptyList())
    val totals = remember(entries) { entries.totalsByDay() }
    val today = viewModel.today()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Month") }, navigationIcon = { BackButton(onBack) }) },
    ) { innerPadding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
        ) {
            val name =
                month.month.name
                    .lowercase()
                    .replaceFirstChar(Char::uppercase)
            Stepper(
                label = "$name ${month.year}",
                onPrevious = { viewModel.changeMonth(-1) },
                onNext = { viewModel.changeMonth(1) },
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                WEEKDAYS.forEach {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            monthCells(month).chunked(WEEKDAYS.size).forEach { week ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        val cell = Modifier.weight(1f).aspectRatio(0.8f).padding(2.dp)
                        if (day == null) {
                            Box(cell)
                        } else {
                            DayCell(day, totals[day], goals.kcal, day == today, { onOpenDay(day) }, cell)
                        }
                    }
                }
            }
            totals.average()?.let {
                Text(
                    text = "Average ${it.kcal.roundToInt()} kcal on ${totals.size} tracked days",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            if (goals.kcal != null) {
                Text(
                    text = "Green-ish: within your goal. Red: over it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DayCell(
    day: LocalDate,
    total: FoodValues?,
    goal: Int?,
    isToday: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val background =
        when {
            total == null -> colors.surfaceContainerLow
            goal == null -> colors.secondaryContainer
            total.kcal > goal -> colors.errorContainer
            else -> colors.tertiaryContainer
        }
    Surface(
        onClick = onClick,
        color = background,
        shape = MaterialTheme.shapes.small,
        border = if (isToday) androidx.compose.foundation.BorderStroke(2.dp, colors.primary) else null,
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("${day.day}", style = MaterialTheme.typography.labelLarge)
            if (total != null) {
                Text("${total.kcal.roundToInt()}", style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}
