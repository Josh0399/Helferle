package dev.josh.helferle.core.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_arrow_back
import org.jetbrains.compose.resources.painterResource

/** Top bar "up" arrow for tool screens. */
@Composable
fun BackButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painter = painterResource(Res.drawable.ic_arrow_back), contentDescription = "Back")
    }
}
