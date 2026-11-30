package app.kori.capture

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.kori.KoriApp
import app.kori.MainActivity
import app.kori.QuickCaptureActivity
import app.kori.R
import app.kori.ui.dayLabel
import app.kori.ui.shareIn
import app.kori.ui.taka
import kotlinx.coroutines.flow.first
import java.time.YearMonth
import java.time.format.TextStyle as DateStyle
import java.util.Locale

/**
 * The home-screen widget. It grows with the space it is given:
 * one cell is a mic button, a row is the "Tell Saypurse" bar, and two rows or more add this month's
 * spending above the bar (only when the Owner allows it: the widget sits outside the App Lock).
 * Any tap on the mic or bar opens Quick Capture, which starts listening at once.
 */
class SaypurseWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(ORB, BAR, WIDE_BAR, CARD))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = runCatching { snapshot(context) }.getOrNull()
        provideContent { Content(snapshot) }
    }

    /** What the big widget shows; null totals when hidden or not set up. */
    data class Snapshot(val month: String, val spent: Long?, val last: String?)

    private suspend fun snapshot(context: Context): Snapshot {
        val app = context.applicationContext as KoriApp
        val repo = app.repo
        val ym = YearMonth.now()
        val month = ym.month.getDisplayName(DateStyle.FULL, Locale.ENGLISH)
        if (!repo.settings.isSetUp || !repo.settings.widgetTotals) return Snapshot(month, null, null)
        val entries = repo.month(ym).first()
        val trips = repo.trips.first().filter { !it.row.closed }
        val spent = entries.filter { it.entry.kind == "expense" }.sumOf { it.entry.amount } + trips.sumOf { shareIn(it, ym) }
        val last = repo.lastEntry()?.let { e ->
            val what = when (e.entry.kind) {
                "expense" -> e.entry.label ?: "Other"
                "income" -> e.entry.label ?: "Income"
                else -> if (e.entry.direction == "gave") "Gave ${e.personName}" else "From ${e.personName}"
            }
            val sign = if (e.entry.kind == "income") "+" else ""
            "$what · $sign${taka(e.entry.amount)} · ${dayLabel(e.entry.date)}"
        }
        return Snapshot(month, spent, last)
    }

    companion object {
        val ORB = DpSize(48.dp, 48.dp)
        val BAR = DpSize(130.dp, 48.dp)
        val WIDE_BAR = DpSize(230.dp, 48.dp)
        val CARD = DpSize(230.dp, 130.dp)

        /** Redraws every placed widget, e.g. after an Entry is saved or a setting changed. */
        suspend fun refresh(context: Context) {
            runCatching { SaypurseWidget().updateAll(context) }
        }
    }
}

/** Kept under its old name so widgets already on the home screen carry on working. */
class MicWidget : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SaypurseWidget()
}

fun captureIntent(context: Context): PendingIntent = PendingIntent.getActivity(
    context, 0, captureLaunch(context),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

private fun captureLaunch(context: Context) =
    Intent(context, QuickCaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

private val TextColor = ColorProvider(R.color.widget_text)
private val Muted = ColorProvider(R.color.widget_muted)
private val AccentText = ColorProvider(R.color.widget_accent_text)
private val OnAccent = ColorProvider(R.color.widget_on_accent)

@Composable
private fun Content(s: SaypurseWidget.Snapshot?) {
    val context = androidx.glance.LocalContext.current
    val capture = actionStartActivity(captureLaunch(context))
    val size = LocalSize.current
    // Responsive mode hands us the matching bucket's size, not the real one.
    when (size) {
        SaypurseWidget.ORB -> Orb(capture)
        SaypurseWidget.BAR -> Bar(capture, wide = false)
        SaypurseWidget.WIDE_BAR -> Bar(capture, wide = true)
        else -> Card(s, capture, open = actionStartActivity(Intent(context, MainActivity::class.java)))
    }
}

/** One cell: just the mic. */
@Composable
private fun Orb(capture: Action) {
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        MicButton(capture, 52)
    }
}

@Composable
private fun MicButton(capture: Action, sizeDp: Int) {
    Box(
        GlanceModifier.size(sizeDp.dp).background(ImageProvider(R.drawable.widget_bg)).clickable(capture)
            .semantics { contentDescription = "Tell Saypurse" },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            ImageProvider(R.drawable.ic_mic), contentDescription = null,
            colorFilter = ColorFilter.tint(OnAccent), modifier = GlanceModifier.size((sizeDp * 0.48f).dp),
        )
    }
}

/** A row: the bar you tap and talk to, like a search bar. */
@Composable
private fun Bar(capture: Action, wide: Boolean) {
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BarBody(capture, wide, ImageProvider(R.drawable.widget_pill), GlanceModifier.fillMaxWidth().height(60.dp))
    }
}

@Composable
private fun BarBody(capture: Action, wide: Boolean, bg: ImageProvider, modifier: GlanceModifier) {
    Row(
        modifier.background(bg).cornerRadius(200.dp).clickable(capture).padding(horizontal = 8.dp)
            .semantics { contentDescription = "Tell Saypurse what you spent" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (wide) {
            Box(
                GlanceModifier.size(40.dp).background(ImageProvider(R.drawable.widget_bg)),
                contentAlignment = Alignment.Center,
            ) {
                Image(ImageProvider(R.drawable.ic_logo_mark), contentDescription = null, modifier = GlanceModifier.size(32.dp))
            }
            Spacer(GlanceModifier.width(12.dp))
        } else {
            Spacer(GlanceModifier.width(8.dp))
        }
        Column(GlanceModifier.defaultWeight()) {
            Text(
                "Tell Saypurse", maxLines = 1,
                style = TextStyle(color = TextColor, fontSize = 15.sp, fontWeight = FontWeight.Bold),
            )
            if (wide) Text("What did you spend?", maxLines = 1, style = TextStyle(color = Muted, fontSize = 12.sp))
        }
        MicButton(capture, 44)
    }
}

/** Two rows or more: this month above the bar. */
@Composable
private fun Card(s: SaypurseWidget.Snapshot?, capture: Action, open: Action) {
    Column(
        GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_card)).cornerRadius(28.dp).padding(16.dp),
    ) {
        Column(GlanceModifier.fillMaxWidth().defaultWeight().clickable(open)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Saypurse", style = TextStyle(color = AccentText, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.defaultWeight())
                if (s != null) Text(s.month, style = TextStyle(color = Muted, fontSize = 12.sp))
            }
            Spacer(GlanceModifier.height(6.dp))
            if (s?.spent != null) {
                Text("Spent this month", style = TextStyle(color = Muted, fontSize = 12.sp))
                Text(taka(s.spent), maxLines = 1, style = TextStyle(color = TextColor, fontSize = 28.sp, fontWeight = FontWeight.Bold))
                if (s.last != null) Text(s.last, maxLines = 1, style = TextStyle(color = Muted, fontSize = 12.sp))
            } else {
                Text("Just say it", style = TextStyle(color = TextColor, fontSize = 20.sp, fontWeight = FontWeight.Bold))
                Text(
                    "“Lunch 250, rickshaw 60” or “Gave Rafi 500”", maxLines = 2,
                    style = TextStyle(color = Muted, fontSize = 13.sp),
                )
            }
        }
        Spacer(GlanceModifier.height(10.dp))
        BarBody(capture, wide = true, ImageProvider(R.drawable.widget_inset_pill), GlanceModifier.fillMaxWidth().height(56.dp))
    }
}
