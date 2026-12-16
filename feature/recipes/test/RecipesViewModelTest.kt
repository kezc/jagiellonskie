package com.wojtek.jagiellonskie.feature.recipes

import com.wojtek.jagiellonskie.domain.model.NewShoppingItem
import com.wojtek.jagiellonskie.domain.model.Recipe
import com.wojtek.jagiellonskie.domain.model.RecipeDraft
import com.wojtek.jagiellonskie.domain.model.RecipeIngredient
import com.wojtek.jagiellonskie.domain.model.ShoppingCategory
import com.wojtek.jagiellonskie.domain.model.ShoppingItem
import com.wojtek.jagiellonskie.domain.model.SyncStatus
import com.wojtek.jagiellonskie.domain.repository.RecipeRepository
import com.wojtek.jagiellonskie.domain.repository.ShoppingRepository
import com.wojtek.jagiellonskie.domain.usecase.AddRecipeIngredientsToShoppingListUseCase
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
class RecipesViewModelTest {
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
    fun `adds selected recipe ingredients to shopping list and validates recipe URL`() = runTest(testDispatcher) {
        val sample = Recipe(
            id = "r-1",
            title = "Naleśniki",
            sourceUrl = "https://youtube.com/watch?v=123",
            ingredients = listOf(
                RecipeIngredient("i-1", "r-1", "Mąka", 250.0, "g", ShoppingCategory.PANTRY, 0),
                RecipeIngredient("i-2", "r-1", "Mleko", 500.0, "ml", ShoppingCategory.DAIRY, 1),
            ),
        )
        val recipesFlow = MutableStateFlow(listOf(sample))
        val addedShopping = mutableListOf<NewShoppingItem>()

        val recipeRepo = FakeRecipeRepository(recipesFlow)
        val shoppingRepo = FakeShoppingRepository(onAddBatch = { addedShopping += it })

        val vm = RecipesViewModel(recipeRepo, AddRecipeIngredientsToShoppingListUseCase(shoppingRepo))
        advanceUntilIdle()

        // Search by ingredient
        vm.onSearchQueryChanged("mleko")
        assertEquals(1, vm.uiState.value.filteredRecipes.size)

        // Open add-to-shopping dialog, toggle select-all off/on, uncheck first ingredient, confirm
        vm.openAddToShoppingDialog(sample)
        assertEquals(setOf("i-1", "i-2"), vm.uiState.value.addToShoppingDialog?.selectedIngredientIds)
        vm.selectAllDialogIngredients(false)
        assertTrue(vm.uiState.value.addToShoppingDialog?.selectedIngredientIds.orEmpty().isEmpty())
        vm.selectAllDialogIngredients(true)
        vm.toggleIngredientSelection("i-1")
        vm.confirmAddToShoppingList()
        advanceUntilIdle()

        assertNull(vm.uiState.value.addToShoppingDialog)
        assertEquals(1, addedShopping.size)
        assertEquals("Mleko", addedShopping.single().name)
        assertEquals("Naleśniki", addedShopping.single().sourceRecipeTitle)
        assertEquals("Dodano 1 składnik do listy zakupów.", vm.uiState.value.snackbarMessage)

        // Editor URL validation
        vm.openCreateEditor()
        vm.updateEditor { it.copy(title = "Zupa", sourceUrl = "javascript:alert(1)") }
        vm.saveEditor()
        val editorMode = vm.uiState.value.mode as RecipesScreenMode.Editor
        assertNotNull(editorMode.state.validationError)
    }

    @Test
    fun `creates edits and deletes recipes with dynamic ingredient rows`() = runTest(testDispatcher) {
        val recipesFlow = MutableStateFlow<List<Recipe>>(emptyList())
        val recipeRepo = FakeRecipeRepository(recipesFlow)
        val shoppingRepo = FakeShoppingRepository()

        val vm = RecipesViewModel(recipeRepo, AddRecipeIngredientsToShoppingListUseCase(shoppingRepo))
        advanceUntilIdle()

        vm.openCreateEditor()
        vm.addIngredientRow()
        val editorBeforeRemove = (vm.uiState.value.mode as RecipesScreenMode.Editor).state
        assertEquals(2, editorBeforeRemove.ingredients.size)

        vm.removeIngredientRow(editorBeforeRemove.ingredients.last().localKey)
        val editorAfterRemove = (vm.uiState.value.mode as RecipesScreenMode.Editor).state
        assertEquals(1, editorAfterRemove.ingredients.size)

        // Removing last remaining row resets to one empty row
        vm.removeIngredientRow(editorAfterRemove.ingredients.single().localKey)
        val editorReset = (vm.uiState.value.mode as RecipesScreenMode.Editor).state
        assertEquals(1, editorReset.ingredients.size)

        val rowKey = editorReset.ingredients.single().localKey
        vm.updateEditor {
            it.copy(
                title = "Jajecznica",
                sourceUrl = "youtu.be/jajka",
                notes = "Na maśle",
                ingredients = listOf(
                    EditableIngredientRow(rowKey, "Jajka", "3", "szt.", ShoppingCategory.DAIRY),
                ),
            )
        }
        vm.saveEditor()
        advanceUntilIdle()

        val detailMode = vm.uiState.value.mode as RecipesScreenMode.Detail
        assertEquals("saved-1", detailMode.recipeId)
        val savedRecipe = vm.uiState.value.findRecipe("saved-1")
        assertNotNull(savedRecipe)
        assertEquals("https://youtu.be/jajka", savedRecipe.sourceUrl)

        // Delete recipe flow
        vm.requestDeleteRecipe(savedRecipe)
        assertEquals(savedRecipe, vm.uiState.value.pendingDeleteRecipe)
        vm.confirmDeleteRecipe()
        advanceUntilIdle()

        assertNull(vm.uiState.value.pendingDeleteRecipe)
        assertEquals(RecipesScreenMode.List, vm.uiState.value.mode)
        assertTrue(vm.uiState.value.recipes.isEmpty())
    }

    private class FakeRecipeRepository(
        private val recipesFlow: MutableStateFlow<List<Recipe>>,
    ) : RecipeRepository {
        private var seq = 1
        override val syncStatus: StateFlow<SyncStatus> = MutableStateFlow(SyncStatus.Idle)
        override fun observeRecipes(): Flow<List<Recipe>> = recipesFlow
        override suspend fun refresh(): Result<Unit> = Result.success(Unit)
        override suspend fun startRealtimeSync() = Unit
        override suspend fun stopRealtimeSync() = Unit
        override suspend fun saveRecipe(draft: RecipeDraft): Result<Recipe> {
            val id = draft.id ?: "saved-${seq++}"
            val saved = Recipe(
                id = id,
                title = draft.title,
                sourceUrl = draft.sourceUrl,
                notes = draft.notes,
                ingredients = draft.ingredients.mapIndexed { idx, ing ->
                    RecipeIngredient("$id-i$idx", id, ing.name, ing.amount, ing.unit, ing.category, idx)
                },
            )
            recipesFlow.value = listOf(saved) + recipesFlow.value.filterNot { it.id == id }
            return Result.success(saved)
        }
        override suspend fun deleteRecipe(recipeId: String): Result<Unit> {
            recipesFlow.value = recipesFlow.value.filterNot { it.id == recipeId }
            return Result.success(Unit)
        }
    }

    private class FakeShoppingRepository(
        private val onAddBatch: (List<NewShoppingItem>) -> Unit = {},
    ) : ShoppingRepository {
        override val syncStatus: StateFlow<SyncStatus> = MutableStateFlow(SyncStatus.Idle)
        override fun observeItems(): Flow<List<ShoppingItem>> = MutableStateFlow(emptyList())
        override suspend fun refresh(): Result<Unit> = Result.success(Unit)
        override suspend fun startRealtimeSync() = Unit
        override suspend fun stopRealtimeSync() = Unit
        override suspend fun addItem(item: NewShoppingItem): Result<Unit> = Result.success(Unit)
        override suspend fun addItems(items: List<NewShoppingItem>): Result<Unit> {
            onAddBatch(items)
            return Result.success(Unit)
        }
        override suspend fun toggleChecked(itemId: String, isChecked: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun updateItem(item: ShoppingItem): Result<Unit> = Result.success(Unit)
        override suspend fun deleteItem(itemId: String): Result<Unit> = Result.success(Unit)
        override suspend fun clearChecked(): Result<Unit> = Result.success(Unit)
    }
}
