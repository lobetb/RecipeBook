package com.blobet.recipebook.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.blobet.recipebook.data.local.entity.RecipeEntity
import com.blobet.recipebook.data.local.entity.RecipeWithDetails
import kotlinx.coroutines.flow.Flow

@Dao
interface RecipeDao {

    @Transaction
    @Query("SELECT * FROM recipes ORDER BY updatedAt DESC")
    fun getAllRecipes(): Flow<List<RecipeWithDetails>>

    @Transaction
    @Query("SELECT * FROM recipes WHERE isFavorite = 1 ORDER BY updatedAt DESC")
    fun getFavoriteRecipes(): Flow<List<RecipeWithDetails>>

    /** Matches the title, the description, or any ingredient name. */
    @Transaction
    @Query("""
        SELECT * FROM recipes
        WHERE title LIKE '%' || :query || '%'
        OR description LIKE '%' || :query || '%'
        OR EXISTS (
            SELECT 1 FROM ingredients i
            WHERE i.recipeId = recipes.id AND i.name LIKE '%' || :query || '%'
        )
        ORDER BY updatedAt DESC
    """)
    fun searchRecipes(query: String): Flow<List<RecipeWithDetails>>

    @Transaction
    @Query("""
        SELECT DISTINCT r.* FROM recipes r
        INNER JOIN recipe_tag_cross_ref rtc ON r.id = rtc.recipeId
        WHERE rtc.tagId IN (:tagIds)
        ORDER BY r.updatedAt DESC
    """)
    fun getRecipesByTags(tagIds: List<Long>): Flow<List<RecipeWithDetails>>

    @Transaction
    @Query("SELECT * FROM recipes WHERE id = :id")
    fun getRecipeById(id: Long): Flow<RecipeWithDetails?>

    @Transaction
    @Query("SELECT * FROM recipes WHERE id = :id")
    suspend fun getRecipeByIdOnce(id: Long): RecipeWithDetails?

    @Transaction
    @Query("SELECT * FROM recipes ORDER BY id ASC")
    suspend fun getAllRecipesOnce(): List<RecipeWithDetails>

    @Transaction
    @Query(
        """
        SELECT * FROM recipes
        WHERE sourceUrl IS NOT NULL
          AND TRIM(sourceUrl) != ''
          AND LOWER(TRIM(sourceUrl)) = LOWER(TRIM(:sourceUrl))
        LIMIT 1
        """
    )
    suspend fun getRecipeBySourceUrlOnce(sourceUrl: String): RecipeWithDetails?

    @Transaction
    @Query(
        """
        SELECT * FROM recipes
        WHERE LOWER(TRIM(title)) = LOWER(TRIM(:title))
        LIMIT 1
        """
    )
    suspend fun getRecipeByTitleOnce(title: String): RecipeWithDetails?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecipe(recipe: RecipeEntity): Long

    @Update
    suspend fun updateRecipe(recipe: RecipeEntity)

    @Delete
    suspend fun deleteRecipe(recipe: RecipeEntity)

    @Query("DELETE FROM recipes WHERE id = :id")
    suspend fun deleteRecipeById(id: Long)

    @Query("UPDATE recipes SET isFavorite = :isFavorite, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateFavoriteStatus(id: Long, isFavorite: Boolean, updatedAt: Long = System.currentTimeMillis())
}
