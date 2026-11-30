package app.kori.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import app.kori.core.Action
import app.kori.core.Answer
import app.kori.core.Change
import app.kori.core.SavedEntry
import androidx.compose.runtime.produceState
import app.kori.core.DraftEntry
import app.kori.core.Kind
import app.kori.core.similarPeople
import app.kori.data.MessageRow

/** Everything the Conversation screen needs, so it stays free of Android plumbing. */
class ConversationState(
    val messages: List<MessageRow>,
    val busy: Boolean,
    val offline: Boolean,
    val recordingSeconds: Int?,
    val categories: List<String>,
    val sources: List<String>,
    val draftOf: (MessageRow) -> List<DraftEntry>,
    val actionOf: (MessageRow) -> Action?,
    val answerOf: (MessageRow) -> Answer?,
    val changesOf: (MessageRow) -> List<Change>,
    /** The saved Entries a Correction points at, as they are now. */
    val loadTargets: suspend (List<Change>) -> Map<Long, SavedEntry>,
    /** Saved Person names and Aliases, lowercased. */
    val knownNames: Set<String>,
    val peopleNames: List<String>,
)

class ConversationActions(
    val send: (String) -> Unit,
    val toggleMic: () -> Unit,
    val approve: (Long) -> Unit,
    val discard: (Long) -> Unit,
    val editDraft: (Long, List<DraftEntry>) -> Unit,
    val openSettings: () -> Unit,
    /** [existing] null means the Owner said it's a new Person. */
    val resolveName: (messageId: Long, heard: String, existing: String?) -> Unit,
    val confirmAction: (Long) -> Unit,
    val approveCorrection: (Long) -> Unit,
    val openPerson: (String) -> Unit,
    val openPeople: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(s: ConversationState, a: ConversationActions) {
    var editing by remember { mutableStateOf<Pair<MessageRow, Int>?>(null) }
    val list = rememberLazyListState()
    LaunchedEffect(s.messages.size, s.busy) {
        if (s.messages.isNotEmpty()) list.animateScrollToItem(s.messages.size)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("কড়ি Kori") },
                actions = {
                    IconButton(onClick = a.openPeople) { Icon(Icons.Default.People, "People") }
                    IconButton(onClick = a.openSettings) { Icon(Icons.Default.Settings, "Settings") }
                },
            )
        },
        bottomBar = { InputBar(s, a) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (s.offline) {
                val waiting = s.messages.count { it.fromOwner && it.state == "pending" }
                Text(
                    "No connection. $waiting waiting; I'll handle them when you're back online.",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer).padding(8.dp),
                )
            }
            if (s.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { Spacer(Modifier.size(4.dp)) }
                if (s.messages.isEmpty()) item { EmptyHint() }
                items(s.messages, key = { it.id }) { m ->
                    when {
                        m.fromOwner -> OwnerBubble(m)
                        m.type == "draft" -> DraftCard(m, s.draftOf(m), s, a, onEdit = { i -> editing = m to i })
                        m.type == "action" -> ActionCard(m, s.actionOf(m), a)
                        m.type == "answer" -> s.answerOf(m)?.let { AnswerCard(it) } ?: AgentBubble(m)
                        m.type == "correction" -> CorrectionCard(m, s.changesOf(m), s.loadTargets, a)
                        else -> AgentBubble(m)
                    }
                }
                item { Spacer(Modifier.size(8.dp)) }
            }
        }
    }

    editing?.let { (m, index) ->
        val entries = s.draftOf(m)
        EditEntryDialog(
            entry = entries[index],
            categories = s.categories,
            sources = s.sources,
            onDismiss = { editing = null },
            onSave = { updated ->
                a.editDraft(m.id, entries.toMutableList().also { it[index] = updated })
                editing = null
            },
            onRemove = if (entries.size > 1) {
                { a.editDraft(m.id, entries.filterIndexed { i, _ -> i != index }); editing = null }
            } else null,
        )
    }
}

@Composable
private fun EmptyHint() {
    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Tap the mic and tell me what happened.", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.size(8.dp))
        Text("“রিকশা ভাড়া ৪০ টাকা”", style = MaterialTheme.typography.bodyLarge)
        Text("“Rafi ke 500 taka dilam”", style = MaterialTheme.typography.bodyLarge)
        Text("“Dinner 600 with Rafi, split half”", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.size(12.dp))
        Text("Ask me later:", style = MaterialTheme.typography.labelLarge)
        Text("“এই সপ্তাহে কত খরচ হইছে?”", style = MaterialTheme.typography.bodyLarge)
        Text("“show Rafi's khata”", style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun OwnerBubble(m: MessageRow) {
    val text = when {
        m.type == "voice" && m.text.isBlank() && m.state == "pending" -> "🎙 …"
        m.type == "voice" -> "🎙 ${m.text}"
        else -> m.text
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp),
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(text)
                if (m.state == "pending") {
                    Text("waiting…", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun AgentBubble(m: MessageRow) {
    val color = if (m.type == "error") MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant
    Surface(
        color = color,
        shape = RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp),
        modifier = Modifier.widthIn(max = 300.dp),
    ) {
        Text(m.text, Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
    }
}

@Composable
private fun DraftCard(
    m: MessageRow,
    entries: List<DraftEntry>,
    s: ConversationState,
    a: ConversationActions,
    onEdit: (Int) -> Unit,
) {
    val open = m.state == "open"
    val unknown = if (!open) emptyList() else entries
        .filter { it.kind == Kind.PERSON && !it.confirmedNew && it.heard == null }
        .mapNotNull { it.person }.distinct()
        .filter { it.lowercase().trim() !in s.knownNames }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (open) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            if (m.text.isNotBlank()) Text(m.text, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.size(6.dp))
            entries.forEachIndexed { i, e ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                val click = when {
                    open -> Modifier.clickable { onEdit(i) }
                    m.state == "approved" && e.kind == Kind.PERSON && e.person != null ->
                        Modifier.clickable { a.openPerson(e.person!!) }
                    else -> Modifier
                }
                EntryLine(e, crossed = m.state == "discarded" || m.state == "replaced", modifier = click)
            }
            unknown.forEach { name -> WhoIs(name, s.peopleNames) { existing -> a.resolveName(m.id, name, existing) } }
            Spacer(Modifier.size(6.dp))
            when (m.state) {
                "open" -> Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Tap a line to change it",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
                    )
                    TextButton(onClick = { a.discard(m.id) }) { Text("Discard") }
                    FilledIconButton(enabled = unknown.isEmpty(), onClick = { a.approve(m.id) }) {
                        Icon(Icons.Default.Check, "Save")
                    }
                }
                "approved" -> Text("Saved ✓", style = MaterialTheme.typography.labelMedium)
                "discarded" -> Text("Discarded", style = MaterialTheme.typography.labelMedium)
                "replaced" -> Text("Replaced by your correction", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** "Who is Rafiq?" with the most similar known People and "New person". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhoIs(name: String, people: List<String>, choose: (String?) -> Unit) {
    Column(Modifier.padding(top = 8.dp)) {
        Text("Who is $name?", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            similarPeople(name, people).forEach { p -> AssistChip(onClick = { choose(p) }, label = { Text("Same as $p") }) }
            AssistChip(onClick = { choose(null) }, label = { Text("New person") })
        }
    }
}

/** The answer to a Question: one sentence, the breakdown, and the Entries behind it on tap. */
@Composable
private fun AnswerCard(answer: Answer) {
    var showAll by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(answer.sentence, style = MaterialTheme.typography.titleMedium)
            if (answer.breakdown.size > 1) {
                Spacer(Modifier.size(8.dp))
                answer.breakdown.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(p.label, Modifier.weight(1f))
                        Text(taka(p.amount))
                    }
                }
            }
            val others = buildList {
                if (answer.spent > 0 && answer.earned > 0) add("Income" to answer.earned)
                if (answer.gave > 0) add("You gave people" to answer.gave)
                if (answer.received > 0) add("People gave you" to answer.received)
                if (answer.forgave > 0) add("Forgiven" to answer.forgave)
            }
            if (others.isNotEmpty() && (answer.spent > 0 || answer.earned > 0)) {
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                others.forEach { (t, v) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(t, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Text(taka(v), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (answer.entries.isNotEmpty()) {
                TextButton(onClick = { showAll = !showAll }) {
                    Text(if (showAll) "Hide entries" else "Show ${answer.entries.size} entries")
                }
                if (showAll) {
                    answer.entries.forEachIndexed { i, se ->
                        if (i > 0) HorizontalDivider(Modifier.padding(vertical = 2.dp))
                        EntryLine(se.entry, crossed = false, modifier = Modifier)
                    }
                }
            }
        }
    }
}

/** A Correction to saved Entries: what each one is now, what it becomes, then Save or Discard. */
@Composable
private fun CorrectionCard(
    m: MessageRow,
    changes: List<Change>,
    loadTargets: suspend (List<Change>) -> Map<Long, SavedEntry>,
    a: ConversationActions,
) {
    val targets by produceState<Map<Long, SavedEntry>?>(null, m.id, m.state) { value = loadTargets(changes) }
    val open = m.state == "open"
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (open) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            if (m.text.isNotBlank()) Text(m.text, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.size(6.dp))
            changes.forEachIndexed { i, c ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                val before = targets?.get(c.id)?.entry
                when {
                    targets != null && before == null && open ->
                        Text("That entry no longer exists.", style = MaterialTheme.typography.bodySmall)
                    c.after == null -> {
                        Text("Delete", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                        before?.let { EntryLine(it, crossed = true, modifier = Modifier) }
                    }
                    else -> {
                        before?.let {
                            Text("Was", style = MaterialTheme.typography.labelSmall)
                            EntryLine(it, crossed = true, modifier = Modifier)
                        }
                        Text("Becomes", style = MaterialTheme.typography.labelSmall)
                        EntryLine(c.after!!, crossed = false, modifier = Modifier)
                    }
                }
            }
            Spacer(Modifier.size(6.dp))
            when (m.state) {
                "open" -> Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { a.discard(m.id) }) { Text("Discard") }
                    FilledIconButton(onClick = { a.approveCorrection(m.id) }) { Icon(Icons.Default.Check, "Save") }
                }
                "approved" -> Text("Corrected ✓", style = MaterialTheme.typography.labelMedium)
                else -> Text("Discarded", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** A khata to open, or a merge/rename waiting for the Owner's OK. */
@Composable
private fun ActionCard(m: MessageRow, action: Action?, a: ConversationActions) {
    if (action == null) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            if (m.text.isNotBlank()) Text(m.text, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.size(6.dp))
            when (action.op) {
                "show_person" -> OutlinedButton(onClick = { a.openPerson(action.person) }) {
                    Text("Open ${action.person}'s khata")
                }
                else -> {
                    val what = if (action.op == "merge_people") "Merge ${action.person} into ${action.into}"
                    else "Rename ${action.person} to ${action.into}"
                    Text(what, fontWeight = FontWeight.SemiBold)
                    when (m.state) {
                        "open" -> Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { a.discard(m.id) }) { Text("Cancel") }
                            Button(onClick = { a.confirmAction(m.id) }) { Text("Confirm") }
                        }
                        "approved" -> Text("Done ✓", style = MaterialTheme.typography.labelMedium)
                        else -> Text("Cancelled", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryLine(e: DraftEntry, crossed: Boolean, modifier: Modifier) {
    val deco = if (crossed) TextDecoration.LineThrough else null
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(headline(e), fontWeight = FontWeight.SemiBold, textDecoration = deco)
                if (e.newLabel && e.kind != Kind.PERSON) {
                    Text(
                        " new",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
            val sub = listOf(kindName(e.kind), dayLabel(e.date), e.note).filter { it.isNotBlank() }.joinToString(" · ")
            Text(sub, style = MaterialTheme.typography.bodySmall, textDecoration = deco)
        }
        Text(
            (if (e.kind == Kind.INCOME) "+" else "") + taka(e.amount),
            style = MaterialTheme.typography.titleMedium,
            textDecoration = deco,
        )
    }
}

@Composable
private fun InputBar(s: ConversationState, a: ConversationActions) {
    var text by remember { mutableStateOf("") }
    val recording = s.recordingSeconds != null
    Surface(tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (recording) {
                Text(
                    "Listening… ${s.recordingSeconds}s  · tap ■ when done",
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    placeholder = { Text("Or type here…") },
                    modifier = Modifier.weight(1f),
                    maxLines = 4,
                )
            }
            Spacer(Modifier.size(8.dp))
            if (text.isNotBlank() && !recording) {
                FilledIconButton(onClick = { a.send(text); text = "" }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Send")
                }
            } else {
                FilledIconButton(
                    onClick = a.toggleMic,
                    modifier = Modifier.size(64.dp),
                    shape = CircleShape,
                    colors = if (recording) {
                        IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else IconButtonDefaults.filledIconButtonColors(),
                ) {
                    Icon(if (recording) Icons.Default.Stop else Icons.Default.Mic, if (recording) "Stop" else "Speak", Modifier.size(32.dp))
                }
            }
        }
    }
}
