package com.wojtek.jagiellonskie.data.remote

import com.wojtek.jagiellonskie.data.dto.RecipeDto
import com.wojtek.jagiellonskie.data.dto.RecipeIngredientDto
import com.wojtek.jagiellonskie.data.dto.toInsertDto
import com.wojtek.jagiellonskie.data.dto.toUpsertDto
import com.wojtek.jagiellonskie.domain.model.RecipeDraft
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order

interface RecipeRemoteDataSource {
    suspend fun fetchAll(): List<RecipeDto>
    suspend fun save(draft: RecipeDraft): RecipeDto
    suspend fun delete(recipeId: String)
}

class SupabaseRecipeDataSource(
    private val client: SupabaseClient,
) : RecipeRemoteDataSource {

    override suspend fun fetchAll(): List<RecipeDto> =
        client.from(RECIPES_TABLE)
            .select(Columns.raw("*, $INGREDIENTS_TABLE(*)")) {
                order("updated_at", Order.DESCENDING)
            }
            .decodeList<RecipeDto>()

    override suspend fun save(draft: RecipeDraft): RecipeDto {
        val savedRecipe: RecipeDto = if (draft.id.isNullOrBlank()) {
            client.from(RECIPES_TABLE)
                .insert(draft.toUpsertDto()) {
                    select()
                }
                .decodeSingle<RecipeDto>()
        } else {
            client.from(RECIPES_TABLE)
                .update(draft.toUpsertDto()) {
                    filter { eq("id", draft.id!!) }
                    select()
                }
                .decodeSingle<RecipeDto>()
        }

        // Replace recipe ingredients cleanly in sort order
        if (!draft.id.isNullOrBlank()) {
            client.from(INGREDIENTS_TABLE).delete {
                filter { eq("recipe_id", savedRecipe.id) }
            }
        }

        val cleanIngredients = draft.ingredients
            .filter { it.name.isNotBlank() }
            .mapIndexed { index, item -> item.toInsertDto(savedRecipe.id, index) }

        val savedIngredients: List<RecipeIngredientDto> = if (cleanIngredients.isNotEmpty()) {
            client.from(INGREDIENTS_TABLE)
                .insert(cleanIngredients) {
                    select()
                }
                .decodeList<RecipeIngredientDto>()
        } else {
            emptyList()
        }

        return savedRecipe.copy(ingredients = savedIngredients)
    }

    override suspend fun delete(recipeId: String) {
        client.from(RECIPES_TABLE).delete {
            filter { eq("id", recipeId) }
        }
    }

    companion object {
        const val RECIPES_TABLE = "recipes"
        const val INGREDIENTS_TABLE = "recipe_ingredients"
    }
}
