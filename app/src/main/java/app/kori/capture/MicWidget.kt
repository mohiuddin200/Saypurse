package app.kori.capture

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.kori.QuickCaptureActivity
import app.kori.R

/** Home-screen widget: one mic button that opens Quick Capture. */
class MicWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_mic).apply {
            setOnClickPendingIntent(R.id.widget_root, captureIntent(context))
        }
        ids.forEach { manager.updateAppWidget(it, views) }
    }
}

fun captureIntent(context: Context): PendingIntent = PendingIntent.getActivity(
    context, 0,
    Intent(context, QuickCaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)
