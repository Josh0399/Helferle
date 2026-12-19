package dev.josh.helferle.feature.cookbook.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.core.ui.CenteredBox
import dev.josh.helferle.core.ui.EmptyState
import dev.josh.helferle.core.ui.SwipeToTrashBox
import dev.josh.helferle.core.ui.TrashButton
import dev.josh.helferle.core.ui.TrashEntry
import dev.josh.helferle.core.ui.TrashSheet
import dev.josh.helferle.feature.cookbook.domain.Recipe
import dev.josh.helferle.feature.cookbook.domain.RecipeDraft
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_add
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

/** All recipes, searchable by name or ingredient. A swipe to the left moves a recipe to the trash, with undo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookbookScreen(
    viewModel: CookbookViewModel,
    onBack: () -> Unit,
    onOpenRecipe: (String) -> Unit,
    onNewRecipe: () -> Unit,
    importViewModel: RecipeImportViewModel,
    /** The editor is opened with this recipe, which is not saved yet. */
    onImported: (RecipeDraft) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var showTrash by rememberSaveable { mutableStateOf(false) }
    var importing by rememberSaveable { mutableStateOf(false) }
    // A link shared from a browser opens the import with the link filled in.
    val sharedLink by importViewModel.sharedLink.collectAsStateWithLifecycle()
    LaunchedEffect(sharedLink) { if (sharedLink != null) importing = true }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val deleteWithUndo: (Recipe) -> Unit = { recipe ->
        viewModel.delete(recipe.id)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result =
                snackbarHostState.showSnackbar(
                    message = "\"${recipe.name}\" moved to trash",
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Long,
                )
            if (result == SnackbarResult.ActionPerformed) viewModel.restore(recipe.id)
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Cookbook") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    TextButton(onClick = { importing = true }) { Text("Import") }
                    TrashButton(onClick = { showTrash = true })
                },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNewRecipe,
                icon = { Icon(painterResource(Res.drawable.ic_add), contentDescription = null) },
                text = { Text("New recipe") },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                state.loading -> {
                    CenteredBox { CircularProgressIndicator() }
                }

                state.recipes.isEmpty() -> {
                    EmptyState(title = "No recipes yet", text = "Add your first one with the button below.")
                }

                else -> {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search name or ingredient") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    val shown = remember(state.recipes, query) { state.recipes.matching(query) }
                    if (shown.isEmpty()) {
                        EmptyState(title = "Nothing found", text = "No recipe matches \"${query.trim()}\".")
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            // Room for the button, so it never covers the last recipe.
                            contentPadding = PaddingValues(bottom = 96.dp),
                        ) {
                            items(shown, key = { it.id }) { recipe ->
                                SwipeToTrashBox(
                                    onDelete = { deleteWithUndo(recipe) },
                                    modifier = Modifier.animateItem(),
                                ) {
                                    RecipeRow(recipe, onClick = { onOpenRecipe(recipe.id) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (importing) {
        RecipeImportSheet(
            viewModel = importViewModel,
            initialLink = sharedLink,
            onDraft = {
                importing = false
                onImported(it)
            },
            onDismiss = { importing = false },
        )
    }

    if (showTrash) {
        TrashSheet(
            entries = state.trash.map { TrashEntry(it.id, it.name) },
            noun = "recipes",
            title = "Deleted recipes",
            onRestore = viewModel::restore,
            onDeleteForever = viewModel::deleteForever,
            onEmptyTrash = viewModel::emptyTrash,
            onDismiss = { showTrash = false },
        )
    }
}

@Composable
private fun RecipeRow(
    recipe: Recipe,
    onClick: () -> Unit,
) {
    val facts =
        listOfNotNull(
            recipe.minutes?.let { "$it min" },
            recipe.nutrition.kcal?.let { "$it kcal" },
            recipe.nutrition.protein?.let { "$it g protein" },
        ).joinToString("  ·  ")
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        supportingContent = if (facts.isEmpty()) null else ({ Text(facts) }),
    ) {
        Text(recipe.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
