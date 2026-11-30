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
import app.kori.core.DraftEntry
import app.kori.core.Kind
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
)

class ConversationActions(
    val send: (String) -> Unit,
    val toggleMic: () -> Unit,
    val approve: (Long) -> Unit,
    val discard: (Long) -> Unit,
    val editDraft: (Long, List<DraftEntry>) -> Unit,
    val openSettings: () -> Unit,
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
                        m.type == "draft" -> DraftCard(m, s.draftOf(m), a, onEdit = { i -> editing = m to i })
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
private fun DraftCard(m: MessageRow, entries: List<DraftEntry>, a: ConversationActions, onEdit: (Int) -> Unit) {
    val open = m.state == "open"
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
                EntryLine(e, crossed = m.state == "discarded" || m.state == "replaced",
                    modifier = if (open) Modifier.clickable { onEdit(i) } else Modifier)
            }
            Spacer(Modifier.size(6.dp))
            when (m.state) {
                "open" -> Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Tap a line to change it",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
                    )
                    TextButton(onClick = { a.discard(m.id) }) { Text("Discard") }
                    FilledIconButton(onClick = { a.approve(m.id) }) { Icon(Icons.Default.Check, "Save") }
                }
                "approved" -> Text("Saved ✓", style = MaterialTheme.typography.labelMedium)
                "discarded" -> Text("Discarded", style = MaterialTheme.typography.labelMedium)
                "replaced" -> Text("Replaced by your correction", style = MaterialTheme.typography.labelMedium)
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
