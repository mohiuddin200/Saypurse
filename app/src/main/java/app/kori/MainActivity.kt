package app.kori

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.kori.core.Kind
import app.kori.data.WavRecorder
import app.kori.ui.ConversationActions
import app.kori.ui.ConversationScreen
import app.kori.ui.ConversationState
import android.widget.Toast
import app.kori.ui.PeopleScreen
import app.kori.ui.PersonScreen
import app.kori.ui.SettingsScreen
import app.kori.ui.Statement
import app.kori.ui.KoriTheme
import app.kori.ui.LockedScreen
import app.kori.ui.SetupScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : FragmentActivity() {
    private val app get() = application as KoriApp
    private val repo get() = app.repo

    private enum class Screen { SETUP, CONVERSATION, SETTINGS, PEOPLE, PERSON }

    private var screen by mutableStateOf(Screen.CONVERSATION)
    private var locked by mutableStateOf(false)
    private var personId by mutableStateOf<Long?>(null)
    /** Where Back goes from a Person page. */
    private var personFrom by mutableStateOf(Screen.CONVERSATION)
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

    override fun onStart() {
        super.onStart()
        val s = repo.settings
        val stale = System.currentTimeMillis() - app.lastSeenUnlocked > AppLock.GRACE_MS
        if (s.isSetUp && s.appLock && stale && AppLock.available(this)) {
            locked = true
            AppLock.prompt(this) { locked = false; app.lastSeenUnlocked = System.currentTimeMillis() }
        }
        // Keep the khata out of the Recents screen thumbnail.
        if (android.os.Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!s.appLock)
    }

    override fun onResume() {
        super.onResume()
        if (repo.settings.isSetUp) app.scope.launch { repo.processPending() }
    }

    override fun onStop() {
        super.onStop()
        if (!locked) app.lastSeenUnlocked = System.currentTimeMillis()
        if (recordingSeconds != null) stopRecording()
    }

    @Composable
    private fun Root() {
        val messages by repo.messages.collectAsState(initial = emptyList())
        val categories by repo.labels(Kind.EXPENSE).collectAsState(initial = emptyList())
        val sources by repo.labels(Kind.INCOME).collectAsState(initial = emptyList())
        val busy by repo.busy.collectAsState()
        val offline by repo.offline.collectAsState()
        val knownNames by repo.knownNames.collectAsState(initial = emptySet())
        val people by repo.people.collectAsState(initial = emptyList())

        if (locked) {
            LockedScreen { AppLock.prompt(this) { locked = false; app.lastSeenUnlocked = System.currentTimeMillis() } }
            return
        }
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
            Screen.PEOPLE -> {
                BackHandler { screen = Screen.CONVERSATION }
                PeopleScreen(
                    people = people,
                    open = { id -> personId = id; personFrom = Screen.PEOPLE; screen = Screen.PERSON },
                    onBack = { screen = Screen.CONVERSATION },
                )
            }
            Screen.PERSON -> {
                val pl = people.firstOrNull { it.person.id == personId }
                BackHandler { screen = personFrom }
                if (pl == null) {
                    // Merged away or not loaded yet.
                    LaunchedEffect(people) { if (people.isNotEmpty()) screen = personFrom }
                } else {
                    PersonScreen(
                        pl = pl,
                        others = people.filter { it.person.id != pl.person.id },
                        onShare = { lines ->
                            val bmp = Statement.render(
                                owner = repo.settings.ownerName,
                                person = pl.person.name,
                                lines = lines,
                                balance = pl.ledger.balance,
                                settledOn = pl.ledger.lastSettled(),
                            )
                            Statement.share(this, bmp, pl.person.name)
                        },
                        onRename = { n ->
                            app.scope.launch {
                                repo.renamePerson(pl.person.id, n)?.let { msg ->
                                    runOnUiThread { Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show() }
                                }
                            }
                        },
                        onMerge = { into ->
                            app.scope.launch { repo.mergePeople(pl.person.id, into) }
                            personId = into
                        },
                        onBack = { screen = personFrom },
                    )
                }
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
                    actionOf = repo::actionOf,
                    answerOf = repo::answerOf,
                    changesOf = repo::changesOf,
                    loadTargets = { changes -> repo.entriesFor(changes) },
                    knownNames = knownNames,
                    peopleNames = people.map { it.person.name },
                ),
                ConversationActions(
                    send = { t -> app.scope.launch { repo.sendText(t) } },
                    toggleMic = { if (recordingSeconds == null) startRecordingWithPermission() else stopRecording() },
                    approve = { id -> app.scope.launch { repo.approve(id) } },
                    discard = { id -> app.scope.launch { repo.discard(id) } },
                    editDraft = { id, entries -> app.scope.launch { repo.editDraft(id, entries) } },
                    openSettings = { screen = Screen.SETTINGS },
                    resolveName = { id, heard, existing -> app.scope.launch { resolveName(id, heard, existing) } },
                    confirmAction = { id -> app.scope.launch { repo.confirmAction(id) } },
                    approveCorrection = { id -> app.scope.launch { repo.approveCorrection(id) } },
                    openPerson = { name -> openPerson(name) },
                    openPeople = { screen = Screen.PEOPLE },
                ),
            )
        }
    }

    private suspend fun resolveName(messageId: Long, heard: String, existing: String?) {
        val m = repo.messageById(messageId) ?: return
        val updated = repo.draftOf(m).map { e ->
            if (e.person != heard) e
            else if (existing == null) e.copy(confirmedNew = true)
            else e.copy(person = existing, heard = heard)
        }
        repo.editDraft(messageId, updated)
    }

    private fun openPerson(name: String) {
        lifecycleScope.launch {
            val p = repo.findPerson(name)
            if (p == null) {
                Toast.makeText(this@MainActivity, "No khata for $name yet.", Toast.LENGTH_SHORT).show()
            } else {
                personId = p.id
                personFrom = Screen.CONVERSATION
                screen = Screen.PERSON
            }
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
