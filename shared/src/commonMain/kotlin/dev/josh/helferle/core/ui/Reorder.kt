package dev.josh.helferle.core.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_drag_handle
import org.jetbrains.compose.resources.painterResource
import sh.calvin.reorderable.ReorderableCollectionItemScope

/** Width of [DragHandle]; rows without one can leave the same space to stay aligned. */
val DRAG_HANDLE_WIDTH = 32.dp

/** The rows as they are shown while one is being dragged. */
class DragOrder<T>(
    initial: List<T>,
    private val idOf: (T) -> String,
) {
    var rows by mutableStateOf(initial)
        private set

    /** Puts the row [from] where [to] is. Ignored unless both are rows of this list. */
    fun move(
        from: Any?,
        to: Any?,
    ) {
        val start = rows.indexOfFirst { idOf(it) == from }
        val end = rows.indexOfFirst { idOf(it) == to }
        if (start < 0 || end < 0) return
        rows = rows.toMutableList().apply { add(end, removeAt(start)) }
    }

    /** The id of the row above [id], null when it is at the top. */
    fun idAbove(id: String): String? = rows.getOrNull(rows.indexOfFirst { idOf(it) == id } - 1)?.let(idOf)
}

/** Follows the stored [rows] again as soon as they change. */
@Composable
fun <T> rememberDragOrder(
    rows: List<T>,
    idOf: (T) -> String,
): DragOrder<T> = remember(rows) { DragOrder(rows, idOf) }

/** The grip at the start of a row. Only this starts a drag, so scrolling and swiping work as before. */
@Composable
fun ReorderableCollectionItemScope.DragHandle(
    name: String,
    onDragStopped: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier =
            Modifier
                .size(width = DRAG_HANDLE_WIDTH, height = 48.dp)
                .draggableHandle(
                    onDragStarted = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                    onDragStopped = onDragStopped,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_drag_handle),
            contentDescription = "Reorder $name",
            tint = MaterialTheme.colorScheme.outline,
        )
    }
}

/** Casts a shadow while the row is being dragged, so it looks picked up. */
@Composable
fun Lifted(
    isDragging: Boolean,
    content: @Composable () -> Unit,
) {
    val elevation by animateDpAsState(if (isDragging) 8.dp else 0.dp)
    Surface(shadowElevation = elevation, content = content)
}

/**
 * Keeps the view in place when [key] changes, for example when a row is checked off and moves down.
 * A LazyColumn would otherwise follow its first visible row to the new position.
 */
@Composable
fun KeepScrollPosition(
    listState: LazyListState,
    key: Any,
) {
    remember(key) {
        // Read without observing, or every scroll step would recompose the caller.
        Snapshot.withoutReadObservation {
            listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }
        key
    }
}
