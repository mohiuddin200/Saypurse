package app.saypurse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.saypurse.core.Direction
import app.saypurse.core.DraftEntry
import app.saypurse.core.Kind
import app.saypurse.core.ME
import app.saypurse.core.shares
import app.saypurse.data.EntryWithPerson
import app.saypurse.data.TripView
import app.saypurse.data.toSaved
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private enum class Show(val label: String) { ALL("All"), SPENT("Spent"), INCOME("Income"), PEOPLE("People") }

/** The Owner's share so far of an open Trip, in one month. */
internal fun shareIn(v: TripView, month: YearMonth): Long =
    v.expenses.filter { !it.payment && YearMonth.from(LocalDate.parse(it.date)) == month }.sumOf { it.shares()[ME] ?: 0 }

/**
 * One month of Entries, for checking and fixing by hand: what went out and came in, by Category,
 * then every Entry by day. Tap one to change it. Asking by voice is one tap away at the bottom.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MonthsScreen(
    month: YearMonth,
    entries: List<EntryWithPerson>,
    openTrips: List<TripView>,
    categories: List<String>,
    sources: List<String>,
    onMonth: (YearMonth) -> Unit,
    onEdit: (Long, DraftEntry) -> Unit,
    onDelete: (Long) -> Unit,
    onOpenTrip: (Long) -> Unit,
    onAsk: () -> Unit,
    openSettings: () -> Unit,
) {
    val c = Saypurse.colors
    var show by remember { mutableStateOf(Show.ALL) }
    var editing by remember { mutableStateOf<EntryWithPerson?>(null) }
    var deleting by remember { mutableStateOf<EntryWithPerson?>(null) }
    val monthName = month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val tripsNow = openTrips.map { it to shareIn(it, month) }.filter { it.second > 0 }

    val spentEntries = entries.filter { it.entry.kind == "expense" }
    val spent = spentEntries.sumOf { it.entry.amount } + tripsNow.sumOf { it.second }
    val income = entries.filter { it.entry.kind == "income" }.sumOf { it.entry.amount }
    val lent = entries.filter { it.entry.kind == "person" }.sumOf {
        when (it.entry.direction) { "gave" -> it.entry.amount; "received" -> -it.entry.amount; else -> 0 }
    }
    val byLabel = (spentEntries.groupBy { it.entry.label ?: "Other" }.mapValues { (_, v) -> v.sumOf { it.entry.amount } } +
        (if (tripsNow.isEmpty()) emptyMap() else mapOf("Open trips" to tripsNow.sumOf { it.second })))
        .entries.sortedByDescending { it.value }
    val palette = listOf(c.accent, c.info, Color(0xFFF5B971), Color(0xFFB79CF5))
    val bars = byLabel.take(4).mapIndexed { i, (l, v) -> Triple(l, v, palette[i]) } +
        byLabel.drop(4).sumOf { it.value }.let { if (it > 0) listOf(Triple("Other", it, c.muted.copy(alpha = 0.5f))) else emptyList() }

    val shown = entries.filter {
        when (show) {
            Show.ALL -> true
            Show.SPENT -> it.entry.kind == "expense"
            Show.INCOME -> it.entry.kind == "income"
            Show.PEOPLE -> it.entry.kind == "person"
        }
    }
    val days = shown.groupBy { it.entry.date }.toSortedMap(compareByDescending { it })

    SaypurseScreen {
        SaypurseTopBar(actions = { SettingsButton(openSettings) })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onMonth(month.minusMonths(1)) }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month", tint = c.text)
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$monthName ${month.year}", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                            Text("${entries.size} ${if (entries.size == 1) "entry" else "entries"}", color = c.muted, fontSize = 12.sp)
                        }
                        IconButton(onClick = { onMonth(month.plusMonths(1)) }, enabled = month < YearMonth.now()) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month", tint = if (month < YearMonth.now()) c.text else c.border)
                        }
                    }
                }
                item {
                    SaypurseCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Spent in $monthName", color = c.muted, fontSize = 13.sp)
                            Text(taka(spent), fontSize = 32.sp, fontWeight = FontWeight.Bold)
                            if (bars.isNotEmpty()) {
                                Row(Modifier.padding(top = 12.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    bars.forEach { (_, v, col) -> Box(Modifier.weight(v.toFloat().coerceAtLeast(1f)).fillMaxHeight().background(col)) }
                                }
                                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    bars.forEach { (l, v, col) ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Box(Modifier.size(8.dp).clip(CircleShape).background(col))
                                            Text("$l ${taka(v)}", color = c.muted, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                            Row(Modifier.padding(top = 14.dp)) {
                                Small("Income", taka(income), c.positive)
                                val left = income - spent
                                Small(if (left >= 0) "Left over" else "Over by", taka(kotlin.math.abs(left)), if (left >= 0) c.text else c.negative)
                                Small(if (lent >= 0) "Lent out" else "Got back", taka(kotlin.math.abs(lent)), c.text)
                            }
                        }
                    }
                }
                if (tripsNow.isNotEmpty()) {
                    item {
                        SaypurseCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(18.dp)) {
                            tripsNow.forEachIndexed { i, (v, share) ->
                                if (i > 0) HorizontalDivider(color = c.border)
                                Row(
                                    Modifier.fillMaxWidth().clickable { onOpenTrip(v.row.id) }.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Tile(Tone.ACCENT, size = 38.dp, icon = Icons.Outlined.Luggage)
                                    Column(Modifier.weight(1f)) {
                                        Text(v.row.name, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                                        Text("Open trip · your share so far", color = c.muted, fontSize = 12.5.sp)
                                    }
                                    Text("−${taka(share)}", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                }
                            }
                        }
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Show.entries.forEach { f -> SaypurseChip(f.label, selected = show == f, onClick = { show = f }) }
                    }
                }
                if (days.isEmpty()) {
                    item {
                        Text(
                            if (entries.isEmpty()) "Nothing in $monthName yet.\nSay one on Talk." else "Nothing here.",
                            Modifier.fillMaxWidth().padding(40.dp), color = c.muted, textAlign = TextAlign.Center,
                        )
                    }
                }
                days.forEach { (date, list) ->
                    item(key = date) {
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 6.dp)) {
                                Text(dayHeader(date).uppercase(), Modifier.weight(1f), color = c.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp)
                                val out = list.filter { it.entry.kind == "expense" }.sumOf { it.entry.amount }
                                if (out > 0) Text(taka(out), color = c.muted, fontSize = 12.sp)
                            }
                            SaypurseCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                                list.forEachIndexed { i, e ->
                                    if (i > 0) HorizontalDivider(color = c.border)
                                    EntryRowLine(e) {
                                        val trip = e.entry.tripId
                                        if (trip != null) onOpenTrip(trip) else editing = e
                                    }
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.size(90.dp)) }
            }
            // Asking is the main way in; this sends the Owner to Talk with the mic already on.
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(c.bg.copy(alpha = 0.92f))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(c.surface)
                        .border(1.dp, c.border, RoundedCornerShape(28.dp)).clickable(onClick = onAsk)
                        .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Ask about $monthName…", Modifier.weight(1f), color = c.muted, fontSize = 14.sp)
                    Box(Modifier.size(40.dp).clip(CircleShape).background(c.accent), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Mic, "Ask by voice", tint = c.onAccent, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }

    editing?.let { e ->
        EditEntrySheet(
            entry = e.toSaved().entry,
            categories = categories,
            sources = sources,
            onDismiss = { editing = null },
            onSave = { onEdit(e.entry.id, it); editing = null },
            onRemove = { deleting = e; editing = null },
        )
    }
    deleting?.let { e ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this entry?") },
            text = { Text("${e.entry.note.ifBlank { e.entry.label ?: "Entry" }}, ${taka(e.entry.amount)} on ${dayLabel(e.entry.date)}. This can't be undone.") },
            confirmButton = { TextButton(onClick = { onDelete(e.entry.id); deleting = null }) { Text("Delete", color = c.negative) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun RowScope.Small(label: String, value: String, color: Color) {
    val c = Saypurse.colors
    Column(Modifier.weight(1f)) {
        Text(value, color = color, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Text(label, color = c.muted, fontSize = 12.sp)
    }
}

private fun dayHeader(iso: String): String {
    val d = LocalDate.parse(iso)
    val today = LocalDate.now()
    return when (d) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> d.format(DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH))
    }
}

@Composable
private fun EntryRowLine(e: EntryWithPerson, onClick: () -> Unit) {
    val c = Saypurse.colors
    val d = e.toSaved().entry
    val (sign, color) = when {
        d.kind == Kind.INCOME -> "+" to c.positive
        d.kind == Kind.PERSON && d.direction == Direction.RECEIVED -> "+" to c.positive
        d.kind == Kind.PERSON && d.direction == Direction.FORGAVE -> "" to c.muted
        else -> "−" to c.text
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            e.entry.tripId != null -> Tile(Tone.ACCENT, size = 38.dp, icon = Icons.Outlined.Luggage)
            d.kind == Kind.EXPENSE -> Tile(Tone.INFO, size = 38.dp, icon = Icons.Outlined.Receipt)
            d.kind == Kind.INCOME -> Tile(Tone.POSITIVE, size = 38.dp, icon = Icons.Outlined.Payments)
            else -> Tile(Tone.NEUTRAL, size = 38.dp, letter = initial(d.person))
        }
        Column(Modifier.weight(1f)) {
            Text(d.note.ifBlank { headline(d) }, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1)
            val sub = when (d.kind) {
                Kind.EXPENSE -> d.label ?: "Other"
                Kind.INCOME -> "Income · ${d.label ?: "Other"}"
                Kind.PERSON -> headline(d)
            }
            Text(sub, color = c.muted, fontSize = 12.5.sp, maxLines = 1)
        }
        Text(sign + taka(d.amount), color = color, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}
