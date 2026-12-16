package com.wojtek.jagiellonskie.data.remote

import com.wojtek.jagiellonskie.data.dto.ShoppingItemCheckedPatchDto
import com.wojtek.jagiellonskie.data.dto.ShoppingItemDto
import com.wojtek.jagiellonskie.data.dto.toInsertDto
import com.wojtek.jagiellonskie.data.dto.toUpdateDto
import com.wojtek.jagiellonskie.domain.model.NewShoppingItem
import com.wojtek.jagiellonskie.domain.model.ShoppingItem
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order

interface ShoppingRemoteDataSource {
    suspend fun fetchAll(): List<ShoppingItemDto>
    suspend fun insert(item: NewShoppingItem): ShoppingItemDto
    suspend fun insertBatch(items: List<NewShoppingItem>): List<ShoppingItemDto>
    suspend fun setChecked(itemId: String, isChecked: Boolean): ShoppingItemDto
    suspend fun update(item: ShoppingItem): ShoppingItemDto
    suspend fun delete(itemId: String)
    suspend fun clearChecked()
}

class SupabaseShoppingDataSource(
    private val client: SupabaseClient,
) : ShoppingRemoteDataSource {

    override suspend fun fetchAll(): List<ShoppingItemDto> =
        client.from(TABLE)
            .select {
                order("is_checked", Order.ASCENDING)
                order("created_at", Order.DESCENDING)
            }
            .decodeList<ShoppingItemDto>()

    override suspend fun insert(item: NewShoppingItem): ShoppingItemDto =
        client.from(TABLE)
            .insert(item.toInsertDto()) {
                select()
            }
            .decodeSingle<ShoppingItemDto>()

    override suspend fun insertBatch(items: List<NewShoppingItem>): List<ShoppingItemDto> {
        if (items.isEmpty()) return emptyList()
        return client.from(TABLE)
            .insert(items.map { it.toInsertDto() }) {
                select()
            }
            .decodeList<ShoppingItemDto>()
    }

    override suspend fun setChecked(itemId: String, isChecked: Boolean): ShoppingItemDto =
        client.from(TABLE)
            .update(ShoppingItemCheckedPatchDto(isChecked = isChecked)) {
                filter { eq("id", itemId) }
                select()
            }
            .decodeSingle<ShoppingItemDto>()

    override suspend fun update(item: ShoppingItem): ShoppingItemDto =
        client.from(TABLE)
            .update(item.toUpdateDto()) {
                filter { eq("id", item.id) }
                select()
            }
            .decodeSingle<ShoppingItemDto>()

    override suspend fun delete(itemId: String) {
        client.from(TABLE).delete {
            filter { eq("id", itemId) }
        }
    }

    override suspend fun clearChecked() {
        client.from(TABLE).delete {
            filter { eq("is_checked", true) }
        }
    }

    companion object {
        const val TABLE = "shopping_items"
    }
}
