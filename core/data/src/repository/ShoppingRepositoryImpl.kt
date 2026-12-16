package com.wojtek.jagiellonskie.data.repository

import com.wojtek.jagiellonskie.data.cache.currentEpochMillis
import com.wojtek.jagiellonskie.data.dto.toDomain
import com.wojtek.jagiellonskie.data.dto.toDto
import com.wojtek.jagiellonskie.data.realtime.ShoppingRealtimeSync
import com.wojtek.jagiellonskie.data.store.ShoppingStoreHolder
import com.wojtek.jagiellonskie.data.store.ShoppingStoreKey
import com.wojtek.jagiellonskie.data.store.sortedForDisplay
import com.wojtek.jagiellonskie.domain.model.NewShoppingItem
import com.wojtek.jagiellonskie.domain.model.ShoppingItem
import com.wojtek.jagiellonskie.domain.model.SyncStatus
import com.wojtek.jagiellonskie.domain.repository.ShoppingRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import org.mobilenativefoundation.store.core5.ExperimentalStoreApi
import org.mobilenativefoundation.store.store5.StoreReadRequest
import org.mobilenativefoundation.store.store5.StoreReadResponse
import org.mobilenativefoundation.store.store5.StoreReadResponseOrigin
import org.mobilenativefoundation.store.store5.StoreWriteRequest
import org.mobilenativefoundation.store.store5.StoreWriteResponse
import org.mobilenativefoundation.store.store5.impl.extensions.fresh
import kotlin.random.Random

@OptIn(ExperimentalStoreApi::class)
class ShoppingRepositoryImpl(
    private val storeHolder: ShoppingStoreHolder,
    private val realtimeSync: ShoppingRealtimeSync?,
    private val _syncStatus: MutableStateFlow<SyncStatus> = MutableStateFlow(SyncStatus.Idle),
) : ShoppingRepository {

    override val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    override fun observeItems(): Flow<List<ShoppingItem>> =
        storeHolder.store
            .stream<Unit>(StoreReadRequest.cached(ShoppingStoreKey.All, refresh = true))
            .map { response ->
                when (response) {
                    is StoreReadResponse.Loading -> {
                        if (_syncStatus.value != SyncStatus.Live) {
                            _syncStatus.value = SyncStatus.Syncing
                        }
                        null
                    }
                    is StoreReadResponse.Data -> {
                        if (response.origin is StoreReadResponseOrigin.Fetcher && _syncStatus.value != SyncStatus.Live) {
                            _syncStatus.value = SyncStatus.Idle
                        }
                        response.value
                    }
                    is StoreReadResponse.Error.Exception -> {
                        _syncStatus.value = SyncStatus.OfflineOrError(response.error.message)
                        storeHolder.persistentCache.get()?.map { it.toDomain() }?.sortedForDisplay()
                    }
                    is StoreReadResponse.Error.Message -> {
                        _syncStatus.value = SyncStatus.OfflineOrError(response.message)
                        storeHolder.persistentCache.get()?.map { it.toDomain() }?.sortedForDisplay()
                    }
                    is StoreReadResponse.NoNewData -> null
                    is StoreReadResponse.Initial -> null
                    else -> null
                }
            }
            .filterNotNull()

    override suspend fun refresh(): Result<Unit> {
        _syncStatus.value = SyncStatus.Syncing
        return runCatching {
            storeHolder.store.fresh<ShoppingStoreKey, List<ShoppingItem>, Unit>(ShoppingStoreKey.All)
            if (_syncStatus.value != SyncStatus.Live) {
                _syncStatus.value = SyncStatus.Idle
            }
        }.onFailure { error ->
            _syncStatus.value = SyncStatus.OfflineOrError(error.message)
        }
    }

    override suspend fun startRealtimeSync() {
        realtimeSync?.start()
    }

    override suspend fun stopRealtimeSync() {
        realtimeSync?.stop()
    }

    override suspend fun addItem(item: NewShoppingItem): Result<Unit> {
        val tempId = generateTempId()
        val nowIso = "local-${currentEpochMillis()}"
        val optimistic = ShoppingItem(
            id = tempId,
            name = item.name.trim(),
            amount = item.amount,
            unit = item.unit?.trim()?.takeIf { it.isNotEmpty() },
            category = item.category,
            isChecked = false,
            sourceRecipeId = item.sourceRecipeId,
            sourceRecipeTitle = item.sourceRecipeTitle,
            createdAt = nowIso,
            updatedAt = nowIso,
        )
        return performWrite(
            key = ShoppingStoreKey.Add(tempId, item),
            transform = { current -> listOf(optimistic) + current },
        )
    }

    override suspend fun addItems(items: List<NewShoppingItem>): Result<Unit> {
        if (items.isEmpty()) return Result.success(Unit)
        val now = currentEpochMillis()
        val tempIds = items.indices.map { "${generateTempId()}-$it" }
        val optimisticItems = items.mapIndexed { idx, item ->
            ShoppingItem(
                id = tempIds[idx],
                name = item.name.trim(),
                amount = item.amount,
                unit = item.unit?.trim()?.takeIf { it.isNotEmpty() },
                category = item.category,
                isChecked = false,
                sourceRecipeId = item.sourceRecipeId,
                sourceRecipeTitle = item.sourceRecipeTitle,
                createdAt = "local-${now + idx}",
                updatedAt = "local-${now + idx}",
            )
        }
        return performWrite(
            key = ShoppingStoreKey.AddBatch(tempIds, items),
            transform = { current -> optimisticItems + current },
        )
    }

    override suspend fun toggleChecked(itemId: String, isChecked: Boolean): Result<Unit> =
        performWrite(
            key = ShoppingStoreKey.ToggleChecked(itemId, isChecked),
            transform = { current ->
                current.map { item ->
                    if (item.id == itemId) item.copy(isChecked = isChecked) else item
                }
            },
        )

    override suspend fun updateItem(item: ShoppingItem): Result<Unit> =
        performWrite(
            key = ShoppingStoreKey.Update(item),
            transform = { current ->
                current.map { existing ->
                    if (existing.id == item.id) item else existing
                }
            },
        )

    override suspend fun deleteItem(itemId: String): Result<Unit> =
        performWrite(
            key = ShoppingStoreKey.Delete(itemId),
            transform = { current -> current.filterNot { it.id == itemId } },
        )

    override suspend fun clearChecked(): Result<Unit> =
        performWrite(
            key = ShoppingStoreKey.ClearChecked,
            transform = { current -> current.filterNot { it.isChecked } },
        )

    private suspend fun performWrite(
        key: ShoppingStoreKey,
        transform: (List<ShoppingItem>) -> List<ShoppingItem>,
    ): Result<Unit> {
        val previousDtos = storeHolder.persistentCache.get().orEmpty()
        val previousDomain = previousDtos.map { it.toDomain() }
        val optimisticDomain = transform(previousDomain).sortedForDisplay()

        val response = storeHolder.store.write(
            StoreWriteRequest.of(
                key = key,
                value = optimisticDomain,
            ),
        )

        return when (response) {
            is StoreWriteResponse.Success -> Result.success(Unit)
            is StoreWriteResponse.Error.Exception -> {
                storeHolder.persistentCache.set(previousDtos)
                _syncStatus.value = SyncStatus.OfflineOrError(response.error.message)
                Result.failure(response.error)
            }
            is StoreWriteResponse.Error.Message -> {
                storeHolder.persistentCache.set(previousDtos)
                _syncStatus.value = SyncStatus.OfflineOrError(response.message)
                Result.failure(IllegalStateException(response.message))
            }
        }
    }

    private fun generateTempId(): String = "temp-${currentEpochMillis()}-${Random.nextInt(100_000, 999_999)}"
}
