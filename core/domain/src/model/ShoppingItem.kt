package com.wojtek.jagiellonskie.domain.model

data class ShoppingItem(
    val id: String,
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val category: ShoppingCategory? = null,
    val isChecked: Boolean = false,
    val sourceRecipeId: String? = null,
    val sourceRecipeTitle: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
)

data class NewShoppingItem(
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val category: ShoppingCategory? = null,
    val sourceRecipeId: String? = null,
    val sourceRecipeTitle: String? = null,
)
