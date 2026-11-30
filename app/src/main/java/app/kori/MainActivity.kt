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
import android.content.Intent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.core.content.FileProvider
import app.kori.core.BackupFile
import app.kori.core.summary
import app.kori.ui.PeopleScreen
import app.kori.ui.PersonScreen
import app.kori.ui.SettingsScreen
import app.kori.ui.Statement
import app.kori.ui.KoriTheme
import app.kori.ui.LockedScreen
import app.kori.ui.SetupScreen
import app.kori.ui.Tab
import app.kori.ui.TabHost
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
    /** Which tab Back goes to from Settings. */
    private var settingsFrom by mutableStateOf(Screen.CONVERSATION)
    private var recordingSeconds by mutableStateOf<Int?>(null)
    private val recorder = WavRecorder()
    private var recordingFile: File? = null
    private var ticker: Job? = null

    /** A Backup the Owner picked, waiting for "Replace everything?" */
    private var restoreCandidate by mutableStateOf<BackupFile?>(null)

    private val pickBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        app.backups.read(uri).fold(
            { restoreCandidate = it },
            { Toast.makeText(this, it.message ?: "Couldn't read that file.", Toast.LENGTH_LONG).show() },
        )
    }

    private fun backupNow() {
        lifecycleScope.launch {
            val file = runCatching { app.backups.write(auto = false) }.getOrElse {
                Toast.makeText(this@MainActivity, "Backup failed: ${it.message}", Toast.LENGTH_LONG).show()
                return@launch
            }
            Toast.makeText(this@MainActivity, "Saved to Downloads/Kori", Toast.LENGTH_SHORT).show()
            val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.files", file)
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                    "Keep a copy of your Saypurse backup",
                ),
            )
        }
    }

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
        restoreCandidate?.let { b ->
            AlertDialog(
                onDismissRequest = { restoreCandidate = null },
                title = { Text("Replace everything?") },
                text = {
                    Text(
                        "This backup has ${b.summary()}. Restoring replaces ALL entries, people and lists in Saypurse now, " +
                            "and clears the conversation. This can't be undone.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        restoreCandidate = null
                        lifecycleScope.launch {
                            app.backups.restore(b)
                            Toast.makeText(this@MainActivity, "Restored ${b.summary()}", Toast.LENGTH_LONG).show()
                            if (repo.settings.isSetUp) screen = Screen.CONVERSATION
                        }
                    }) { Text("Replace") }
                },
                dismissButton = { TextButton(onClick = { restoreCandidate = null }) { Text("Cancel") } },
            )
        }
        when (screen) {
            Screen.SETUP -> SetupScreen(
                repo.settings,
                onRestore = { pickBackup.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
            ) { screen = Screen.CONVERSATION }
            Screen.SETTINGS -> {
                BackHandler { screen = settingsFrom }
                SettingsScreen(
                    settings = repo.settings,
                    categories = categories.map { it.name },
                    sources = sources.map { it.name },
                    addLabel = { k, n -> app.scope.launch { repo.addLabel(k, n) } },
                    removeLabel = { k, n -> app.scope.launch { repo.removeLabel(k, n) } },
                    labelUse = { k, n -> repo.labelUse(k, n) },
                    lastBackup = repo.settings.lastBackupAt.let { t ->
                        if (t == 0L) "never" else java.text.DateFormat.getDateTimeInstance(
                            java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT,
                        ).format(java.util.Date(t))
                    },
                    onBackupNow = { backupNow() },
                    onRestore = { pickBackup.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                    onBack = { screen = settingsFrom },
                )
            }
            Screen.PEOPLE -> {
                BackHandler { screen = Screen.CONVERSATION }
                TabHost(Tab.PEOPLE, ::openTab) {
                    PeopleScreen(
                        people = people,
                        open = { id -> personId = id; personFrom = Screen.PEOPLE; screen = Screen.PERSON },
                        openSettings = { settingsFrom = Screen.PEOPLE; screen = Screen.SETTINGS },
                    )
                }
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
            Screen.CONVERSATION -> TabHost(Tab.CHAT, ::openTab) { ConversationScreen(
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
                    openSettings = { settingsFrom = Screen.CONVERSATION; screen = Screen.SETTINGS },
                    resolveName = { id, heard, existing -> app.scope.launch { resolveName(id, heard, existing) } },
                    confirmAction = { id -> app.scope.launch { repo.confirmAction(id) } },
                    approveCorrection = { id -> app.scope.launch { repo.approveCorrection(id) } },
                    openPerson = { name -> openPerson(name) },
                ),
            ) }
        }
    }

    private fun openTab(t: Tab) {
        screen = if (t == Tab.PEOPLE) Screen.PEOPLE else Screen.CONVERSATION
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
