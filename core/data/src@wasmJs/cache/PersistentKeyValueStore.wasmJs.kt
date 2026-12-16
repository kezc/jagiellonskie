package com.wojtek.jagiellonskie.data.cache

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@JsFun("(key) => { try { return globalThis.localStorage ? globalThis.localStorage.getItem(key) : null; } catch (e) { return null; } }")
private external fun jsLocalStorageGet(key: String): String?

@JsFun("(key, value) => { try { if (globalThis.localStorage) globalThis.localStorage.setItem(key, value); } catch (e) {} }")
private external fun jsLocalStorageSet(key: String, value: String)

@JsFun("(key) => { try { if (globalThis.localStorage) globalThis.localStorage.removeItem(key); } catch (e) {} }")
private external fun jsLocalStorageRemove(key: String)

@JsFun("(prefix) => { try { const ls = globalThis.localStorage; if (!ls) return; const keys = []; for (let i = 0; i < ls.length; i++) { const k = ls.key(i); if (k && k.startsWith(prefix)) keys.push(k); } keys.forEach(k => ls.removeItem(k)); } catch (e) {} }")
private external fun jsLocalStorageClearPrefix(prefix: String)

@JsFun("() => Date.now()")
private external fun jsDateNow(): Double

private class WasmLocalStorageKeyValueStore : PersistentKeyValueStore {
    private val prefix = "jagiellonskie_cache_"
    private val mutex = Mutex()

    override suspend fun getString(key: String): String? = mutex.withLock {
        jsLocalStorageGet(prefix + key)
    }

    override suspend fun putString(key: String, value: String) = mutex.withLock {
        jsLocalStorageSet(prefix + key, value)
    }

    override suspend fun remove(key: String) = mutex.withLock {
        jsLocalStorageRemove(prefix + key)
    }

    override suspend fun clearAll() = mutex.withLock {
        jsLocalStorageClearPrefix(prefix)
    }
}

actual fun createPlatformKeyValueStore(): PersistentKeyValueStore = WasmLocalStorageKeyValueStore()

actual fun currentEpochMillis(): Long = jsDateNow().toLong()
