package com.wojtek.jagiellonskie.data.dto

import com.wojtek.jagiellonskie.domain.model.NewShoppingItem
import com.wojtek.jagiellonskie.domain.model.ShoppingCategory
import com.wojtek.jagiellonskie.domain.model.ShoppingItem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ShoppingItemDto(
    val id: String,
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val category: String? = null,
    @SerialName("is_checked")
    val isChecked: Boolean = false,
    @SerialName("source_recipe_id")
    val sourceRecipeId: String? = null,
    @SerialName("source_recipe_title")
    val sourceRecipeTitle: String? = null,
    @SerialName("created_at")
    val createdAt: String = "",
    @SerialName("updated_at")
    val updatedAt: String = "",
)

@Serializable
data class ShoppingItemInsertDto(
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val category: String? = null,
    @SerialName("is_checked")
    val isChecked: Boolean = false,
    @SerialName("source_recipe_id")
    val sourceRecipeId: String? = null,
    @SerialName("source_recipe_title")
    val sourceRecipeTitle: String? = null,
)

@Serializable
data class ShoppingItemUpdateDto(
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val category: String? = null,
    @SerialName("is_checked")
    val isChecked: Boolean,
)

@Serializable
data class ShoppingItemCheckedPatchDto(
    @SerialName("is_checked")
    val isChecked: Boolean,
)

fun ShoppingItemDto.toDomain(): ShoppingItem = ShoppingItem(
    id = id,
    name = name,
    amount = amount,
    unit = unit,
    category = ShoppingCategory.fromKey(category),
    isChecked = isChecked,
    sourceRecipeId = sourceRecipeId,
    sourceRecipeTitle = sourceRecipeTitle,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun ShoppingItem.toDto(): ShoppingItemDto = ShoppingItemDto(
    id = id,
    name = name,
    amount = amount,
    unit = unit,
    category = category?.key,
    isChecked = isChecked,
    sourceRecipeId = sourceRecipeId,
    sourceRecipeTitle = sourceRecipeTitle,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun NewShoppingItem.toInsertDto(): ShoppingItemInsertDto = ShoppingItemInsertDto(
    name = name.trim(),
    amount = amount,
    unit = unit?.trim()?.takeIf { it.isNotEmpty() },
    category = category?.key,
    isChecked = false,
    sourceRecipeId = sourceRecipeId,
    sourceRecipeTitle = sourceRecipeTitle,
)

fun ShoppingItem.toUpdateDto(): ShoppingItemUpdateDto = ShoppingItemUpdateDto(
    name = name.trim(),
    amount = amount,
    unit = unit?.trim()?.takeIf { it.isNotEmpty() },
    category = category?.key,
    isChecked = isChecked,
)
