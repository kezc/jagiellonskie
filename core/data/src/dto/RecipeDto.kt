package com.wojtek.jagiellonskie.data.dto

import com.wojtek.jagiellonskie.domain.model.Recipe
import com.wojtek.jagiellonskie.domain.model.RecipeDraft
import com.wojtek.jagiellonskie.domain.model.RecipeIngredient
import com.wojtek.jagiellonskie.domain.model.RecipeIngredientDraft
import com.wojtek.jagiellonskie.domain.model.ShoppingCategory
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RecipeIngredientDto(
    val id: String,
    @SerialName("recipe_id")
    val recipeId: String,
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val category: String? = null,
    @SerialName("sort_order")
    val sortOrder: Int = 0,
)

@Serializable
data class RecipeDto(
    val id: String,
    val title: String,
    @SerialName("source_url")
    val sourceUrl: String? = null,
    val notes: String? = null,
    @SerialName("created_at")
    val createdAt: String = "",
    @SerialName("updated_at")
    val updatedAt: String = "",
    @SerialName("recipe_ingredients")
    val ingredients: List<RecipeIngredientDto> = emptyList(),
)

@Serializable
data class RecipeUpsertDto(
    val title: String,
    @SerialName("source_url")
    val sourceUrl: String? = null,
    val notes: String? = null,
)

@Serializable
data class RecipeIngredientInsertDto(
    @SerialName("recipe_id")
    val recipeId: String,
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val category: String? = null,
    @SerialName("sort_order")
    val sortOrder: Int,
)

fun RecipeIngredientDto.toDomain(): RecipeIngredient = RecipeIngredient(
    id = id,
    recipeId = recipeId,
    name = name,
    amount = amount,
    unit = unit,
    category = ShoppingCategory.fromKey(category),
    sortOrder = sortOrder,
)

fun RecipeIngredient.toDto(): RecipeIngredientDto = RecipeIngredientDto(
    id = id,
    recipeId = recipeId,
    name = name,
    amount = amount,
    unit = unit,
    category = category?.key,
    sortOrder = sortOrder,
)

fun RecipeDto.toDomain(): Recipe = Recipe(
    id = id,
    title = title,
    sourceUrl = sourceUrl,
    notes = notes,
    ingredients = ingredients.sortedBy { it.sortOrder }.map { it.toDomain() },
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun Recipe.toDto(): RecipeDto = RecipeDto(
    id = id,
    title = title,
    sourceUrl = sourceUrl,
    notes = notes,
    createdAt = createdAt,
    updatedAt = updatedAt,
    ingredients = ingredients.map { it.toDto() },
)

fun RecipeDraft.toUpsertDto(): RecipeUpsertDto = RecipeUpsertDto(
    title = title.trim(),
    sourceUrl = sourceUrl?.trim()?.takeIf { it.isNotEmpty() },
    notes = notes?.trim()?.takeIf { it.isNotEmpty() },
)

fun RecipeIngredientDraft.toInsertDto(recipeId: String, sortOrder: Int): RecipeIngredientInsertDto =
    RecipeIngredientInsertDto(
        recipeId = recipeId,
        name = name.trim(),
        amount = amount,
        unit = unit?.trim()?.takeIf { it.isNotEmpty() },
        category = category?.key,
        sortOrder = sortOrder,
    )
