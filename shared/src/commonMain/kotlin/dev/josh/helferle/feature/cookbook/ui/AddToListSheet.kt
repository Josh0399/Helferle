package dev.josh.helferle.feature.cookbook.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.shopping.domain.AddedItem
import dev.josh.helferle.feature.shopping.domain.Addition
import dev.josh.helferle.feature.shopping.domain.ShoppingItem
import dev.josh.helferle.feature.shopping.domain.ShoppingList
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.domain.WantedItem
import dev.josh.helferle.feature.shopping.domain.formatQuantity
import dev.josh.helferle.feature.shopping.domain.planAdditions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/** Puts the ingredients of a recipe on a shopping list, through the same use case as the AI. */
class AddToListViewModel(
    private val shopping: ShoppingUseCases,
) : ViewModel() {
    val lists: Flow<List<ShoppingList>> = shopping.observeLists()

    fun items(listId: String): Flow<List<ShoppingItem>> = shopping.observeItems(listId)

    private var adding = false

    fun add(
        listId: String,
        wanted: List<WantedItem>,
        onAdded: (List<AddedItem>) -> Unit,
    ) {
        if (adding) return
        adding = true
        viewModelScope.launch {
            try {
                onAdded(shopping.addToList(listId, wanted))
            } finally {
                adding = false
            }
        }
    }

    fun undo(
        listId: String,
        added: List<AddedItem>,
    ) {
        viewModelScope.launch { shopping.addToList.undo(listId, added) }
    }
}

/** Choose a list, untick what is at home, see what will happen to each ingredient, confirm. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToListSheet(
    viewModel: AddToListViewModel,
    needs: List<WantedItem>,
    onAdd: (ShoppingList, List<WantedItem>) -> Unit,
    onDismiss: () -> Unit,
) {
    val lists by viewModel.lists.collectAsStateWithLifecycle(initialValue = null)
    var chosenId by remember { mutableStateOf<String?>(null) }
    var unticked by remember { mutableStateOf(emptySet<Int>()) }
    val list = lists?.firstOrNull { it.id == chosenId } ?: lists?.firstOrNull()
    // Null until the items are loaded, so the preview never claims "new" for something that is on the list.
    val itemsFlow = remember(list?.id) { list?.let { viewModel.items(it.id) } ?: emptyFlow() }
    val loaded by itemsFlow.collectAsStateWithLifecycle(initialValue = null)
    val items = loaded?.takeIf { rows -> rows.all { it.listId == list?.id } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            Text("Add to shopping list", style = MaterialTheme.typography.titleLarge)
            when {
                lists == null -> {
                    Unit
                }

                list == null -> {
                    Text(
                        text = "You have no shopping list yet. Create one in Shopping first.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }

                else -> {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        lists.orEmpty().forEach { option ->
                            FilterChip(
                                selected = option.id == list.id,
                                onClick = { chosenId = option.id },
                                label = { Text(option.name) },
                            )
                        }
                    }
                    if (items != null) {
                        val ticked = needs.indices.filter { it !in unticked }
                        val wanted = ticked.map { needs[it] }
                        val plan = ticked.zip(planAdditions(wanted, items)).toMap()
                        Column(
                            modifier =
                                Modifier
                                    .weight(1f, fill = false)
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 8.dp),
                        ) {
                            needs.forEachIndexed { index, need ->
                                NeedRow(
                                    name = need.name,
                                    addition = plan[index],
                                    onToggle = {
                                        unticked = if (index in unticked) unticked - index else unticked + index
                                    },
                                )
                            }
                        }
                        val changes = plan.values.count { it is Addition.New || it is Addition.Raise }
                        Button(
                            onClick = { onAdd(list, wanted) },
                            enabled = changes > 0,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (changes == 0) "Nothing to add" else "Add $changes to ${list.name}", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** [addition] is null for an ingredient that is unticked. */
@Composable
private fun NeedRow(
    name: String,
    addition: Addition?,
    onToggle: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(value = addition != null, role = Role.Checkbox, onValueChange = { onToggle() })
                .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = addition != null, onCheckedChange = null)
        Column(modifier = Modifier.padding(start = 16.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = addition?.let(::describe) ?: "Not added",
                style = MaterialTheme.typography.bodySmall,
                color =
                    if (addition is Addition.CheckAmount) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
            )
        }
    }
}

private fun describe(addition: Addition): String =
    when (addition) {
        is Addition.New -> {
            "New · ${formatQuantity(addition.quantity, addition.unit)}"
        }

        is Addition.Raise -> {
            val before = formatQuantity(addition.from, addition.unit)
            "$before → ${formatQuantity(addition.from + addition.by, addition.unit)}"
        }

        is Addition.AlreadyThere -> {
            "Already on the list"
        }

        is Addition.CheckAmount -> {
            "On the list as ${formatQuantity(addition.onList, addition.unit)}, check the amount"
        }
    }
