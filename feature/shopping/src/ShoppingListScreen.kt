package com.wojtek.jagiellonskie.feature.shopping

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wojtek.jagiellonskie.domain.model.ShoppingCategory
import com.wojtek.jagiellonskie.domain.model.ShoppingItem
import com.wojtek.jagiellonskie.domain.usecase.QuantityFormatter
import com.wojtek.jagiellonskie.ui.components.CategorySelectorRow
import com.wojtek.jagiellonskie.ui.components.EmptyStatePanel
import com.wojtek.jagiellonskie.ui.components.SyncStatusBadge
import com.wojtek.jagiellonskie.ui.icons.AppIcons

@Composable
fun ShoppingListScreen(
    viewModel: ShoppingListViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val message = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeSnackbar()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    SyncStatusBadge(
                        status = state.syncStatus,
                        onRetry = viewModel::refresh,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = state.groupByCategory,
                            onClick = viewModel::toggleGroupByCategory,
                            label = { Text("Grupuj") },
                        )
                        IconButton(onClick = viewModel::refresh) {
                            Icon(
                                imageVector = AppIcons.Refresh,
                                contentDescription = "Odśwież listę",
                            )
                        }
                    }
                }
            }

            item(key = "quick-add") {
                QuickAddCard(
                    name = state.quickName,
                    amount = state.quickAmount,
                    unit = state.quickUnit,
                    category = state.quickCategory,
                    showDetails = state.showQuickDetails,
                    onNameChanged = viewModel::onQuickNameChanged,
                    onAmountChanged = viewModel::onQuickAmountChanged,
                    onUnitChanged = viewModel::onQuickUnitChanged,
                    onCategorySelected = viewModel::onQuickCategorySelected,
                    onToggleDetails = viewModel::toggleQuickDetails,
                    onAdd = viewModel::addQuickItem,
                )
            }

            item(key = "category-filter") {
                CategorySelectorRow(
                    selected = state.selectedCategoryFilter,
                    onSelect = viewModel::onCategoryFilterSelected,
                    includeAllOption = true,
                    allOptionLabel = "Wszystkie",
                )
            }

            if (state.uncheckedItems.isEmpty() && state.checkedItems.isEmpty()) {
                item(key = "empty") {
                    EmptyStatePanel(
                        title = "Lista zakupów jest pusta",
                        subtitle = "Dodaj pierwszy produkt powyżej albo wrzuć składniki bezpośrednio z przepisu.",
                    )
                }
            } else {
                if (state.groupByCategory && state.selectedCategoryFilter == null) {
                    val grouped = state.uncheckedItems.groupBy { it.category }
                    val orderedCategories: List<ShoppingCategory?> =
                        ShoppingCategory.entries.filter { grouped.containsKey(it) } +
                            if (grouped.containsKey(null)) listOf(null) else emptyList()

                    orderedCategories.forEach { category ->
                        val sectionItems = grouped[category].orEmpty()
                        item(key = "cat-header-${category?.key ?: "none"}") {
                            Text(
                                text = category?.labelPl ?: "Bez kategorii",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp, start = 4.dp),
                            )
                        }
                        items(sectionItems, key = { it.id }) { item ->
                            ShoppingItemRow(
                                item = item,
                                showCategoryBadge = false,
                                onToggleChecked = { viewModel.toggleChecked(item) },
                                onEdit = { viewModel.startEditing(item) },
                                onDelete = { viewModel.deleteItem(item.id) },
                            )
                        }
                    }
                } else {
                    items(state.uncheckedItems, key = { it.id }) { item ->
                        ShoppingItemRow(
                            item = item,
                            showCategoryBadge = true,
                            onToggleChecked = { viewModel.toggleChecked(item) },
                            onEdit = { viewModel.startEditing(item) },
                            onDelete = { viewModel.deleteItem(item.id) },
                        )
                    }
                }

                if (state.checkedItems.isNotEmpty()) {
                    item(key = "checked-header") {
                        Column(modifier = Modifier.padding(top = 12.dp)) {
                            HorizontalDivider()
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Kupione (${state.checkedItems.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(onClick = viewModel::clearChecked) {
                                    Text("Wyczyść kupione")
                                }
                            }
                        }
                    }
                    items(state.checkedItems, key = { it.id }) { item ->
                        ShoppingItemRow(
                            item = item,
                            showCategoryBadge = true,
                            onToggleChecked = { viewModel.toggleChecked(item) },
                            onEdit = { viewModel.startEditing(item) },
                            onDelete = { viewModel.deleteItem(item.id) },
                        )
                    }
                }
            }

            item(key = "bottom-spacer") {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    state.editingItem?.let { editing ->
        EditShoppingItemDialog(
            item = editing,
            onDismiss = viewModel::dismissEditing,
            onSave = { name, amount, unit, category ->
                viewModel.saveEditedItem(editing.id, name, amount, unit, category)
            },
        )
    }
}

@Composable
private fun QuickAddCard(
    name: String,
    amount: String,
    unit: String,
    category: ShoppingCategory?,
    showDetails: Boolean,
    onNameChanged: (String) -> Unit,
    onAmountChanged: (String) -> Unit,
    onUnitChanged: (String) -> Unit,
    onCategorySelected: (ShoppingCategory?) -> Unit,
    onToggleDetails: () -> Unit,
    onAdd: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = onNameChanged,
                    placeholder = { Text("Dodaj produkt… (np. Mleko)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onAdd() }),
                    modifier = Modifier.weight(1f),
                )
                FilledIconButton(
                    onClick = onAdd,
                    enabled = name.isNotBlank(),
                ) {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = "Dodaj produkt",
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = onToggleDetails) {
                    Text(
                        if (showDetails) "Ukryj ilość i kategorię"
                        else "Dodaj ilość, jednostkę lub kategorię",
                    )
                }
                if (!showDetails && category != null) {
                    Text(
                        text = category.labelPl,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            AnimatedVisibility(visible = showDetails) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = amount,
                            onValueChange = onAmountChanged,
                            label = { Text("Ilość") },
                            placeholder = { Text("np. 2") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = unit,
                            onValueChange = onUnitChanged,
                            label = { Text("Jednostka") },
                            placeholder = { Text("szt., g, ml…") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    CategorySelectorRow(
                        selected = category,
                        onSelect = onCategorySelected,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShoppingItemRow(
    item: ShoppingItem,
    showCategoryBadge: Boolean,
    onToggleChecked: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val quantityText = QuantityFormatter.format(item.amount, item.unit)
    val containerColor = if (item.isChecked) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleChecked),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = item.isChecked,
                onCheckedChange = { onToggleChecked() },
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                        color = if (item.isChecked) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (quantityText.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = quantityText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                val subtitleParts = buildList {
                    if (showCategoryBadge && item.category != null) {
                        add(item.category!!.labelPl)
                    }
                    if (!item.sourceRecipeTitle.isNullOrBlank()) {
                        add("z: ${item.sourceRecipeTitle}")
                    }
                }
                if (subtitleParts.isNotEmpty()) {
                    Text(
                        text = subtitleParts.joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            IconButton(onClick = onEdit) {
                Icon(
                    imageVector = AppIcons.Edit,
                    contentDescription = "Edytuj produkt",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = AppIcons.Delete,
                    contentDescription = "Usuń produkt",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EditShoppingItemDialog(
    item: ShoppingItem,
    onDismiss: () -> Unit,
    onSave: (String, String, String, ShoppingCategory?) -> Unit,
) {
    var name by remember(item.id) { mutableStateOf(item.name) }
    var amount by remember(item.id) {
        mutableStateOf(item.amount?.let(QuantityFormatter::formatNumber).orEmpty())
    }
    var unit by remember(item.id) { mutableStateOf(item.unit.orEmpty()) }
    var category by remember(item.id) { mutableStateOf(item.category) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edytuj produkt") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nazwa") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Ilość") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("Jednostka") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                CategorySelectorRow(
                    selected = category,
                    onSelect = { category = it },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, amount, unit, category) },
                enabled = name.isNotBlank(),
            ) {
                Text("Zapisz")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Anuluj")
            }
        },
    )
}
