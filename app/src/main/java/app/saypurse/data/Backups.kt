package app.saypurse.data

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.saypurse.SaypurseApp
import app.saypurse.core.BackupFile
import app.saypurse.core.decodeBackup
import app.saypurse.core.encodeBackup
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * Writes and restores Backups. Files go to Downloads/Saypurse, which survives uninstalling Saypurse
 * (the app's own storage does not).
 */
class Backups(private val context: Context, private val db: SaypurseDb, private val settings: Settings) {
    private val dao = db.dao()

    suspend fun snapshot(): BackupFile {
        val labels = dao.allLabels()
        val expenses = dao.allTripExpenses()
        return BackupFile(
            exportedAt = LocalDateTime.now().withNano(0).toString(),
            owner = settings.ownerName,
            categories = labels.filter { it.kind == "expense" }.sortedBy { it.position }.map { it.name },
            sources = labels.filter { it.kind == "income" }.sortedBy { it.position }.map { it.name },
            people = dao.people().map { BackupFile.Person(it.id, it.name) },
            aliases = dao.aliases().map { BackupFile.Alias(it.alias, it.personId) },
            entries = dao.allEntries().map {
                BackupFile.Entry(it.id, it.kind, it.amount, it.date, it.label, it.personId, it.direction, it.note, it.createdAt, it.tripId)
            },
            trips = dao.tripsNow().map { t ->
                BackupFile.Trip(
                    t.id, t.name, list.decodeFromString(names, t.membersJson), t.startDate, t.closed, t.createdAt,
                    expenses.filter { it.tripId == t.id }.map { x ->
                        BackupFile.TripExpense(x.id, x.amount, x.date, x.note, x.payer, list.decodeFromString(names, x.splitJson), x.payment, x.createdAt)
                    },
                )
            },
        )
    }

    private val list = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private val names = ListSerializer(String.serializer())

    /** Saves a Backup to Downloads/Saypurse and returns the file for sharing. [auto] marks weekly ones. */
    suspend fun write(auto: Boolean): File {
        val text = encodeBackup(snapshot())
        val name = "saypurse-backup${if (auto) "-auto" else ""}-${LocalDate.now()}.json"
        // A copy in the app's cache to hand to the share sheet.
        val shareCopy = File(File(context.cacheDir, "backups").apply { mkdirs() }, name).apply { writeText(text) }
        saveToDownloads(name, text)
        if (auto) pruneAutoBackups(keep = 4)
        settings.lastBackupAt = System.currentTimeMillis()
        return shareCopy
    }

    private fun saveToDownloads(name: String, text: String) {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Saypurse")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
            context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
        } else {
            // Android 8–9: no shared Downloads without a storage permission; keep it in Saypurse's own folder.
            File(context.getExternalFilesDir(null), name).writeText(text)
        }
    }

    /** Keeps only the newest [keep] weekly Backups that Saypurse wrote. Manual ones are never deleted. */
    private fun pruneAutoBackups(keep: Int) {
        if (Build.VERSION.SDK_INT < 29) return
        val cr = context.contentResolver
        val found = mutableListOf<Pair<Uri, Long>>()
        cr.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DATE_ADDED),
            // Also matches weekly Backups written before the rename (kori-backup-auto-*, Downloads/Kori).
            "(${MediaStore.Downloads.DISPLAY_NAME} LIKE ? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?) OR " +
                "(${MediaStore.Downloads.DISPLAY_NAME} LIKE ? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?)",
            arrayOf(
                "saypurse-backup-auto-%", Environment.DIRECTORY_DOWNLOADS + "/Saypurse%",
                "kori-backup-auto-%", Environment.DIRECTORY_DOWNLOADS + "/Kori%",
            ),
            null,
        )?.use { c ->
            while (c.moveToNext()) {
                found += Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0).toString()) to c.getLong(1)
            }
        }
        found.sortedByDescending { it.second }.drop(keep).forEach { runCatching { cr.delete(it.first, null, null) } }
    }

    /** Reads a Backup the Owner picked. Nothing is changed yet. */
    fun read(uri: Uri): Result<BackupFile> = runCatching {
        context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
    }.mapCatching { decodeBackup(it).getOrThrow() }

    /** Replaces everything in Saypurse with [b]. The Conversation starts fresh. */
    suspend fun restore(b: BackupFile) {
        val labels = b.categories.mapIndexed { i, n -> LabelRow("expense", n, i) } +
            b.sources.mapIndexed { i, n -> LabelRow("income", n, i) }
        dao.replaceAll(
            labels = labels,
            people = b.people.map { PersonRow(it.id, it.name) },
            aliases = b.aliases.map { AliasRow(it.alias.lowercase().trim(), it.alias, it.personId) },
            entries = b.entries.map {
                EntryRow(it.id, it.kind, it.amount, it.date, it.label, it.personId, it.direction, it.note, null, it.createdAt, it.tripId)
            },
            trips = b.trips.map { TripRow(it.id, it.name, list.encodeToString(names, it.members), it.startDate, it.closed, it.createdAt) },
            tripExpenses = b.trips.flatMap { t ->
                t.expenses.map { x ->
                    TripExpenseRow(x.id, t.id, x.amount, x.date, x.note, x.payer, list.encodeToString(names, x.split), x.payment, null, x.createdAt)
                }
            },
        )
        if (settings.ownerName.isBlank()) settings.ownerName = b.owner
    }

    companion object {
        fun scheduleWeekly(context: Context) {
            val wm = WorkManager.getInstance(context)
            // Work queued before the rename names the old worker class (app.kori...), which no longer exists.
            wm.cancelUniqueWork("weekly-backup")
            wm.enqueueUniquePeriodicWork(
                "weekly-backup-v2",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<WeeklyBackupWorker>(7, TimeUnit.DAYS).build(),
            )
        }
    }
}

class WeeklyBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SaypurseApp
        if (!app.repo.settings.isSetUp) return Result.success()
        return runCatching { app.backups.write(auto = true) }.fold({ Result.success() }, { Result.retry() })
    }
}
