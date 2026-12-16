package com.wojtek.jagiellonskie.data

import com.wojtek.jagiellonskie.data.cache.PersistentKeyValueStore
import com.wojtek.jagiellonskie.data.cache.createPlatformKeyValueStore
import com.wojtek.jagiellonskie.data.realtime.RecipeRealtimeSync
import com.wojtek.jagiellonskie.data.realtime.ShoppingRealtimeSync
import com.wojtek.jagiellonskie.data.remote.RecipeRemoteDataSource
import com.wojtek.jagiellonskie.data.remote.ShoppingRemoteDataSource
import com.wojtek.jagiellonskie.data.remote.SupabaseRecipeDataSource
import com.wojtek.jagiellonskie.data.remote.SupabaseShoppingDataSource
import com.wojtek.jagiellonskie.data.repository.AuthRepositoryImpl
import com.wojtek.jagiellonskie.data.repository.RecipeRepositoryImpl
import com.wojtek.jagiellonskie.data.repository.ShoppingRepositoryImpl
import com.wojtek.jagiellonskie.data.store.RecipeStoreHolder
import com.wojtek.jagiellonskie.data.store.ShoppingStoreHolder
import com.wojtek.jagiellonskie.data.supabase.SupabaseClientProvider
import com.wojtek.jagiellonskie.domain.model.SyncStatus
import com.wojtek.jagiellonskie.domain.repository.AuthRepository
import com.wojtek.jagiellonskie.domain.repository.RecipeRepository
import com.wojtek.jagiellonskie.domain.repository.ShoppingRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.github.jan.supabase.SupabaseClient
import kotlinx.coroutines.flow.MutableStateFlow

@BindingContainer
@ContributesTo(AppScope::class)
object DataProviders {

    @Provides
    @SingleIn(AppScope::class)
    fun provideSupabaseClient(): SupabaseClient = SupabaseClientProvider.client

    @Provides
    @SingleIn(AppScope::class)
    fun providePersistentKeyValueStore(): PersistentKeyValueStore = createPlatformKeyValueStore()

    @Provides
    @SingleIn(AppScope::class)
    fun provideShoppingSyncStatus(): MutableStateFlow<SyncStatus> = MutableStateFlow(SyncStatus.Idle)

    @Provides
    @SingleIn(AppScope::class)
    fun provideShoppingRemoteDataSource(client: SupabaseClient): ShoppingRemoteDataSource =
        SupabaseShoppingDataSource(client)

    @Provides
    @SingleIn(AppScope::class)
    fun provideRecipeRemoteDataSource(client: SupabaseClient): RecipeRemoteDataSource =
        SupabaseRecipeDataSource(client)

    @Provides
    @SingleIn(AppScope::class)
    fun provideShoppingStoreHolder(
        remote: ShoppingRemoteDataSource,
        kvStore: PersistentKeyValueStore,
    ): ShoppingStoreHolder = ShoppingStoreHolder(remote = remote, kvStore = kvStore)

    @Provides
    @SingleIn(AppScope::class)
    fun provideRecipeStoreHolder(
        remote: RecipeRemoteDataSource,
        kvStore: PersistentKeyValueStore,
    ): RecipeStoreHolder = RecipeStoreHolder(remote = remote, kvStore = kvStore)

    @Provides
    @SingleIn(AppScope::class)
    fun provideShoppingRealtimeSync(
        client: SupabaseClient,
        storeHolder: ShoppingStoreHolder,
        syncStatus: MutableStateFlow<SyncStatus>,
    ): ShoppingRealtimeSync = ShoppingRealtimeSync(
        client = client,
        storeHolder = storeHolder,
        syncStatus = syncStatus,
    )

    @Provides
    @SingleIn(AppScope::class)
    fun provideRecipeRealtimeSync(
        client: SupabaseClient,
        recipeRepositoryProvider: () -> RecipeRepository,
    ): RecipeRealtimeSync = RecipeRealtimeSync(
        client = client,
        onRemoteChanged = {
            recipeRepositoryProvider().refresh()
        },
    )

    @Provides
    @SingleIn(AppScope::class)
    fun provideShoppingRepository(
        storeHolder: ShoppingStoreHolder,
        realtimeSync: ShoppingRealtimeSync,
        syncStatus: MutableStateFlow<SyncStatus>,
    ): ShoppingRepository = ShoppingRepositoryImpl(
        storeHolder = storeHolder,
        realtimeSync = realtimeSync,
        _syncStatus = syncStatus,
    )

    @Provides
    @SingleIn(AppScope::class)
    fun provideRecipeRepository(
        storeHolder: RecipeStoreHolder,
        realtimeSync: RecipeRealtimeSync,
    ): RecipeRepository = RecipeRepositoryImpl(
        storeHolder = storeHolder,
        realtimeSync = realtimeSync,
    )

    @Provides
    @SingleIn(AppScope::class)
    fun provideAuthRepository(
        client: SupabaseClient,
        shoppingRealtimeSync: ShoppingRealtimeSync,
        recipeRealtimeSync: RecipeRealtimeSync,
        shoppingStoreHolder: ShoppingStoreHolder,
        recipeStoreHolder: RecipeStoreHolder,
        kvStore: PersistentKeyValueStore,
    ): AuthRepository = AuthRepositoryImpl(
        client = client,
        onSignedOut = {
            shoppingRealtimeSync.stop()
            recipeRealtimeSync.stop()
            shoppingStoreHolder.clearLocalCache()
            recipeStoreHolder.clearLocalCache()
            kvStore.clearAll()
        },
    )
}
