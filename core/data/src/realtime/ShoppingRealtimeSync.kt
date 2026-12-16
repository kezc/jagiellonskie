package com.wojtek.jagiellonskie.data.realtime

import com.wojtek.jagiellonskie.data.dto.ShoppingItemDto
import com.wojtek.jagiellonskie.data.remote.SupabaseShoppingDataSource
import com.wojtek.jagiellonskie.data.store.ShoppingStoreHolder
import com.wojtek.jagiellonskie.domain.model.SyncStatus
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

class ShoppingRealtimeSync(
    private val client: SupabaseClient,
    private val storeHolder: ShoppingStoreHolder,
    private val syncStatus: MutableStateFlow<SyncStatus>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val mutex = Mutex()
    private var activeChannel: RealtimeChannel? = null
    private var collectJob: Job? = null

    suspend fun start() = mutex.withLock {
        if (activeChannel != null) return@withLock

        runCatching {
            val channel = client.channel("shopping-items-realtime")
            val changes = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = SupabaseShoppingDataSource.TABLE
            }

            collectJob = changes
                .onEach { action ->
                    when (action) {
                        is PostgresAction.Insert -> {
                            val record = action.decodeRecord<ShoppingItemDto>()
                            storeHolder.applyRealtimeUpsert(record)
                        }
                        is PostgresAction.Update -> {
                            val record = action.decodeRecord<ShoppingItemDto>()
                            storeHolder.applyRealtimeUpsert(record)
                        }
                        is PostgresAction.Delete -> {
                            val deletedId = action.oldRecord["id"]?.jsonPrimitive?.contentOrNull
                            if (deletedId != null) {
                                storeHolder.applyRealtimeDelete(deletedId)
                            }
                        }
                        is PostgresAction.Select -> Unit
                    }
                }
                .catch { error ->
                    syncStatus.value = SyncStatus.OfflineOrError(error.message)
                }
                .launchIn(scope)

            channel.subscribe(blockUntilSubscribed = true)
            activeChannel = channel
            syncStatus.value = SyncStatus.Live
        }.onFailure { error ->
            collectJob?.cancel()
            collectJob = null
            activeChannel = null
            syncStatus.value = SyncStatus.OfflineOrError(error.message)
        }
    }

    suspend fun stop() = mutex.withLock {
        collectJob?.cancel()
        collectJob = null
        val channel = activeChannel
        activeChannel = null
        if (channel != null) {
            try {
                channel.unsubscribe()
                client.realtime.removeChannel(channel)
            } catch (_: Throwable) {
            }
        }
    }
}
