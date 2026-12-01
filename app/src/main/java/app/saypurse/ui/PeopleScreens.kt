package app.saypurse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.People
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.saypurse.core.Direction
import app.saypurse.core.LedgerLine
import app.saypurse.core.describeBalance
import app.saypurse.data.PersonLedger
import kotlin.math.abs

/** Everyone the Owner has money history with, biggest Balance first, under the running totals. */
@Composable
fun PeopleScreen(people: List<PersonLedger>, open: (Long) -> Unit, openSettings: () -> Unit) {
    val c = Saypurse.colors
    var query by remember { mutableStateOf("") }
    val shown = if (query.isBlank()) people else people.filter { it.person.name.contains(query.trim(), ignoreCase = true) }

    SaypurseScreen {
        SaypurseTopBar(actions = { SettingsButton(openSettings) })
        if (people.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                BigIcon(Icons.Outlined.People)
                Spacer(Modifier.size(16.dp))
                Text("No one yet", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.size(6.dp))
                Text(
                    "Say something like “Rafi ke 500 dilam” in Chat and they'll show up here.",
                    color = c.muted, fontSize = 14.sp, textAlign = TextAlign.Center,
                )
            }
            return@SaypurseScreen
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Spacer(Modifier.height(4.dp)) }
            item {
                SaypurseField(
                    value = query, onValueChange = { query = it }, placeholder = "Search people",
                    leading = { Icon(Icons.Default.Search, null, tint = c.muted) },
                )
            }
            item { Totals(people) }
            items(shown, key = { it.person.id }) { pl -> PersonRow(pl) { open(pl.person.id) } }
            if (shown.isEmpty()) {
                item { Text("No one called “${query.trim()}”.", color = c.muted, modifier = Modifier.padding(8.dp)) }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

/** Owed to you / You owe / Net, across everyone. */
@Composable
private fun Totals(people: List<PersonLedger>) {
    val c = Saypurse.colors
    val owed = people.sumOf { maxOf(it.ledger.balance, 0L) }
    val owe = people.sumOf { maxOf(-it.ledger.balance, 0L) }
    val net = owed - owe
    SaypurseCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(76.dp).padding(vertical = 14.dp)) {
            Total("Owed to you", taka(owed), c.positive)
            VerticalDivider(color = c.border)
            Total("You owe", taka(owe), c.negative)
            VerticalDivider(color = c.border)
            Total("Net", (if (net > 0) "+" else if (net < 0) "−" else "") + taka(abs(net)), c.text)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Total(label: String, value: String, color: Color) {
    Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Saypurse.colors.muted, fontSize = 12.sp, maxLines = 1)
        Text(value, color = color, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun PersonRow(pl: PersonLedger, onClick: () -> Unit) {
    val c = Saypurse.colors
    val b = pl.ledger.balance
    val state = when {
        b > 0 -> "Owes you"
        b < 0 -> "You owe"
        else -> "Settled"
    }
    val last = pl.ledger.lines.lastOrNull()?.txn?.date?.let(::dayLabel)
    SaypurseCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Tile(balanceTone(b), letter = initial(pl.person.name))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(pl.person.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(listOfNotNull(state, last).joinToString(" · "), color = c.muted, fontSize = 13.sp)
            }
            Text(taka(abs(b)), color = balanceColor(b), fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** One Person's khata: Balance, history, Statement, rename and merge. */
@Composable
fun PersonScreen(
    pl: PersonLedger,
    others: List<PersonLedger>,
    onShare: (lines: List<LedgerLine>) -> Unit,
    onRename: (String) -> Unit,
    onMerge: (intoId: Long) -> Unit,
    onBack: () -> Unit,
) {
    val c = Saypurse.colors
    val name = pl.person.name
    val ledger = pl.ledger
    val b = ledger.balance
    var full by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var merging by remember { mutableStateOf(false) }
    val shown = if (full) ledger.lines else ledger.sinceSettled()

    SaypurseScreen {
        SaypurseTopBar(title = name, onBack = onBack, actions = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More", tint = c.text) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                    if (others.isNotEmpty()) {
                        DropdownMenuItem(text = { Text("Merge into…") }, onClick = { menu = false; merging = true })
                    }
                }
            }
        })
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Spacer(Modifier.height(4.dp)) }
            item {
                SaypurseCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FieldLabel(describeBalance(b, name))
                        Text(
                            taka(abs(b)), color = balanceColor(b),
                            fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp,
                        )
                        ledger.lastSettled()?.let {
                            Text("Last settled ${dayLabel(it)}", color = c.muted, fontSize = 13.sp)
                        }
                    }
                }
            }
            item {
                PillSwitch(listOf(false to "Since settled", true to "Full history"), full, { full = it })
            }
            if (shown.isEmpty()) {
                item { Text("Nothing since the last settle-up.", color = c.muted, modifier = Modifier.padding(8.dp)) }
            } else {
                item {
                    SaypurseCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            shown.reversed().forEachIndexed { i, l ->
                                if (i > 0) HorizontalDivider(color = c.border)
                                LedgerRow(l, name)
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    "+ adds to what $name owes you, − reduces it.",
                    color = c.muted, fontSize = 12.sp, lineHeight = 18.sp,
                )
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
        BottomAction {
            PrimaryButton(
                "Share statement", { onShare(shown) }, Modifier.fillMaxWidth(),
                enabled = shown.isNotEmpty(), icon = Icons.Default.Share,
            )
        }
    }

    if (renaming) {
        var text by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename $name") },
            text = { SaypurseField(text, { text = it }) },
            confirmButton = {
                TextButton(enabled = text.isNotBlank() && text.trim() != name, onClick = { onRename(text.trim()); renaming = false }) {
                    Text("Rename")
                }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel", color = c.muted) } },
        )
    }
    if (merging) {
        AlertDialog(
            onDismissRequest = { merging = false },
            title = { Text("Merge $name into…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "All of $name's entries move to the person you pick, and \"$name\" is remembered as another name for them.",
                        color = c.muted, fontSize = 13.sp,
                    )
                    others.forEach { o ->
                        SaypurseCard(Modifier.fillMaxWidth(), onClick = { onMerge(o.person.id); merging = false }) {
                            Row(
                                Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Tile(balanceTone(o.ledger.balance), size = 36.dp, letter = initial(o.person.name))
                                Text(o.person.name, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { merging = false }) { Text("Cancel", color = c.muted) } },
        )
    }
}

@Composable
private fun LedgerRow(l: LedgerLine, person: String) {
    val c = Saypurse.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(directionWords(l.txn.direction, person), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(
                listOf(dayLabel(l.txn.date), l.txn.note).filter { it.isNotBlank() }.joinToString(" · "),
                color = c.muted, fontSize = 13.sp,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val sign = if (l.txn.direction == Direction.GAVE) "+" else "−"
            Text(
                sign + taka(l.txn.amount), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                color = if (l.txn.direction == Direction.RECEIVED) c.positive else c.text,
            )
            Text(
                "bal " + (if (l.balanceAfter < 0) "−" else "") + taka(abs(l.balanceAfter)),
                color = c.muted, fontSize = 12.sp,
            )
        }
    }
}
