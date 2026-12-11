package com.blobet.recipebook.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Checks every Room migration against the exported schemas in app/schemas/.
 * Run on a device or emulator: ./gradlew connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val dbName = "migration-test"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        RecipeDatabase::class.java,
    )

    @Test
    fun migrate1To2_keepsRecipesAndAddsShoppingList() {
        helper.createDatabase(dbName, 1).apply {
            execSQL(
                """
                INSERT INTO recipes (id, title, description, servings, instructions, isFavorite, createdAt, updatedAt)
                VALUES (1, 'Cake au citron', 'Moelleux', 6, '[]', 1, 1000, 2000)
                """.trimIndent()
            )
            execSQL("INSERT INTO ingredients (recipeId, name, quantity, unit, orderIndex) VALUES (1, 'farine', 150, 'g', 0)")
            close()
        }

        // Validates the migrated schema against 2.json (tables, columns, indices).
        val db = helper.runMigrationsAndValidate(dbName, 2, true, *RecipeDatabase.ALL_MIGRATIONS)

        db.query("SELECT title, isFavorite FROM recipes WHERE id = 1").use { cursor ->
            cursor.moveToFirst()
            assertEquals("Cake au citron", cursor.getString(0))
            assertEquals(1, cursor.getInt(1))
        }
        db.query("SELECT COUNT(*) FROM ingredients WHERE recipeId = 1").use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM shopping_list_items").use { cursor ->
            cursor.moveToFirst()
            assertEquals(0, cursor.getInt(0))
        }
        db.close()
    }

    @Test
    fun oldestDatabase_opensWithCurrentRoomSetup() {
        helper.createDatabase(dbName, 1).close()

        // Same builder setup as the app (AppModule): fails if any migration is missing.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.databaseBuilder(context, RecipeDatabase::class.java, dbName)
            .addMigrations(*RecipeDatabase.ALL_MIGRATIONS)
            .build()
        try {
            database.openHelper.writableDatabase
        } finally {
            database.close()
        }
    }
}
