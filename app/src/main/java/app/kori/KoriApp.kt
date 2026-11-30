package app.kori

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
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

    override fun onCreate() {
        super.onCreate()
        repo = KoriRepository(KoriDb.open(this), Settings(this))
        scope.launch { repo.seedLabels() }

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
