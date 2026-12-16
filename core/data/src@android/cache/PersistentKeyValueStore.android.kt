package com.wojtek.jagiellonskie.data.cache

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

object AndroidCacheStorage {
    @Volatile
    private var cacheDirectory: File? = null

    fun init(context: Context) {
        val dir = File(context.applicationContext.filesDir, "jagiellonskie_cache")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        cacheDirectory = dir
    }

    internal fun requireDirectory(): File? = cacheDirectory
}

private class AndroidFileKeyValueStore : PersistentKeyValueStore {
    private val mutex = Mutex()
    private val fallbackMemory = mutableMapOf<String, String>()

    private fun safeFileName(key: String): String =
        key.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".json"

    override suspend fun getString(key: String): String? = mutex.withLock {
        val dir = AndroidCacheStorage.requireDirectory() ?: return@withLock fallbackMemory[key]
        withContext(Dispatchers.IO) {
            val file = File(dir, safeFileName(key))
            if (file.exists()) file.readText(Charsets.UTF_8) else null
        }
    }

    override suspend fun putString(key: String, value: String) = mutex.withLock {
        val dir = AndroidCacheStorage.requireDirectory()
        if (dir == null) {
            fallbackMemory[key] = value
            return@withLock
        }
        withContext(Dispatchers.IO) {
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, safeFileName(key))
            val tmp = File(dir, "${safeFileName(key)}.tmp")
            tmp.writeText(value, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(value, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    override suspend fun remove(key: String) = mutex.withLock {
        val dir = AndroidCacheStorage.requireDirectory()
        if (dir == null) {
            fallbackMemory.remove(key)
            return@withLock
        }
        withContext(Dispatchers.IO) {
            File(dir, safeFileName(key)).delete()
        }
        Unit
    }

    override suspend fun clearAll() = mutex.withLock {
        fallbackMemory.clear()
        val dir = AndroidCacheStorage.requireDirectory() ?: return@withLock
        withContext(Dispatchers.IO) {
            dir.listFiles()?.forEach { it.delete() }
        }
        Unit
    }
}

actual fun createPlatformKeyValueStore(): PersistentKeyValueStore = AndroidFileKeyValueStore()

actual fun currentEpochMillis(): Long = System.currentTimeMillis()
