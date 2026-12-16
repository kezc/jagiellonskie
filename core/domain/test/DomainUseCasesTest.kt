package com.wojtek.jagiellonskie.domain

import com.wojtek.jagiellonskie.domain.model.NewShoppingItem
import com.wojtek.jagiellonskie.domain.model.Recipe
import com.wojtek.jagiellonskie.domain.model.RecipeIngredient
import com.wojtek.jagiellonskie.domain.model.RecipeLinkKind
import com.wojtek.jagiellonskie.domain.model.ShoppingCategory
import com.wojtek.jagiellonskie.domain.model.ShoppingItem
import com.wojtek.jagiellonskie.domain.model.SyncStatus
import com.wojtek.jagiellonskie.domain.repository.ShoppingRepository
import com.wojtek.jagiellonskie.domain.usecase.AddRecipeIngredientsToShoppingListUseCase
import com.wojtek.jagiellonskie.domain.usecase.QuantityFormatter
import com.wojtek.jagiellonskie.domain.usecase.RecipeUrlParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DomainUseCasesTest {

    @Test
    fun `RecipeUrlParser classifies YouTube links across domains`() {
        val full = RecipeUrlParser.parse("https://www.youtube.com/watch?v=abc123")
        assertEquals(RecipeLinkKind.YOUTUBE, full?.kind)
        assertEquals("youtube.com", full?.displayHost)

        val mobile = RecipeUrlParser.parse("https://m.youtube.com/watch?v=abc123")
        assertEquals(RecipeLinkKind.YOUTUBE, mobile?.kind)

        val short = RecipeUrlParser.parse("  youtu.be/abc123  ")
        assertEquals(RecipeLinkKind.YOUTUBE, short?.kind)
        assertEquals("https://youtu.be/abc123", short?.normalizedUrl)
    }

    @Test
    fun `RecipeUrlParser classifies web links and rejects unsafe schemes`() {
        val web = RecipeUrlParser.parse("www.kwestiasmaku.com/przepis/carbonara")
        assertEquals(RecipeLinkKind.WEB, web?.kind)
        assertEquals("kwestiasmaku.com", web?.displayHost)
        assertEquals("https://www.kwestiasmaku.com/przepis/carbonara", web?.normalizedUrl)

        val http = RecipeUrlParser.parse("http://example.pl/zupa?porcje=4")
        assertEquals(RecipeLinkKind.WEB, http?.kind)
        assertEquals("example.pl", http?.displayHost)

        assertNull(RecipeUrlParser.parse("javascript:alert(1)"))
        assertNull(RecipeUrlParser.parse("ftp://files.example.com/recipe.pdf"))
        assertNull(RecipeUrlParser.parse("not a url"))
        assertFalse(RecipeUrlParser.isValidOrBlank("javascript:alert(1)"))
        assertTrue(RecipeUrlParser.isValidOrBlank("   "))
    }

    @Test
    fun `ShoppingCategory resolves keys and Polish labels case-insensitively`() {
        assertEquals(ShoppingCategory.DAIRY, ShoppingCategory.fromKey("dairy"))
        assertEquals(ShoppingCategory.DAIRY, ShoppingCategory.fromKey("  NABIAŁ "))
        assertEquals(ShoppingCategory.PRODUCE, ShoppingCategory.fromKey("Warzywa i owoce"))
        assertNull(ShoppingCategory.fromKey(""))
        assertNull(ShoppingCategory.fromKey("unknown_aisle"))
    }

    @Test
    fun `QuantityFormatter formats whole and decimal numbers in Polish style`() {
        assertEquals("200 g", QuantityFormatter.format(200.0, "g"))
        assertEquals("1,5 kg", QuantityFormatter.format(1.5, "kg"))
        assertEquals("0,25 l", QuantityFormatter.format(0.25, "l"))
        assertEquals("3", QuantityFormatter.format(3.0, null))
        assertEquals("szczypta", QuantityFormatter.format(null, "szczypta"))
        assertEquals("", QuantityFormatter.format(null, " "))
    }

    @Test
    fun `QuantityFormatter parses comma and dot decimals and rejects non-positive values`() {
        assertEquals(1.5, QuantityFormatter.parseAmount("1,5"))
        assertEquals(250.0, QuantityFormatter.parseAmount("250"))
        assertEquals(0.5, QuantityFormatter.parseAmount(" 0.5 "))
        assertNull(QuantityFormatter.parseAmount("0"))
        assertNull(QuantityFormatter.parseAmount("-2"))
        assertNull(QuantityFormatter.parseAmount("abc"))
    }

    @Test
    fun `AddRecipeIngredientsToShoppingListUseCase maps selected ingredients and ignores blank names`() = runTest {
        val addedBatches = mutableListOf<List<NewShoppingItem>>()
        val fakeRepo = object : ShoppingRepository {
            override val syncStatus: StateFlow<SyncStatus> = MutableStateFlow(SyncStatus.Idle)
            override fun observeItems(): Flow<List<ShoppingItem>> = MutableStateFlow(emptyList())
            override suspend fun refresh(): Result<Unit> = Result.success(Unit)
            override suspend fun startRealtimeSync() = Unit
            override suspend fun stopRealtimeSync() = Unit
            override suspend fun addItem(item: NewShoppingItem): Result<Unit> = Result.success(Unit)
            override suspend fun addItems(items: List<NewShoppingItem>): Result<Unit> {
                addedBatches += items
                return Result.success(Unit)
            }
            override suspend fun toggleChecked(itemId: String, isChecked: Boolean): Result<Unit> = Result.success(Unit)
            override suspend fun updateItem(item: ShoppingItem): Result<Unit> = Result.success(Unit)
            override suspend fun deleteItem(itemId: String): Result<Unit> = Result.success(Unit)
            override suspend fun clearChecked(): Result<Unit> = Result.success(Unit)
        }

        val recipe = Recipe(
            id = "r-1",
            title = "Carbonara",
            ingredients = listOf(
                RecipeIngredient("i-1", "r-1", "  Makaron  ", 400.0, " g ", ShoppingCategory.PANTRY, 0),
                RecipeIngredient("i-2", "r-1", "   ", 1.0, "szt.", null, 1),
            ),
        )

        val useCase = AddRecipeIngredientsToShoppingListUseCase(fakeRepo)

        // Empty selection does not call repository
        assertEquals(0, useCase(recipe, emptyList()).getOrThrow())
        assertTrue(addedBatches.isEmpty())

        // Selected items trim whitespace and skip blank names
        val result = useCase(recipe, recipe.ingredients)
        assertEquals(1, result.getOrThrow())
        assertEquals(1, addedBatches.size)
        val added = addedBatches.single().single()
        assertEquals("Makaron", added.name)
        assertEquals(400.0, added.amount)
        assertEquals("g", added.unit)
        assertEquals(ShoppingCategory.PANTRY, added.category)
        assertEquals("r-1", added.sourceRecipeId)
        assertEquals("Carbonara", added.sourceRecipeTitle)
    }
}
