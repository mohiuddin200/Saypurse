package app.kori.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kori.core.Action
import app.kori.core.Answer
import app.kori.core.Change
import app.kori.core.Direction
import app.kori.core.DraftEntry
import app.kori.core.Kind
import app.kori.core.SavedEntry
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
)

@Composable
fun ConversationScreen(s: ConversationState, a: ConversationActions) {
    val c = Kori.colors
    var editing by remember { mutableStateOf<Pair<MessageRow, Int>?>(null) }
    val list = rememberLazyListState()
    LaunchedEffect(s.messages.size, s.busy) {
        if (s.messages.isNotEmpty()) list.animateScrollToItem(s.messages.size)
    }

    KoriScreen {
        KoriTopBar(actions = { SettingsButton(a.openSettings) })
        if (s.offline) {
            val waiting = s.messages.count { it.fromOwner && it.state == "pending" }
            Row(
                Modifier.fillMaxWidth().background(c.surfaceHigh).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Outlined.CloudOff, null, tint = c.muted, modifier = Modifier.size(18.dp))
                Text(
                    "No connection. $waiting waiting; I'll handle them when you're back online.",
                    color = c.muted, fontSize = 13.sp,
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { Spacer(Modifier.size(6.dp)) }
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
                item { Spacer(Modifier.size(10.dp)) }
            }
            if (s.busy) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    color = c.accent, trackColor = Color.Transparent,
                )
            }
        }
        InputBar(s, a)
    }

    editing?.let { (m, index) ->
        val entries = s.draftOf(m)
        EditEntrySheet(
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
    val c = Kori.colors
    Column(
        Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BigIcon(Icons.Outlined.Mic)
        Spacer(Modifier.size(4.dp))
        Text("Tap the mic and tell me what happened.", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Spacer(Modifier.size(8.dp))
        FieldLabel("Try saying")
        Example("“রিকশা ভাড়া ৪০ টাকা”")
        Example("“Rafi ke 500 taka dilam”")
        Example("“Dinner 600 with Rafi, split half”")
        Spacer(Modifier.size(8.dp))
        FieldLabel("Ask me later")
        Example("“এই সপ্তাহে কত খরচ হইছে?”")
        Example("“show Rafi's khata”")
    }
}

@Composable
private fun Example(text: String) {
    KoriCard(Modifier.fillMaxWidth()) {
        Text(text, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), fontSize = 15.sp)
    }
}

@Composable
private fun OwnerBubble(m: MessageRow) {
    val c = Kori.colors
    val voice = m.type == "voice"
    val text = when {
        voice && m.text.isBlank() && m.state == "pending" -> "…"
        else -> m.text
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            color = c.accentSoft,
            contentColor = c.onAccentSoft,
            shape = RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp),
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (voice) Icon(Icons.Outlined.Mic, "Voice", tint = c.accentText, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                    Text(text, fontSize = 15.sp, lineHeight = 21.sp)
                }
                if (m.state == "pending") {
                    Text("waiting…", fontSize = 11.sp, color = c.onAccentSoft.copy(alpha = 0.7f))
                }
            }
        }
    }
}

@Composable
private fun AgentBubble(m: MessageRow) {
    val c = Kori.colors
    val error = m.type == "error"
    Surface(
        color = if (error) c.negativeSoft else c.surface,
        contentColor = c.text,
        border = if (error) null else androidx.compose.foundation.BorderStroke(1.dp, c.border),
        shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp),
        modifier = Modifier.widthIn(max = 300.dp),
    ) {
        Text(m.text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), fontSize = 15.sp, lineHeight = 21.sp)
    }
}

/** Discard + Save at the foot of an open card. */
@Composable
private fun CardActions(
    hint: String?,
    onDiscard: () -> Unit,
    discardLabel: String = "Discard",
    saveLabel: String = "Save",
    saveEnabled: Boolean = true,
    onSave: () -> Unit,
) {
    val c = Kori.colors
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(hint.orEmpty(), Modifier.weight(1f), color = c.muted, fontSize = 12.sp)
        SecondaryButton(discardLabel, onDiscard)
        Spacer(Modifier.size(8.dp))
        PrimaryButton(saveLabel, onSave, enabled = saveEnabled, icon = Icons.Default.Check, height = 44.dp, uppercase = false)
    }
}

@Composable
private fun StatusLine(text: String, good: Boolean = false) {
    val c = Kori.colors
    Text(
        text, Modifier.padding(top = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium,
        color = if (good) c.accentText else c.muted,
    )
}

@Composable
private fun DraftCard(
    m: MessageRow,
    entries: List<DraftEntry>,
    s: ConversationState,
    a: ConversationActions,
    onEdit: (Int) -> Unit,
) {
    val c = Kori.colors
    val open = m.state == "open"
    val unknown = if (!open) emptyList() else entries
        .filter { it.kind == Kind.PERSON && !it.confirmedNew && it.heard == null }
        .mapNotNull { it.person }.distinct()
        .filter { it.lowercase().trim() !in s.knownNames }
    KoriCard(Modifier.fillMaxWidth(), highlight = open, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            if (m.text.isNotBlank()) {
                Text(m.text, color = c.muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 4.dp))
            }
            entries.forEachIndexed { i, e ->
                if (i > 0) HorizontalDivider(color = c.border)
                val click = when {
                    open -> Modifier.clickable { onEdit(i) }
                    m.state == "approved" && e.kind == Kind.PERSON && e.person != null ->
                        Modifier.clickable { a.openPerson(e.person!!) }
                    else -> Modifier
                }
                EntryLine(e, crossed = m.state == "discarded" || m.state == "replaced", modifier = click)
            }
            unknown.forEach { name -> WhoIs(name, s.peopleNames) { existing -> a.resolveName(m.id, name, existing) } }
            when (m.state) {
                "open" -> CardActions(
                    hint = "Tap a line to change it",
                    onDiscard = { a.discard(m.id) },
                    saveEnabled = unknown.isEmpty(),
                    onSave = { a.approve(m.id) },
                )
                "approved" -> StatusLine("Saved ✓", good = true)
                "discarded" -> StatusLine("Discarded")
                "replaced" -> StatusLine("Replaced by your correction")
            }
        }
    }
}

/** "Who is Rafiq?" with the most similar known People and "New person". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhoIs(name: String, people: List<String>, choose: (String?) -> Unit) {
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Who is $name?", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            similarPeople(name, people).forEach { p -> KoriChip("Same as $p", onClick = { choose(p) }) }
            KoriChip("New person", selected = true, onClick = { choose(null) })
        }
    }
}

/** The answer to a Question: one sentence, the breakdown, and the Entries behind it on tap. */
@Composable
private fun AnswerCard(answer: Answer) {
    val c = Kori.colors
    var showAll by remember { mutableStateOf(false) }
    KoriCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(answer.sentence, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp)
            if (answer.breakdown.size > 1) {
                Spacer(Modifier.size(2.dp))
                answer.breakdown.forEach { p ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(p.label, Modifier.weight(1f), color = c.muted, fontSize = 14.sp)
                        Text(taka(p.amount), fontSize = 14.sp, fontWeight = FontWeight.Medium)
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
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = c.border)
                others.forEach { (t, v) ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(t, Modifier.weight(1f), color = c.muted, fontSize = 13.sp)
                        Text(taka(v), fontSize = 13.sp)
                    }
                }
            }
            if (answer.entries.isNotEmpty()) {
                TextButton(onClick = { showAll = !showAll }) {
                    Text(
                        if (showAll) "Hide entries" else "Show ${answer.entries.size} entries",
                        color = c.accentText, fontWeight = FontWeight.SemiBold,
                    )
                }
                if (showAll) {
                    answer.entries.forEachIndexed { i, se ->
                        if (i > 0) HorizontalDivider(color = c.border)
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
    val c = Kori.colors
    val targets by produceState<Map<Long, SavedEntry>?>(null, m.id, m.state) { value = loadTargets(changes) }
    val open = m.state == "open"
    KoriCard(Modifier.fillMaxWidth(), highlight = open, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            if (m.text.isNotBlank()) {
                Text(m.text, color = c.muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 4.dp))
            }
            changes.forEachIndexed { i, ch ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp), color = c.border)
                val before = targets?.get(ch.id)?.entry
                when {
                    targets != null && before == null && open ->
                        Text("That entry no longer exists.", color = c.muted, fontSize = 13.sp)
                    ch.after == null -> {
                        Text("DELETE", color = c.negative, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.9.sp)
                        before?.let { EntryLine(it, crossed = true, modifier = Modifier) }
                    }
                    else -> {
                        before?.let {
                            FieldLabel("Was", Modifier.padding(top = 4.dp))
                            EntryLine(it, crossed = true, modifier = Modifier)
                        }
                        FieldLabel("Becomes", Modifier.padding(top = 4.dp))
                        EntryLine(ch.after!!, crossed = false, modifier = Modifier)
                    }
                }
            }
            when (m.state) {
                "open" -> CardActions(hint = null, onDiscard = { a.discard(m.id) }, onSave = { a.approveCorrection(m.id) })
                "approved" -> StatusLine("Corrected ✓", good = true)
                else -> StatusLine("Discarded")
            }
        }
    }
}

/** A khata to open, or a merge/rename waiting for the Owner's OK. */
@Composable
private fun ActionCard(m: MessageRow, action: Action?, a: ConversationActions) {
    val c = Kori.colors
    if (action == null) return
    KoriCard(Modifier.fillMaxWidth(), highlight = m.state == "open" && action.op != "show_person", shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            if (m.text.isNotBlank()) Text(m.text, color = c.muted, fontSize = 14.sp)
            Spacer(Modifier.size(8.dp))
            when (action.op) {
                "show_person" -> Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { a.openPerson(action.person) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Tile(Tone.ACCENT, size = 40.dp, letter = initial(action.person))
                    Text("Open ${action.person}'s khata", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text("›", color = c.muted, fontSize = 22.sp)
                }
                else -> {
                    val what = if (action.op == "merge_people") "Merge ${action.person} into ${action.into}"
                    else "Rename ${action.person} to ${action.into}"
                    Text(what, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    when (m.state) {
                        "open" -> CardActions(
                            hint = null, onDiscard = { a.discard(m.id) }, discardLabel = "Cancel",
                            saveLabel = "Confirm", onSave = { a.confirmAction(m.id) },
                        )
                        "approved" -> StatusLine("Done ✓", good = true)
                        else -> StatusLine("Cancelled")
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryLine(e: DraftEntry, crossed: Boolean, modifier: Modifier) {
    val c = Kori.colors
    val deco = if (crossed) TextDecoration.LineThrough else null
    Row(
        modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (e.kind) {
            Kind.EXPENSE -> Tile(Tone.INFO, size = 40.dp, icon = Icons.Outlined.Receipt)
            Kind.INCOME -> Tile(Tone.POSITIVE, size = 40.dp, icon = Icons.Outlined.Payments)
            Kind.PERSON -> Tile(
                if (e.direction == Direction.GAVE) Tone.POSITIVE else Tone.ACCENT,
                size = 40.dp, letter = initial(e.person),
            )
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(headline(e), fontWeight = FontWeight.SemiBold, fontSize = 16.sp, textDecoration = deco)
                if (e.newLabel && e.kind != Kind.PERSON) {
                    Text(
                        "NEW", Modifier.padding(start = 8.dp).clip(RoundedCornerShape(6.dp)).background(c.infoSoft)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                        color = c.info, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    )
                }
            }
            val sub = listOf(kindName(e.kind), dayLabel(e.date), e.note).filter { it.isNotBlank() }.joinToString(" · ")
            Text(sub, color = c.muted, fontSize = 13.sp, textDecoration = deco)
        }
        Text(
            (if (e.kind == Kind.INCOME) "+" else "") + taka(e.amount),
            fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textDecoration = deco,
            color = if (e.kind == Kind.INCOME) c.positive else c.text,
        )
    }
}

@Composable
private fun InputBar(s: ConversationState, a: ConversationActions) {
    val c = Kori.colors
    var text by remember { mutableStateOf("") }
    val recording = s.recordingSeconds != null
    Row(
        Modifier.fillMaxWidth().background(c.bg).navigationBarsPadding().imePadding()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (recording) {
            Row(
                Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(c.negativeSoft)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(c.negative))
                Text("Listening… ${s.recordingSeconds}s · tap ■ when done", color = c.text, fontSize = 15.sp)
            }
        } else {
            KoriField(
                value = text, onValueChange = { text = it },
                placeholder = "Or type here…",
                singleLine = false, maxLines = 4,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.size(10.dp))
        if (text.isNotBlank() && !recording) {
            FilledIconButton(
                onClick = { a.send(text); text = "" },
                modifier = Modifier.size(56.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = c.accent, contentColor = c.onAccent),
            ) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
        } else {
            FilledIconButton(
                onClick = a.toggleMic,
                modifier = Modifier.size(60.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (recording) c.negative else c.accent,
                    contentColor = if (recording) Color.White else c.onAccent,
                ),
            ) {
                Icon(if (recording) Icons.Default.Stop else Icons.Default.Mic, if (recording) "Stop" else "Speak", Modifier.size(28.dp))
            }
        }
    }
}
