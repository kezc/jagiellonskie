package com.wojtek.jagiellonskie.domain.model

data class Recipe(
    val id: String,
    val title: String,
    val sourceUrl: String? = null,
    val notes: String? = null,
    val ingredients: List<RecipeIngredient> = emptyList(),
    val createdAt: String = "",
    val updatedAt: String = "",
)

data class RecipeIngredient(
    val id: String,
    val recipeId: String,
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val category: ShoppingCategory? = null,
    val sortOrder: Int = 0,
)

data class RecipeDraft(
    val id: String? = null,
    val title: String,
    val sourceUrl: String? = null,
    val notes: String? = null,
    val ingredients: List<RecipeIngredientDraft> = emptyList(),
)

data class RecipeIngredientDraft(
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val category: ShoppingCategory? = null,
)

enum class RecipeLinkKind {
    YOUTUBE,
    WEB,
}

data class RecipeLinkInfo(
    val normalizedUrl: String,
    val displayHost: String,
    val kind: RecipeLinkKind,
)
