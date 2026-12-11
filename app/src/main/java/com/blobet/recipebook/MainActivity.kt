package com.blobet.recipebook

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.blobet.recipebook.data.backup.AutoBackupManager
import com.blobet.recipebook.ui.navigation.NavGraph
import com.blobet.recipebook.ui.theme.RecipeBookTheme
import com.blobet.recipebook.ui.tutorial.TutorialPrefs
import com.blobet.recipebook.util.RecipeShareCodec
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject
    lateinit var autoBackupManager: AutoBackupManager

    @Inject
    lateinit var tutorialPrefs: TutorialPrefs

    private var sharedText by mutableStateOf<String?>(null)
    private var sharedRecipePayloadJson by mutableStateOf<String?>(null)
    private val urlRegex = Regex("""https?://[^\s]+""", RegexOption.IGNORE_CASE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only handle the launch intent once: after a rotation or process restore the activity is
        // recreated with the same intent, and re-handling it would re-open the import screen.
        // Relaunching from Recents also replays the original share intent.
        val launchedFromHistory =
            (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (savedInstanceState == null && !launchedFromHistory) {
            handleShareIntent(intent)
        }
        CoroutineScope(Dispatchers.IO).launch {
            autoBackupManager.runDailyAutoBackupIfNeeded()
        }

        setContent {
            RecipeBookTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    NavGraph(
                        sharedText = sharedText,
                        sharedRecipePayloadJson = sharedRecipePayloadJson,
                        tutorialPrefs = tutorialPrefs,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    /**
     * Reads what was shared or opened. Shared files are read on a background thread (with a size
     * cap) so a large or slow file can't freeze the app; the result is applied on the main thread.
     */
    private fun handleShareIntent(intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE && action != Intent.ACTION_VIEW) {
            return
        }

        lifecycleScope.launch {
            val incoming = withContext(Dispatchers.IO) { readIncomingShare(intent, action) }
            when (incoming) {
                is IncomingShare.RecipePayload -> sharedRecipePayloadJson = incoming.json
                is IncomingShare.Text -> sharedText = incoming.text
                null -> Unit
            }
        }
    }

    private sealed interface IncomingShare {
        data class RecipePayload(val json: String) : IncomingShare
        data class Text(val text: String) : IncomingShare
    }

    /** Runs on Dispatchers.IO. A shared RecipeBook file wins over any text in the same intent. */
    private fun readIncomingShare(intent: Intent, action: String): IncomingShare? {
        val candidateUris = when (action) {
            Intent.ACTION_SEND -> listOfNotNull(
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri,
            )
            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> listOfNotNull(intent.data)
        }
        candidateUris.firstNotNullOfOrNull { readValidatedRecipePayload(it) }?.let {
            return IncomingShare.RecipePayload(it)
        }

        val text = if (action == Intent.ACTION_VIEW) intent.dataString else extractSharedText(intent)
        return text?.takeIf { it.isNotBlank() }?.let { IncomingShare.Text(it) }
    }

    private fun extractSharedText(intent: Intent): String? {
        intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.let { text ->
            if (text.isNotBlank()) return text
        }

        intent.clipData?.let { clipData ->
            for (i in 0 until clipData.itemCount) {
                val item = clipData.getItemAt(i)
                val rawText = item.text?.toString()
                if (!rawText.isNullOrBlank()) return rawText

                val asText = item.coerceToText(this)?.toString()
                if (!asText.isNullOrBlank()) return asText

                val asUri = item.uri?.toString()
                if (!asUri.isNullOrBlank()) return asUri

                val nestedIntentText = item.intent?.getStringExtra(Intent.EXTRA_TEXT)
                if (!nestedIntentText.isNullOrBlank()) return nestedIntentText
            }
        }

        intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()?.let { subject ->
            if (subject.isNotBlank()) return subject
        }

        // Some apps put the link in a non-standard extra: take the first text extra holding a URL.
        intent.extras?.let { extras ->
            for (key in extras.keySet()) {
                val value = extras.getCharSequence(key)?.toString()
                if (!value.isNullOrBlank() && urlRegex.containsMatchIn(value)) return value
            }
        }

        intent.toUri(0).let { serialized ->
            urlRegex.find(serialized)?.let { return it.value }
        }

        return intent.dataString
    }

    /** Reads at most [MAX_SHARED_FILE_BYTES]; larger files can't be a RecipeBook share and are ignored. */
    private fun readTextFromUri(uri: Uri): String? {
        return try {
            contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(8 * 1024)
                while (true) {
                    val read = input.read(chunk)
                    if (read < 0) break
                    buffer.write(chunk, 0, read)
                    if (buffer.size() > MAX_SHARED_FILE_BYTES) return null
                }
                buffer.toString(Charsets.UTF_8.name())
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readValidatedRecipePayload(uri: Uri): String? {
        val raw = readTextFromUri(uri) ?: return null
        return try {
            RecipeShareCodec.decode(raw)
            raw
        } catch (_: Exception) {
            null
        }
    }

    private companion object {
        const val MAX_SHARED_FILE_BYTES = 1024 * 1024
    }
}
