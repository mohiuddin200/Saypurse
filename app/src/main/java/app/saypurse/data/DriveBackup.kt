package app.saypurse.data

import android.accounts.Account
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.saypurse.SaypurseApp
import app.saypurse.core.BackupFile
import app.saypurse.core.DriveAppFolder
import app.saypurse.core.DriveError
import app.saypurse.core.decodeBackup
import app.saypurse.core.encodeBackup
import app.saypurse.core.worthUploading
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Daily Backups to the Owner's own Google Drive, in the hidden app folder (see [DriveAppFolder]).
 * Off until the Owner connects Drive in Settings or restores from it during setup. The sign-in is
 * kept in its own prefs file, which Android Auto Backup leaves out, so a new phone starts disconnected.
 */
class DriveBackup(private val context: Context, private val backups: Backups) {
    private val prefs = context.getSharedPreferences("drive", Context.MODE_PRIVATE)

    /** What Settings shows. [email] is null when Drive isn't connected. */
    data class Status(val email: String?, val lastUploadAt: Long, val needsSignIn: Boolean) {
        val connected: Boolean get() = email != null
    }

    val status: Status
        get() = Status(prefs.getString("email", null), prefs.getLong("last_upload_at", 0), prefs.getBoolean("needs_sign_in", false))

    /** Asks Google for Drive access. A result with a resolution must be shown to the Owner (account picker, consent). */
    suspend fun authorize(): AuthorizationResult =
        Identity.getAuthorizationClient(context).authorize(request(status.email)).await()

    /**
     * Finishes connecting once Google gave a token: remembers the account and turns on daily Backups.
     * Returns the Backup already on Drive, if there is one, so the Owner can choose to restore it.
     */
    suspend fun connect(token: String): Found? = withContext(Dispatchers.IO) {
        val drive = DriveAppFolder(token)
        // Without an email the account can't be named, but backing up still works.
        prefs.edit().putString("email", drive.email() ?: "your Google account").putBoolean("needs_sign_in", false).apply()
        schedule(context)
        drive.find()?.let { Found(it, decodeBackup(drive.download(it)).getOrThrow()) }
    }

    data class Found(val remote: DriveAppFolder.Remote, val backup: BackupFile)

    /** Puts a fresh Backup on Drive. Returns false (and uploads nothing) when this phone has nothing to back up yet. */
    suspend fun upload(token: String): Boolean = withContext(Dispatchers.IO) {
        val snapshot = backups.snapshot()
        if (!snapshot.worthUploading()) return@withContext false
        val drive = DriveAppFolder(token)
        drive.upload(encodeBackup(snapshot), drive.find())
        prefs.edit().putLong("last_upload_at", System.currentTimeMillis()).putBoolean("needs_sign_in", false).apply()
        true
    }

    /** Whether this phone already has Entries, People or Trips that restoring would replace. */
    suspend fun hasLocalData(): Boolean = backups.snapshot().worthUploading()

    /** Stops Backups to Drive and forgets the account. The Backup already on Drive stays. */
    fun disconnect() {
        prefs.edit().clear().apply()
        WorkManager.getInstance(context).apply {
            cancelUniqueWork(DAILY)
            cancelUniqueWork(NOW)
        }
    }

    /** A token without asking the Owner anything, for background work; null when they must sign in again. */
    internal suspend fun silentToken(): String? {
        val result = runCatching { authorize() }.getOrElse { return null }
        if (result.hasResolution()) {
            prefs.edit().putBoolean("needs_sign_in", true).apply()
            return null
        }
        return result.accessToken
    }

    companion object {
        private const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        private const val DAILY = "drive-backup-daily"
        private const val NOW = "drive-backup-now"

        private fun request(email: String?): AuthorizationRequest =
            AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(SCOPE)))
                .apply { if (email != null && "@" in email) setAccount(Account(email, "com.google")) }
                .build()

        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Daily Backups while Drive is connected. Safe to call at every app start. */
        fun schedule(context: Context) {
            val connected = context.getSharedPreferences("drive", Context.MODE_PRIVATE).contains("email")
            if (!connected) return
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                DAILY,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<DriveBackupWorker>(1, TimeUnit.DAYS).setConstraints(online).build(),
            )
        }

        /** One Backup as soon as there's internet, e.g. after "Back up now". Does nothing if Drive isn't connected. */
        fun uploadSoon(context: Context) {
            val connected = context.getSharedPreferences("drive", Context.MODE_PRIVATE).contains("email")
            if (!connected) return
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<DriveBackupWorker>().setConstraints(online).build(),
            )
        }
    }
}

class DriveBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SaypurseApp
        val drive = app.drive
        if (!drive.status.connected || !app.repo.settings.isSetUp) return Result.success()
        // Needs the Owner: Settings shows "Sign in again". Retrying won't help until they do.
        val token = drive.silentToken() ?: return Result.success()
        return try {
            drive.upload(token)
            Result.success()
        } catch (e: DriveError) {
            if (e.signInExpired || e.code >= 500 || e.code == 429) Result.retry() else Result.failure()
        } catch (e: IOException) {
            Result.retry()
        }
    }
}
