package app.saypurse

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import app.saypurse.data.Backups
import app.saypurse.data.DriveBackup
import app.saypurse.data.SaypurseDb
import app.saypurse.data.SaypurseRepository
import app.saypurse.data.Reminders
import app.saypurse.data.Settings
import app.saypurse.capture.SaypurseWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.time.YearMonth

@OptIn(kotlinx.coroutines.FlowPreview::class)
class SaypurseApp : Application() {
    val scope = CoroutineScope(SupervisorJob())
    lateinit var repo: SaypurseRepository
        private set
    lateinit var backups: Backups
        private set
    lateinit var drive: DriveBackup
        private set

    /** When Saypurse was last unlocked or last on screen; lives in memory, so a restarted app is locked. */
    var lastSeenUnlocked: Long = 0

    override fun onCreate() {
        super.onCreate()
        val db = SaypurseDb.open(this)
        val settings = Settings(this)
        repo = SaypurseRepository(db, settings)
        backups = Backups(this, db, settings)
        drive = DriveBackup(this, backups)
        scope.launch {
            repo.seedLabels()
            repo.trimConversation()
        }
        Backups.scheduleWeekly(this)
        DriveBackup.schedule(this)
        Reminders.ensure(this, settings)

        // Keep the home-screen widget's month in step with every saved, changed or deleted Entry.
        scope.launch {
            combine(repo.month(YearMonth.now()), repo.trips) { a, b -> a to b }
                .drop(1).debounce(500)
                .collect { SaypurseWidget.refresh(this@SaypurseApp) }
        }

        // When the internet comes back, turn Pending Utterances into Drafts.
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (repo.settings.isSetUp) scope.launch { repo.processPending() }
                }
            },
        )
    }
}
