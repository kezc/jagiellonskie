package com.wojtek.jagiellonskie.feature.recipes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wojtek.jagiellonskie.domain.model.Recipe
import com.wojtek.jagiellonskie.domain.model.RecipeDraft
import com.wojtek.jagiellonskie.domain.model.RecipeIngredient
import com.wojtek.jagiellonskie.domain.model.RecipeIngredientDraft
import com.wojtek.jagiellonskie.domain.model.ShoppingCategory
import com.wojtek.jagiellonskie.domain.model.SyncStatus
import com.wojtek.jagiellonskie.domain.repository.RecipeRepository
import com.wojtek.jagiellonskie.domain.usecase.AddRecipeIngredientsToShoppingListUseCase
import com.wojtek.jagiellonskie.domain.usecase.QuantityFormatter
import com.wojtek.jagiellonskie.domain.usecase.RecipeUrlParser
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EditableIngredientRow(
    val localKey: Int,
    val name: String = "",
    val amount: String = "",
    val unit: String = "",
    val category: ShoppingCategory? = null,
)

data class RecipeEditorState(
    val recipeId: String? = null,
    val title: String = "",
    val sourceUrl: String = "",
    val notes: String = "",
    val ingredients: List<EditableIngredientRow> = listOf(EditableIngredientRow(localKey = 0)),
    val nextIngredientKey: Int = 1,
    val validationError: String? = null,
    val isSaving: Boolean = false,
)

sealed interface RecipesScreenMode {
    data object List : RecipesScreenMode
    data class Detail(val recipeId: String) : RecipesScreenMode
    data class Editor(val state: RecipeEditorState) : RecipesScreenMode
}

data class AddToShoppingDialogState(
    val recipe: Recipe,
    val selectedIngredientIds: Set<String>,
    val isSubmitting: Boolean = false,
)

data class RecipesUiState(
    val recipes: List<Recipe> = emptyList(),
    val searchQuery: String = "",
    val syncStatus: SyncStatus = SyncStatus.Idle,
    val mode: RecipesScreenMode = RecipesScreenMode.List,
    val addToShoppingDialog: AddToShoppingDialogState? = null,
    val pendingDeleteRecipe: Recipe? = null,
    val snackbarMessage: String? = null,
) {
    val filteredRecipes: List<Recipe>
        get() {
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) return recipes
            return recipes.filter { recipe ->
                recipe.title.lowercase().contains(q) ||
                    recipe.ingredients.any { it.name.lowercase().contains(q) }
            }
        }

    fun findRecipe(id: String): Recipe? = recipes.firstOrNull { it.id == id }
}

@Inject
class RecipesViewModel(
    private val recipeRepository: RecipeRepository,
    private val addIngredientsToShoppingList: AddRecipeIngredientsToShoppingListUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(RecipesUiState())
    val uiState: StateFlow<RecipesUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            recipeRepository.observeRecipes().collect { recipes ->
                _uiState.update { it.copy(recipes = recipes) }
            }
        }
        viewModelScope.launch {
            recipeRepository.syncStatus.collect { status ->
                _uiState.update { it.copy(syncStatus = status) }
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun openDetail(recipeId: String) {
        _uiState.update { it.copy(mode = RecipesScreenMode.Detail(recipeId)) }
    }

    fun backToList() {
        _uiState.update { it.copy(mode = RecipesScreenMode.List) }
    }

    fun openCreateEditor() {
        _uiState.update {
            it.copy(mode = RecipesScreenMode.Editor(RecipeEditorState()))
        }
    }

    fun openEditEditor(recipe: Recipe) {
        val rows = if (recipe.ingredients.isEmpty()) {
            listOf(EditableIngredientRow(localKey = 0))
        } else {
            recipe.ingredients.mapIndexed { idx, ing ->
                EditableIngredientRow(
                    localKey = idx,
                    name = ing.name,
                    amount = ing.amount?.let(QuantityFormatter::formatNumber).orEmpty(),
                    unit = ing.unit.orEmpty(),
                    category = ing.category,
                )
            }
        }
        _uiState.update {
            it.copy(
                mode = RecipesScreenMode.Editor(
                    RecipeEditorState(
                        recipeId = recipe.id,
                        title = recipe.title,
                        sourceUrl = recipe.sourceUrl.orEmpty(),
                        notes = recipe.notes.orEmpty(),
                        ingredients = rows,
                        nextIngredientKey = rows.size,
                    ),
                ),
            )
        }
    }

    fun updateEditor(transform: (RecipeEditorState) -> RecipeEditorState) {
        _uiState.update { state ->
            val editorMode = state.mode as? RecipesScreenMode.Editor ?: return@update state
            state.copy(mode = RecipesScreenMode.Editor(transform(editorMode.state).copy(validationError = null)))
        }
    }

    fun addIngredientRow() {
        updateEditor { editor ->
            editor.copy(
                ingredients = editor.ingredients + EditableIngredientRow(localKey = editor.nextIngredientKey),
                nextIngredientKey = editor.nextIngredientKey + 1,
            )
        }
    }

    fun removeIngredientRow(localKey: Int) {
        updateEditor { editor ->
            val remaining = editor.ingredients.filterNot { it.localKey == localKey }
            editor.copy(
                ingredients = remaining.ifEmpty {
                    listOf(EditableIngredientRow(localKey = editor.nextIngredientKey))
                },
                nextIngredientKey = if (remaining.isEmpty()) editor.nextIngredientKey + 1 else editor.nextIngredientKey,
            )
        }
    }

    fun saveEditor() {
        val editorMode = _uiState.value.mode as? RecipesScreenMode.Editor ?: return
        val editor = editorMode.state
        val title = editor.title.trim()

        if (title.isEmpty()) {
            _uiState.update {
                it.copy(mode = RecipesScreenMode.Editor(editor.copy(validationError = "Podaj nazwę przepisu.")))
            }
            return
        }
        if (!RecipeUrlParser.isValidOrBlank(editor.sourceUrl)) {
            _uiState.update {
                it.copy(
                    mode = RecipesScreenMode.Editor(
                        editor.copy(validationError = "Podaj poprawny link (np. https://youtube.com/...)."),
                    ),
                )
            }
            return
        }

        val normalizedUrl = RecipeUrlParser.parse(editor.sourceUrl)?.normalizedUrl
        val draft = RecipeDraft(
            id = editor.recipeId,
            title = title,
            sourceUrl = normalizedUrl,
            notes = editor.notes.trim().takeIf { it.isNotEmpty() },
            ingredients = editor.ingredients
                .filter { it.name.isNotBlank() }
                .map { row ->
                    RecipeIngredientDraft(
                        name = row.name.trim(),
                        amount = QuantityFormatter.parseAmount(row.amount),
                        unit = row.unit.trim().takeIf { it.isNotEmpty() },
                        category = row.category,
                    )
                },
        )

        _uiState.update {
            it.copy(mode = RecipesScreenMode.Editor(editor.copy(isSaving = true, validationError = null)))
        }

        viewModelScope.launch {
            recipeRepository.saveRecipe(draft).fold(
                onSuccess = { saved ->
                    _uiState.update {
                        it.copy(
                            mode = RecipesScreenMode.Detail(saved.id),
                            snackbarMessage = "Zapisano przepis „${saved.title}”.",
                        )
                    }
                },
                onFailure = {
                    _uiState.update { state ->
                        val currentEditor = (state.mode as? RecipesScreenMode.Editor)?.state ?: editor
                        state.copy(
                            mode = RecipesScreenMode.Editor(currentEditor.copy(isSaving = false)),
                            snackbarMessage = "Nie udało się zapisać przepisu (brak połączenia).",
                        )
                    }
                },
            )
        }
    }

    fun requestDeleteRecipe(recipe: Recipe) {
        _uiState.update { it.copy(pendingDeleteRecipe = recipe) }
    }

    fun dismissDeleteRecipe() {
        _uiState.update { it.copy(pendingDeleteRecipe = null) }
    }

    fun confirmDeleteRecipe() {
        val target = _uiState.value.pendingDeleteRecipe ?: return
        _uiState.update { it.copy(pendingDeleteRecipe = null) }
        viewModelScope.launch {
            recipeRepository.deleteRecipe(target.id).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            mode = RecipesScreenMode.List,
                            snackbarMessage = "Usunięto przepis „${target.title}”.",
                        )
                    }
                },
                onFailure = {
                    _uiState.update {
                        it.copy(snackbarMessage = "Nie udało się usunąć przepisu.")
                    }
                },
            )
        }
    }

    fun openAddToShoppingDialog(recipe: Recipe) {
        if (recipe.ingredients.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Ten przepis nie ma jeszcze składników.") }
            return
        }
        _uiState.update {
            it.copy(
                addToShoppingDialog = AddToShoppingDialogState(
                    recipe = recipe,
                    selectedIngredientIds = recipe.ingredients.map { ing -> ing.id }.toSet(),
                ),
            )
        }
    }

    fun dismissAddToShoppingDialog() {
        _uiState.update { it.copy(addToShoppingDialog = null) }
    }

    fun toggleIngredientSelection(ingredientId: String) {
        _uiState.update { state ->
            val dialog = state.addToShoppingDialog ?: return@update state
            val next = if (ingredientId in dialog.selectedIngredientIds) {
                dialog.selectedIngredientIds - ingredientId
            } else {
                dialog.selectedIngredientIds + ingredientId
            }
            state.copy(addToShoppingDialog = dialog.copy(selectedIngredientIds = next))
        }
    }

    fun selectAllDialogIngredients(selectAll: Boolean) {
        _uiState.update { state ->
            val dialog = state.addToShoppingDialog ?: return@update state
            val next = if (selectAll) {
                dialog.recipe.ingredients.map { it.id }.toSet()
            } else {
                emptySet()
            }
            state.copy(addToShoppingDialog = dialog.copy(selectedIngredientIds = next))
        }
    }

    fun confirmAddToShoppingList() {
        val dialog = _uiState.value.addToShoppingDialog ?: return
        val selected: List<RecipeIngredient> =
            dialog.recipe.ingredients.filter { it.id in dialog.selectedIngredientIds }
        if (selected.isEmpty()) return

        _uiState.update {
            it.copy(addToShoppingDialog = dialog.copy(isSubmitting = true))
        }

        viewModelScope.launch {
            addIngredientsToShoppingList(dialog.recipe, selected).fold(
                onSuccess = { count ->
                    _uiState.update {
                        it.copy(
                            addToShoppingDialog = null,
                            snackbarMessage = formatAddedMessage(count),
                        )
                    }
                },
                onFailure = {
                    _uiState.update { state ->
                        state.copy(
                            addToShoppingDialog = state.addToShoppingDialog?.copy(isSubmitting = false),
                            snackbarMessage = "Nie udało się dodać składników do listy zakupów.",
                        )
                    }
                },
            )
        }
    }

    fun refresh() {
        viewModelScope.launch {
            recipeRepository.refresh().onFailure {
                _uiState.update { it.copy(snackbarMessage = "Nie udało się odświeżyć przepisów.") }
            }
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun formatAddedMessage(count: Int): String = when {
        count == 1 -> "Dodano 1 składnik do listy zakupów."
        count % 10 in 2..4 && count % 100 !in 12..14 -> "Dodano $count składniki do listy zakupów."
        else -> "Dodano $count składników do listy zakupów."
    }
}
