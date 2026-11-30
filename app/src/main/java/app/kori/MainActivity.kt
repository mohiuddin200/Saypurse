package app.kori

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.kori.core.Kind
import app.kori.data.WavRecorder
import app.kori.ui.ConversationActions
import app.kori.ui.ConversationScreen
import app.kori.ui.ConversationState
import app.kori.ui.SettingsScreen
import app.kori.ui.SetupScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    private val app get() = application as KoriApp
    private val repo get() = app.repo

    private enum class Screen { SETUP, CONVERSATION, SETTINGS }

    private var screen by mutableStateOf(Screen.CONVERSATION)
    private var recordingSeconds by mutableStateOf<Int?>(null)
    private val recorder = WavRecorder()
    private var recordingFile: File? = null
    private var ticker: Job? = null

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (!repo.settings.isSetUp) screen = Screen.SETUP
        setContent { KoriTheme { Root() } }
    }

    override fun onResume() {
        super.onResume()
        if (repo.settings.isSetUp) app.scope.launch { repo.processPending() }
    }

    override fun onStop() {
        super.onStop()
        if (recordingSeconds != null) stopRecording()
    }

    @Composable
    private fun Root() {
        val messages by repo.messages.collectAsState(initial = emptyList())
        val categories by repo.labels(Kind.EXPENSE).collectAsState(initial = emptyList())
        val sources by repo.labels(Kind.INCOME).collectAsState(initial = emptyList())
        val busy by repo.busy.collectAsState()
        val offline by repo.offline.collectAsState()

        when (screen) {
            Screen.SETUP -> SetupScreen(repo.settings) { screen = Screen.CONVERSATION }
            Screen.SETTINGS -> {
                BackHandler { screen = Screen.CONVERSATION }
                SettingsScreen(
                    settings = repo.settings,
                    categories = categories.map { it.name },
                    sources = sources.map { it.name },
                    addLabel = { k, n -> app.scope.launch { repo.addLabel(k, n) } },
                    removeLabel = { k, n -> app.scope.launch { repo.removeLabel(k, n) } },
                    onBack = { screen = Screen.CONVERSATION },
                )
            }
            Screen.CONVERSATION -> ConversationScreen(
                ConversationState(
                    messages = messages,
                    busy = busy,
                    offline = offline,
                    recordingSeconds = recordingSeconds,
                    categories = categories.map { it.name },
                    sources = sources.map { it.name },
                    draftOf = repo::draftOf,
                ),
                ConversationActions(
                    send = { t -> app.scope.launch { repo.sendText(t) } },
                    toggleMic = { if (recordingSeconds == null) startRecordingWithPermission() else stopRecording() },
                    approve = { id -> app.scope.launch { repo.approve(id) } },
                    discard = { id -> app.scope.launch { repo.discard(id) } },
                    editDraft = { id, entries -> app.scope.launch { repo.editDraft(id, entries) } },
                    openSettings = { screen = Screen.SETTINGS },
                ),
            )
        }
    }

    private fun startRecordingWithPermission() {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) startRecording() else askMic.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun startRecording() {
        // Kept in filesDir (not cache) so a Pending Utterance survives until the internet is back.
        val dir = File(filesDir, "utterances").apply { mkdirs() }
        recordingFile = File(dir, "${System.currentTimeMillis()}.wav")
        recorder.start()
        recordingSeconds = 0
        ticker = lifecycleScope.launch {
            while (true) {
                delay(1000)
                val s = (recordingSeconds ?: break) + 1
                recordingSeconds = s
                if (s >= MAX_SECONDS) {
                    stopRecording(); break
                }
            }
        }
    }

    private fun stopRecording() {
        val file = recordingFile ?: return
        ticker?.cancel()
        val seconds = recorder.stop(file)
        recordingSeconds = null
        recordingFile = null
        if (seconds < 0.6) {
            file.delete() // an accidental tap
            return
        }
        app.scope.launch { repo.sendVoice(file) }
    }

    private companion object {
        const val MAX_SECONDS = 60
    }
}

@Composable
private fun KoriTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        android.os.Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
