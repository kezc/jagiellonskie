package com.wojtek.jagiellonskie.feature.shopping

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wojtek.jagiellonskie.domain.model.NewShoppingItem
import com.wojtek.jagiellonskie.domain.model.ShoppingCategory
import com.wojtek.jagiellonskie.domain.model.ShoppingItem
import com.wojtek.jagiellonskie.domain.model.SyncStatus
import com.wojtek.jagiellonskie.domain.repository.ShoppingRepository
import com.wojtek.jagiellonskie.domain.usecase.QuantityFormatter
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ShoppingListUiState(
    val items: List<ShoppingItem> = emptyList(),
    val syncStatus: SyncStatus = SyncStatus.Idle,
    val quickName: String = "",
    val quickAmount: String = "",
    val quickUnit: String = "",
    val quickCategory: ShoppingCategory? = null,
    val showQuickDetails: Boolean = false,
    val selectedCategoryFilter: ShoppingCategory? = null,
    val groupByCategory: Boolean = false,
    val editingItem: ShoppingItem? = null,
    val snackbarMessage: String? = null,
) {
    val filteredItems: List<ShoppingItem>
        get() = selectedCategoryFilter?.let { filter ->
            items.filter { it.category == filter }
        } ?: items

    val uncheckedItems: List<ShoppingItem>
        get() = filteredItems.filterNot { it.isChecked }

    val checkedItems: List<ShoppingItem>
        get() = filteredItems.filter { it.isChecked }

    val totalCheckedCount: Int
        get() = items.count { it.isChecked }
}

@Inject
class ShoppingListViewModel(
    private val repository: ShoppingRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ShoppingListUiState())
    val uiState: StateFlow<ShoppingListUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeItems().collect { items ->
                _uiState.update { it.copy(items = items) }
            }
        }
        viewModelScope.launch {
            repository.syncStatus.collect { status ->
                _uiState.update { it.copy(syncStatus = status) }
            }
        }
    }

    fun onQuickNameChanged(value: String) {
        _uiState.update { it.copy(quickName = value) }
    }

    fun onQuickAmountChanged(value: String) {
        _uiState.update { it.copy(quickAmount = value) }
    }

    fun onQuickUnitChanged(value: String) {
        _uiState.update { it.copy(quickUnit = value) }
    }

    fun onQuickCategorySelected(category: ShoppingCategory?) {
        _uiState.update { it.copy(quickCategory = category) }
    }

    fun toggleQuickDetails() {
        _uiState.update { it.copy(showQuickDetails = !it.showQuickDetails) }
    }

    fun onCategoryFilterSelected(category: ShoppingCategory?) {
        _uiState.update { it.copy(selectedCategoryFilter = category) }
    }

    fun toggleGroupByCategory() {
        _uiState.update { it.copy(groupByCategory = !it.groupByCategory) }
    }

    fun addQuickItem() {
        val state = _uiState.value
        val name = state.quickName.trim()
        if (name.isEmpty()) return

        val amount = QuantityFormatter.parseAmount(state.quickAmount)
        val unit = state.quickUnit.trim().takeIf { it.isNotEmpty() }
        val category = state.quickCategory ?: state.selectedCategoryFilter

        _uiState.update {
            it.copy(
                quickName = "",
                quickAmount = "",
                quickUnit = "",
            )
        }

        viewModelScope.launch {
            repository.addItem(
                NewShoppingItem(
                    name = name,
                    amount = amount,
                    unit = unit,
                    category = category,
                ),
            ).onFailure {
                _uiState.update {
                    it.copy(snackbarMessage = "Nie udało się dodać produktu (brak połączenia).")
                }
            }
        }
    }

    fun toggleChecked(item: ShoppingItem) {
        viewModelScope.launch {
            repository.toggleChecked(item.id, !item.isChecked).onFailure {
                _uiState.update {
                    it.copy(snackbarMessage = "Nie udało się zaktualizować produktu.")
                }
            }
        }
    }

    fun startEditing(item: ShoppingItem) {
        _uiState.update { it.copy(editingItem = item) }
    }

    fun dismissEditing() {
        _uiState.update { it.copy(editingItem = null) }
    }

    fun saveEditedItem(
        id: String,
        name: String,
        amountText: String,
        unitText: String,
        category: ShoppingCategory?,
    ) {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return
        val original = _uiState.value.items.firstOrNull { it.id == id } ?: return

        val updated = original.copy(
            name = trimmedName,
            amount = QuantityFormatter.parseAmount(amountText),
            unit = unitText.trim().takeIf { it.isNotEmpty() },
            category = category,
        )
        _uiState.update { it.copy(editingItem = null) }

        viewModelScope.launch {
            repository.updateItem(updated).onFailure {
                _uiState.update {
                    it.copy(snackbarMessage = "Nie udało się zapisać zmian.")
                }
            }
        }
    }

    fun deleteItem(itemId: String) {
        viewModelScope.launch {
            repository.deleteItem(itemId).onFailure {
                _uiState.update {
                    it.copy(snackbarMessage = "Nie udało się usunąć produktu.")
                }
            }
        }
    }

    fun clearChecked() {
        viewModelScope.launch {
            repository.clearChecked().onFailure {
                _uiState.update {
                    it.copy(snackbarMessage = "Nie udało się wyczyścić kupionych produktów.")
                }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            repository.refresh().onFailure {
                _uiState.update {
                    it.copy(snackbarMessage = "Nie udało się odświeżyć listy zakupów.")
                }
            }
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }
}
