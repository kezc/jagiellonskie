package com.wojtek.jagiellonskie.data

import com.wojtek.jagiellonskie.data.cache.PersistentBookkeeper
import com.wojtek.jagiellonskie.data.cache.ReactivePersistentCache
import com.wojtek.jagiellonskie.data.dto.RecipeDto
import com.wojtek.jagiellonskie.data.dto.ShoppingItemDto
import com.wojtek.jagiellonskie.data.dto.toDomain
import com.wojtek.jagiellonskie.domain.model.ShoppingCategory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DtoSerializationAndBookkeeperTest {

    private val json = ReactivePersistentCache.DefaultCacheJson

    @Test
    fun `decodes Supabase snake_case ShoppingItemDto and maps to domain`() {
        val payload = """
            {
              "id": "abc-1",
              "name": "Pomidory",
              "amount": 0.5,
              "unit": "kg",
              "category": "produce",
              "is_checked": true,
              "source_recipe_id": "rec-9",
              "source_recipe_title": "Szakszuka",
              "created_at": "2026-12-16T10:00:00Z",
              "updated_at": "2026-12-16T10:05:00Z",
              "extra_ignored_column": "ignored"
            }
        """.trimIndent()

        val dto = json.decodeFromString(ShoppingItemDto.serializer(), payload)
        val domain = dto.toDomain()

        assertEquals("abc-1", domain.id)
        assertEquals("Pomidory", domain.name)
        assertEquals(0.5, domain.amount)
        assertEquals("kg", domain.unit)
        assertEquals(ShoppingCategory.PRODUCE, domain.category)
        assertTrue(domain.isChecked)
        assertEquals("rec-9", domain.sourceRecipeId)
        assertEquals("Szakszuka", domain.sourceRecipeTitle)
    }

    @Test
    fun `decodes nested Supabase RecipeDto with recipe_ingredients`() {
        val payload = """
            {
              "id": "rec-1",
              "title": "Omlet",
              "source_url": "https://youtu.be/omlet",
              "notes": "Smażyć na małym ogniu",
              "created_at": "2026-12-16T09:00:00Z",
              "updated_at": "2026-12-16T09:10:00Z",
              "recipe_ingredients": [
                {
                  "id": "ing-2",
                  "recipe_id": "rec-1",
                  "name": "Szczypiorek",
                  "amount": null,
                  "unit": "pęczek",
                  "category": "produce",
                  "sort_order": 1
                },
                {
                  "id": "ing-1",
                  "recipe_id": "rec-1",
                  "name": "Jajka",
                  "amount": 3,
                  "unit": "szt.",
                  "category": "dairy",
                  "sort_order": 0
                }
              ]
            }
        """.trimIndent()

        val recipe = json.decodeFromString(RecipeDto.serializer(), payload).toDomain()
        assertEquals("Omlet", recipe.title)
        assertEquals(listOf("Jajka", "Szczypiorek"), recipe.ingredients.map { it.name })
        assertEquals(ShoppingCategory.DAIRY, recipe.ingredients[0].category)
        assertEquals(ShoppingCategory.PRODUCE, recipe.ingredients[1].category)
    }

    @Test
    fun `PersistentBookkeeper persists failed sync timestamps across instances`() = runTest {
        val kv = InMemoryKvStore()
        val bk1 = PersistentBookkeeper<String>("bk_test", { it }, kv).asStoreBookkeeper()

        assertNull(bk1.getLastFailedSync("k1"))
        assertTrue(bk1.setLastFailedSync("k1", 1700000000L))

        val bk2 = PersistentBookkeeper<String>("bk_test", { it }, kv).asStoreBookkeeper()
        assertEquals(1700000000L, bk2.getLastFailedSync("k1"))

        assertTrue(bk2.clear("k1"))
        assertNull(bk2.getLastFailedSync("k1"))

        assertTrue(bk2.setLastFailedSync("k2", 1700000001L))
        assertTrue(bk2.clearAll())
        assertNull(bk2.getLastFailedSync("k2"))
    }
}
