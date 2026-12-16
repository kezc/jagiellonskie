package com.wojtek.jagiellonskie

import com.wojtek.jagiellonskie.domain.model.AuthState
import com.wojtek.jagiellonskie.domain.model.NewShoppingItem
import com.wojtek.jagiellonskie.domain.model.Recipe
import com.wojtek.jagiellonskie.domain.model.RecipeDraft
import com.wojtek.jagiellonskie.domain.model.ShoppingItem
import com.wojtek.jagiellonskie.domain.model.SyncStatus
import com.wojtek.jagiellonskie.domain.repository.AuthRepository
import com.wojtek.jagiellonskie.domain.repository.RecipeRepository
import com.wojtek.jagiellonskie.domain.repository.ShoppingRepository
import com.wojtek.jagiellonskie.feature.auth.LoginViewModel
import com.wojtek.jagiellonskie.feature.recipes.RecipesViewModel
import com.wojtek.jagiellonskie.feature.shopping.ShoppingListViewModel
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.createGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertNotSame

@DependencyGraph
interface TestDiGraph {
    fun createLoginViewModel(): LoginViewModel
    fun createShoppingListViewModel(): ShoppingListViewModel
    fun createRecipesViewModel(): RecipesViewModel

    @Provides
    fun provideAuthRepository(): AuthRepository = object : AuthRepository {
        override val authState: Flow<AuthState> = MutableStateFlow(AuthState.Unauthenticated)
        override suspend fun sendMagicLink(email: String): Result<Unit> = Result.success(Unit)
        override suspend fun verifyEmailOtp(email: String, code: String): Result<Unit> = Result.success(Unit)
        override suspend fun signOut(): Result<Unit> = Result.success(Unit)
    }

    @Provides
    fun provideShoppingRepository(): ShoppingRepository = object : ShoppingRepository {
        override val syncStatus: StateFlow<SyncStatus> = MutableStateFlow(SyncStatus.Idle)
        override fun observeItems(): Flow<List<ShoppingItem>> = MutableStateFlow(emptyList())
        override suspend fun refresh(): Result<Unit> = Result.success(Unit)
        override suspend fun startRealtimeSync() = Unit
        override suspend fun stopRealtimeSync() = Unit
        override suspend fun addItem(item: NewShoppingItem): Result<Unit> = Result.success(Unit)
        override suspend fun addItems(items: List<NewShoppingItem>): Result<Unit> = Result.success(Unit)
        override suspend fun toggleChecked(itemId: String, isChecked: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun updateItem(item: ShoppingItem): Result<Unit> = Result.success(Unit)
        override suspend fun deleteItem(itemId: String): Result<Unit> = Result.success(Unit)
        override suspend fun clearChecked(): Result<Unit> = Result.success(Unit)
    }

    @Provides
    fun provideRecipeRepository(): RecipeRepository = object : RecipeRepository {
        override val syncStatus: StateFlow<SyncStatus> = MutableStateFlow(SyncStatus.Idle)
        override fun observeRecipes(): Flow<List<Recipe>> = MutableStateFlow(emptyList())
        override suspend fun refresh(): Result<Unit> = Result.success(Unit)
        override suspend fun startRealtimeSync() = Unit
        override suspend fun stopRealtimeSync() = Unit
        override suspend fun saveRecipe(draft: RecipeDraft): Result<Recipe> =
            Result.failure(UnsupportedOperationException())
        override suspend fun deleteRecipe(recipeId: String): Result<Unit> = Result.success(Unit)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AppGraphTest {
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `Metro graph constructs fresh ViewModels with injected use cases and repositories`() {
        val graph = createGraph<TestDiGraph>()
        assertNotSame(graph.createLoginViewModel(), graph.createLoginViewModel())
        assertNotSame(graph.createShoppingListViewModel(), graph.createShoppingListViewModel())
        assertNotSame(graph.createRecipesViewModel(), graph.createRecipesViewModel())
    }
}
