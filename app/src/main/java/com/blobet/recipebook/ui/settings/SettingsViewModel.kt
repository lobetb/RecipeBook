package com.blobet.recipebook.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blobet.recipebook.R
import com.blobet.recipebook.data.backup.AutoBackupManager
import com.blobet.recipebook.data.backup.DatabaseBackup
import com.blobet.recipebook.data.repository.RecipeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class RestoreMode {
    REPLACE,
    MERGE,
}

data class SettingsUiState(
    val isBackingUp: Boolean = false,
    val isRestoring: Boolean = false,
    val autoBackupEnabled: Boolean = false,
    val autoBackupHasDirectory: Boolean = false,
    val canRestartApp: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val databaseBackup: DatabaseBackup,
    private val recipeRepository: RecipeRepository,
    private val autoBackupManager: AutoBackupManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            autoBackupEnabled = autoBackupManager.isEnabled(),
            autoBackupHasDirectory = autoBackupManager.hasDirectoryConfigured(),
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    fun backupDatabaseToUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBackingUp = true, message = null, canRestartApp = false) }

            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "w")?.use { output ->
                        databaseBackup.writeTo(output)
                    } ?: throw IllegalStateException(context.getString(R.string.backup_cannot_open_destination))
                }

                _uiState.update { it.copy(isBackingUp = false, message = context.getString(R.string.backup_success)) }
            } catch (e: Exception) {
                val reason = e.message ?: e.javaClass.simpleName
                _uiState.update {
                    it.copy(
                        isBackingUp = false,
                        message = context.getString(R.string.backup_failed, reason),
                    )
                }
            }
        }
    }

    fun restoreDatabaseFromUri(uri: Uri, mode: RestoreMode) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRestoring = true, message = null, canRestartApp = false) }

            try {
                when (mode) {
                    RestoreMode.REPLACE -> {
                        withContext(Dispatchers.IO) { databaseBackup.replaceDatabaseWith(uri) }
                        _uiState.update {
                            it.copy(
                                isRestoring = false,
                                canRestartApp = true,
                                message = context.getString(R.string.restore_success_restart_required),
                            )
                        }
                    }
                    RestoreMode.MERGE -> {
                        val result = withContext(Dispatchers.IO) { mergeBackupIntoCurrentDatabase(uri) }
                        _uiState.update {
                            it.copy(
                                isRestoring = false,
                                canRestartApp = false,
                                message = context.getString(
                                    R.string.restore_merge_success,
                                    result.importedCount,
                                    result.skippedDuplicates,
                                ),
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                val reason = e.message ?: e.javaClass.simpleName
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        message = context.getString(R.string.restore_failed, reason),
                    )
                }
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun clearRestartFlag() {
        _uiState.update { it.copy(canRestartApp = false) }
    }

    fun enableAutoBackup(treeUri: Uri) {
        try {
            autoBackupManager.enableWithDirectory(treeUri)
            _uiState.update {
                it.copy(
                    autoBackupEnabled = true,
                    autoBackupHasDirectory = true,
                    message = context.getString(R.string.auto_backup_enabled_success),
                )
            }
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    autoBackupEnabled = false,
                    message = context.getString(
                        R.string.auto_backup_failed,
                        e.message ?: e.javaClass.simpleName,
                    ),
                )
            }
        }
    }

    fun disableAutoBackup() {
        autoBackupManager.disable()
        _uiState.update {
            it.copy(
                autoBackupEnabled = false,
                message = context.getString(R.string.auto_backup_disabled),
            )
        }
    }

    private data class MergeResult(
        val importedCount: Int,
        val skippedDuplicates: Int,
    )

    private suspend fun mergeBackupIntoCurrentDatabase(uri: Uri): MergeResult {
        val importedRecipes = databaseBackup.readRecipes(uri)
        var imported = 0
        var skipped = 0

        for (recipe in importedRecipes) {
            val duplicate = recipeRepository.findDuplicateForImport(recipe.sourceUrl, recipe.title)
            if (duplicate != null) {
                skipped++
                continue
            }

            val importReadyRecipe = recipe.copy(
                id = 0L,
                tags = recipe.tags.map { it.copy(id = 0L) },
            )

            recipeRepository.saveRecipe(importReadyRecipe)
            imported++
        }

        return MergeResult(importedCount = imported, skippedDuplicates = skipped)
    }
}
