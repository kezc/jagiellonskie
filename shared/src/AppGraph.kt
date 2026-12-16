package com.wojtek.jagiellonskie

import com.wojtek.jagiellonskie.domain.repository.AuthRepository
import com.wojtek.jagiellonskie.domain.repository.RecipeRepository
import com.wojtek.jagiellonskie.domain.repository.ShoppingRepository
import com.wojtek.jagiellonskie.feature.auth.LoginViewModel
import com.wojtek.jagiellonskie.feature.recipes.RecipesViewModel
import com.wojtek.jagiellonskie.feature.shopping.ShoppingListViewModel
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.createGraph

@DependencyGraph(AppScope::class)
interface AppGraph {
    val authRepository: AuthRepository
    val shoppingRepository: ShoppingRepository
    val recipeRepository: RecipeRepository

    fun createLoginViewModel(): LoginViewModel
    fun createShoppingListViewModel(): ShoppingListViewModel
    fun createRecipesViewModel(): RecipesViewModel
}

object AppGraphHolder {
    val instance: AppGraph by lazy { createGraph<AppGraph>() }
}
