package com.wojtek.jagiellonskie.data.repository

import com.wojtek.jagiellonskie.data.cache.currentEpochMillis
import com.wojtek.jagiellonskie.data.dto.toDomain
import com.wojtek.jagiellonskie.data.store.RecipeStoreHolder
import com.wojtek.jagiellonskie.data.store.RecipeStoreKey
import com.wojtek.jagiellonskie.domain.model.Recipe
import com.wojtek.jagiellonskie.domain.model.RecipeDraft
import com.wojtek.jagiellonskie.domain.model.RecipeIngredient
import com.wojtek.jagiellonskie.domain.model.SyncStatus
import com.wojtek.jagiellonskie.domain.repository.RecipeRepository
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
class RecipeRepositoryImpl(
    private val storeHolder: RecipeStoreHolder,
    private val realtimeSync: com.wojtek.jagiellonskie.data.realtime.RecipeRealtimeSync? = null,
) : RecipeRepository {

    private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    override val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    override fun observeRecipes(): Flow<List<Recipe>> =
        storeHolder.store
            .stream<Unit>(StoreReadRequest.cached(RecipeStoreKey.All, refresh = true))
            .map { response ->
                when (response) {
                    is StoreReadResponse.Loading -> {
                        _syncStatus.value = SyncStatus.Syncing
                        null
                    }
                    is StoreReadResponse.Data -> {
                        if (response.origin is StoreReadResponseOrigin.Fetcher) {
                            _syncStatus.value = SyncStatus.Idle
                        }
                        response.value
                    }
                    is StoreReadResponse.Error.Exception -> {
                        _syncStatus.value = SyncStatus.OfflineOrError(response.error.message)
                        storeHolder.persistentCache.get()?.map { it.toDomain() }
                    }
                    is StoreReadResponse.Error.Message -> {
                        _syncStatus.value = SyncStatus.OfflineOrError(response.message)
                        storeHolder.persistentCache.get()?.map { it.toDomain() }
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
            storeHolder.store.fresh<RecipeStoreKey, List<Recipe>, Unit>(RecipeStoreKey.All)
            _syncStatus.value = SyncStatus.Idle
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

    override suspend fun saveRecipe(draft: RecipeDraft): Result<Recipe> {
        val previousDtos = storeHolder.persistentCache.get().orEmpty()
        val previousDomain = previousDtos.map { it.toDomain() }
        val tempId = draft.id ?: "temp-recipe-${currentEpochMillis()}-${Random.nextInt(100_000, 999_999)}"
        val nowIso = "local-${currentEpochMillis()}"

        val optimistic = Recipe(
            id = tempId,
            title = draft.title.trim(),
            sourceUrl = draft.sourceUrl?.trim()?.takeIf { it.isNotEmpty() },
            notes = draft.notes?.trim()?.takeIf { it.isNotEmpty() },
            ingredients = draft.ingredients
                .filter { it.name.isNotBlank() }
                .mapIndexed { idx, ing ->
                    RecipeIngredient(
                        id = "temp-ing-$idx",
                        recipeId = tempId,
                        name = ing.name.trim(),
                        amount = ing.amount,
                        unit = ing.unit?.trim()?.takeIf { it.isNotEmpty() },
                        category = ing.category,
                        sortOrder = idx,
                    )
                },
            createdAt = nowIso,
            updatedAt = nowIso,
        )

        val updatedList = listOf(optimistic) + previousDomain.filterNot { it.id == tempId }
        val response = storeHolder.store.write(
            StoreWriteRequest.of(
                key = RecipeStoreKey.Save(tempId, draft),
                value = updatedList,
            ),
        )

        return when (response) {
            is StoreWriteResponse.Success.Typed<*> -> {
                val saved = response.value as? Recipe
                    ?: storeHolder.persistentCache.get()?.firstOrNull()?.toDomain()
                    ?: optimistic
                _syncStatus.value = SyncStatus.Idle
                Result.success(saved)
            }
            is StoreWriteResponse.Success -> {
                val saved = storeHolder.persistentCache.get()?.firstOrNull()?.toDomain() ?: optimistic
                _syncStatus.value = SyncStatus.Idle
                Result.success(saved)
            }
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

    override suspend fun deleteRecipe(recipeId: String): Result<Unit> {
        val previousDtos = storeHolder.persistentCache.get().orEmpty()
        val updatedList = previousDtos.map { it.toDomain() }.filterNot { it.id == recipeId }

        val response = storeHolder.store.write(
            StoreWriteRequest.of(
                key = RecipeStoreKey.Delete(recipeId),
                value = updatedList,
            ),
        )

        return when (response) {
            is StoreWriteResponse.Success -> {
                _syncStatus.value = SyncStatus.Idle
                Result.success(Unit)
            }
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
}
