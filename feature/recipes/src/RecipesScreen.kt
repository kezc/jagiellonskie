package com.wojtek.jagiellonskie.feature.recipes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wojtek.jagiellonskie.domain.model.Recipe
import com.wojtek.jagiellonskie.domain.model.RecipeLinkKind
import com.wojtek.jagiellonskie.domain.usecase.QuantityFormatter
import com.wojtek.jagiellonskie.domain.usecase.RecipeUrlParser
import com.wojtek.jagiellonskie.ui.components.CategorySelectorRow
import com.wojtek.jagiellonskie.ui.components.EmptyStatePanel
import com.wojtek.jagiellonskie.ui.components.SyncStatusBadge
import com.wojtek.jagiellonskie.ui.icons.AppIcons

@Composable
fun RecipesScreen(
    viewModel: RecipesViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (state.mode is RecipesScreenMode.List) {
                ExtendedFloatingActionButton(
                    onClick = viewModel::openCreateEditor,
                    icon = { Icon(AppIcons.Add, contentDescription = null) },
                    text = { Text("Nowy przepis") },
                )
            }
        },
    ) { innerPadding ->
        when (val mode = state.mode) {
            is RecipesScreenMode.List -> {
                RecipeListContent(
                    state = state,
                    onSearchChanged = viewModel::onSearchQueryChanged,
                    onRefresh = viewModel::refresh,
                    onRecipeClick = { viewModel.openDetail(it.id) },
                    onQuickAddToShopping = viewModel::openAddToShoppingDialog,
                    modifier = Modifier.padding(innerPadding),
                )
            }

            is RecipesScreenMode.Detail -> {
                val recipe = state.findRecipe(mode.recipeId)
                if (recipe == null) {
                    LaunchedEffect(mode.recipeId) { viewModel.backToList() }
                } else {
                    RecipeDetailContent(
                        recipe = recipe,
                        onBack = viewModel::backToList,
                        onEdit = { viewModel.openEditEditor(recipe) },
                        onDelete = { viewModel.requestDeleteRecipe(recipe) },
                        onAddToShopping = { viewModel.openAddToShoppingDialog(recipe) },
                        modifier = Modifier.padding(innerPadding),
                    )
                }
            }

            is RecipesScreenMode.Editor -> {
                RecipeEditorContent(
                    editor = mode.state,
                    onBack = {
                        val existingId = mode.state.recipeId
                        if (existingId != null) viewModel.openDetail(existingId) else viewModel.backToList()
                    },
                    onUpdate = viewModel::updateEditor,
                    onAddIngredient = viewModel::addIngredientRow,
                    onRemoveIngredient = viewModel::removeIngredientRow,
                    onSave = viewModel::saveEditor,
                    modifier = Modifier.padding(innerPadding),
                )
            }
        }
    }

    state.addToShoppingDialog?.let { dialog ->
        AddIngredientsToShoppingDialog(
            state = dialog,
            onToggle = viewModel::toggleIngredientSelection,
            onToggleAll = viewModel::selectAllDialogIngredients,
            onConfirm = viewModel::confirmAddToShoppingList,
            onDismiss = viewModel::dismissAddToShoppingDialog,
        )
    }

    state.pendingDeleteRecipe?.let { pending ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteRecipe,
            title = { Text("Usunąć przepis?") },
            text = { Text("Przepis „${pending.title}” wraz ze składnikami zostanie trwale usunięty.") },
            confirmButton = {
                Button(onClick = viewModel::confirmDeleteRecipe) {
                    Text("Usuń")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDeleteRecipe) {
                    Text("Anuluj")
                }
            },
        )
    }
}

@Composable
private fun RecipeListContent(
    state: RecipesUiState,
    onSearchChanged: (String) -> Unit,
    onRefresh: () -> Unit,
    onRecipeClick: (Recipe) -> Unit,
    onQuickAddToShopping: (Recipe) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SyncStatusBadge(status = state.syncStatus, onRetry = onRefresh)
                IconButton(onClick = onRefresh) {
                    Icon(AppIcons.Refresh, contentDescription = "Odśwież przepisy")
                }
            }
        }

        item(key = "search") {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChanged,
                placeholder = { Text("Szukaj po nazwie lub składniku…") },
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChanged("") }) {
                            Icon(AppIcons.Close, contentDescription = "Wyczyść wyszukiwanie")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (state.filteredRecipes.isEmpty()) {
            item(key = "empty") {
                EmptyStatePanel(
                    title = if (state.searchQuery.isBlank()) "Brak zapisanych przepisów" else "Brak pasujących przepisów",
                    subtitle = if (state.searchQuery.isBlank()) {
                        "Dodaj pierwszy przepis wraz z linkiem (YouTube lub strona) i składnikami."
                    } else {
                        "Spróbuj innej frazy wyszukiwania."
                    },
                )
            }
        } else {
            items(state.filteredRecipes, key = { it.id }) { recipe ->
                RecipeListCard(
                    recipe = recipe,
                    onClick = { onRecipeClick(recipe) },
                    onAddToShopping = { onQuickAddToShopping(recipe) },
                )
            }
        }
    }
}

@Composable
private fun RecipeListCard(
    recipe: Recipe,
    onClick: () -> Unit,
    onAddToShopping: () -> Unit,
) {
    val linkInfo = remember(recipe.sourceUrl) { RecipeUrlParser.parse(recipe.sourceUrl) }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = recipe.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = formatIngredientCount(recipe.ingredients.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (linkInfo != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (linkInfo.kind == RecipeLinkKind.YOUTUBE) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = if (linkInfo.kind == RecipeLinkKind.YOUTUBE) {
                                        AppIcons.PlayVideo
                                    } else {
                                        AppIcons.OpenLink
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = if (linkInfo.kind == RecipeLinkKind.YOUTUBE) "YouTube" else linkInfo.displayHost,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            if (recipe.ingredients.isNotEmpty()) {
                IconButton(onClick = onAddToShopping) {
                    Icon(
                        imageVector = AppIcons.ShoppingCart,
                        contentDescription = "Dodaj składniki do listy zakupów",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun RecipeDetailContent(
    recipe: Recipe,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onAddToShopping: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val linkInfo = remember(recipe.sourceUrl) { RecipeUrlParser.parse(recipe.sourceUrl) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onBack) {
                Icon(AppIcons.Back, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Przepisy")
            }
            Row {
                IconButton(onClick = onEdit) {
                    Icon(AppIcons.Edit, contentDescription = "Edytuj przepis")
                }
                IconButton(onClick = onDelete) {
                    Icon(AppIcons.Delete, contentDescription = "Usuń przepis")
                }
            }
        }

        Text(
            text = recipe.title,
            style = MaterialTheme.typography.headlineSmall,
        )

        if (linkInfo != null) {
            FilledTonalButton(
                onClick = {
                    try {
                        uriHandler.openUri(linkInfo.normalizedUrl)
                    } catch (_: Throwable) {
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = if (linkInfo.kind == RecipeLinkKind.YOUTUBE) {
                        AppIcons.PlayVideo
                    } else {
                        AppIcons.OpenLink
                    },
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (linkInfo.kind == RecipeLinkKind.YOUTUBE) {
                        "Otwórz film na YouTube"
                    } else {
                        "Otwórz przepis (${linkInfo.displayHost})"
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (!recipe.notes.isNullOrBlank()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Notatki",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = recipe.notes!!,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        Button(
            onClick = onAddToShopping,
            enabled = recipe.ingredients.isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Icon(AppIcons.ShoppingCart, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Dodaj składniki do listy zakupów")
        }

        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Składniki (${recipe.ingredients.size})",
                    style = MaterialTheme.typography.titleMedium,
                )

                if (recipe.ingredients.isEmpty()) {
                    Text(
                        text = "Brak dodanych składników. Kliknij ikonę edycji, aby je dodać.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    recipe.ingredients.forEachIndexed { idx, ingredient ->
                        if (idx > 0) HorizontalDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ingredient.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                ingredient.category?.let { cat ->
                                    Text(
                                        text = cat.labelPl,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            val qty = QuantityFormatter.format(ingredient.amount, ingredient.unit)
                            if (qty.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        text = qty,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun RecipeEditorContent(
    editor: RecipeEditorState,
    onBack: () -> Unit,
    onUpdate: ((RecipeEditorState) -> RecipeEditorState) -> Unit,
    onAddIngredient: () -> Unit,
    onRemoveIngredient: (Int) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onBack, enabled = !editor.isSaving) {
                Icon(AppIcons.Back, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Anuluj")
            }
            Text(
                text = if (editor.recipeId == null) "Nowy przepis" else "Edytuj przepis",
                style = MaterialTheme.typography.titleMedium,
            )
            Button(
                onClick = onSave,
                enabled = !editor.isSaving,
            ) {
                if (editor.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text("Zapisz")
                }
            }
        }

        editor.validationError?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        OutlinedTextField(
            value = editor.title,
            onValueChange = { value -> onUpdate { it.copy(title = value) } },
            label = { Text("Nazwa przepisu *") },
            placeholder = { Text("np. Spaghetti Carbonara") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = editor.sourceUrl,
            onValueChange = { value -> onUpdate { it.copy(sourceUrl = value) } },
            label = { Text("Link (YouTube lub strona z przepisem)") },
            placeholder = { Text("https://youtube.com/watch?v=…") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = editor.notes,
            onValueChange = { value -> onUpdate { it.copy(notes = value) } },
            label = { Text("Notatki / wskazówki") },
            minLines = 2,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Składniki",
                style = MaterialTheme.typography.titleMedium,
            )
            OutlinedButton(onClick = onAddIngredient) {
                Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Dodaj składnik")
            }
        }

        editor.ingredients.forEach { row ->
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = row.name,
                            onValueChange = { value ->
                                onUpdate { s ->
                                    s.copy(
                                        ingredients = s.ingredients.map {
                                            if (it.localKey == row.localKey) it.copy(name = value) else it
                                        },
                                    )
                                }
                            },
                            label = { Text("Składnik") },
                            placeholder = { Text("np. Makaron") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { onRemoveIngredient(row.localKey) }) {
                            Icon(
                                imageVector = AppIcons.Delete,
                                contentDescription = "Usuń składnik",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = row.amount,
                            onValueChange = { value ->
                                onUpdate { s ->
                                    s.copy(
                                        ingredients = s.ingredients.map {
                                            if (it.localKey == row.localKey) it.copy(amount = value) else it
                                        },
                                    )
                                }
                            },
                            label = { Text("Ilość") },
                            placeholder = { Text("200") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = row.unit,
                            onValueChange = { value ->
                                onUpdate { s ->
                                    s.copy(
                                        ingredients = s.ingredients.map {
                                            if (it.localKey == row.localKey) it.copy(unit = value) else it
                                        },
                                    )
                                }
                            },
                            label = { Text("Jednostka") },
                            placeholder = { Text("g, szt., ml") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    CategorySelectorRow(
                        selected = row.category,
                        onSelect = { cat ->
                            onUpdate { s ->
                                s.copy(
                                    ingredients = s.ingredients.map {
                                        if (it.localKey == row.localKey) it.copy(category = cat) else it
                                    },
                                )
                            }
                        },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun AddIngredientsToShoppingDialog(
    state: AddToShoppingDialogState,
    onToggle: (String) -> Unit,
    onToggleAll: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val allSelected = state.selectedIngredientIds.size == state.recipe.ingredients.size

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dodaj do listy zakupów") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = state.recipe.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = { onToggleAll(!allSelected) }) {
                        Text(if (allSelected) "Odznacz wszystkie" else "Zaznacz wszystkie")
                    }
                }

                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    state.recipe.ingredients.forEach { ingredient ->
                        val checked = ingredient.id in state.selectedIngredientIds
                        val qty = QuantityFormatter.format(ingredient.amount, ingredient.unit)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggle(ingredient.id) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggle(ingredient.id) },
                            )
                            Text(
                                text = ingredient.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            if (qty.isNotEmpty()) {
                                Text(
                                    text = qty,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !state.isSubmitting && state.selectedIngredientIds.isNotEmpty(),
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text("Dodaj (${state.selectedIngredientIds.size})")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !state.isSubmitting) {
                Text("Anuluj")
            }
        },
    )
}

private fun formatIngredientCount(count: Int): String = when {
    count == 0 -> "Brak składników"
    count == 1 -> "1 składnik"
    count % 10 in 2..4 && count % 100 !in 12..14 -> "$count składniki"
    else -> "$count składników"
}
