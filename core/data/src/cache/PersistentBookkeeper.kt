package com.wojtek.jagiellonskie.data.cache

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.mobilenativefoundation.store.store5.Bookkeeper

/**
 * Persistent Store5 Bookkeeper storing last-failed-sync timestamps in [PersistentKeyValueStore].
 */
class PersistentBookkeeper<Key : Any>(
    private val storageKey: String,
    private val keyEncoder: (Key) -> String,
    private val kvStore: PersistentKeyValueStore,
    private val json: Json = ReactivePersistentCache.DefaultCacheJson,
) {
    private val mutex = Mutex()
    private val serializer = MapSerializer(String.serializer(), Long.serializer())
    private var entries: MutableMap<String, Long>? = null

    fun asStoreBookkeeper(): Bookkeeper<Key> = Bookkeeper.by(
        getLastFailedSync = { key ->
            mutex.withLock {
                ensureLoaded()[keyEncoder(key)]
            }
        },
        setLastFailedSync = { key, timestamp ->
            mutex.withLock {
                val map = ensureLoaded()
                map[keyEncoder(key)] = timestamp
                persist(map)
                true
            }
        },
        clear = { key ->
            mutex.withLock {
                val map = ensureLoaded()
                val removed = map.remove(keyEncoder(key)) != null
                if (removed) persist(map)
                true
            }
        },
        clearAll = {
            mutex.withLock {
                entries = mutableMapOf()
                kvStore.remove(storageKey)
                true
            }
        },
    )

    private suspend fun ensureLoaded(): MutableMap<String, Long> {
        entries?.let { return it }
        val raw = kvStore.getString(storageKey)
        val loaded = raw?.let {
            runCatching { json.decodeFromString(serializer, it).toMutableMap() }.getOrNull()
        } ?: mutableMapOf()
        entries = loaded
        return loaded
    }

    private suspend fun persist(map: Map<String, Long>) {
        kvStore.putString(storageKey, json.encodeToString(serializer, map))
    }
}
