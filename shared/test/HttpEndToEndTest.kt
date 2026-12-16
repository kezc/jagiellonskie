package com.wojtek.jagiellonskie

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.CreationExtras
import com.wojtek.jagiellonskie.data.cache.PersistentKeyValueStore
import com.wojtek.jagiellonskie.data.remote.SupabaseRecipeDataSource
import com.wojtek.jagiellonskie.data.remote.SupabaseShoppingDataSource
import com.wojtek.jagiellonskie.data.repository.AuthRepositoryImpl
import com.wojtek.jagiellonskie.data.repository.RecipeRepositoryImpl
import com.wojtek.jagiellonskie.data.repository.ShoppingRepositoryImpl
import com.wojtek.jagiellonskie.data.store.RecipeStoreHolder
import com.wojtek.jagiellonskie.data.store.ShoppingStoreHolder
import com.wojtek.jagiellonskie.domain.model.AuthState
import com.wojtek.jagiellonskie.domain.model.ShoppingCategory
import com.wojtek.jagiellonskie.domain.usecase.AddRecipeIngredientsToShoppingListUseCase
import com.wojtek.jagiellonskie.feature.auth.LoginStep
import com.wojtek.jagiellonskie.feature.auth.LoginViewModel
import com.wojtek.jagiellonskie.feature.recipes.EditableIngredientRow
import com.wojtek.jagiellonskie.feature.recipes.RecipesScreenMode
import com.wojtek.jagiellonskie.feature.recipes.RecipesViewModel
import com.wojtek.jagiellonskie.feature.shopping.ShoppingListViewModel
import io.github.jan.supabase.SupabaseClient
import io.ktor.http.HttpMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.reflect.KClass
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class E2EInMemoryKvStore : PersistentKeyValueStore {
    val map = mutableMapOf<String, String>()
    override suspend fun getString(key: String): String? = map[key]
    override suspend fun putString(key: String, value: String) { map[key] = value }
    override suspend fun remove(key: String) { map.remove(key) }
    override suspend fun clearAll() { map.clear() }
}

private class E2EStack(
    val client: SupabaseClient,
    val kvStore: E2EInMemoryKvStore,
) {
    private val viewModelStore = ViewModelStore()

    val shoppingStoreHolder = ShoppingStoreHolder(SupabaseShoppingDataSource(client), kvStore)
    val recipeStoreHolder = RecipeStoreHolder(SupabaseRecipeDataSource(client), kvStore)

    val shoppingRepository = ShoppingRepositoryImpl(shoppingStoreHolder, realtimeSync = null)
    val recipeRepository = RecipeRepositoryImpl(recipeStoreHolder, realtimeSync = null)
    val authRepository = AuthRepositoryImpl(
        client = client,
        onSignedOut = {
            shoppingStoreHolder.clearLocalCache()
            recipeStoreHolder.clearLocalCache()
            kvStore.clearAll()
        },
    )

    private val vmProvider = ViewModelProvider.create(
        store = viewModelStore,
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T = when (modelClass) {
                LoginViewModel::class -> LoginViewModel(authRepository) as T
                ShoppingListViewModel::class -> ShoppingListViewModel(shoppingRepository) as T
                RecipesViewModel::class -> RecipesViewModel(
                    recipeRepository = recipeRepository,
                    addIngredientsToShoppingList = AddRecipeIngredientsToShoppingListUseCase(shoppingRepository),
                ) as T
                else -> error("Unknown ViewModel class: $modelClass")
            }
        },
    )

    val loginViewModel: LoginViewModel by lazy { vmProvider[LoginViewModel::class] }
    val shoppingViewModel: ShoppingListViewModel by lazy { vmProvider[ShoppingListViewModel::class] }
    val recipesViewModel: RecipesViewModel by lazy { vmProvider[RecipesViewModel::class] }

    suspend fun close() {
        viewModelStore.clear()
        client.close()
        // Let Store5's StoreRealActor finish closing on Dispatchers.Default before Dispatchers.resetMain().
        withContext(Dispatchers.Default) {
            delay(50)
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HttpEndToEndTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `full HTTP E2E flow - auth, shopping CRUD, recipe creation, add ingredients to shopping, offline restart, and logout`() =
        runTest {
            val server = FakeSupabaseHttpServer()
            val kvStore = E2EInMemoryKvStore()
            val stack = E2EStack(server.createClient(), kvStore)

            try {
                // 1. Unknown email rejected by Supabase /auth/v1/otp (create_user = false) -> Polish error
                stack.loginViewModel.onEmailChanged("obcy@dom.pl")
                stack.loginViewModel.sendMagicLink()
                val rejectedEmail = stack.loginViewModel.uiState.first { !it.isLoading && it.errorMessage != null }
                assertEquals("Ten adres e-mail nie ma dostępu do aplikacji.", rejectedEmail.errorMessage)

                // 2. Known email -> POST /auth/v1/otp -> advances to VERIFY_CODE
                stack.loginViewModel.onEmailChanged("wojtek@dom.pl")
                stack.loginViewModel.sendMagicLink()
                val verifyStep = stack.loginViewModel.uiState.first { !it.isLoading && it.step == LoginStep.VERIFY_CODE }
                assertTrue(verifyStep.infoMessage.orEmpty().contains("wojtek@dom.pl"))
                assertTrue(
                    server.recordedRequests.any { it.method == HttpMethod.Post && it.path.endsWith("/auth/v1/otp") },
                    "Expected POST /auth/v1/otp request",
                )

                // 3. Wrong OTP code -> POST /auth/v1/verify -> Polish error
                stack.loginViewModel.onOtpCodeChanged("000000")
                stack.loginViewModel.verifyCode()
                val failedOtp = stack.loginViewModel.uiState.first { !it.isLoading && it.errorMessage != null }
                assertEquals("Kod jest nieprawidłowy lub wygasł. Wyślij nowy link.", failedOtp.errorMessage)

                // 4. Valid OTP code -> POST /auth/v1/verify -> Authenticated state
                stack.loginViewModel.onOtpCodeChanged("123456")
                stack.loginViewModel.verifyCode()
                val authState = stack.authRepository.authState.first { it is AuthState.Authenticated }
                assertEquals("wojtek@dom.pl", (authState as AuthState.Authenticated).user.email)

                // Initialize authenticated feature ViewModels (mirrors App.kt post-auth graph) and wait for initial GET syncs
                stack.shoppingViewModel
                stack.recipesViewModel
                server.requestsFlow.first { requests ->
                    requests.any { it.method == HttpMethod.Get && it.path.endsWith("/rest/v1/shopping_items") } &&
                        requests.any { it.method == HttpMethod.Get && it.path.endsWith("/rest/v1/recipes") }
                }

                // 3. Add shopping item via ViewModel -> Store5 -> Supabase Postgrest POST -> server ID reconciled
                stack.shoppingViewModel.onQuickNameChanged("Mleko")
                stack.shoppingViewModel.onQuickAmountChanged("2")
                stack.shoppingViewModel.onQuickUnitChanged("l")
                stack.shoppingViewModel.onQuickCategorySelected(ShoppingCategory.DAIRY)
                stack.shoppingViewModel.addQuickItem()

                val shoppingWithMleko = stack.shoppingViewModel.uiState.first { state ->
                    state.items.any { it.name == "Mleko" && it.id.startsWith("srv-shop-") }
                }
                val addedMleko = shoppingWithMleko.items.first { it.name == "Mleko" }
                assertEquals(2.0, addedMleko.amount)
                assertEquals("l", addedMleko.unit)
                assertEquals(ShoppingCategory.DAIRY, addedMleko.category)

                // Verify Supabase Postgrest attached the authenticated Bearer JWT from Auth
                assertTrue(
                    server.recordedRequests.any {
                        it.method == HttpMethod.Post &&
                            it.path.endsWith("/rest/v1/shopping_items") &&
                            it.hasBearerAuth
                    },
                    "Expected POST /rest/v1/shopping_items to include Bearer token after sign-in",
                )

                // Toggle checked -> PATCH /rest/v1/shopping_items?id=eq.<id>
                stack.shoppingViewModel.toggleChecked(addedMleko)
                val checkedState = stack.shoppingViewModel.uiState.first { it.checkedItems.size == 1 }
                assertEquals(addedMleko.id, checkedState.checkedItems.single().id)
                server.requestsFlow.first { requests ->
                    requests.any {
                        it.method == HttpMethod.Patch &&
                            it.path.endsWith("/rest/v1/shopping_items") &&
                            it.query.contains("id=eq.${addedMleko.id}")
                    }
                }

                // Clear checked -> DELETE /rest/v1/shopping_items?is_checked=eq.true
                stack.shoppingViewModel.clearChecked()
                stack.shoppingViewModel.uiState.first { it.items.isEmpty() }
                server.requestsFlow.first { requests ->
                    requests.any {
                        it.method == HttpMethod.Delete &&
                            it.path.endsWith("/rest/v1/shopping_items") &&
                            it.query.contains("is_checked=eq.true")
                    }
                }
                assertTrue(server.shoppingItems.isEmpty(), "Expected server shopping_items to be cleared")

                // 4. Create recipe with YouTube link & 3 ingredients via RecipesViewModel -> POST recipes + recipe_ingredients
                stack.recipesViewModel.openCreateEditor()
                stack.recipesViewModel.updateEditor {
                    it.copy(
                        title = "Spaghetti Carbonara",
                        sourceUrl = "youtu.be/carbonara123",
                        notes = "Bez śmietany!",
                        ingredients = listOf(
                            EditableIngredientRow(0, "Makaron spaghetti", "400", "g", ShoppingCategory.PANTRY),
                            EditableIngredientRow(1, "Jajka", "4", "szt.", ShoppingCategory.DAIRY),
                            EditableIngredientRow(2, "Sól", "", "szczypta", ShoppingCategory.PANTRY),
                        ),
                    )
                }
                stack.recipesViewModel.saveEditor()

                val recipeState = stack.recipesViewModel.uiState.first { state ->
                    val mode = state.mode
                    mode is RecipesScreenMode.Detail &&
                        mode.recipeId.startsWith("srv-recipe-") &&
                        state.findRecipe(mode.recipeId)?.ingredients?.size == 3
                }
                val detailMode = recipeState.mode as RecipesScreenMode.Detail
                val savedRecipe = recipeState.findRecipe(detailMode.recipeId)
                assertNotNull(savedRecipe)
                assertEquals("Spaghetti Carbonara", savedRecipe.title)
                assertEquals("https://youtu.be/carbonara123", savedRecipe.sourceUrl)
                assertEquals(3, savedRecipe.ingredients.size)

                // 5. Add selected recipe ingredients (skip "Sól") to shopping list -> batch POST /rest/v1/shopping_items
                stack.recipesViewModel.openAddToShoppingDialog(savedRecipe)
                val solId = savedRecipe.ingredients.first { it.name == "Sól" }.id
                stack.recipesViewModel.toggleIngredientSelection(solId)
                stack.recipesViewModel.confirmAddToShoppingList()

                val shoppingAfterRecipeState = stack.shoppingViewModel.uiState.first { state ->
                    state.items.size == 2 && state.items.all { it.id.startsWith("srv-shop-") }
                }
                val shoppingAfterRecipe = shoppingAfterRecipeState.items
                assertTrue(shoppingAfterRecipe.all { it.sourceRecipeTitle == "Spaghetti Carbonara" })
                assertTrue(shoppingAfterRecipe.all { it.sourceRecipeId == savedRecipe.id })
                assertEquals(setOf("Makaron spaghetti", "Jajka"), shoppingAfterRecipe.map { it.name }.toSet())

                // 6. Simulate app restart while completely offline -> persistent cache serves data, failed mutation rolls back
                server.offline = true
                val offlineStack = E2EStack(server.createClient(), kvStore)
                try {
                    val offlineShopping = offlineStack.shoppingViewModel.uiState.first { it.items.size == 2 }
                    val offlineRecipes = offlineStack.recipesViewModel.uiState.first { it.recipes.size == 1 }
                    assertEquals(2, offlineShopping.items.size)
                    assertEquals("Spaghetti Carbonara", offlineRecipes.recipes.single().title)

                    // Attempt to add item while offline -> HTTP 503 -> Store5 rolls back + Polish error snackbar
                    offlineStack.shoppingViewModel.onQuickNameChanged("Masło")
                    offlineStack.shoppingViewModel.addQuickItem()
                    val rolledBackState = offlineStack.shoppingViewModel.uiState.first {
                        it.snackbarMessage != null && it.items.none { item -> item.name == "Masło" }
                    }
                    assertEquals(2, rolledBackState.items.size)
                    assertNotNull(rolledBackState.snackbarMessage)
                } finally {
                    offlineStack.close()
                }

                // 7. Bring server back online and sign out -> clears persistent cache
                server.offline = false
                assertTrue(stack.authRepository.signOut().isSuccess)
                assertTrue(kvStore.map.isEmpty())
                assertTrue(server.recordedRequests.any { it.path.endsWith("/auth/v1/logout") })
            } finally {
                stack.close()
            }
        }

    @Test
    fun `HTTP E2E - editing and deleting a recipe updates both Postgrest state and UI`() =
        runTest {
            val server = FakeSupabaseHttpServer()
            val kvStore = E2EInMemoryKvStore()
            val stack = E2EStack(server.createClient(), kvStore)

            try {
                assertTrue(stack.authRepository.sendMagicLink("partner@dom.pl").isSuccess)
                assertTrue(stack.authRepository.verifyEmailOtp("partner@dom.pl", "654321").isSuccess)
                stack.recipesViewModel
                server.requestsFlow.first { requests ->
                    requests.any { it.method == HttpMethod.Get && it.path.endsWith("/rest/v1/recipes") }
                }

                // Create initial recipe
                stack.recipesViewModel.openCreateEditor()
                stack.recipesViewModel.updateEditor {
                    it.copy(
                        title = "Zupa pomidorowa",
                        ingredients = listOf(
                            EditableIngredientRow(0, "Passata", "500", "ml", ShoppingCategory.PANTRY),
                        ),
                    )
                }
                stack.recipesViewModel.saveEditor()

                val createdState = stack.recipesViewModel.uiState.first { state ->
                    val mode = state.mode
                    mode is RecipesScreenMode.Detail &&
                        mode.recipeId.startsWith("srv-recipe-") &&
                        state.findRecipe(mode.recipeId)?.title == "Zupa pomidorowa"
                }
                val createdRecipe = createdState.findRecipe((createdState.mode as RecipesScreenMode.Detail).recipeId)!!

                // Edit recipe title + replace ingredients
                stack.recipesViewModel.openEditEditor(createdRecipe)
                stack.recipesViewModel.updateEditor {
                    it.copy(
                        title = "Krem z pomidorów",
                        notes = "Z bazylią",
                        ingredients = listOf(
                            EditableIngredientRow(0, "Pomidory", "1", "kg", ShoppingCategory.PRODUCE),
                            EditableIngredientRow(1, "Bazylia", "1", "pęczek", ShoppingCategory.PRODUCE),
                        ),
                    )
                }
                stack.recipesViewModel.saveEditor()

                val updatedState = stack.recipesViewModel.uiState.first { state ->
                    val recipe = state.findRecipe(createdRecipe.id)
                    recipe != null && recipe.title == "Krem z pomidorów" && recipe.ingredients.size == 2
                }
                val updated = updatedState.findRecipe(createdRecipe.id)!!
                assertEquals("Z bazylią", updated.notes)
                assertEquals(setOf("Pomidory", "Bazylia"), updated.ingredients.map { it.name }.toSet())
                server.requestsFlow.first { requests ->
                    requests.any {
                        it.method == HttpMethod.Patch && it.path.endsWith("/rest/v1/recipes")
                    }
                }

                // Delete recipe
                stack.recipesViewModel.requestDeleteRecipe(updated)
                stack.recipesViewModel.confirmDeleteRecipe()
                stack.recipesViewModel.uiState.first { it.recipes.isEmpty() }
                server.requestsFlow.first { requests ->
                    requests.any {
                        it.method == HttpMethod.Delete &&
                            it.path.endsWith("/rest/v1/recipes") &&
                            it.query.contains("id=eq.${createdRecipe.id}")
                    }
                }
                assertTrue(server.recipes.isEmpty(), "Expected server recipes to be empty")
                assertTrue(server.recipeIngredients.isEmpty(), "Expected server recipe_ingredients to be empty")
            } finally {
                stack.close()
            }
        }
}
