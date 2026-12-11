package com.blobet.recipebook.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.blobet.recipebook.data.local.dao.IngredientDao
import com.blobet.recipebook.data.local.dao.RecipeDao
import com.blobet.recipebook.data.local.dao.ShoppingListDao
import com.blobet.recipebook.data.local.dao.TagDao
import com.blobet.recipebook.data.local.entity.IngredientEntity
import com.blobet.recipebook.data.local.entity.RecipeEntity
import com.blobet.recipebook.data.local.entity.RecipeTagCrossRef
import com.blobet.recipebook.data.local.entity.ShoppingListItemEntity
import com.blobet.recipebook.data.local.entity.TagEntity

@Database(
    entities = [
        RecipeEntity::class,
        IngredientEntity::class,
        TagEntity::class,
        RecipeTagCrossRef::class,
        ShoppingListItemEntity::class,
    ],
    version = RecipeDatabase.VERSION,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class RecipeDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao
    abstract fun ingredientDao(): IngredientDao
    abstract fun tagDao(): TagDao
    abstract fun shoppingListDao(): ShoppingListDao

    companion object {
        const val VERSION = 2
        const val NAME = "recipe_database"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                        CREATE TABLE IF NOT EXISTS shopping_list_items (
                            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            name TEXT NOT NULL,
                            normalizedName TEXT NOT NULL,
                            quantity REAL,
                            unit TEXT,
                            normalizedUnit TEXT NOT NULL,
                            isChecked INTEGER NOT NULL DEFAULT 0,
                            sourceRecipeId INTEGER,
                            sourceRecipeTitle TEXT,
                            createdAt INTEGER NOT NULL,
                            updatedAt INTEGER NOT NULL
                        )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                        CREATE INDEX IF NOT EXISTS index_shopping_list_items_normalizedName_normalizedUnit
                        ON shopping_list_items (normalizedName, normalizedUnit)
                    """.trimIndent()
                )
            }
        }

        /** Every migration, shared by the app database and backups opened for restore/merge. */
        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)
    }
}
