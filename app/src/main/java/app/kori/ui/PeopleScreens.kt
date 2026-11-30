package app.kori.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.kori.core.Direction
import app.kori.core.LedgerLine
import app.kori.core.describeBalance
import app.kori.data.PersonLedger
import kotlin.math.abs

private val Green = Color(0xFF1E783C)
private val Red = Color(0xFFB42828)

@Composable
private fun balanceColor(b: Long) = when {
    b > 0 -> Green
    b < 0 -> Red
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** Everyone the Owner has money history with, biggest Balance first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeopleScreen(people: List<PersonLedger>, open: (Long) -> Unit, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("People") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        if (people.isEmpty()) {
            Text(
                "No one yet. Say something like “Rafi ke 500 dilam”.",
                Modifier.padding(pad).padding(24.dp),
            )
            return@Scaffold
        }
        LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            items(people, key = { it.person.id }) { pl ->
                val b = pl.ledger.balance
                Row(
                    Modifier.fillMaxWidth().clickable { open(pl.person.id) }.padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(pl.person.name, style = MaterialTheme.typography.titleMedium)
                        Text(describeBalance(b, pl.person.name), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(taka(abs(b)), style = MaterialTheme.typography.titleMedium, color = balanceColor(b))
                }
                HorizontalDivider()
            }
        }
    }
}

/** One Person's khata: Balance, history, Statement, rename and merge. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonScreen(
    pl: PersonLedger,
    others: List<PersonLedger>,
    onShare: (lines: List<LedgerLine>) -> Unit,
    onRename: (String) -> Unit,
    onMerge: (intoId: Long) -> Unit,
    onBack: () -> Unit,
) {
    val name = pl.person.name
    val ledger = pl.ledger
    val b = ledger.balance
    var full by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var merging by remember { mutableStateOf(false) }
    val shown = if (full) ledger.lines else ledger.sinceSettled()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(name) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(enabled = shown.isNotEmpty(), onClick = { onShare(shown) }) { Icon(Icons.Default.Share, "Share statement") }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                        if (others.isNotEmpty()) {
                            DropdownMenuItem(text = { Text("Merge into…") }, onClick = { menu = false; merging = true })
                        }
                    }
                },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp)) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text(describeBalance(b, name), style = MaterialTheme.typography.titleMedium)
                        Text(
                            taka(abs(b)), style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Bold, color = balanceColor(b),
                        )
                        ledger.lastSettled()?.let {
                            Text("Last settled ${dayLabel(it)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !full, onClick = { full = false }, label = { Text("Since settled") })
                    FilterChip(selected = full, onClick = { full = true }, label = { Text("Full history") })
                }
                Spacer(Modifier.size(8.dp))
            }
            items(shown.reversed(), key = { it.txn.id }) { l -> LedgerRow(l, name) }
            item {
                Text(
                    "Tap share to send this as an image. + adds to what $name owes you, − reduces it.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
        }
    }

    if (renaming) {
        var text by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename $name") },
            text = { OutlinedTextField(text, { text = it }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = text.isNotBlank() && text.trim() != name, onClick = { onRename(text.trim()); renaming = false }) {
                    Text("Rename")
                }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
    if (merging) {
        AlertDialog(
            onDismissRequest = { merging = false },
            title = { Text("Merge $name into…") },
            text = {
                Column {
                    Text(
                        "All of $name's entries move to the person you pick, and \"$name\" is remembered as another name for them.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    others.forEach { o ->
                        TextButton(onClick = { onMerge(o.person.id); merging = false }) { Text(o.person.name) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { merging = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LedgerRow(l: LedgerLine, person: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(directionWords(l.txn.direction, person), fontWeight = FontWeight.SemiBold)
            Text(
                listOf(dayLabel(l.txn.date), l.txn.note).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            val sign = if (l.txn.direction == Direction.GAVE) "+" else "−"
            Text(
                sign + taka(l.txn.amount), style = MaterialTheme.typography.titleMedium,
                color = if (l.txn.direction == Direction.RECEIVED) Green else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "bal " + (if (l.balanceAfter < 0) "−" else "") + taka(abs(l.balanceAfter)),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
    HorizontalDivider()
}
