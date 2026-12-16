package com.wojtek.jagiellonskie.data.cache

interface PersistentKeyValueStore {
    suspend fun getString(key: String): String?
    suspend fun putString(key: String, value: String)
    suspend fun remove(key: String)
    suspend fun clearAll()
}

expect fun createPlatformKeyValueStore(): PersistentKeyValueStore

expect fun currentEpochMillis(): Long
