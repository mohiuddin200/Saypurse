package app.kori

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import app.kori.data.Backups
import app.kori.data.KoriDb
import app.kori.data.KoriRepository
import app.kori.data.Reminders
import app.kori.data.Settings
import app.kori.capture.SaypurseWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.time.YearMonth

@OptIn(kotlinx.coroutines.FlowPreview::class)
class KoriApp : Application() {
    val scope = CoroutineScope(SupervisorJob())
    lateinit var repo: KoriRepository
        private set
    lateinit var backups: Backups
        private set

    /** When Kori was last unlocked or last on screen; lives in memory, so a restarted app is locked. */
    var lastSeenUnlocked: Long = 0

    override fun onCreate() {
        super.onCreate()
        val db = KoriDb.open(this)
        val settings = Settings(this)
        repo = KoriRepository(db, settings)
        backups = Backups(this, db, settings)
        scope.launch {
            repo.seedLabels()
            repo.trimConversation()
        }
        Backups.scheduleWeekly(this)
        Reminders.ensure(this, settings)

        // Keep the home-screen widget's month in step with every saved, changed or deleted Entry.
        scope.launch {
            combine(repo.month(YearMonth.now()), repo.trips) { a, b -> a to b }
                .drop(1).debounce(500)
                .collect { SaypurseWidget.refresh(this@KoriApp) }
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
