package app.kori

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import app.kori.data.Backups
import app.kori.data.KoriDb
import app.kori.data.KoriRepository
import app.kori.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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
