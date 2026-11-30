package app.kori.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.kori.core.Direction
import app.kori.core.DraftEntry
import app.kori.core.Kind
import java.time.LocalDate

/** Change one Entry of an open Draft: kind, amount, date, Category/Source or Person, note. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditEntryDialog(
    entry: DraftEntry,
    categories: List<String>,
    sources: List<String>,
    onDismiss: () -> Unit,
    onSave: (DraftEntry) -> Unit,
    onRemove: (() -> Unit)?,
) {
    var kind by remember { mutableStateOf(entry.kind) }
    var amount by remember { mutableStateOf(entry.amount.toString()) }
    var date by remember { mutableStateOf(entry.date) }
    var label by remember { mutableStateOf(entry.label.orEmpty()) }
    var person by remember { mutableStateOf(entry.person.orEmpty()) }
    var direction by remember { mutableStateOf(entry.direction ?: Direction.GAVE) }
    var note by remember { mutableStateOf(entry.note) }

    val amountOk = amount.toLongOrNull()?.let { it > 0 } == true
    val dateOk = runCatching { LocalDate.parse(date) }.getOrNull()?.let { !it.isAfter(LocalDate.now()) } == true
    val whoOk = if (kind == Kind.PERSON) person.isNotBlank() else label.isNotBlank()
    val labels = if (kind == Kind.INCOME) sources else categories

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change entry") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Kind.entries.forEachIndexed { i, k ->
                        SegmentedButton(
                            selected = kind == k, onClick = { kind = k },
                            shape = SegmentedButtonDefaults.itemShape(i, Kind.entries.size),
                        ) { Text(kindName(k)) }
                    }
                }
                OutlinedTextField(
                    amount, { amount = it.filter(Char::isDigit) }, label = { Text("Amount (৳)") },
                    isError = !amountOk, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (kind == Kind.PERSON) {
                    OutlinedTextField(person, { person = it }, label = { Text("Person") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf(Direction.GAVE to "I gave", Direction.RECEIVED to "They gave", Direction.FORGAVE to "Forgive")
                            .forEachIndexed { i, (d, t) ->
                            SegmentedButton(
                                selected = direction == d, onClick = { direction = d },
                                shape = SegmentedButtonDefaults.itemShape(i, 3),
                            ) { Text(t) }
                        }
                    }
                } else {
                    OutlinedTextField(
                        label, { label = it },
                        label = { Text(if (kind == Kind.INCOME) "Source" else "Category") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        labels.forEach { l -> FilterChip(selected = l == label, onClick = { label = l }, label = { Text(l) }) }
                    }
                }
                OutlinedTextField(
                    date, { date = it }, label = { Text("Date (YYYY-MM-DD)") }, isError = !dateOk,
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val today = LocalDate.now()
                    listOf("Today" to today, "Yesterday" to today.minusDays(1), "2 days ago" to today.minusDays(2)).forEach { (t, d) ->
                        FilterChip(selected = date == d.toString(), onClick = { date = d.toString() }, label = { Text(t) })
                    }
                }
                OutlinedTextField(note, { note = it }, label = { Text("Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (onRemove != null) {
                    TextButton(onClick = onRemove) {
                        Text("Remove this line", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = amountOk && dateOk && whoOk,
                onClick = {
                    val known = (if (kind == Kind.INCOME) sources else categories).firstOrNull { it.equals(label.trim(), true) }
                    onSave(
                        DraftEntry(
                            kind = kind,
                            amount = amount.toLong(),
                            date = date,
                            label = if (kind == Kind.PERSON) null else (known ?: label.trim()),
                            newLabel = kind != Kind.PERSON && known == null,
                            person = if (kind == Kind.PERSON) person.trim() else null,
                            direction = if (kind == Kind.PERSON) direction else null,
                            note = note.trim(),
                        ),
                    )
                },
            ) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
