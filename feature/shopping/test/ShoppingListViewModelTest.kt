package com.wojtek.jagiellonskie.feature.shopping

import com.wojtek.jagiellonskie.domain.model.NewShoppingItem
import com.wojtek.jagiellonskie.domain.model.ShoppingCategory
import com.wojtek.jagiellonskie.domain.model.ShoppingItem
import com.wojtek.jagiellonskie.domain.model.SyncStatus
import com.wojtek.jagiellonskie.domain.repository.ShoppingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ShoppingListViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `filters by category and adds quick item using parsed amount`() = runTest(testDispatcher) {
        val itemsFlow = MutableStateFlow(
            listOf(
                ShoppingItem("1", "Mleko", 1.0, "l", ShoppingCategory.DAIRY, isChecked = false),
                ShoppingItem("2", "Chleb", 1.0, "szt.", ShoppingCategory.BAKERY, isChecked = true),
            ),
        )
        val added = mutableListOf<NewShoppingItem>()

        val repo = FakeShoppingRepository(itemsFlow, onAdd = { added += it })
        val vm = ShoppingListViewModel(repo)
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.uncheckedItems.size)
        assertEquals(1, vm.uiState.value.checkedItems.size)

        vm.onCategoryFilterSelected(ShoppingCategory.DAIRY)
        assertEquals(1, vm.uiState.value.filteredItems.size)
        assertEquals("Mleko", vm.uiState.value.filteredItems.single().name)

        vm.onQuickNameChanged("Jogurt")
        vm.onQuickAmountChanged("2,5")
        vm.onQuickUnitChanged("opak.")
        vm.addQuickItem()
        advanceUntilIdle()

        assertEquals(1, added.size)
        assertEquals("Jogurt", added.single().name)
        assertEquals(2.5, added.single().amount)
        assertEquals("opak.", added.single().unit)
        assertEquals(ShoppingCategory.DAIRY, added.single().category)
        assertEquals("", vm.uiState.value.quickName)
    }

    @Test
    fun `supports editing items clearing checked and reporting repository errors`() = runTest(testDispatcher) {
        val mleko = ShoppingItem("1", "Mleko", 1.0, "l", ShoppingCategory.DAIRY, isChecked = false)
        val itemsFlow = MutableStateFlow(listOf(mleko))
        var updatedItem: ShoppingItem? = null
        var cleared = false

        val repo = FakeShoppingRepository(
            itemsFlow = itemsFlow,
            onUpdate = { updatedItem = it },
            onClearChecked = { cleared = true },
        )

        val vm = ShoppingListViewModel(repo)
        advanceUntilIdle()

        vm.toggleGroupByCategory()
        assertTrue(vm.uiState.value.groupByCategory)

        vm.startEditing(mleko)
        assertEquals(mleko, vm.uiState.value.editingItem)
        vm.saveEditedItem(mleko.id, "Mleko owsiane", "2", "l", ShoppingCategory.PANTRY)
        advanceUntilIdle()

        assertNull(vm.uiState.value.editingItem)
        assertEquals("Mleko owsiane", updatedItem?.name)
        assertEquals(2.0, updatedItem?.amount)
        assertEquals(ShoppingCategory.PANTRY, updatedItem?.category)

        vm.clearChecked()
        advanceUntilIdle()
        assertTrue(cleared)

        repo.failAll = true
        vm.toggleChecked(mleko)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.snackbarMessage)
        vm.consumeSnackbar()
        assertNull(vm.uiState.value.snackbarMessage)
    }

    private class FakeShoppingRepository(
        private val itemsFlow: MutableStateFlow<List<ShoppingItem>>,
        private val onAdd: (NewShoppingItem) -> Unit = {},
        private val onUpdate: (ShoppingItem) -> Unit = {},
        private val onClearChecked: () -> Unit = {},
    ) : ShoppingRepository {
        var failAll: Boolean = false
        override val syncStatus: StateFlow<SyncStatus> = MutableStateFlow(SyncStatus.Live)
        override fun observeItems(): Flow<List<ShoppingItem>> = itemsFlow
        override suspend fun refresh(): Result<Unit> = if (failAll) Result.failure(Exception("err")) else Result.success(Unit)
        override suspend fun startRealtimeSync() = Unit
        override suspend fun stopRealtimeSync() = Unit
        override suspend fun addItem(item: NewShoppingItem): Result<Unit> {
            if (failAll) return Result.failure(Exception("err"))
            onAdd(item)
            return Result.success(Unit)
        }
        override suspend fun addItems(items: List<NewShoppingItem>): Result<Unit> = Result.success(Unit)
        override suspend fun toggleChecked(itemId: String, isChecked: Boolean): Result<Unit> =
            if (failAll) Result.failure(Exception("err")) else Result.success(Unit)
        override suspend fun updateItem(item: ShoppingItem): Result<Unit> {
            if (failAll) return Result.failure(Exception("err"))
            onUpdate(item)
            return Result.success(Unit)
        }
        override suspend fun deleteItem(itemId: String): Result<Unit> =
            if (failAll) Result.failure(Exception("err")) else Result.success(Unit)
        override suspend fun clearChecked(): Result<Unit> {
            if (failAll) return Result.failure(Exception("err"))
            onClearChecked()
            return Result.success(Unit)
        }
    }
}
