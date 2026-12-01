package app.saypurse.capture

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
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
import androidx.glance.color.ColorProvider
import app.saypurse.SaypurseApp
import app.saypurse.MainActivity
import app.saypurse.QuickCaptureActivity
import app.saypurse.R
import app.saypurse.ui.dayLabel
import app.saypurse.ui.shareIn
import app.saypurse.ui.taka
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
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
    override val sizeMode = SizeMode.Responsive(setOf(ORB, BAR, WIDE_BAR, CARD, TALL_CARD, XL_CARD))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = runCatching { snapshot(context) }.getOrNull()
        provideContent {
            // Glance keeps this session alive and only recomposes on update, so the data is reloaded
            // here each time [refresh] bumps the version; loading it once above would go stale.
            val version by Version.collectAsState()
            val snapshot by produceState(first, version) {
                if (version > 0) value = runCatching { snapshot(context) }.getOrNull()
            }
            Content(snapshot)
        }
    }

    /** One recent Entry as the widget lists it. */
    data class Line(val what: String, val amount: String, val day: String)

    /**
     * What the big widget shows; null [spent] when hidden or not set up. Newest Entry first.
     * [locked]: App Lock is on, which always hides the numbers, since the widget sits outside the lock.
     */
    data class Snapshot(val month: String, val spent: Long?, val recent: List<Line>, val locked: Boolean = false)

    private suspend fun snapshot(context: Context): Snapshot {
        val app = context.applicationContext as SaypurseApp
        val repo = app.repo
        val ym = YearMonth.now()
        val month = ym.month.getDisplayName(DateStyle.FULL, Locale.ENGLISH)
        val s = repo.settings
        if (s.isSetUp && s.appLock) return Snapshot(month, null, emptyList(), locked = true)
        if (!s.isSetUp || !s.widgetTotals) return Snapshot(month, null, emptyList())
        val entries = repo.month(ym).first()
        val trips = repo.trips.first().filter { !it.row.closed }
        val spent = entries.filter { it.entry.kind == "expense" }.sumOf { it.entry.amount } + trips.sumOf { shareIn(it, ym) }
        val recent = repo.recentEntries(MAX_LINES).map { e ->
            val what = when (e.entry.kind) {
                "expense" -> e.entry.label ?: "Other"
                "income" -> e.entry.label ?: "Income"
                else -> if (e.entry.direction == "gave") "Gave ${e.personName}" else "From ${e.personName}"
            }
            val sign = if (e.entry.kind == "income") "+" else ""
            Line(what, "$sign${taka(e.entry.amount)}", dayLabel(e.entry.date))
        }
        return Snapshot(month, spent, recent)
    }

    companion object {
        val ORB = DpSize(48.dp, 48.dp)
        val BAR = DpSize(130.dp, 48.dp)
        val WIDE_BAR = DpSize(230.dp, 48.dp)
        val CARD = DpSize(230.dp, 130.dp)
        val TALL_CARD = DpSize(230.dp, 200.dp)
        val XL_CARD = DpSize(230.dp, 280.dp)
        const val MAX_LINES = 7

        private val Version = MutableStateFlow(0)

        /** Reloads and redraws every placed widget, e.g. after an Entry is saved or a setting changed. */
        suspend fun refresh(context: Context) {
            Version.update { it + 1 }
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

// Day and night pairs, matching res/values(-night)/colors.xml. Glance's resource-based ColorProvider
// is internal to the library, so the values are repeated here.
private val TextColor = ColorProvider(day = Color(0xFF121416), night = Color(0xFFECEEF0))
private val Muted = ColorProvider(day = Color(0xFF5B636C), night = Color(0xFFA3AAB2))
private val AccentText = ColorProvider(day = Color(0xFF0B7F6F), night = Color(0xFF33D1B8))
private val OnAccent = ColorProvider(day = Color(0xFF062923), night = Color(0xFF062923))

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
        else -> Card(
            s, capture, open = actionStartActivity(Intent(context, MainActivity::class.java)),
            lines = when (size) {
                SaypurseWidget.XL_CARD -> SaypurseWidget.MAX_LINES
                SaypurseWidget.TALL_CARD -> 4
                else -> 2
            },
        )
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

/** Two rows or more: this month and the latest Entries, newest on top, above the bar. */
@Composable
private fun Card(s: SaypurseWidget.Snapshot?, capture: Action, open: Action, lines: Int) {
    Column(
        GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_card)).cornerRadius(28.dp).padding(16.dp),
    ) {
        Column(GlanceModifier.fillMaxWidth().defaultWeight().clickable(open)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Saypurse", style = TextStyle(color = AccentText, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.defaultWeight())
                if (s != null) {
                    val month = if (s.spent != null) "${s.month} · ${taka(s.spent)}" else s.month
                    Text(month, maxLines = 1, style = TextStyle(color = Muted, fontSize = 12.sp))
                }
            }
            Spacer(GlanceModifier.height(8.dp))
            when {
                s?.locked == true -> Text(
                    "Saypurse is locked, so your Entries stay hidden here. Tap the mic to add one.",
                    maxLines = 3, style = TextStyle(color = Muted, fontSize = 13.sp),
                )
                s?.spent == null -> Text(
                    "Your latest Entries show here when “Show this month on the widget” is on in Settings.",
                    maxLines = 3, style = TextStyle(color = Muted, fontSize = 13.sp),
                )
                s.recent.isEmpty() -> Text(
                    "Nothing yet. Tap the mic and say what you spent.",
                    maxLines = 2, style = TextStyle(color = Muted, fontSize = 13.sp),
                )
                else -> s.recent.take(lines).forEachIndexed { i, line ->
                    if (i > 0) Spacer(GlanceModifier.height(6.dp))
                    EntryLine(line)
                }
            }
        }
        Spacer(GlanceModifier.height(10.dp))
        BarBody(capture, wide = true, ImageProvider(R.drawable.widget_inset_pill), GlanceModifier.fillMaxWidth().height(56.dp))
    }
}

@Composable
private fun EntryLine(line: SaypurseWidget.Line) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            line.what, maxLines = 1, modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(color = TextColor, fontSize = 14.sp),
        )
        Spacer(GlanceModifier.width(8.dp))
        Text(line.day, maxLines = 1, style = TextStyle(color = Muted, fontSize = 12.sp))
        Spacer(GlanceModifier.width(8.dp))
        Text(line.amount, maxLines = 1, style = TextStyle(color = TextColor, fontSize = 14.sp, fontWeight = FontWeight.Bold))
    }
}
