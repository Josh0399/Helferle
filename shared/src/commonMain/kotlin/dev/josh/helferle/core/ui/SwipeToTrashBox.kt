package dev.josh.helferle.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_delete
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

/** Wraps a list row: swipe it to the left to call [onDelete] (a soft delete with undo in the caller). */
@Composable
fun SwipeToTrashBox(
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // Plain remember, not rememberSwipeToDismissBoxState(): that one is saveable, and LazyColumn
    // would bring back the "dismissed" state when a restored row returns with the same key,
    // which deletes it again right away.
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val swipeState = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
    val scope = rememberCoroutineScope()
    val currentOnDelete by rememberUpdatedState(onDelete)
    // SwipeToDismissBox re-runs onDismiss whenever the lambda instance changes, so it must be stable.
    // The reset covers a fast undo, while the removed row may still be on screen.
    val onDismiss: (SwipeToDismissBoxValue) -> Unit =
        remember {
            {
                currentOnDelete()
                scope.launch { swipeState.reset() }
            }
        }
    SwipeToDismissBox(
        state = swipeState,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        onDismiss = onDismiss,
        backgroundContent = {
            // Only draw the red background while swiping, so it never peeks out at the row edges.
            if (swipeState.dismissDirection != SwipeToDismissBoxValue.Settled) DeleteBackground()
        },
    ) {
        content()
    }
}

@Composable
private fun DeleteBackground() {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.errorContainer)
                .padding(horizontal = 24.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_delete),
            contentDescription = "Move to trash",
            tint = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}
