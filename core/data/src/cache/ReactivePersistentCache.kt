package com.wojtek.jagiellonskie.data.cache

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * Reactive, mutex-protected single-key persistent cache backing Store5's SourceOfTruth.
 * Loads persisted JSON lazily on first read/mutation and emits all updates via StateFlow.
 */
class ReactivePersistentCache<T : Any>(
    private val storageKey: String,
    private val serializer: KSerializer<T>,
    private val kvStore: PersistentKeyValueStore,
    private val json: Json = DefaultCacheJson,
) {
    private val mutex = Mutex()
    private val state = MutableStateFlow<T?>(null)
    private var loadedFromDisk = false

    fun observe(): Flow<T?> = state.onStart {
        ensureLoaded()
    }

    suspend fun get(): T? {
        ensureLoaded()
        return state.value
    }

    suspend fun set(value: T) {
        mutex.withLock {
            loadedFromDisk = true
            state.value = value
            kvStore.putString(storageKey, json.encodeToString(serializer, value))
        }
    }

    suspend fun update(defaultValue: T, transform: (T) -> T): T {
        ensureLoaded()
        return mutex.withLock {
            val current = state.value ?: defaultValue
            val updated = transform(current)
            state.value = updated
            kvStore.putString(storageKey, json.encodeToString(serializer, updated))
            updated
        }
    }

    suspend fun clear() {
        mutex.withLock {
            loadedFromDisk = true
            state.value = null
            kvStore.remove(storageKey)
        }
    }

    private suspend fun ensureLoaded() {
        if (loadedFromDisk) return
        mutex.withLock {
            if (loadedFromDisk) return
            val raw = kvStore.getString(storageKey)
            state.value = raw?.let {
                runCatching { json.decodeFromString(serializer, it) }.getOrNull()
            }
            loadedFromDisk = true
        }
    }

    companion object {
        val DefaultCacheJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
