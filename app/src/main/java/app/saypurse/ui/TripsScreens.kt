package app.saypurse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.saypurse.core.ME
import app.saypurse.core.TripExpense
import app.saypurse.core.eachRange
import app.saypurse.data.TripView
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** "28–30 Nov 2026" */
fun tripDays(v: TripView): String {
    val (a, b) = v.days.let { LocalDate.parse(it.first) to LocalDate.parse(it.second) }
    val mon = DateTimeFormatter.ofPattern("MMM")
    return when {
        a == b -> a.format(DateTimeFormatter.ofPattern("d MMM yyyy"))
        a.month == b.month && a.year == b.year -> "${a.dayOfMonth}–${b.dayOfMonth} ${b.format(mon)} ${b.year}"
        else -> "${a.dayOfMonth} ${a.format(mon)} – ${b.dayOfMonth} ${b.format(mon)} ${b.year}"
    }
}

/** "৳583" or "৳583–584" when the split doesn't divide evenly. */
fun eachText(x: TripExpense): String = x.eachRange().let { (lo, hi) -> if (lo == hi) taka(lo) else "${taka(lo)}–${hi}" }

fun who(name: String) = if (name == ME) "You" else name

@Composable
private fun netText(net: Long): Pair<String, Color> {
    val c = Saypurse.colors
    return when {
        net > 0 -> "+${taka(net)}" to c.positive
        net < 0 -> "−${taka(-net)}" to c.negative
        else -> "Even" to c.muted
    }
}

/** Every Trip: open ones first, then closed. */
@Composable
fun TripsScreen(
    trips: List<TripView>,
    activeId: Long?,
    open: (Long) -> Unit,
    newTrip: (String, List<String>) -> Unit,
    openSettings: () -> Unit,
) {
    val c = Saypurse.colors
    var adding by remember { mutableStateOf(false) }
    SaypurseScreen {
        SaypurseTopBar(actions = { SettingsButton(openSettings) })
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text("Trips", Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp), fontSize = 24.sp, fontWeight = FontWeight.SemiBold) }
            val (openOnes, closed) = trips.partition { !it.row.closed }
            if (trips.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 48.dp, start = 32.dp, end = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BigIcon(Icons.Outlined.Luggage)
                        Text("No trips yet", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Going somewhere with friends? On Talk, say “start a trip to Sajek with Rafi and Tanvir”, then just say what you spend. Saypurse splits it and works out who pays whom.",
                            color = c.muted, fontSize = 14.sp, textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            items(openOnes, key = { it.row.id }) { TripCard(it, it.row.id == activeId) { open(it.row.id) } }
            if (closed.isNotEmpty()) item { SectionLabel("Closed") }
            items(closed, key = { it.row.id }) { TripCard(it, false) { open(it.row.id) } }
            if (trips.isNotEmpty()) {
                item {
                    Text(
                        "Say “start a trip to … with …” on Talk.", Modifier.fillMaxWidth().padding(top = 8.dp),
                        color = c.muted, fontSize = 13.sp, textAlign = TextAlign.Center,
                    )
                }
            }
            item {
                Box(Modifier.fillMaxWidth().padding(bottom = 24.dp), contentAlignment = Alignment.Center) {
                    TextButton(onClick = { adding = true }) { Text("New trip by hand", color = c.muted.copy(alpha = 0.75f), fontSize = 13.sp) }
                }
            }
        }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        var people by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("New trip") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SaypurseField(name, { name = it }, label = "Trip name", placeholder = "e.g. Cox's Bazar")
                    SaypurseField(people, { people = it }, label = "Who's coming (besides you)", placeholder = "Rahim, Karim, Sumi", singleLine = false, maxLines = 3)
                }
            },
            confirmButton = {
                val others = people.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
                TextButton(enabled = name.isNotBlank() && others.isNotEmpty(), onClick = { newTrip(name.trim(), others); adding = false }) { Text("Start") }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SectionLabel(text: String, trailing: String? = null, action: (@Composable () -> Unit)? = null) {
    val c = Saypurse.colors
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), Modifier.weight(1f), color = c.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp)
        trailing?.let { Text(it, color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(end = 8.dp)) }
        action?.invoke()
    }
}

@Composable
private fun Badge(text: String, on: Boolean) {
    val c = Saypurse.colors
    Text(
        text, Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) c.accentSoft else c.neutralSoft).padding(horizontal = 8.dp, vertical = 2.dp),
        color = if (on) c.accentText else c.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun Avatars(names: List<String>) {
    val c = Saypurse.colors
    Row {
        names.take(6).forEachIndexed { i, n ->
            Box(
                Modifier.offset(x = (-6 * i).dp).size(28.dp).clip(CircleShape).background(c.surface).padding(2.dp)
                    .clip(CircleShape).background(c.neutralSoft),
                contentAlignment = Alignment.Center,
            ) { Text(initial(who(n)), fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun TripCard(v: TripView, active: Boolean, onClick: () -> Unit) {
    val c = Saypurse.colors
    SaypurseCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp), onClick = onClick, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(v.row.name, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                if (v.row.closed) Badge("Closed", false) else if (active) Badge("On Talk", true)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatars(v.members)
                Spacer(Modifier.weight(1f))
                val (t, col) = netText(v.myNet)
                Text(taka(v.total), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("  ·  ", color = c.muted, fontSize = 13.sp)
                Text(
                    when {
                        v.myNet > 0 -> "you will get $t".replace("+", "")
                        v.myNet < 0 -> "you will give ${taka(-v.myNet)}"
                        else -> "you're even"
                    },
                    color = if (v.myNet == 0L) c.muted else col, fontSize = 13.sp,
                )
            }
            Text("${tripDays(v)} · ${v.expenses.size} expenses", color = c.muted, fontSize = 13.sp)
        }
    }
}

/** One Trip: totals, who pays whom, who paid what, and every expense. */
@Composable
fun TripScreen(
    v: TripView,
    active: Boolean,
    onBack: () -> Unit,
    onUse: (Boolean) -> Unit,
    onShare: () -> Unit,
    onClose: () -> Unit,
    onReopen: () -> Unit,
    onDelete: () -> Unit,
    onSaveExpense: (TripExpense) -> Unit,
    onDeleteExpense: (Long) -> Unit,
    onEdit: (name: String, renames: Map<String, String>, added: List<String>, removed: List<String>) -> Unit,
) {
    val c = Saypurse.colors
    val closed = v.row.closed
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<TripExpense?>(null) }
    var confirmClose by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var editTrip by remember { mutableStateOf(false) }

    SaypurseScreen {
        SaypurseTopBar(title = v.row.name, onBack = onBack, actions = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More", tint = c.text) }
                DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = c.surfaceHigh) {
                    if (!closed) DropdownMenuItem(text = { Text("Edit trip and people") }, onClick = { menu = false; editTrip = true })
                    DropdownMenuItem(text = { Text("Delete trip", color = c.negative) }, onClick = { menu = false; confirmDelete = true })
                }
            }
        })
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${tripDays(v)} · ${v.members.size} people · equal splits", color = c.muted, fontSize = 13.sp)
                        if (closed) Badge("Closed", false)
                    }
                    if (!closed) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (active) "New spending on Talk goes here." else "New spending on Talk is just yours.",
                                Modifier.weight(1f), color = c.muted, fontSize = 13.sp,
                            )
                            TextButton(onClick = { onUse(!active) }) {
                                Text(if (active) "Stop" else "Add to this trip", color = c.accentText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            item {
                SaypurseCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.padding(16.dp)) {
                        Figure("Trip total", taka(v.total), c.text, big = true)
                        Figure("Your share", taka(v.myShare), c.text)
                        val (t, col) = netText(v.myNet)
                        Figure(
                            when { v.myNet > 0 -> "You will get"; v.myNet < 0 -> "You will give"; else -> "You're even" },
                            if (v.myNet == 0L) "৳0" else t.removePrefix("+").removePrefix("−"), col,
                        )
                    }
                }
            }
            item { SectionLabel("Settle up", "${v.settle.size} payment${if (v.settle.size == 1) "" else "s"}") }
            item {
                SaypurseCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(18.dp)) {
                    if (v.settle.isEmpty()) Text("Everyone is even.", Modifier.padding(16.dp), color = c.muted)
                    v.settle.forEachIndexed { i, tr ->
                        if (i > 0) HorizontalDivider(color = c.border)
                        Line(
                            tile = { Tile(Tone.NEUTRAL, size = 38.dp, letter = initial(who(tr.from))) },
                            title = "${who(tr.from)} → ${who(tr.to)}",
                            sub = when { tr.to == ME -> "Pays you"; tr.from == ME -> "You pay"; else -> "Between them" },
                        ) { Text(taka(tr.amount), fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
                    }
                }
            }
            item { SectionLabel("Who paid what") }
            item {
                SaypurseCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(18.dp)) {
                    v.balances.forEachIndexed { i, b ->
                        if (i > 0) HorizontalDivider(color = c.border)
                        Line(
                            tile = { Tile(Tone.NEUTRAL, size = 38.dp, letter = initial(who(b.name))) },
                            title = who(b.name),
                            sub = "Paid ${taka(b.paid)} · Share ${taka(b.share)}",
                        ) {
                            val (t, col) = netText(b.net)
                            Column(horizontalAlignment = Alignment.End) {
                                Text(t, color = col, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                if (b.net != 0L) Text(if (b.net > 0) "gets back" else "pays", color = c.muted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
            item {
                SectionLabel("Expenses", "${v.expenses.size}") {
                    if (!closed) {
                        TextButton(onClick = {
                            editing = TripExpense(0, 0, LocalDate.now().toString(), "", ME, v.members)
                        }) { Text("Add", color = c.muted, fontSize = 13.sp) }
                    }
                }
            }
            item {
                SaypurseCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(18.dp)) {
                    if (v.expenses.isEmpty()) {
                        Text("Nothing yet. Pick this trip on Talk and just say what you spend.", Modifier.padding(16.dp), color = c.muted, fontSize = 14.sp)
                    }
                    v.expenses.sortedWith(compareByDescending<TripExpense> { it.date }.thenByDescending { it.id }).forEachIndexed { i, x ->
                        if (i > 0) HorizontalDivider(color = c.border)
                        Line(
                            tile = { Tile(Tone.ACCENT, size = 38.dp, letter = initial(x.note.ifBlank { "P" })) },
                            title = x.note.ifBlank { if (x.payment) "Payment" else "Expense" },
                            sub = "${dayLabel(x.date)} · " + if (x.payment) "${who(x.payer)} → ${who(x.split.first())}"
                            else "${who(x.payer)} paid · ÷${x.split.size}, ${eachText(x)} each",
                            onClick = if (closed) null else ({ editing = x }),
                        ) { Text(taka(x.amount), fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
                    }
                }
            }
            item { Spacer(Modifier.size(12.dp)) }
        }
        BottomAction {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SecondaryButton(if (closed) "Reopen" else "Close trip", { if (closed) onReopen() else confirmClose = true }, height = 56.dp)
                Box(Modifier.weight(1f)) {
                    PrimaryButton("Share split image", onShare, modifier = Modifier.fillMaxWidth(), enabled = v.expenses.isNotEmpty(), uppercase = false)
                }
            }
        }
    }

    editing?.let { x ->
        TripExpenseSheet(
            members = v.members,
            expense = x,
            onDismiss = { editing = null },
            onSave = { onSaveExpense(it); editing = null },
            onDelete = if (x.id != 0L) ({ onDeleteExpense(x.id); editing = null }) else null,
        )
    }
    if (confirmClose) {
        val mine = v.settle.filter { it.from == ME || it.to == ME }
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text("Close ${v.row.name}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Your share, ${taka(v.myShare)}, is added to your spending under Trips.")
                    if (mine.isNotEmpty()) {
                        Text("These go on People, so you can settle them like any khata:")
                        mine.forEach { tr ->
                            Text(if (tr.to == ME) "• You will get ${taka(tr.amount)} from ${tr.from}" else "• You will give ${taka(tr.amount)} to ${tr.to}")
                        }
                    }
                    Text("You can reopen it later; that takes these back out.", color = c.muted, fontSize = 13.sp)
                }
            },
            confirmButton = { TextButton(onClick = { confirmClose = false; onClose() }) { Text("Close trip") } },
            dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${v.row.name}?") },
            text = { Text("This removes the trip and its ${v.expenses.size} expenses for good${if (closed) ", and takes back what closing it added to your spending and People" else ""}. It can't be undone.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete", color = c.negative) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
    if (editTrip) EditTripDialog(v, onDismiss = { editTrip = false }) { n, r, a, d -> onEdit(n, r, a, d); editTrip = false }
}

@Composable
private fun RowScope.Figure(label: String, value: String, color: Color, big: Boolean = false) {
    val c = Saypurse.colors
    Column(Modifier.weight(1f)) {
        Text(value, color = color, fontSize = if (big) 22.sp else 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = if (big) 0.dp else 4.dp))
        Text(label, color = c.muted, fontSize = 12.sp)
    }
}

@Composable
private fun Line(
    tile: @Composable () -> Unit,
    title: String,
    sub: String,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit,
) {
    val c = Saypurse.colors
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        tile()
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1)
            Text(sub, color = c.muted, fontSize = 12.5.sp, maxLines = 2)
        }
        trailing()
    }
}

/** Rename the Trip, rename or remove people (only those not on any expense), add people. */
@Composable
private fun EditTripDialog(
    v: TripView,
    onDismiss: () -> Unit,
    onSave: (String, Map<String, String>, List<String>, List<String>) -> Unit,
) {
    val c = Saypurse.colors
    var name by remember { mutableStateOf(v.row.name) }
    val used = remember(v) { v.expenses.flatMap { listOf(it.payer) + it.split }.toSet() }
    // original name (null for someone new) to the name in the field
    val rows = remember(v) { mutableStateListOf<Pair<String?, String>>().apply { addAll(v.members.filter { it != ME }.map { it to it }) } }
    var removed by remember(v) { mutableStateOf(listOf<String>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit trip") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SaypurseField(name, { name = it }, label = "Trip name")
                FieldLabel("People besides you")
                rows.forEachIndexed { i, (orig, cur) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SaypurseField(cur, { rows[i] = orig to it }, modifier = Modifier.weight(1f))
                        val canRemove = orig == null || orig !in used
                        IconButton(enabled = canRemove, onClick = {
                            if (orig != null) removed = removed + orig
                            rows.removeAt(i)
                        }) { Icon(Icons.Default.Close, "Remove", tint = if (canRemove) c.muted else c.border) }
                    }
                }
                TextButton(onClick = { rows.add(null to "") }) { Text("Add a person", color = c.accentText) }
                if (used.any { it != ME }) Text("People on an expense can be renamed but not removed.", color = c.muted, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val renames = rows.mapNotNull { (o, cur) -> if (o != null && cur.isNotBlank() && cur.trim() != o) o to cur.trim() else null }.toMap()
                val added = rows.filter { it.first == null && it.second.isNotBlank() }.map { it.second.trim() }
                onSave(name, renames, added, removed)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Change one Trip Expense or Trip Payment: amount, what for, date, who paid, and who it's split between. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TripExpenseSheet(
    members: List<String>,
    expense: TripExpense,
    onDismiss: () -> Unit,
    onSave: (TripExpense) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val c = Saypurse.colors
    var payment by remember { mutableStateOf(expense.payment) }
    var amount by remember { mutableStateOf(if (expense.amount > 0) expense.amount.toString() else "") }
    var note by remember { mutableStateOf(expense.note) }
    var date by remember { mutableStateOf(expense.date) }
    var payer by remember { mutableStateOf(expense.payer) }
    var split by remember { mutableStateOf(expense.split.toSet()) }
    var to by remember { mutableStateOf(if (expense.payment) expense.split.firstOrNull() else null) }

    val amt = amount.toLongOrNull() ?: 0
    val dateOk = runCatching { LocalDate.parse(date) }.getOrNull()?.let { !it.isAfter(LocalDate.now()) } == true
    val ok = amt > 0 && dateOk && if (payment) to != null && to != payer else split.isNotEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = if (c.dark) Color(0xFF121417) else c.surface,
        contentColor = c.text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = c.border) },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(if (expense.id == 0L && expense.amount == 0L) "Add to the trip" else "Change trip expense", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            PillSwitch(listOf(false to "Expense", true to "Payment"), payment, { payment = it })
            SaypurseField(amount, { amount = it.filter(Char::isDigit) }, label = "Amount *", prefix = "৳ ", keyboardType = KeyboardType.Number, isError = amt <= 0)
            SaypurseField(note, { note = it }, label = if (payment) "Note" else "What for", placeholder = if (payment) "e.g. Paid back" else "e.g. Dinner at the beach")
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SaypurseField(date, { date = it }, label = "Date", placeholder = "YYYY-MM-DD", isError = !dateOk)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val today = LocalDate.now()
                    listOf("Today" to today, "Yesterday" to today.minusDays(1), "2 days ago" to today.minusDays(2)).forEach { (t, d) ->
                        SaypurseChip(t, selected = date == d.toString(), onClick = { date = d.toString() })
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FieldLabel(if (payment) "Who gave the money" else "Paid by")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    members.forEach { m -> SaypurseChip(who(m), selected = m == payer, onClick = { payer = m }) }
                }
            }
            if (payment) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FieldLabel("Who got it")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        members.filter { it != payer }.forEach { m -> SaypurseChip(who(m), selected = m == to, onClick = { to = m }) }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FieldLabel("Split equally between")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        members.forEach { m ->
                            val on = m in split
                            SaypurseChip((if (on) "✓ " else "") + who(m), selected = on, onClick = { split = if (on) split - m else split + m })
                        }
                    }
                    val n = split.size
                    Text(
                        if (n == 0) "Pick at least one person" else "$n ${if (n == 1) "person" else "people"}, ${eachText(TripExpense(0, amt, date, "", payer, members.filter { it in split }))} each",
                        color = if (n == 0) c.negative else c.muted, fontSize = 13.sp,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onDelete != null) {
                    SecondaryButton("Delete", onDelete, height = 56.dp, color = c.negative, container = c.negativeSoft, borderColor = c.negativeSoft)
                }
                Box(Modifier.weight(1f)) {
                    PrimaryButton(
                        "Done", enabled = ok, modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            onSave(
                                expense.copy(
                                    amount = amt, note = note.trim(), date = date, payer = payer, payment = payment,
                                    split = if (payment) listOf(to!!) else members.filter { it in split },
                                ),
                            )
                        },
                    )
                }
            }
        }
    }
}

