package dev.josh.helferle.core.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_add
import org.jetbrains.compose.resources.painterResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** One tool in the [FanMenu]. */
class FanMenuItem(
    val label: String,
    val icon: Painter,
    val onClick: () -> Unit,
)

/**
 * A plus button in the bottom right corner. Tapping it fans out one small button per tool
 * on an arc above and to the left of it. Tapping outside closes the fan.
 *
 * Place it on top of the screen content (last child of a full-size Box).
 */
@Composable
fun FanMenu(
    items: List<FanMenuItem>,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    // While the fan is open, system back only closes the fan. This handler is newer than the navigator's,
    // so it gets the back event first.
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = expanded,
        onBackCompleted = { expanded = false },
    )
    val progress by animateFloatAsState(targetValue = if (expanded) 1f else 0f, label = "fan")

    Box(modifier = modifier.fillMaxSize()) {
        if (progress > 0f) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = progress }
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = SCRIM_ALPHA))
                        .clickable(interactionSource = null, indication = null) { expanded = false },
            )
        }
        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (progress > 0f) {
                items.forEachIndexed { index, item ->
                    val radians = fanAngleDegrees(index, items.size) * PI / 180.0
                    FanMenuButton(
                        item = item,
                        onClick = {
                            expanded = false
                            item.onClick()
                        },
                        modifier =
                            Modifier
                                .offset {
                                    val radius = RADIUS.toPx() * progress
                                    IntOffset(
                                        x = (cos(radians) * radius).roundToInt(),
                                        y = (-sin(radians) * radius).roundToInt(),
                                    )
                                }.graphicsLayer {
                                    alpha = progress
                                    scaleX = progress
                                    scaleY = progress
                                },
                    )
                }
            }
            FloatingActionButton(onClick = { expanded = !expanded }) {
                Icon(
                    painter = painterResource(Res.drawable.ic_add),
                    contentDescription = if (expanded) "Close menu" else "Open menu",
                    modifier = Modifier.rotate(OPEN_ROTATION * progress),
                )
            }
        }
    }
}

/**
 * Spreads [count] buttons evenly from 90° (straight up) to 165° (far to the left). The arc stops short of
 * 180°, so no button lands on the input row next to the menu button. A single button sits in the middle.
 */
internal fun fanAngleDegrees(
    index: Int,
    count: Int,
): Double = if (count <= 1) FAN_START + FAN_SWEEP / 2 else FAN_START + FAN_SWEEP * index / (count - 1)

@Composable
private fun FanMenuButton(
    item: FanMenuItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The box is centered on the small button; the label sits above it without moving that center.
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        SmallFloatingActionButton(onClick = onClick) {
            Icon(painter = item.icon, contentDescription = item.label)
        }
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.offset(y = (-38).dp),
        ) {
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

private val RADIUS = 240.dp // with five tools, neighbours are about 78 dp apart
private const val FAN_START = 90.0
private const val FAN_SWEEP = 75.0
private const val SCRIM_ALPHA = 0.32f
private const val OPEN_ROTATION = 45f
