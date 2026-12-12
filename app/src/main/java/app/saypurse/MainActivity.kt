package app.saypurse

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
import app.saypurse.core.Kind
import app.saypurse.data.WavRecorder
import app.saypurse.data.DriveBackup
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import app.saypurse.ui.ConversationActions
import app.saypurse.ui.ConversationScreen
import app.saypurse.ui.ConversationState
import android.widget.Toast
import android.content.Intent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.core.content.FileProvider
import app.saypurse.core.BackupFile
import app.saypurse.core.summary
import app.saypurse.ui.PeopleScreen
import app.saypurse.ui.PersonScreen
import app.saypurse.ui.SettingsScreen
import app.saypurse.ui.Statement
import app.saypurse.ui.SaypurseTheme
import app.saypurse.ui.LockedScreen
import app.saypurse.ui.OnboardingScreen
import app.saypurse.ui.Tab
import app.saypurse.ui.TabHost
import app.saypurse.data.SaypurseRepository
import app.saypurse.core.ME
import app.saypurse.ui.taka
import app.saypurse.ui.dayLabel
import app.saypurse.ui.MonthsScreen
import app.saypurse.ui.TripImage
import app.saypurse.ui.TripScreen
import app.saypurse.ui.TripsScreen
import androidx.compose.runtime.remember
import java.time.YearMonth
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : FragmentActivity() {
    private val app get() = application as SaypurseApp
    private val repo get() = app.repo

    private enum class Screen { SETUP, CONVERSATION, SETTINGS, PEOPLE, PERSON, MONTHS, TRIPS, TRIP }

    private var screen by mutableStateOf(Screen.CONVERSATION)
    private var locked by mutableStateOf(false)
    private var personId by mutableStateOf<Long?>(null)
    /** Where Back goes from a Person page. */
    private var personFrom by mutableStateOf(Screen.CONVERSATION)
    /** Which tab Back goes to from Settings. */
    private var settingsFrom by mutableStateOf(Screen.CONVERSATION)
    private var recordingSeconds by mutableStateOf<Int?>(null)
    /** The mic is muted mid-recording: the timer stops and nothing heard is kept until unmuted. */
    private var micMuted by mutableStateOf(false)
    private var month by mutableStateOf(YearMonth.now())
    private var tripId by mutableStateOf<Long?>(null)
    /** Where Back goes from a Trip page. */
    private var tripFrom by mutableStateOf(Screen.TRIPS)
    private val recorder = WavRecorder()
    private var recordingFile: File? = null
    private var ticker: Job? = null

    /** A closed Trip's name and the khata payments that reopening it would move into it, waiting for OK. */
    private var reopenAsk by mutableStateOf<Pair<String, List<SaypurseRepository.LaterPayment>>?>(null)

    /** A Backup the Owner picked, waiting for "Replace everything?" */
    private var restoreCandidate by mutableStateOf<BackupFile?>(null)

    private val pickBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        app.backups.read(uri).fold(
            { restoreCandidate = it },
            { Toast.makeText(this, it.message ?: "Couldn't read that file.", Toast.LENGTH_LONG).show() },
        )
    }

    /** Whether Drive is connected, as Settings shows it. Set in onCreate and refreshed on resume. */
    private var driveStatus by mutableStateOf(DriveBackup.Status(null, 0, false))
    /** Connecting to Drive or reading the Backup there; the button waits. */
    private var driveBusy by mutableStateOf(false)
    /** A Backup found on Drive, and whether this phone has data that restoring it would replace. */
    private var driveFound by mutableStateOf<Pair<DriveBackup.Found, Boolean>?>(null)

    private val driveConsent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        // Google also reports its own refusals (e.g. the app isn't registered for sign-in) as a cancelled
        // result, so the reason is read from the result whatever its code; only a real back-out stays quiet.
        val outcome = runCatching { Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(r.data).accessToken }
        val token = outcome.getOrNull()
        if (token != null) {
            finishDrive(token)
        } else {
            driveBusy = false
            val refusal = outcome.exceptionOrNull() as? ApiException
            val backedOut = r.data == null || refusal?.statusCode == CommonStatusCodes.CANCELED
            if (!backedOut || r.resultCode == RESULT_OK) {
                // A toast shows two lines, so Google's long status text is boiled down to what the Owner can act on.
                val message = when {
                    "UNREGISTERED_ON_API_CONSOLE" in refusal?.status?.statusMessage.orEmpty() ->
                        "This build of Saypurse isn't registered with Google yet, so Drive can't connect."
                    refusal != null -> "Google didn't let Saypurse connect to Drive (error ${refusal.statusCode})."
                    else -> "Google didn't let Saypurse connect to Drive."
                }
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Signs in to Google Drive (asking only the first time), then backs up or offers the Backup found there. */
    private fun connectDrive() {
        if (driveBusy) return
        driveBusy = true
        lifecycleScope.launch {
            val result = runCatching { app.drive.authorize() }.getOrElse {
                driveBusy = false
                Toast.makeText(this@MainActivity, "Couldn't reach Google: ${it.message}", Toast.LENGTH_LONG).show()
                return@launch
            }
            val consent = result.pendingIntent
            val token = result.accessToken
            when {
                result.hasResolution() && consent != null ->
                    driveConsent.launch(IntentSenderRequest.Builder(consent.intentSender).build())
                token != null -> finishDrive(token)
                else -> {
                    driveBusy = false
                    Toast.makeText(this@MainActivity, "Couldn't connect Google Drive.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun finishDrive(token: String) {
        lifecycleScope.launch {
            try {
                val found = app.drive.connect(token)
                val message = when {
                    found != null -> { driveFound = found to app.drive.hasLocalData(); null }
                    app.drive.upload(token) -> "Backed up to Google Drive"
                    else -> "Google Drive connected. There's no backup there yet; Saypurse will back up every day."
                }
                message?.let { Toast.makeText(this@MainActivity, it, Toast.LENGTH_LONG).show() }
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "Google Drive: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                driveBusy = false
                driveStatus = app.drive.status
            }
        }
    }

    private fun restore(b: BackupFile) {
        lifecycleScope.launch {
            app.backups.restore(b)
            repo.setActiveTrip(null)
            Toast.makeText(this@MainActivity, "Restored ${b.summary()}", Toast.LENGTH_LONG).show()
            if (repo.settings.isSetUp) screen = Screen.CONVERSATION
        }
    }

    private fun backupNow() {
        lifecycleScope.launch {
            val file = runCatching { app.backups.write(auto = false) }.getOrElse {
                Toast.makeText(this@MainActivity, "Backup failed: ${it.message}", Toast.LENGTH_LONG).show()
                return@launch
            }
            Toast.makeText(this@MainActivity, "Saved to Downloads/Saypurse", Toast.LENGTH_SHORT).show()
            DriveBackup.uploadSoon(this@MainActivity)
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
        driveStatus = app.drive.status
        setContent { SaypurseTheme { Root() } }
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
        driveStatus = app.drive.status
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
        val trips by repo.trips.collectAsState(initial = emptyList())
        val activeTripId by repo.activeTripId.collectAsState()
        val openTrips = trips.filter { !it.row.closed }

        if (locked) {
            LockedScreen { AppLock.prompt(this) { locked = false; app.lastSeenUnlocked = System.currentTimeMillis() } }
            return
        }
        reopenAsk?.let { (name, later) ->
            val moving = later.filter { it.asTrip != null }
            val staying = later.filter { it.asTrip == null }
            AlertDialog(
                onDismissRequest = { reopenAsk = null },
                title = { Text("Reopen $name?") },
                text = {
                    Text(
                        buildString {
                            append("The trip's balances come off People again.")
                            if (moving.isNotEmpty()) {
                                append("\n\nThese were added on People after you closed it. They move into the trip as payments, so the split stays right:")
                                moving.forEach { p ->
                                    val x = p.asTrip!!
                                    val line = if (x.payer == ME) "You paid ${x.split.first()}" else "${x.payer} paid you"
                                    append("\n• $line ${taka(x.amount)}, ${dayLabel(x.date)}")
                                }
                            }
                            if (staying.isNotEmpty()) {
                                append("\n\n${staying.size} other ${if (staying.size == 1) "entry stays" else "entries stay"} on People as ${if (staying.size == 1) "it is" else "they are"}.")
                            }
                        },
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val id = tripId
                        reopenAsk = null
                        if (id != null) app.scope.launch { repo.reopenTrip(id) }
                    }) { Text("Reopen") }
                },
                dismissButton = { TextButton(onClick = { reopenAsk = null }) { Text("Cancel") } },
            )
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
                    TextButton(onClick = { restoreCandidate = null; restore(b) }) { Text("Replace") }
                },
                dismissButton = { TextButton(onClick = { restoreCandidate = null }) { Text("Cancel") } },
            )
        }
        driveFound?.let { (found, replacesLocal) ->
            val b = found.backup
            AlertDialog(
                onDismissRequest = { driveFound = null },
                title = { Text("Backup found on Google Drive") },
                text = {
                    Text(
                        if (replacesLocal) "Your Google Drive has a backup with ${b.summary()}. Restoring replaces ALL entries, " +
                            "people and lists on this phone and clears the conversation. If you keep this phone's data " +
                            "instead, the next backup replaces the one on Drive."
                        else "Your Google Drive has a backup with ${b.summary()}. Restore it to this phone?",
                    )
                },
                confirmButton = {
                    TextButton(onClick = { driveFound = null; restore(b) }) { Text(if (replacesLocal) "Replace" else "Restore") }
                },
                dismissButton = {
                    TextButton(onClick = { driveFound = null }) { Text(if (replacesLocal) "Keep this phone's" else "Not now") }
                },
            )
        }
        when (screen) {
            Screen.SETUP -> OnboardingScreen(
                repo.settings,
                onRestore = { pickBackup.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                onRestoreDrive = { connectDrive() },
            ) { screen = Screen.CONVERSATION }
            Screen.SETTINGS -> {
                BackHandler { screen = settingsFrom }
                SettingsScreen(
                    settings = repo.settings,
                    lastBackup = repo.settings.lastBackupAt.let { t ->
                        if (t == 0L) "never" else java.text.DateFormat.getDateTimeInstance(
                            java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT,
                        ).format(java.util.Date(t))
                    },
                    onBackupNow = { backupNow() },
                    onRestore = { pickBackup.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                    drive = driveStatus,
                    driveBusy = driveBusy,
                    onDriveConnect = { connectDrive() },
                    onDriveOff = { app.drive.disconnect(); driveStatus = app.drive.status },
                    onClearConversation = {
                        lifecycleScope.launch {
                            repo.clearConversation()
                            Toast.makeText(this@MainActivity, "Conversation cleared", Toast.LENGTH_SHORT).show()
                            screen = Screen.CONVERSATION
                        }
                    },
                    onDeleteAll = {
                        lifecycleScope.launch {
                            repo.deleteAll()
                            Toast.makeText(this@MainActivity, "All data deleted", Toast.LENGTH_SHORT).show()
                            screen = if (repo.settings.isSetUp) Screen.CONVERSATION else Screen.SETUP
                        }
                    },
                    onBack = { screen = settingsFrom },
                )
            }
            Screen.PEOPLE -> {
                BackHandler { screen = Screen.CONVERSATION }
                TabHost(Tab.PEOPLE, ::openTab) {
                    PeopleScreen(
                        people = people,
                        open = { id -> personId = id; personFrom = Screen.PEOPLE; screen = Screen.PERSON },
                        onDelete = { id -> app.scope.launch { repo.deletePerson(id) } },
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
                        onDelete = {
                            val id = pl.person.id
                            screen = personFrom
                            app.scope.launch { repo.deletePerson(id) }
                        },
                        onBack = { screen = personFrom },
                    )
                }
            }
            Screen.MONTHS -> {
                BackHandler { screen = Screen.CONVERSATION }
                val entries by remember(month) { repo.month(month) }.collectAsState(initial = emptyList())
                TabHost(Tab.MONTHS, ::openTab) {
                    MonthsScreen(
                        month = month,
                        entries = entries,
                        openTrips = openTrips,
                        categories = categories.map { it.name },
                        sources = sources.map { it.name },
                        onMonth = { month = it },
                        onEdit = { id, e -> app.scope.launch { repo.editSaved(id, e) } },
                        onDelete = { id -> app.scope.launch { repo.deleteSaved(id) } },
                        onOpenTrip = { id -> tripId = id; tripFrom = Screen.MONTHS; screen = Screen.TRIP },
                        onAsk = { screen = Screen.CONVERSATION; if (recordingSeconds == null) startRecordingWithPermission() },
                        openSettings = { settingsFrom = Screen.MONTHS; screen = Screen.SETTINGS },
                    )
                }
            }
            Screen.TRIPS -> {
                BackHandler { screen = Screen.CONVERSATION }
                TabHost(Tab.TRIPS, ::openTab) {
                    TripsScreen(
                        trips = trips,
                        activeId = activeTripId,
                        open = { id -> tripId = id; tripFrom = Screen.TRIPS; screen = Screen.TRIP },
                        newTrip = { name, others ->
                            lifecycleScope.launch {
                                tripId = repo.createTrip(name, others); tripFrom = Screen.TRIPS; screen = Screen.TRIP
                            }
                        },
                        openSettings = { settingsFrom = Screen.TRIPS; screen = Screen.SETTINGS },
                    )
                }
            }
            Screen.TRIP -> {
                val v = trips.firstOrNull { it.row.id == tripId }
                BackHandler { screen = tripFrom }
                if (v == null) {
                    // Just created, or deleted: give the list a moment to catch up before going back.
                    LaunchedEffect(trips) { delay(600); screen = tripFrom }
                } else {
                    TripScreen(
                        v = v,
                        active = v.row.id == activeTripId,
                        onBack = { screen = tripFrom },
                        onUse = { on -> repo.setActiveTrip(if (on) v.row.id else null) },
                        onShare = { Statement.shareImage(this, TripImage.render(v, repo.settings.ownerName), v.row.name, "Send the ${v.row.name} split") },
                        onClose = {
                            app.scope.launch {
                                val n = repo.closeTrip(v.row.id)
                                toast(if (n == 0) "Closed. Your share is in your spending." else "Closed. $n ${if (n == 1) "balance" else "balances"} moved to People.")
                            }
                        },
                        onReopen = {
                            lifecycleScope.launch {
                                val later = repo.laterPayments(v.row.id)
                                if (later.isEmpty()) repo.reopenTrip(v.row.id) else reopenAsk = v.row.name to later.also { tripId = v.row.id }
                            }
                        },
                        onDelete = { screen = tripFrom; app.scope.launch { repo.deleteTrip(v.row.id) } },
                        onSaveExpense = { x -> app.scope.launch { repo.saveTripExpense(v.row.id, x) } },
                        onDeleteExpense = { id -> app.scope.launch { repo.deleteTripExpense(id) } },
                        onEdit = { n, r, a, d -> app.scope.launch { repo.editTrip(v.row.id, n, r, a, d)?.let { toast(it) } } },
                    )
                }
            }
            Screen.CONVERSATION -> TabHost(Tab.CHAT, ::openTab) { ConversationScreen(
                ConversationState(
                    messages = messages,
                    busy = busy,
                    offline = offline,
                    recordingSeconds = recordingSeconds,
                    micMuted = micMuted,
                    micLevel = { recorder.level },
                    categories = categories.map { it.name },
                    sources = sources.map { it.name },
                    draftOf = repo::draftOf,
                    actionOf = repo::actionOf,
                    answerOf = repo::answerOf,
                    changesOf = repo::changesOf,
                    tripItemsOf = repo::tripItemsOf,
                    tripStartOf = repo::tripStartOf,
                    tripChangesOf = repo::tripChangesOf,
                    loadTripTargets = { changes -> repo.tripTargets(changes) },
                    loadTargets = { changes -> repo.entriesFor(changes) },
                    knownNames = knownNames,
                    peopleNames = people.map { it.person.name },
                    balances = people.associate { it.person.name.lowercase().trim() to it.ledger.balance },
                    openTrips = openTrips,
                    activeTripId = activeTripId,
                ),
                ConversationActions(
                    send = { t -> app.scope.launch { repo.sendText(t) } },
                    toggleMic = { if (recordingSeconds == null) startRecordingWithPermission() else stopRecording() },
                    cancelMic = { cancelRecording() },
                    toggleMute = { if (recordingSeconds != null) { micMuted = !micMuted; recorder.muted = micMuted } },
                    approve = { id -> app.scope.launch { repo.approve(id).takeIf { it.isNotEmpty() }?.let { toast("${it.joinToString()} added to People.") } } },
                    discard = { id -> app.scope.launch { repo.discard(id) } },
                    retry = { id -> app.scope.launch { repo.retry(id) } },
                    editDraft = { id, entries -> app.scope.launch { repo.editDraft(id, entries) } },
                    openSettings = { settingsFrom = Screen.CONVERSATION; screen = Screen.SETTINGS },
                    renamePerson = { id, from, to -> app.scope.launch { repo.renameDraftPerson(id, from, to) } },
                    confirmAction = { id -> app.scope.launch { repo.confirmAction(id) } },
                    approveCorrection = { id -> app.scope.launch { repo.approveCorrection(id) } },
                    approveTripCorrection = { id -> app.scope.launch { repo.approveTripCorrection(id)?.let { toast(it) } } },
                    openPerson = { name -> openPerson(name) },
                    sendReviewed = { id, text -> app.scope.launch { repo.sendReviewed(id, text) } },
                    discardReview = { id -> app.scope.launch { repo.discardReview(id) } },
                    confirmTripStart = { id -> app.scope.launch { repo.confirmTripStart(id) } },
                    editTripStart = { id, t -> app.scope.launch { repo.editTripStart(id, t) } },
                    approveTripDraft = { id -> app.scope.launch { repo.approveTripDraft(id)?.let { toast(it) } } },
                    editTripDraft = { id, items -> app.scope.launch { repo.editTripDraft(id, items) } },
                    useTrip = { id -> repo.setActiveTrip(id) },
                    openTrip = { name ->
                        val t = trips.firstOrNull { it.row.name.equals(name, true) }
                            ?: trips.firstOrNull { it.row.name.contains(name, true) || name.contains(it.row.name, true) }
                        if (t == null) toast("No trip called $name.") else { tripId = t.row.id; tripFrom = Screen.CONVERSATION; screen = Screen.TRIP }
                    },
                ),
            ) }
        }
    }

    private fun openTab(t: Tab) {
        screen = when (t) {
            Tab.CHAT -> Screen.CONVERSATION
            Tab.MONTHS -> Screen.MONTHS
            Tab.TRIPS -> Screen.TRIPS
            Tab.PEOPLE -> Screen.PEOPLE
        }
    }

    private fun toast(text: String) = runOnUiThread { Toast.makeText(this, text, Toast.LENGTH_LONG).show() }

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
        micMuted = false
        recordingSeconds = 0
        ticker = lifecycleScope.launch {
            while (true) {
                delay(1000)
                if (micMuted) continue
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
        micMuted = false
        recordingSeconds = null
        recordingFile = null
        if (seconds < 0.6) {
            file.delete() // an accidental tap
            return
        }
        if (!recorder.heardVoice) {
            // Nobody spoke: sending silence makes speech-to-text invent words, and so a made-up Entry.
            file.delete()
            toast("I didn't hear anything, so nothing was sent.")
            return
        }
        // The words come back for a look first (state "review"), so a misheard name can be fixed before sending.
        app.scope.launch { repo.sendVoice(file, review = true) }
    }

    /** ✕ while recording: stop and throw the recording away. */
    private fun cancelRecording() {
        val file = recordingFile ?: return
        ticker?.cancel()
        recorder.stop(file)
        file.delete()
        micMuted = false
        recordingSeconds = null
        recordingFile = null
    }

    private companion object {
        const val MAX_SECONDS = 60
    }
}
