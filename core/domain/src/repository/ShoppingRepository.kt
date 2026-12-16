package com.wojtek.jagiellonskie.domain.repository

import com.wojtek.jagiellonskie.domain.model.NewShoppingItem
import com.wojtek.jagiellonskie.domain.model.ShoppingItem
import com.wojtek.jagiellonskie.domain.model.SyncStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface ShoppingRepository {
    val syncStatus: StateFlow<SyncStatus>

    fun observeItems(): Flow<List<ShoppingItem>>

    suspend fun refresh(): Result<Unit>

    suspend fun startRealtimeSync()

    suspend fun stopRealtimeSync()

    suspend fun addItem(item: NewShoppingItem): Result<Unit>

    suspend fun addItems(items: List<NewShoppingItem>): Result<Unit>

    suspend fun toggleChecked(itemId: String, isChecked: Boolean): Result<Unit>

    suspend fun updateItem(item: ShoppingItem): Result<Unit>

    suspend fun deleteItem(itemId: String): Result<Unit>

    suspend fun clearChecked(): Result<Unit>
}
