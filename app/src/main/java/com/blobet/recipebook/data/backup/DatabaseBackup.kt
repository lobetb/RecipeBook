package com.blobet.recipebook.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import com.blobet.recipebook.R
import com.blobet.recipebook.data.local.RecipeDatabase
import com.blobet.recipebook.data.local.entity.toDomainModel
import com.blobet.recipebook.domain.model.Recipe
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Database backup files: writing them (manual backup and daily auto-backup share the same
 * format) and reading them back for a "replace" or "merge" restore.
 *
 * Format: a ZIP holding the database file and, if present, its WAL. Legacy single-file .db
 * backups are still accepted on restore.
 */
@Singleton
class DatabaseBackup @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: RecipeDatabase,
) {

    /** Writes a complete backup ZIP of the live database to [output]. Blocking: call off the main thread. */
    fun writeTo(output: OutputStream) {
        // Fold recent changes from the WAL into the main file first.
        database.openHelper.writableDatabase
            .query("PRAGMA wal_checkpoint(FULL)")
            .use { it.moveToFirst() }

        val dbFile = context.getDatabasePath(DB_NAME)
        if (!dbFile.exists()) {
            throw IllegalStateException(context.getString(R.string.backup_db_not_found))
        }
        val walFile = context.getDatabasePath("$DB_NAME-wal")

        ZipOutputStream(output).use { zipOutput ->
            addFileToZip(zipOutput, dbFile, DB_NAME)
            if (walFile.exists()) addFileToZip(zipOutput, walFile, "$DB_NAME-wal")
        }
    }

    /**
     * Replaces the live database with a backup. The backup is fully validated (and migrated) in a
     * temporary database first, and the current database is kept as a safety copy, so a bad file
     * never leaves the user without their recipes.
     */
    suspend fun replaceDatabaseWith(uri: Uri) {
        val tempName = prepareBackupDatabase(uri)
        val validatedFile = context.getDatabasePath(tempName)
        val dbFile = context.getDatabasePath(DB_NAME)
        val safetyCopy = File(dbFile.parentFile, "$DB_NAME$SAFETY_COPY_SUFFIX")

        try {
            if (database.isOpen) {
                // Fold the WAL into the main file so the safety copy is complete on its own.
                database.openHelper.writableDatabase
                    .query("PRAGMA wal_checkpoint(TRUNCATE)")
                    .use { it.moveToFirst() }
                database.close()
            }

            if (dbFile.exists()) {
                dbFile.copyTo(safetyCopy, overwrite = true)
            }
            deleteSidecarFiles(dbFile)

            try {
                validatedFile.copyTo(dbFile, overwrite = true)
            } catch (e: Exception) {
                if (safetyCopy.exists()) {
                    deleteSidecarFiles(dbFile)
                    safetyCopy.copyTo(dbFile, overwrite = true)
                }
                throw e
            }
        } finally {
            context.deleteDatabase(tempName)
        }
    }

    /** Reads every recipe from a backup without touching the live database (for "merge"). */
    suspend fun readRecipes(uri: Uri): List<Recipe> {
        val tempName = prepareBackupDatabase(uri)
        val backupDb = openBackupRoom(tempName)
        return try {
            backupDb.recipeDao().getAllRecipesOnce().map { it.toDomainModel() }
        } finally {
            backupDb.close()
            context.deleteDatabase(tempName)
        }
    }

    /**
     * Extracts the backup (.zip or legacy .db) into a temporary database, checks that it is an
     * intact RecipeBook database, and opens it once with Room so older schemas get migrated.
     * Returns the temporary database name; the caller must delete it with [Context.deleteDatabase].
     */
    private suspend fun prepareBackupDatabase(uri: Uri): String {
        val tempName = "restore-${System.currentTimeMillis()}"
        val workDir = File(context.cacheDir, tempName)

        try {
            val extracted = extractBackup(uri, workDir)
            validateBackupFile(extracted)
            val tempDbFile = context.getDatabasePath(tempName)
            tempDbFile.parentFile?.mkdirs()
            extracted.copyTo(tempDbFile, overwrite = true)
        } catch (e: Exception) {
            context.deleteDatabase(tempName)
            throw e
        } finally {
            workDir.deleteRecursively()
        }

        var backupDb: RecipeDatabase? = null
        try {
            backupDb = openBackupRoom(tempName)
            // Opening runs migrations and Room's schema check; reading proves the data loads.
            backupDb.recipeDao().getAllRecipesOnce()
            backupDb.openHelper.writableDatabase
                .query("PRAGMA wal_checkpoint(TRUNCATE)")
                .use { it.moveToFirst() }
        } catch (e: Exception) {
            backupDb?.close()
            context.deleteDatabase(tempName)
            throw IllegalStateException(context.getString(R.string.restore_invalid_backup), e)
        }
        backupDb.close()
        return tempName
    }

    private fun openBackupRoom(name: String): RecipeDatabase =
        Room.databaseBuilder(context, RecipeDatabase::class.java, name)
            .addMigrations(*RecipeDatabase.ALL_MIGRATIONS)
            .build()

    /** Copies the backup's database (and WAL, if any) into [dir] and returns the main file. */
    private fun extractBackup(uri: Uri, dir: File): File {
        dir.mkdirs()
        val dbFile = File(dir, DB_NAME)
        val walFile = File(dir, "$DB_NAME-wal")

        val mimeType = context.contentResolver.getType(uri).orEmpty()
        val isZip = mimeType.contains("zip", ignoreCase = true) ||
            uri.toString().lowercase().endsWith(".zip")

        if (isZip) {
            var foundMainDb = false
            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(input).use { zipInput ->
                    while (true) {
                        val entry = zipInput.nextEntry ?: break
                        // The -shm file is a rebuildable index; restoring a stale one is unsafe.
                        val target = when (entry.name) {
                            DB_NAME -> dbFile.also { foundMainDb = true }
                            "$DB_NAME-wal" -> walFile
                            else -> null
                        }
                        if (target != null) {
                            FileOutputStream(target, false).use { output -> zipInput.copyTo(output) }
                        }
                        zipInput.closeEntry()
                    }
                }
            } ?: throw IllegalStateException(context.getString(R.string.restore_cannot_open_source))

            check(foundMainDb) { context.getString(R.string.restore_missing_db_entry) }
        } else {
            // Legacy single-file .db backup support
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dbFile, false).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException(context.getString(R.string.restore_cannot_open_source))
        }
        return dbFile
    }

    /**
     * Opens the extracted file with plain SQLite: folds any WAL into it, then checks integrity,
     * that it has the recipes table, and that its schema version is one this app can open.
     */
    private fun validateBackupFile(dbFile: File) {
        val invalid = IllegalStateException(context.getString(R.string.restore_invalid_backup))
        val db = try {
            SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
        } catch (e: Exception) {
            throw invalid
        }
        try {
            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            val intact = db.rawQuery("PRAGMA quick_check", null).use {
                it.moveToFirst() && it.getString(0).equals("ok", ignoreCase = true)
            }
            val hasRecipesTable = db.rawQuery(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'recipes'",
                null,
            ).use { it.moveToFirst() }
            val version = db.version
            if (!intact || !hasRecipesTable || version < 1 || version > RecipeDatabase.VERSION) {
                throw invalid
            }
        } catch (e: Exception) {
            throw if (e === invalid) e else IllegalStateException(invalid.message, e)
        } finally {
            db.close()
        }
    }

    private fun deleteSidecarFiles(dbFile: File) {
        File(dbFile.path + "-wal").delete()
        File(dbFile.path + "-shm").delete()
        File(dbFile.path + "-journal").delete()
    }

    private fun addFileToZip(zipOutput: ZipOutputStream, file: File, entryName: String) {
        zipOutput.putNextEntry(ZipEntry(entryName))
        FileInputStream(file).use { input -> input.copyTo(zipOutput) }
        zipOutput.closeEntry()
    }

    private companion object {
        const val DB_NAME = RecipeDatabase.NAME
        const val SAFETY_COPY_SUFFIX = ".before-restore"
    }
}
