package app.saypurse.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.saypurse.SaypurseApp
import app.saypurse.QuickCaptureActivity
import app.saypurse.R
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * The gentle reminder: one notification a day, at the Owner's chosen time, only on days
 * they haven't told Saypurse anything yet. It never shows amounts, so it is safe on a lock screen,
 * and tapping it opens Quick Capture (which can only add).
 */
object Reminders {
    private const val WORK = "daily-reminder-v2"
    /** Queued before the rename; it names the old worker class (app.kori...), which no longer exists. */
    private const val OLD_WORK = "daily-reminder"
    // Android never lets an app raise a channel's importance once it exists, so a louder reminder needs a new channel id.
    private const val CHANNEL = "reminders_popup"
    private const val OLD_CHANNEL = "reminders"
    private const val NOTIFICATION_ID = 7001
    private const val KEY_DUE = "due"

    /** A reminder that arrives this much after its time (phone off, deep sleep) is skipped, not sent late at night. */
    private val LATE_LIMIT: Duration = Duration.ofHours(3)

    /** Lines picked by day, so it doesn't read the same every evening. */
    private val LINES = listOf(
        "Anything to note today? Tap and say it.",
        "Spent anything today? A few words is enough.",
        "আজকে কোনো খরচ হয়েছে? বলে দিন।",
    )

    /** Called on app start: keeps the scheduled reminder if there is one, adds it if missing. */
    fun ensure(context: Context, settings: Settings) = schedule(context, settings, ExistingWorkPolicy.KEEP)

    /** Called when the Owner changes the setting or the time. */
    fun reschedule(context: Context, settings: Settings) = schedule(context, settings, ExistingWorkPolicy.REPLACE)

    /** Called by the worker itself: REPLACE would cancel the run that is calling it, so queue tomorrow's after it. */
    internal fun scheduleNext(context: Context, settings: Settings) =
        schedule(context, settings, ExistingWorkPolicy.APPEND_OR_REPLACE)

    private fun schedule(context: Context, settings: Settings, policy: ExistingWorkPolicy) {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(OLD_WORK)
        if (!settings.reminderOn) {
            wm.cancelUniqueWork(WORK); return
        }
        val due = nextDue(LocalDateTime.now(), settings.reminderMinute)
        val dueMs = due.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val delay = (dueMs - System.currentTimeMillis()).coerceAtLeast(0)
        wm.enqueueUniqueWork(
            WORK, policy,
            OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setInputData(workDataOf(KEY_DUE to dueMs))
                .build(),
        )
    }

    /** The next time the reminder should fire, strictly after [now]. [minuteOfDay] counts from midnight. */
    fun nextDue(now: LocalDateTime, minuteOfDay: Int): LocalDateTime {
        val today = now.toLocalDate().atTime(LocalTime.of(minuteOfDay / 60, minuteOfDay % 60))
        return if (today.isAfter(now)) today else today.plusDays(1)
    }

    /** True when Android will actually show our notifications (permission given, not blocked in settings). */
    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    internal suspend fun runDue(context: Context, dueMs: Long) {
        val app = context.applicationContext as SaypurseApp
        val settings = app.repo.settings
        if (!settings.reminderOn || !settings.isSetUp || !canNotify(context)) return
        if (System.currentTimeMillis() - dueMs > LATE_LIMIT.toMillis()) return
        val startOfDay = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (app.repo.ownerSpokeSince(startOfDay)) return
        show(context)
    }

    private fun show(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel(OLD_CHANNEL)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Daily reminder", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "One nudge in the evening, only on days you haven't noted anything."
            },
        )
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, QuickCaptureActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val line = LINES[(LocalDate.now().toEpochDay() % LINES.size).toInt()]
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Saypurse")
            .setContentText(line)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n) }
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SaypurseApp
        runCatching { Reminders.runDue(applicationContext, inputData.getLong("due", 0)) }
        // Always line up tomorrow's, even if today's was skipped or failed.
        Reminders.scheduleNext(applicationContext, app.repo.settings)
        return Result.success()
    }
}
