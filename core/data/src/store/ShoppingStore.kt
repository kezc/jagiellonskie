package com.wojtek.jagiellonskie.data.store

import com.wojtek.jagiellonskie.data.cache.PersistentBookkeeper
import com.wojtek.jagiellonskie.data.cache.PersistentKeyValueStore
import com.wojtek.jagiellonskie.data.cache.ReactivePersistentCache
import com.wojtek.jagiellonskie.data.dto.ShoppingItemDto
import com.wojtek.jagiellonskie.data.dto.toDomain
import com.wojtek.jagiellonskie.data.dto.toDto
import com.wojtek.jagiellonskie.data.remote.ShoppingRemoteDataSource
import com.wojtek.jagiellonskie.domain.model.NewShoppingItem
import com.wojtek.jagiellonskie.domain.model.ShoppingItem
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import org.mobilenativefoundation.store.core5.ExperimentalStoreApi
import org.mobilenativefoundation.store.store5.Converter
import org.mobilenativefoundation.store.store5.Fetcher
import org.mobilenativefoundation.store.store5.MutableStore
import org.mobilenativefoundation.store.store5.MutableStoreBuilder
import org.mobilenativefoundation.store.store5.SourceOfTruth
import org.mobilenativefoundation.store.store5.Updater
import org.mobilenativefoundation.store.store5.UpdaterResult

sealed interface ShoppingStoreKey {
    data object All : ShoppingStoreKey
    data class Add(val tempId: String, val item: NewShoppingItem) : ShoppingStoreKey
    data class AddBatch(val tempIds: List<String>, val items: List<NewShoppingItem>) : ShoppingStoreKey
    data class ToggleChecked(val itemId: String, val isChecked: Boolean) : ShoppingStoreKey
    data class Update(val item: ShoppingItem) : ShoppingStoreKey
    data class Delete(val itemId: String) : ShoppingStoreKey
    data object ClearChecked : ShoppingStoreKey
}

@OptIn(ExperimentalStoreApi::class)
class ShoppingStoreHolder(
    private val remote: ShoppingRemoteDataSource,
    kvStore: PersistentKeyValueStore,
) {
    val persistentCache = ReactivePersistentCache(
        storageKey = "shopping_items_v1",
        serializer = ListSerializer(ShoppingItemDto.serializer()),
        kvStore = kvStore,
    )

    private val bookkeeper = PersistentBookkeeper<ShoppingStoreKey>(
        storageKey = "shopping_bookkeeper_v1",
        keyEncoder = { key ->
            when (key) {
                ShoppingStoreKey.All -> "all"
                is ShoppingStoreKey.Add -> "add:${key.tempId}"
                is ShoppingStoreKey.AddBatch -> "add_batch:${key.tempIds.joinToString(",")}"
                is ShoppingStoreKey.ToggleChecked -> "toggle:${key.itemId}"
                is ShoppingStoreKey.Update -> "update:${key.item.id}"
                is ShoppingStoreKey.Delete -> "delete:${key.itemId}"
                ShoppingStoreKey.ClearChecked -> "clear_checked"
            }
        },
        kvStore = kvStore,
    )

    val store: MutableStore<ShoppingStoreKey, List<ShoppingItem>> =
        MutableStoreBuilder.from(
            fetcher = Fetcher.of { _: ShoppingStoreKey ->
                remote.fetchAll()
            },
            sourceOfTruth = SourceOfTruth.of(
                reader = { _: ShoppingStoreKey ->
                    persistentCache.observe().map { dtos ->
                        dtos?.map { it.toDomain() }?.sortedForDisplay()
                    }
                },
                writer = { key: ShoppingStoreKey, local: List<ShoppingItemDto> ->
                    when (key) {
                        ShoppingStoreKey.All -> persistentCache.set(local)
                        else -> persistentCache.set(local)
                    }
                },
                delete = { _: ShoppingStoreKey ->
                    persistentCache.clear()
                },
                deleteAll = {
                    persistentCache.clear()
                },
            ),
            converter = Converter.Builder<List<ShoppingItemDto>, List<ShoppingItemDto>, List<ShoppingItem>>()
                .fromNetworkToLocal { network -> network }
                .fromOutputToLocal { output -> output.map { it.toDto() } }
                .build(),
        ).build(
            updater = Updater.by(
                post = { key: ShoppingStoreKey, _: List<ShoppingItem> ->
                    runCatching {
                        when (key) {
                            ShoppingStoreKey.All -> Unit
                            is ShoppingStoreKey.Add -> {
                                val inserted = remote.insert(key.item)
                                reconcileInserted(key.tempId, inserted)
                            }
                            is ShoppingStoreKey.AddBatch -> {
                                val inserted = remote.insertBatch(key.items)
                                reconcileInsertedBatch(key.tempIds, inserted)
                            }
                            is ShoppingStoreKey.ToggleChecked -> {
                                val updated = remote.setChecked(key.itemId, key.isChecked)
                                applyRealtimeUpsert(updated)
                            }
                            is ShoppingStoreKey.Update -> {
                                val updated = remote.update(key.item)
                                applyRealtimeUpsert(updated)
                            }
                            is ShoppingStoreKey.Delete -> {
                                remote.delete(key.itemId)
                                applyRealtimeDelete(key.itemId)
                            }
                            ShoppingStoreKey.ClearChecked -> {
                                remote.clearChecked()
                                persistentCache.update(emptyList()) { current ->
                                    current.filterNot { it.isChecked }
                                }
                            }
                        }
                    }.fold(
                        onSuccess = { UpdaterResult.Success.Untyped(Unit) },
                        onFailure = { throwable -> UpdaterResult.Error.Exception(throwable) },
                    )
                },
            ),
            bookkeeper = bookkeeper.asStoreBookkeeper(),
        )

    suspend fun applyRealtimeUpsert(dto: ShoppingItemDto) {
        persistentCache.update(emptyList()) { current ->
            val existingIndex = current.indexOfFirst { it.id == dto.id }
            if (existingIndex >= 0) {
                val existing = current[existingIndex]
                // Ignore stale events when we already have a newer server timestamp
                if (existing.updatedAt.isNotEmpty() && dto.updatedAt.isNotEmpty() && existing.updatedAt > dto.updatedAt) {
                    current
                } else {
                    current.toMutableList().apply { this[existingIndex] = dto }
                }
            } else {
                listOf(dto) + current
            }
        }
    }

    suspend fun applyRealtimeDelete(itemId: String) {
        persistentCache.update(emptyList()) { current ->
            current.filterNot { it.id == itemId }
        }
    }

    suspend fun clearLocalCache() {
        persistentCache.clear()
        bookkeeper.asStoreBookkeeper().clearAll()
    }

    private suspend fun reconcileInserted(tempId: String, inserted: ShoppingItemDto) {
        persistentCache.update(emptyList()) { current ->
            val withoutTempAndDup = current.filterNot { it.id == tempId || it.id == inserted.id }
            listOf(inserted) + withoutTempAndDup
        }
    }

    private suspend fun reconcileInsertedBatch(tempIds: List<String>, inserted: List<ShoppingItemDto>) {
        val tempSet = tempIds.toSet()
        val insertedIds = inserted.map { it.id }.toSet()
        persistentCache.update(emptyList()) { current ->
            val cleaned = current.filterNot { it.id in tempSet || it.id in insertedIds }
            inserted + cleaned
        }
    }
}

internal fun List<ShoppingItem>.sortedForDisplay(): List<ShoppingItem> =
    sortedWith(
        compareBy<ShoppingItem> { it.isChecked }
            .thenByDescending { it.createdAt }
            .thenBy { it.name.lowercase() },
    )
