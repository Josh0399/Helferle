package dev.josh.helferle.feature.shopping.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.domain.ShopChain
import dev.josh.helferle.feature.shopping.domain.ShopDraft
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_delete
import helferle.shared.generated.resources.ic_edit
import org.jetbrains.compose.resources.painterResource

private const val POSTAL_CODE_LENGTH = 5

// Marks "a new shop is being made" in the saved editor state; real ids are UUIDs.
private const val NEW_SHOP = "new"

/**
 * Bottom sheet to choose the shop of a list, and to make, edit or delete shops. It shows the shop list
 * first; "New shop" and the pencil on a row switch the same sheet to the shop editor.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopPickerSheet(
    shops: List<Shop>,
    selectedId: String?,
    onSelect: (shopId: String?) -> Unit,
    onCreate: (ShopDraft) -> Unit,
    onUpdate: (id: String, draft: ShopDraft) -> Unit,
    onDelete: (Shop) -> Unit,
    onDismiss: () -> Unit,
) {
    // Saved across rotation: null shows the list, NEW_SHOP or a shop id shows the editor.
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    val editing = shops.firstOrNull { it.id == editingId }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState =
            rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
    ) {
        if (editingId == null || (editingId != NEW_SHOP && editing == null)) {
            ShopChoices(
                shops = shops,
                selectedId = selectedId,
                onSelect = onSelect,
                onNew = { editingId = NEW_SHOP },
                onEdit = { editingId = it.id },
            )
        } else {
            ShopEditor(
                // Keyed, so switching from one shop to another never keeps old field values.
                key = editingId.orEmpty(),
                initial = editing?.toDraft() ?: ShopDraft(name = ""),
                isNew = editing == null,
                onSave = { draft ->
                    if (editing == null) onCreate(draft) else onUpdate(editing.id, draft)
                    editingId = null
                },
                onDelete = {
                    editing?.let(onDelete)
                    editingId = null
                },
                onCancel = { editingId = null },
            )
        }
    }
}

@Composable
private fun ShopChoices(
    shops: List<Shop>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onNew: () -> Unit,
    onEdit: (Shop) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Text(
            text = "Shop",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        ChoiceRow(text = "No shop", selected = selectedId == null, onClick = { onSelect(null) })
        shops.forEach { shop ->
            ChoiceRow(
                text = shop.label,
                selected = shop.id == selectedId,
                onClick = { onSelect(shop.id) },
                trailing = {
                    IconButton(onClick = { onEdit(shop) }) {
                        Icon(painter = painterResource(Res.drawable.ic_edit), contentDescription = "Edit ${shop.name}")
                    }
                },
            )
        }
        TextButton(onClick = onNew, modifier = Modifier.padding(horizontal = 16.dp)) { Text("New shop") }
    }
}

@Composable
private fun ChoiceRow(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    trailing: @Composable (() -> Unit)? = null,
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        trailingContent = trailing,
    ) {
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ShopEditor(
    key: String,
    initial: ShopDraft,
    isNew: Boolean,
    onSave: (ShopDraft) -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    var name by rememberSaveable(key) { mutableStateOf(initial.name) }
    var chainCode by rememberSaveable(key) { mutableStateOf(initial.chain.code) }
    var postalCode by rememberSaveable(key) { mutableStateOf(initial.postalCode) }
    val postalValid = postalCode.isEmpty() || postalCode.length == POSTAL_CODE_LENGTH

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(text = if (isNew) "New shop" else "Edit shop", style = MaterialTheme.typography.titleLarge)

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Name") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShopChain.entries.forEach { option ->
                FilterChip(
                    selected = option.code == chainCode,
                    onClick = { chainCode = option.code },
                    label = { Text(option.label) },
                )
            }
        }

        OutlinedTextField(
            value = postalCode,
            // Digits only, at most five, so an invalid code can hardly be typed.
            onValueChange = { postalCode = it.filter(Char::isDigit).take(POSTAL_CODE_LENGTH) },
            label = { Text("Postal code (optional)") },
            singleLine = true,
            isError = !postalValid,
            supportingText = if (postalValid) null else ({ Text("A postal code has 5 digits") }),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isNew) {
                TextButton(onClick = onCancel) { Text("Cancel") }
            } else {
                TextButton(onClick = onDelete) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_delete),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text("Delete shop", color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = {
                    onSave(
                        ShopDraft(name = name, chain = ShopChain.fromCode(chainCode), postalCode = postalCode),
                    )
                },
                enabled = name.isNotBlank() && postalValid,
            ) {
                Text("Save")
            }
        }
    }
}
