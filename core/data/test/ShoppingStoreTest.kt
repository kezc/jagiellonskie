package com.wojtek.jagiellonskie.data

import com.wojtek.jagiellonskie.data.cache.PersistentKeyValueStore
import com.wojtek.jagiellonskie.data.dto.ShoppingItemDto
import com.wojtek.jagiellonskie.data.remote.ShoppingRemoteDataSource
import com.wojtek.jagiellonskie.data.repository.ShoppingRepositoryImpl
import com.wojtek.jagiellonskie.data.store.ShoppingStoreHolder
import com.wojtek.jagiellonskie.domain.model.NewShoppingItem
import com.wojtek.jagiellonskie.domain.model.ShoppingCategory
import com.wojtek.jagiellonskie.domain.model.ShoppingItem
import com.wojtek.jagiellonskie.domain.model.SyncStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class InMemoryKvStore : PersistentKeyValueStore {
    val backing = mutableMapOf<String, String>()
    override suspend fun getString(key: String): String? = backing[key]
    override suspend fun putString(key: String, value: String) { backing[key] = value }
    override suspend fun remove(key: String) { backing.remove(key) }
    override suspend fun clearAll() { backing.clear() }
}

private class FakeShoppingRemote : ShoppingRemoteDataSource {
    var shouldFailNext: Boolean = false
    val remoteItems = mutableListOf<ShoppingItemDto>()
    private var seq = 1

    private fun checkFail() {
        if (shouldFailNext) {
            shouldFailNext = false
            throw IllegalStateException("Network unavailable")
        }
    }

    override suspend fun fetchAll(): List<ShoppingItemDto> {
        checkFail()
        return remoteItems.toList()
    }

    override suspend fun insert(item: NewShoppingItem): ShoppingItemDto {
        checkFail()
        val id = "srv-${seq++}"
        val dto = ShoppingItemDto(
            id = id,
            name = item.name,
            amount = item.amount,
            unit = item.unit,
            category = item.category?.key,
            isChecked = false,
            sourceRecipeId = item.sourceRecipeId,
            sourceRecipeTitle = item.sourceRecipeTitle,
            createdAt = "2026-12-16T10:00:${seq.toString().padStart(2, '0')}Z",
            updatedAt = "2026-12-16T10:00:${seq.toString().padStart(2, '0')}Z",
        )
        remoteItems.add(0, dto)
        return dto
    }

    override suspend fun insertBatch(items: List<NewShoppingItem>): List<ShoppingItemDto> {
        checkFail()
        return items.map { insert(it) }
    }

    override suspend fun setChecked(itemId: String, isChecked: Boolean): ShoppingItemDto {
        checkFail()
        val idx = remoteItems.indexOfFirst { it.id == itemId }
        val updated = remoteItems[idx].copy(isChecked = isChecked, updatedAt = "2026-12-16T11:00:00Z")
        remoteItems[idx] = updated
        return updated
    }

    override suspend fun update(item: ShoppingItem): ShoppingItemDto {
        checkFail()
        val idx = remoteItems.indexOfFirst { it.id == item.id }
        val updated = remoteItems[idx].copy(
            name = item.name,
            amount = item.amount,
            unit = item.unit,
            category = item.category?.key,
            isChecked = item.isChecked,
            updatedAt = "2026-12-16T11:30:00Z",
        )
        remoteItems[idx] = updated
        return updated
    }

    override suspend fun delete(itemId: String) {
        checkFail()
        remoteItems.removeAll { it.id == itemId }
    }

    override suspend fun clearChecked() {
        checkFail()
        remoteItems.removeAll { it.isChecked }
    }
}

class ShoppingStoreTest {

    @Test
    fun `persisted cache survives store recreation when offline`() = runTest {
        val kv = InMemoryKvStore()
        val remote = FakeShoppingRemote().apply {
            remoteItems += ShoppingItemDto(
                id = "srv-1",
                name = "Mleko",
                amount = 2.0,
                unit = "l",
                category = "dairy",
                isChecked = false,
                createdAt = "2026-12-16T09:00:00Z",
                updatedAt = "2026-12-16T09:00:00Z",
            )
        }

        val repo1 = ShoppingRepositoryImpl(ShoppingStoreHolder(remote, kv), realtimeSync = null)
        assertTrue(repo1.refresh().isSuccess)

        // Simulate app restart with offline network
        val offlineRemote = FakeShoppingRemote().apply { shouldFailNext = true }
        val repo2 = ShoppingRepositoryImpl(ShoppingStoreHolder(offlineRemote, kv), realtimeSync = null)
        val cached = repo2.observeItems().first()

        assertEquals(1, cached.size)
        assertEquals("Mleko", cached.first().name)
        assertEquals(ShoppingCategory.DAIRY, cached.first().category)
    }

    @Test
    fun `addItem reconciles temp id with server id and rolls back on failure`() = runTest {
        val kv = InMemoryKvStore()
        val remote = FakeShoppingRemote()
        val holder = ShoppingStoreHolder(remote, kv)
        val repo = ShoppingRepositoryImpl(holder, realtimeSync = null)

        val addResult = repo.addItem(NewShoppingItem("Chleb", 1.0, "szt.", ShoppingCategory.BAKERY))
        assertTrue(addResult.isSuccess)
        val afterAdd = holder.persistentCache.get().orEmpty()
        assertEquals(1, afterAdd.size)
        assertEquals("srv-1", afterAdd.first().id)

        // Simulate failed toggle -> must roll back to unchecked and signal offline status
        remote.shouldFailNext = true
        val toggleResult = repo.toggleChecked("srv-1", isChecked = true)
        assertTrue(toggleResult.isFailure)
        assertEquals(false, holder.persistentCache.get().orEmpty().first().isChecked)
        assertTrue(repo.syncStatus.value is SyncStatus.OfflineOrError)
    }

    @Test
    fun `batch insert update delete and clearChecked keep cache and remote in sync`() = runTest {
        val kv = InMemoryKvStore()
        val remote = FakeShoppingRemote()
        val holder = ShoppingStoreHolder(remote, kv)
        val repo = ShoppingRepositoryImpl(holder, realtimeSync = null)

        val batchResult = repo.addItems(
            listOf(
                NewShoppingItem("Makaron", 400.0, "g", ShoppingCategory.PANTRY, "r-1", "Carbonara"),
                NewShoppingItem("Jajka", 4.0, "szt.", ShoppingCategory.DAIRY, "r-1", "Carbonara"),
            ),
        )
        assertTrue(batchResult.isSuccess)
        assertEquals(2, holder.persistentCache.get().orEmpty().size)

        val firstId = holder.persistentCache.get().orEmpty().first { it.name == "Makaron" }.id
        val secondId = holder.persistentCache.get().orEmpty().first { it.name == "Jajka" }.id

        assertTrue(
            repo.updateItem(
                ShoppingItem(
                    id = firstId,
                    name = "Makaron pełnoziarnisty",
                    amount = 500.0,
                    unit = "g",
                    category = ShoppingCategory.PANTRY,
                    isChecked = true,
                ),
            ).isSuccess,
        )
        assertEquals("Makaron pełnoziarnisty", holder.persistentCache.get().orEmpty().first { it.id == firstId }.name)

        // Clear checked removes only Makaron
        assertTrue(repo.clearChecked().isSuccess)
        assertEquals(listOf(secondId), holder.persistentCache.get().orEmpty().map { it.id })

        // Delete remaining item
        assertTrue(repo.deleteItem(secondId).isSuccess)
        assertTrue(holder.persistentCache.get().orEmpty().isEmpty())
    }

    @Test
    fun `realtime upsert ignores stale timestamps and delete removes item`() = runTest {
        val kv = InMemoryKvStore()
        val holder = ShoppingStoreHolder(FakeShoppingRemote(), kv)

        val newer = ShoppingItemDto(
            id = "item-1",
            name = "Jajka",
            isChecked = true,
            createdAt = "2026-12-16T10:00:00Z",
            updatedAt = "2026-12-16T10:05:00Z",
        )
        val stale = newer.copy(isChecked = false, updatedAt = "2026-12-16T10:01:00Z")

        holder.applyRealtimeUpsert(newer)
        holder.applyRealtimeUpsert(stale)

        assertEquals(true, holder.persistentCache.get()?.single()?.isChecked)

        holder.applyRealtimeDelete("item-1")
        assertTrue(holder.persistentCache.get().orEmpty().isEmpty())
    }
}
