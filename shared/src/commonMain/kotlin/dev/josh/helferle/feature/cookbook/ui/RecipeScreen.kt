package dev.josh.helferle.feature.cookbook.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.core.ui.CenteredBox
import dev.josh.helferle.core.ui.EmptyState
import dev.josh.helferle.feature.cookbook.domain.Ingredient
import dev.josh.helferle.feature.cookbook.domain.Recipe
import dev.josh.helferle.feature.cookbook.domain.SERVINGS_RANGE
import dev.josh.helferle.feature.cookbook.domain.scaledAmount
import dev.josh.helferle.feature.cookbook.domain.shoppingNeeds
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_add
import helferle.shared.generated.resources.ic_edit
import helferle.shared.generated.resources.ic_remove
import helferle.shared.generated.resources.ic_shopping_cart
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

/** One recipe, made for reading while cooking. The portion stepper rescales the ingredients on screen only. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeScreen(
    viewModel: CookbookViewModel,
    addToListViewModel: AddToListViewModel,
    recipeId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recipe = state.recipes.firstOrNull { it.id == recipeId }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // The portions the sheet is open for, or null while it is closed.
    var shoppingFor by rememberSaveable { mutableStateOf<Int?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { BackButton(onBack) },
                actions = {
                    if (recipe != null) {
                        IconButton(onClick = onEdit) {
                            Icon(painterResource(Res.drawable.ic_edit), contentDescription = "Edit recipe")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                state.loading -> CenteredBox { CircularProgressIndicator() }
                recipe == null -> EmptyState(title = "Recipe not found", text = "It may have been deleted.")
                else -> RecipeContent(recipe, onAddToList = { shoppingFor = it })
            }
        }
    }

    val servings = shoppingFor
    if (recipe != null && servings != null) {
        AddToListSheet(
            viewModel = addToListViewModel,
            needs = remember(recipe, servings) { recipe.shoppingNeeds(servings) },
            onAdd = { list, wanted ->
                shoppingFor = null
                addToListViewModel.add(list.id, wanted) { added ->
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val result =
                            snackbarHostState.showSnackbar(
                                message = "Added to ${list.name}",
                                actionLabel = "Undo",
                                duration = SnackbarDuration.Long,
                            )
                        if (result == SnackbarResult.ActionPerformed) addToListViewModel.undo(list.id, added)
                    }
                }
            },
            onDismiss = { shoppingFor = null },
        )
    }
}

@Composable
private fun RecipeContent(
    recipe: Recipe,
    onAddToList: (servings: Int) -> Unit,
) {
    // Keyed by the stored portions: after an edit of them, the stepper starts from the new value.
    var servings by rememberSaveable(recipe.id, recipe.servings) { mutableStateOf(recipe.servings) }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 48.dp),
    ) {
        Text(recipe.name, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)

        val facts = facts(recipe)
        if (facts.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Facts(facts)
            if (recipe.nutrition.run { listOfNotNull(kcal, protein, carbs, fat) }.isNotEmpty()) {
                Text(
                    text = "Nutrition per portion",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        Spacer(Modifier.height(32.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Ingredients", Modifier.weight(1f))
            ServingsStepper(servings, onChange = { servings = it })
        }
        Spacer(Modifier.height(8.dp))
        if (recipe.ingredients.isEmpty()) {
            Hint("No ingredients yet.")
        } else {
            recipe.ingredients.forEachIndexed { index, ingredient ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                IngredientLine(ingredient, scaledAmount(ingredient, from = recipe.servings, to = servings))
            }
            Spacer(Modifier.height(12.dp))
            FilledTonalButton(onClick = { onAddToList(servings) }, modifier = Modifier.fillMaxWidth()) {
                Icon(painterResource(Res.drawable.ic_shopping_cart), contentDescription = null)
                Text("Add to shopping list", modifier = Modifier.padding(start = 8.dp))
            }
        }

        Spacer(Modifier.height(32.dp))
        SectionTitle("Steps")
        Spacer(Modifier.height(16.dp))
        if (recipe.steps.isEmpty()) {
            Hint("No steps yet.")
        } else {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    recipe.steps.forEachIndexed { index, step -> Step(index + 1, step) }
                }
            }
        }
    }
}

/** A value with its caption, for example "420" over "kcal". */
private fun facts(recipe: Recipe): List<Pair<String, String>> =
    listOfNotNull(
        recipe.minutes?.let { "$it" to "min" },
        recipe.nutrition.kcal?.let { "$it" to "kcal" },
        recipe.nutrition.protein?.let { "$it g" to "protein" },
        recipe.nutrition.carbs?.let { "$it g" to "carbs" },
        recipe.nutrition.fat?.let { "$it g" to "fat" },
    )

@Composable
private fun Facts(facts: List<Pair<String, String>>) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.padding(horizontal = 4.dp, vertical = 14.dp)) {
            facts.forEach { (value, caption) ->
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ServingsStepper(
    servings: Int,
    onChange: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = { onChange(servings - 1) }, enabled = servings > SERVINGS_RANGE.first) {
            Icon(painterResource(Res.drawable.ic_remove), contentDescription = "One portion less")
        }
        Column(modifier = Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$servings", style = MaterialTheme.typography.titleLarge)
            Text(
                text = if (servings == 1) "portion" else "portions",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FilledTonalIconButton(onClick = { onChange(servings + 1) }, enabled = servings < SERVINGS_RANGE.last) {
            Icon(painterResource(Res.drawable.ic_add), contentDescription = "One portion more")
        }
    }
}

@Composable
private fun IngredientLine(
    ingredient: Ingredient,
    amount: String,
) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(
            text = amount,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.End,
            modifier = Modifier.width(88.dp),
        )
        Spacer(Modifier.width(16.dp))
        Text(ingredient.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Step(
    number: Int,
    text: String,
) {
    Row {
        Box(
            modifier = Modifier.size(32.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "$number",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(top = 4.dp))
    }
}

@Composable
private fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = modifier)
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
