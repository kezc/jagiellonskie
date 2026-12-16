package com.wojtek.jagiellonskie.domain.usecase

import com.wojtek.jagiellonskie.domain.model.NewShoppingItem
import com.wojtek.jagiellonskie.domain.model.Recipe
import com.wojtek.jagiellonskie.domain.model.RecipeIngredient
import com.wojtek.jagiellonskie.domain.repository.ShoppingRepository
import dev.zacsweers.metro.Inject

@Inject
class AddRecipeIngredientsToShoppingListUseCase(
    private val shoppingRepository: ShoppingRepository,
) {
    suspend operator fun invoke(
        recipe: Recipe,
        selectedIngredients: List<RecipeIngredient>,
    ): Result<Int> {
        val items = selectedIngredients
            .filter { it.name.isNotBlank() }
            .map { ingredient ->
                NewShoppingItem(
                    name = ingredient.name.trim(),
                    amount = ingredient.amount,
                    unit = ingredient.unit?.trim()?.takeIf { it.isNotEmpty() },
                    category = ingredient.category,
                    sourceRecipeId = recipe.id,
                    sourceRecipeTitle = recipe.title,
                )
            }
        if (items.isEmpty()) return Result.success(0)
        return shoppingRepository.addItems(items).map { items.size }
    }
}
