package com.wojtek.jagiellonskie.data.realtime

import com.wojtek.jagiellonskie.data.remote.SupabaseRecipeDataSource
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Listens for remote recipe and ingredient changes on Supabase Realtime and triggers
 * a debounced refresh so both tables are fetched together consistently.
 */
class RecipeRealtimeSync(
    private val client: SupabaseClient,
    private val onRemoteChanged: suspend () -> Unit,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val mutex = Mutex()
    private var activeChannel: RealtimeChannel? = null
    private var collectJob: Job? = null
    private var debounceJob: Job? = null

    suspend fun start() = mutex.withLock {
        if (activeChannel != null) return@withLock

        runCatching {
            val channel = client.channel("recipes-realtime")
            val recipeChanges = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = SupabaseRecipeDataSource.RECIPES_TABLE
            }
            val ingredientChanges = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = SupabaseRecipeDataSource.INGREDIENTS_TABLE
            }

            collectJob = merge(recipeChanges, ingredientChanges)
                .onEach {
                    debounceJob?.cancel()
                    debounceJob = scope.launch {
                        delay(350)
                        onRemoteChanged()
                    }
                }
                .catch { /* Recipe list will resync on next refresh/resume */ }
                .launchIn(scope)

            channel.subscribe(blockUntilSubscribed = true)
            activeChannel = channel
        }.onFailure {
            collectJob?.cancel()
            collectJob = null
            activeChannel = null
        }
    }

    suspend fun stop() = mutex.withLock {
        debounceJob?.cancel()
        debounceJob = null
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
