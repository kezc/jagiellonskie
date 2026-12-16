package com.wojtek.jagiellonskie.data.store

import com.wojtek.jagiellonskie.data.cache.PersistentBookkeeper
import com.wojtek.jagiellonskie.data.cache.PersistentKeyValueStore
import com.wojtek.jagiellonskie.data.cache.ReactivePersistentCache
import com.wojtek.jagiellonskie.data.dto.RecipeDto
import com.wojtek.jagiellonskie.data.dto.toDomain
import com.wojtek.jagiellonskie.data.dto.toDto
import com.wojtek.jagiellonskie.data.remote.RecipeRemoteDataSource
import com.wojtek.jagiellonskie.domain.model.Recipe
import com.wojtek.jagiellonskie.domain.model.RecipeDraft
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

sealed interface RecipeStoreKey {
    data object All : RecipeStoreKey
    data class Save(val tempId: String, val draft: RecipeDraft) : RecipeStoreKey
    data class Delete(val recipeId: String) : RecipeStoreKey
}

@OptIn(ExperimentalStoreApi::class)
class RecipeStoreHolder(
    private val remote: RecipeRemoteDataSource,
    kvStore: PersistentKeyValueStore,
) {
    val persistentCache = ReactivePersistentCache(
        storageKey = "recipes_v1",
        serializer = ListSerializer(RecipeDto.serializer()),
        kvStore = kvStore,
    )

    private val bookkeeper = PersistentBookkeeper<RecipeStoreKey>(
        storageKey = "recipes_bookkeeper_v1",
        keyEncoder = { key ->
            when (key) {
                RecipeStoreKey.All -> "all"
                is RecipeStoreKey.Save -> "save:${key.draft.id ?: key.tempId}"
                is RecipeStoreKey.Delete -> "delete:${key.recipeId}"
            }
        },
        kvStore = kvStore,
    )

    val store: MutableStore<RecipeStoreKey, List<Recipe>> =
        MutableStoreBuilder.from(
            fetcher = Fetcher.of { _: RecipeStoreKey ->
                remote.fetchAll()
            },
            sourceOfTruth = SourceOfTruth.of(
                reader = { _: RecipeStoreKey ->
                    persistentCache.observe().map { dtos ->
                        dtos?.map { it.toDomain() }?.sortedByDescending { it.updatedAt }
                    }
                },
                writer = { _: RecipeStoreKey, local: List<RecipeDto> ->
                    persistentCache.set(local)
                },
                delete = { _: RecipeStoreKey ->
                    persistentCache.clear()
                },
                deleteAll = {
                    persistentCache.clear()
                },
            ),
            converter = Converter.Builder<List<RecipeDto>, List<RecipeDto>, List<Recipe>>()
                .fromNetworkToLocal { network -> network }
                .fromOutputToLocal { output -> output.map { it.toDto() } }
                .build(),
        ).build(
            updater = Updater.by(
                post = { key: RecipeStoreKey, _: List<Recipe> ->
                    runCatching {
                        when (key) {
                            RecipeStoreKey.All -> Unit
                            is RecipeStoreKey.Save -> {
                                val saved = remote.save(key.draft)
                                reconcileSaved(key.tempId, saved)
                                saved.toDomain()
                            }
                            is RecipeStoreKey.Delete -> {
                                remote.delete(key.recipeId)
                                persistentCache.update(emptyList()) { current ->
                                    current.filterNot { it.id == key.recipeId }
                                }
                                Unit
                            }
                        }
                    }.fold(
                        onSuccess = { payload -> UpdaterResult.Success.Typed(payload) },
                        onFailure = { throwable -> UpdaterResult.Error.Exception(throwable) },
                    )
                },
            ),
            bookkeeper = bookkeeper.asStoreBookkeeper(),
        )

    suspend fun clearLocalCache() {
        persistentCache.clear()
        bookkeeper.asStoreBookkeeper().clearAll()
    }

    private suspend fun reconcileSaved(tempId: String, saved: RecipeDto) {
        persistentCache.update(emptyList()) { current ->
            val withoutTempAndDup = current.filterNot { it.id == tempId || it.id == saved.id }
            listOf(saved) + withoutTempAndDup
        }
    }
}
