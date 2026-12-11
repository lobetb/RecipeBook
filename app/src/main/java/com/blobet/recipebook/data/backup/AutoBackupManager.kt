package com.blobet.recipebook.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AutoBackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val databaseBackup: DatabaseBackup,
) {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false)

    fun hasDirectoryConfigured(): Boolean = !prefs.getString(KEY_TREE_URI, null).isNullOrBlank()

    fun enableWithDirectory(treeUri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            treeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        prefs.edit()
            .putBoolean(KEY_ENABLED, true)
            .putString(KEY_TREE_URI, treeUri.toString())
            .apply()
    }

    fun disable() {
        prefs.edit().putBoolean(KEY_ENABLED, false).apply()
    }

    // Synchronized: a rotation during startup could otherwise start a second run writing the same file.
    @Synchronized
    fun runDailyAutoBackupIfNeeded() {
        if (!isEnabled()) return

        val treeUriString = prefs.getString(KEY_TREE_URI, null) ?: return
        val treeUri = try {
            Uri.parse(treeUriString)
        } catch (_: Exception) {
            return
        }

        val directory = DocumentFile.fromTreeUri(context, treeUri) ?: return
        if (!directory.exists() || !directory.isDirectory) return

        val latest = directory.findFile(LATEST_FILE_NAME)
        if (latest != null && isToday(latest.lastModified())) {
            return
        }

        // Write the new backup to a temporary file first. Only once it is complete do we rotate
        // latest -> previous and promote it, so a failed write never replaces a good backup
        // (and leaves no dated "latest" that would block a retry until tomorrow).
        directory.findFile(TEMP_FILE_NAME)?.delete()
        var temp: DocumentFile? = null
        try {
            temp = directory.createFile("application/zip", TEMP_FILE_NAME)
                ?: throw IllegalStateException("Cannot create auto-backup file")

            context.contentResolver.openOutputStream(temp.uri, "w")?.use { output ->
                databaseBackup.writeTo(output)
            } ?: throw IllegalStateException("Cannot open auto-backup destination")

            rotateBackupFiles(directory)
            if (!moveDocument(directory, temp, LATEST_FILE_NAME)) {
                throw IllegalStateException("Cannot promote auto-backup file")
            }
            temp = null
        } catch (sec: SecurityException) {
            Log.w(TAG, "Auto-backup permission revoked, disabling", sec)
            disable()
        } catch (e: Exception) {
            Log.w(TAG, "Auto-backup failed", e)
        } finally {
            try {
                temp?.delete()
            } catch (_: Exception) {
            }
        }
    }

    /** Moves the current latest backup to the previous slot, dropping the old previous one. */
    private fun rotateBackupFiles(directory: DocumentFile) {
        val latest = directory.findFile(LATEST_FILE_NAME) ?: return
        directory.findFile(PREVIOUS_FILE_NAME)?.delete()
        if (!moveDocument(directory, latest, PREVIOUS_FILE_NAME)) {
            // Could not keep it as "previous"; clear the name so the new backup can take it.
            latest.delete()
        }
    }

    /** Renames [source] to [targetName], falling back to copy + delete for providers that can't rename. */
    private fun moveDocument(directory: DocumentFile, source: DocumentFile, targetName: String): Boolean {
        if (source.renameTo(targetName)) return true
        val copied = copyDocument(directory, source, targetName)
        if (copied) source.delete()
        return copied
    }

    private fun copyDocument(directory: DocumentFile, source: DocumentFile, targetName: String): Boolean {
        val target = directory.createFile("application/zip", targetName) ?: return false
        val copied = try {
            val input = context.contentResolver.openInputStream(source.uri)
            val output = context.contentResolver.openOutputStream(target.uri, "w")
            if (input == null || output == null) {
                input?.close()
                output?.close()
                false
            } else {
                input.use { i -> output.use { o -> i.copyTo(o) } }
                true
            }
        } catch (_: Exception) {
            false
        }
        // Never leave a half-written copy behind under a real backup name.
        if (!copied) target.delete()
        return copied
    }

    private fun isToday(timestamp: Long): Boolean {
        if (timestamp <= 0L) return false
        val day = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
        val today = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(ZoneId.systemDefault()).toLocalDate()
        return day == today
    }

    private companion object {
        private const val TAG = "AutoBackupManager"
        private const val PREFS_NAME = "auto_backup_prefs"
        private const val KEY_ENABLED = "auto_backup_enabled"
        private const val KEY_TREE_URI = "auto_backup_tree_uri"

        private const val LATEST_FILE_NAME = "recipebook-autobackup-latest.zip"
        private const val PREVIOUS_FILE_NAME = "recipebook-autobackup-previous.zip"
        private const val TEMP_FILE_NAME = "recipebook-autobackup-writing.zip"
    }
}
