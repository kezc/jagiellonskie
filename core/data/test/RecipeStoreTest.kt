package com.wojtek.jagiellonskie.data

import com.wojtek.jagiellonskie.data.dto.RecipeDto
import com.wojtek.jagiellonskie.data.dto.RecipeIngredientDto
import com.wojtek.jagiellonskie.data.remote.RecipeRemoteDataSource
import com.wojtek.jagiellonskie.data.repository.RecipeRepositoryImpl
import com.wojtek.jagiellonskie.data.store.RecipeStoreHolder
import com.wojtek.jagiellonskie.domain.model.RecipeDraft
import com.wojtek.jagiellonskie.domain.model.RecipeIngredientDraft
import com.wojtek.jagiellonskie.domain.model.ShoppingCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class FakeRecipeRemote : RecipeRemoteDataSource {
    var shouldFailNext: Boolean = false
    val recipes = mutableListOf<RecipeDto>()
    private var seq = 1

    private fun checkFail() {
        if (shouldFailNext) {
            shouldFailNext = false
            throw IllegalStateException("Offline")
        }
    }

    override suspend fun fetchAll(): List<RecipeDto> {
        checkFail()
        return recipes.toList()
    }

    override suspend fun save(draft: RecipeDraft): RecipeDto {
        checkFail()
        val id = draft.id ?: "recipe-${seq++}"
        val now = "2026-12-16T12:00:${seq.toString().padStart(2, '0')}Z"
        val dto = RecipeDto(
            id = id,
            title = draft.title,
            sourceUrl = draft.sourceUrl,
            notes = draft.notes,
            createdAt = now,
            updatedAt = now,
            ingredients = draft.ingredients.mapIndexed { idx, ing ->
                RecipeIngredientDto(
                    id = "$id-ing-$idx",
                    recipeId = id,
                    name = ing.name,
                    amount = ing.amount,
                    unit = ing.unit,
                    category = ing.category?.key,
                    sortOrder = idx,
                )
            },
        )
        recipes.removeAll { it.id == id }
        recipes.add(0, dto)
        return dto
    }

    override suspend fun delete(recipeId: String) {
        checkFail()
        recipes.removeAll { it.id == recipeId }
    }
}

class RecipeStoreTest {

    @Test
    fun `persisted recipes survive restart when offline`() = runTest {
        val kv = InMemoryKvStore()
        val remote = FakeRecipeRemote().apply {
            recipes += RecipeDto(
                id = "r-1",
                title = "Żurek",
                sourceUrl = "https://youtube.com/watch?v=zurek",
                notes = "Z jajkiem i białą kiełbasą",
                createdAt = "2026-12-16T08:00:00Z",
                updatedAt = "2026-12-16T08:00:00Z",
                ingredients = listOf(
                    RecipeIngredientDto("i-2", "r-1", "Kiełbasa", 300.0, "g", "meat", sortOrder = 1),
                    RecipeIngredientDto("i-1", "r-1", "Zakwas", 500.0, "ml", "pantry", sortOrder = 0),
                ),
            )
        }

        val repo1 = RecipeRepositoryImpl(RecipeStoreHolder(remote, kv))
        assertTrue(repo1.refresh().isSuccess)

        val offlineRemote = FakeRecipeRemote().apply { shouldFailNext = true }
        val repo2 = RecipeRepositoryImpl(RecipeStoreHolder(offlineRemote, kv))
        val cached = repo2.observeRecipes().first()

        assertEquals(1, cached.size)
        assertEquals("Żurek", cached.single().title)
        // Ingredients must be sorted by sortOrder
        assertEquals(listOf("Zakwas", "Kiełbasa"), cached.single().ingredients.map { it.name })
    }

    @Test
    fun `save create edit delete and rollback on failure`() = runTest {
        val kv = InMemoryKvStore()
        val remote = FakeRecipeRemote()
        val holder = RecipeStoreHolder(remote, kv)
        val repo = RecipeRepositoryImpl(holder)

        val created = repo.saveRecipe(
            RecipeDraft(
                title = "Tosty",
                sourceUrl = "https://example.com/tosty",
                ingredients = listOf(
                    RecipeIngredientDraft("Chleb", 4.0, "kromki", ShoppingCategory.BAKERY),
                    RecipeIngredientDraft("Ser żółty", 100.0, "g", ShoppingCategory.DAIRY),
                ),
            ),
        ).getOrThrow()

        assertEquals("recipe-1", created.id)
        assertEquals(2, created.ingredients.size)

        // Update existing recipe
        val updated = repo.saveRecipe(
            RecipeDraft(
                id = created.id,
                title = "Tosty z szynką",
                sourceUrl = created.sourceUrl,
                ingredients = listOf(
                    RecipeIngredientDraft("Chleb", 4.0, "kromki", ShoppingCategory.BAKERY),
                ),
            ),
        ).getOrThrow()

        assertEquals("Tosty z szynką", updated.title)
        assertEquals(1, holder.persistentCache.get().orEmpty().single().ingredients.size)

        // Failed delete rolls back
        remote.shouldFailNext = true
        assertTrue(repo.deleteRecipe(created.id).isFailure)
        assertEquals(1, holder.persistentCache.get().orEmpty().size)

        // Successful delete removes from cache
        assertTrue(repo.deleteRecipe(created.id).isSuccess)
        assertTrue(holder.persistentCache.get().orEmpty().isEmpty())
    }
}
