package app.saypurse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.saypurse.core.Direction
import app.saypurse.core.DraftEntry
import app.saypurse.core.Kind
import java.time.LocalDate

/** Change one Entry of an open Draft, in a bottom sheet: kind, amount, Category/Source or Person, date, note. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun EditEntrySheet(
    entry: DraftEntry,
    categories: List<String>,
    sources: List<String>,
    onDismiss: () -> Unit,
    onSave: (DraftEntry) -> Unit,
    onRemove: (() -> Unit)?,
) {
    val c = Saypurse.colors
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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = if (c.dark) androidx.compose.ui.graphics.Color(0xFF121417) else c.surface,
        contentColor = c.text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = c.border) },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Change entry", Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    FilledIconButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = c.surfaceHigh, contentColor = c.text),
                    ) { Icon(Icons.Default.Close, "Close") }
                }
                Spacer(Modifier.size(12.dp))
                HorizontalDivider(color = c.border)
            }

            PillSwitch(Kind.entries.map { it to kindName(it) }, kind, { kind = it })

            SaypurseField(
                amount, { amount = it.filter(Char::isDigit) }, label = "Amount *", prefix = "৳ ",
                isError = !amountOk, keyboardType = KeyboardType.Number,
            )

            if (kind == Kind.PERSON) {
                SaypurseField(person, { person = it }, label = "Person *")
                PillSwitch(
                    listOf(Direction.GAVE to "I gave", Direction.RECEIVED to "They gave me", Direction.FORGAVE to "Forgive"),
                    direction, { direction = it },
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SaypurseField(label, { label = it }, label = if (kind == Kind.INCOME) "Source *" else "Category *")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        labels.forEach { l -> SaypurseChip(l, selected = l == label, onClick = { label = l }) }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SaypurseField(date, { date = it }, label = "Date", placeholder = "YYYY-MM-DD", isError = !dateOk)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val today = LocalDate.now()
                    listOf("Today" to today, "Yesterday" to today.minusDays(1), "2 days ago" to today.minusDays(2)).forEach { (t, d) ->
                        SaypurseChip(t, selected = date == d.toString(), onClick = { date = d.toString() })
                    }
                }
            }

            SaypurseField(note, { note = it }, label = "Note", placeholder = "e.g., Rickshaw")

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onRemove != null) {
                    SecondaryButton(
                        "Remove", onRemove, height = 56.dp,
                        color = c.negative, container = c.negativeSoft, borderColor = c.negativeSoft,
                    )
                }
                Box(Modifier.weight(1f)) {
                    PrimaryButton(
                        "Done",
                        enabled = amountOk && dateOk && whoOk,
                        modifier = Modifier.fillMaxWidth(),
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
                                    // Still the Person the Owner matched this name to: keep what was first heard for the Alias.
                                    heard = entry.heard.takeIf { kind == Kind.PERSON && person.trim() == entry.person },
                                ),
                            )
                        },
                    )
                }
            }
        }
    }
}
