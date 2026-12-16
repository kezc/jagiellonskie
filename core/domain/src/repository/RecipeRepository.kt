package com.wojtek.jagiellonskie.domain.repository

import com.wojtek.jagiellonskie.domain.model.Recipe
import com.wojtek.jagiellonskie.domain.model.RecipeDraft
import com.wojtek.jagiellonskie.domain.model.SyncStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface RecipeRepository {
    val syncStatus: StateFlow<SyncStatus>

    fun observeRecipes(): Flow<List<Recipe>>

    suspend fun refresh(): Result<Unit>

    suspend fun startRealtimeSync()

    suspend fun stopRealtimeSync()

    suspend fun saveRecipe(draft: RecipeDraft): Result<Recipe>

    suspend fun deleteRecipe(recipeId: String): Result<Unit>
}
