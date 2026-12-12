package app.saypurse.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.saypurse.core.Action
import app.saypurse.core.Answer
import app.saypurse.core.Change
import app.saypurse.core.Direction
import app.saypurse.core.DraftEntry
import app.saypurse.core.Kind
import app.saypurse.core.ME
import app.saypurse.core.SavedEntry
import app.saypurse.core.TripChange
import app.saypurse.core.TripExpense
import app.saypurse.core.TripItem
import app.saypurse.core.TripStart
import app.saypurse.core.closePeople
import app.saypurse.core.describeBalance
import app.saypurse.core.similarPeople
import app.saypurse.data.MessageRow
import app.saypurse.data.TripView
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Everything the Conversation screen needs, so it stays free of Android plumbing. */
class ConversationState(
    val messages: List<MessageRow>,
    val busy: Boolean,
    val offline: Boolean,
    val recordingSeconds: Int?,
    /** Recording, but muted: the Owner is getting their words ready. */
    val micMuted: Boolean = false,
    /** How loud the voice is right now, 0..1, while recording. */
    val micLevel: () -> Float,
    val categories: List<String>,
    val sources: List<String>,
    val draftOf: (MessageRow) -> List<DraftEntry>,
    val actionOf: (MessageRow) -> Action?,
    val answerOf: (MessageRow) -> Answer?,
    val changesOf: (MessageRow) -> List<Change>,
    val tripItemsOf: (MessageRow) -> List<TripItem>,
    val tripStartOf: (MessageRow) -> TripStart?,
    val tripChangesOf: (MessageRow) -> List<TripChange>,
    /** The saved Trip Expenses a Correction points at, as they are now. */
    val loadTripTargets: suspend (List<TripChange>) -> Map<Long, TripItem>,
    /** The saved Entries a Correction points at, as they are now. */
    val loadTargets: suspend (List<Change>) -> Map<Long, SavedEntry>,
    /** Saved Person names and Aliases, lowercased. */
    val knownNames: Set<String>,
    val peopleNames: List<String>,
    /** Each saved Person's Balance now, by lowercased name, so a Draft can say where saving it leaves them. */
    val balances: Map<String, Long> = emptyMap(),
    /** Trips still open, and the one new spending goes to. */
    val openTrips: List<TripView>,
    val activeTripId: Long?,
)

class ConversationActions(
    val send: (String) -> Unit,
    val toggleMic: () -> Unit,
    /** Stops recording and throws it away. */
    val cancelMic: () -> Unit,
    /** Mutes or unmutes the mic mid-recording, keeping what was already said. */
    val toggleMute: () -> Unit,
    val approve: (Long) -> Unit,
    val discard: (Long) -> Unit,
    /** Sends the Utterance behind a failed reply again. */
    val retry: (Long) -> Unit,
    val editDraft: (Long, List<DraftEntry>) -> Unit,
    val openSettings: () -> Unit,
    /** Changes a Person's name on every Entry of an open Draft that names them. */
    val renamePerson: (messageId: Long, from: String, to: String) -> Unit,
    val confirmAction: (Long) -> Unit,
    val approveCorrection: (Long) -> Unit,
    val approveTripCorrection: (Long) -> Unit,
    val openPerson: (String) -> Unit,
    val sendReviewed: (Long, String) -> Unit,
    val discardReview: (Long) -> Unit,
    val confirmTripStart: (Long) -> Unit,
    val editTripStart: (Long, TripStart) -> Unit,
    val approveTripDraft: (Long) -> Unit,
    val editTripDraft: (Long, List<TripItem>) -> Unit,
    val useTrip: (Long?) -> Unit,
    /** Opens a Trip by name, as the Agent or a card says it. */
    val openTrip: (String) -> Unit,
)

/** How much room the mic gets under the Conversation. */
private enum class Dock { MINI, COMPACT, FULL }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConversationScreen(s: ConversationState, a: ConversationActions) {
    val c = Saypurse.colors
    var editing by remember { mutableStateOf<Pair<MessageRow, Int>?>(null) }
    var editingTrip by remember { mutableStateOf<Pair<MessageRow, Int>?>(null) }
    var naming by remember { mutableStateOf<Pair<MessageRow, String>?>(null) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val recording = s.recordingSeconds != null
    val review = s.messages.lastOrNull { it.fromOwner && it.state == "review" }
    val imeUp = WindowInsets.isImeVisible
    val activeTrip = s.openTrips.firstOrNull { it.row.id == s.activeTripId }
    LaunchedEffect(s.messages.size, s.busy) {
        if (s.messages.isNotEmpty()) list.animateScrollToItem(s.messages.size)
    }

    // The mic area: all of the screen when there's nothing to read, then smaller as the Conversation grows,
    // smallest while the Owner scrolls back through it. Dragging it up or down changes it by hand.
    var dock by remember { mutableStateOf(if (s.messages.isEmpty()) Dock.FULL else Dock.COMPACT) }
    LaunchedEffect(s.messages.size) { dock = if (s.messages.size <= 2) Dock.FULL else Dock.COMPACT }
    LaunchedEffect(recording) { if (recording && dock == Dock.MINI) dock = Dock.COMPACT }
    val recordingNow by rememberUpdatedState(recording)
    LaunchedEffect(list) {
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start && !recordingNow) dock = Dock.MINI }
    }

    SaypurseScreen {
        SaypurseTopBar(actions = { SettingsButton(a.openSettings) })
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
        if (s.openTrips.isNotEmpty()) TripPicker(s.openTrips, activeTrip, a.useTrip)

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val density = LocalDensity.current
            val avail = maxHeight
            val mini = 104.dp.coerceAtMost(avail)
            val compact = 232.dp.coerceIn(mini, avail.coerceAtLeast(mini))
            val full = if (s.messages.isEmpty()) avail else (avail * 0.62f).coerceAtLeast(compact)
            val target = when {
                s.messages.isEmpty() -> avail
                imeUp -> mini
                dock == Dock.MINI -> mini
                dock == Dock.COMPACT -> compact
                else -> full
            }
            val height = remember { Animatable(target.value) }
            var dragging by remember { mutableStateOf(false) }
            LaunchedEffect(target, dragging) {
                if (!dragging) height.animateTo(target.value, spring(dampingRatio = 0.85f, stiffness = 260f))
            }
            val h = height.value.dp
            val t = ((h - mini) / (full - mini).coerceAtLeast(1.dp)).coerceIn(0f, 1f)
            val textAlpha = ((h - compact + 30.dp) / 70.dp).coerceIn(0f, 1f)

            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = list,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
                    ) {
                        item { Spacer(Modifier.size(6.dp)) }
                        items(s.messages.filter { it.state != "discarded" || !it.fromOwner }, key = { it.id }) { m ->
                            when {
                                m.fromOwner && m.state == "review" -> ReviewBubble(m, a)
                                m.fromOwner -> OwnerBubble(m)
                                m.type == "draft" -> DraftCard(m, s.draftOf(m), s, a, onEdit = { i -> editing = m to i }, onName = { n -> naming = m to n })
                                m.type == "trip_draft" -> TripDraftCard(m, s.tripItemsOf(m), a, onEdit = { i -> editingTrip = m to i })
                                m.type == "trip_start" -> s.tripStartOf(m)?.let { TripStartCard(m, it, a) }
                                m.type == "action" -> ActionCard(m, s.actionOf(m), a)
                                m.type == "answer" -> s.answerOf(m)?.let { AnswerCard(it) } ?: AgentBubble(m)
                                m.type == "correction" -> CorrectionCard(m, s.changesOf(m), s.loadTargets, a)
                                m.type == "trip_correction" -> TripCorrectionCard(m, s.tripChangesOf(m), s.loadTripTargets, a)
                                m.type == "limit" -> LimitCard(m, a.openSettings)
                                m.type == "error" && m.state == "retry" -> AgentBubble(m, onRetry = { a.retry(m.id) }.takeIf { !s.busy })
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

                // The mic area. Drag it up for a bigger mic, down for more Conversation.
                Column(
                    Modifier.fillMaxWidth().height(h)
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta ->
                                scope.launch {
                                    val dp = with(density) { delta.toDp() }
                                    height.snapTo((height.value - dp.value).coerceIn(mini.value, full.value))
                                }
                            },
                            enabled = s.messages.isNotEmpty() && !imeUp,
                            onDragStarted = { dragging = true },
                            onDragStopped = {
                                val now = height.value.dp
                                dock = listOf(Dock.MINI to mini, Dock.COMPACT to compact, Dock.FULL to full)
                                    .minBy { (_, d) -> abs((d - now).value) }.first
                                dragging = false
                            },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (s.messages.isNotEmpty()) {
                        HorizontalDivider(color = c.border)
                        Box(Modifier.padding(top = 6.dp).size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(c.border))
                    }
                    Column(
                        Modifier.fillMaxWidth().weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp + 14.dp * t, Alignment.CenterVertically),
                    ) {
                        val prompt = when {
                            recording && s.micMuted -> "Muted"
                            recording -> "Listening…"
                            review != null -> "Is this right?"
                            s.busy -> "Got it…"
                            s.messages.isEmpty() -> "What did you spend?"
                            else -> "Anything else?"
                        }
                        if (textAlpha > 0f) {
                            Text(
                                prompt, Modifier.graphicsLayer { alpha = textAlpha },
                                fontSize = 22.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                            )
                        }
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            VoiceOrb(
                                mode = when {
                                    recording -> OrbMode.LISTENING
                                    s.busy -> OrbMode.THINKING
                                    else -> OrbMode.IDLE
                                },
                                level = s.micLevel,
                                size = 60.dp + 72.dp * t,
                                // A review bubble still waiting keeps counting down and sends itself; nothing is lost.
                                onClick = a.toggleMic,
                            )
                            // While recording, ✕ throws the recording away instead of sending it.
                            if (recording) {
                                Column(
                                    Modifier.align(Alignment.CenterStart).padding(start = 28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(
                                        Modifier.size(48.dp).clip(CircleShape).background(c.neutralSoft)
                                            .clickable(role = Role.Button, onClickLabel = "Cancel", onClick = a.cancelMic),
                                        contentAlignment = Alignment.Center,
                                    ) { Icon(Icons.Default.Close, "Cancel", tint = c.text, modifier = Modifier.size(22.dp)) }
                                    Text("Cancel", color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                                }
                                // Mute: stop, get the words ready, unmute and carry on in the same recording.
                                val muteLabel = if (s.micMuted) "Unmute" else "Mute"
                                Column(
                                    Modifier.align(Alignment.CenterEnd).padding(end = 28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(
                                        Modifier.size(48.dp).clip(CircleShape)
                                            .background(if (s.micMuted) c.accent else c.neutralSoft)
                                            .clickable(role = Role.Button, onClickLabel = muteLabel, onClick = a.toggleMute),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            if (s.micMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic, muteLabel,
                                            tint = if (s.micMuted) c.onAccent else c.text, modifier = Modifier.size(22.dp),
                                        )
                                    }
                                    Text(muteLabel, color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                                }
                            }
                        }
                        if (textAlpha > 0f) {
                            val hint = when {
                                recording && s.micMuted -> "Muted · tap Unmute when you're ready · ${s.recordingSeconds}s"
                                recording -> "Tap again when you're done · ${s.recordingSeconds}s"
                                review != null -> "Tap the words to fix them before they're sent"
                                activeTrip != null -> "Adding to ${activeTrip.row.name}. Say “just for me” for your own."
                                s.messages.isEmpty() -> "Tap and say “lunch 350” or “Rafi ke 500 dilam”"
                                else -> "Or say “that was 400, not 350” to fix it"
                            }
                            Text(
                                hint, Modifier.padding(horizontal = 28.dp).graphicsLayer { alpha = textAlpha },
                                color = c.muted, fontSize = 14.sp, textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
        TypeInstead(a)
    }

    naming?.let { (m, name) ->
        PersonNameSheet(
            name = name,
            people = s.peopleNames,
            count = s.draftOf(m).count { it.kind == Kind.PERSON && it.person?.trim().equals(name.trim(), true) },
            onDismiss = { naming = null },
            onSave = { to -> a.renamePerson(m.id, name, to); naming = null },
        )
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
    editingTrip?.let { (m, index) ->
        val items = s.tripItemsOf(m)
        val item = items.getOrNull(index)
        val trip = s.openTrips.firstOrNull { it.row.name == item?.trip }
        if (item == null || trip == null) {
            LaunchedEffect(Unit) { editingTrip = null }
        } else {
            TripExpenseSheet(
                members = trip.members,
                expense = item.toExpense(),
                onDismiss = { editingTrip = null },
                onSave = { x ->
                    a.editTripDraft(m.id, items.toMutableList().also { it[index] = x.toItem(trip.row.name) })
                    editingTrip = null
                },
                onDelete = if (items.size > 1) {
                    { a.editTripDraft(m.id, items.filterIndexed { i, _ -> i != index }); editingTrip = null }
                } else null,
            )
        }
    }
}

private fun TripItem.toExpense() = TripExpense(0, amount, date, note, paidBy ?: ME, split, payment = to != null)
private fun TripExpense.toItem(trip: String) =
    TripItem(trip, amount, date, note, payer, split, emptyList(), if (payment) split.firstOrNull() else null)

/** Which Trip new spending goes to: "Just me" or one of the open Trips. */
@Composable
private fun TripPicker(trips: List<TripView>, active: TripView?, use: (Long?) -> Unit) {
    val c = Saypurse.colors
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp), contentAlignment = Alignment.Center) {
        Box {
            Row(
                Modifier.clip(RoundedCornerShape(18.dp))
                    .background(if (active != null) c.accentSoft else c.surface)
                    .border(1.dp, if (active != null) Color.Transparent else c.border, RoundedCornerShape(18.dp))
                    .clickable { open = true }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Outlined.Luggage, null, tint = if (active != null) c.accentText else c.muted, modifier = Modifier.size(16.dp))
                Text(
                    active?.row?.name ?: "Just me", fontSize = 13.sp,
                    color = if (active != null) c.text else c.muted, fontWeight = if (active != null) FontWeight.Medium else FontWeight.Normal,
                )
                Icon(Icons.Default.KeyboardArrowDown, null, tint = c.muted, modifier = Modifier.size(16.dp))
            }
            DropdownMenu(open, onDismissRequest = { open = false }, containerColor = c.surfaceHigh) {
                DropdownMenuItem(
                    text = { Text("Just me", fontWeight = if (active == null) FontWeight.SemiBold else FontWeight.Normal) },
                    onClick = { use(null); open = false },
                )
                trips.forEach { t ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                "${t.row.name}  ·  ${t.members.size} people",
                                fontWeight = if (t.row.id == active?.row?.id) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        onClick = { use(t.row.id); open = false },
                    )
                }
            }
        }
    }
}

/** Typing, for when speaking isn't possible: a quiet link that opens a small box. */
@Composable
private fun TypeInstead(a: ConversationActions) {
    val c = Saypurse.colors
    var open by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    Box(Modifier.fillMaxWidth().background(c.bg).navigationBarsPadding().imePadding()) {
        if (!open) {
            Row(
                Modifier.align(Alignment.Center).clip(RoundedCornerShape(16.dp)).clickable { open = true }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Outlined.Keyboard, null, tint = c.muted.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                Text("Type instead", color = c.muted.copy(alpha = 0.7f), fontSize = 13.sp)
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SaypurseField(
                    value = text, onValueChange = { text = it },
                    placeholder = "e.g. rickshaw 60",
                    singleLine = false, maxLines = 4,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { open = false; text = "" }) { Icon(Icons.Default.Close, "Close", tint = c.muted) }
                FilledIconButton(
                    onClick = { a.send(text); text = "" },
                    enabled = text.isNotBlank(),
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = c.accent, contentColor = c.onAccent),
                ) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
            }
        }
    }
}

/**
 * What was heard, before it goes to the Agent. It sends itself after 3 seconds unless the Owner touches
 * the words; then it waits for Send. One left over from earlier (the app was closed) just waits.
 */
@Composable
private fun ReviewBubble(m: MessageRow, a: ConversationActions) {
    val c = Saypurse.colors
    var text by remember(m.id) { mutableStateOf(m.text) }
    var paused by remember(m.id) { mutableStateOf(System.currentTimeMillis() - m.createdAt > 90_000) }
    val left = remember(m.id) { Animatable(1f) }
    LaunchedEffect(m.id, paused) {
        if (!paused) {
            left.animateTo(0f, tween(3000, easing = LinearEasing))
            a.sendReviewed(m.id, text)
        }
    }
    val touch = remember { MutableInteractionSource() }
    LaunchedEffect(touch) { touch.interactions.collect { if (it is PressInteraction.Press || it is FocusInteraction.Focus) paused = true } }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.widthIn(max = 320.dp).fillMaxWidth(0.88f)
                .clip(RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp))
                .background(c.surface)
                .dashedBorder(c.accent, 18.dp),
        ) {
            BasicTextField(
                value = text,
                onValueChange = { text = it; paused = true },
                interactionSource = touch,
                textStyle = TextStyle(color = c.text, fontSize = 16.sp, lineHeight = 22.sp),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { a.sendReviewed(m.id, text) }),
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (paused) "Fix it, then Send" else "Sending…", Modifier.weight(1f), color = c.muted, fontSize = 12.sp)
                TextButton(onClick = { a.discardReview(m.id) }) { Text("Discard", color = c.muted, fontSize = 13.sp) }
                Box(
                    Modifier.clip(RoundedCornerShape(16.dp)).background(c.accent)
                        .clickable { a.sendReviewed(m.id, text) },
                ) {
                    Text(
                        "Send", Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                        color = c.onAccent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                    )
                    if (!paused) {
                        Box(
                            Modifier.align(Alignment.BottomStart).fillMaxWidth(left.value).height(3.dp)
                                .background(c.onAccent.copy(alpha = 0.45f)),
                        )
                    }
                }
            }
        }
    }
}

/** A dashed outline, to mark the words as not sent yet. */
private fun Modifier.dashedBorder(color: Color, radius: androidx.compose.ui.unit.Dp) = drawBehind {
    val r = radius.toPx()
    drawRoundRect(
        color = color,
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
        style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
    )
}

/** "Start a trip to Cox's Bazar with…": shown for the Owner to confirm, fix or discard. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TripStartCard(m: MessageRow, t: TripStart, a: ConversationActions) {
    val c = Saypurse.colors
    val open = m.state == "open"
    var edit by remember { mutableStateOf(false) }
    SaypurseCard(Modifier.fillMaxWidth(), highlight = open, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            if (m.text.isNotBlank()) Text(m.text, color = c.muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp))
            Row(
                Modifier.fillMaxWidth().then(if (open) Modifier.clickable { edit = true } else Modifier).padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Tile(Tone.ACCENT, size = 40.dp, icon = Icons.Outlined.Luggage)
                Column(Modifier.weight(1f)) {
                    Text("New trip: ${t.name}", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    val spent = t.expenses.filter { it.to == null }.sumOf { it.amount }
                    Text(
                        "${t.members.size + 1} people · " + if (spent > 0) "${taka(spent)} spent so far" else "equal splits",
                        color = c.muted, fontSize = 13.sp,
                    )
                }
            }
            FlowRow(
                Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                (listOf(ME) + t.members).forEach { n ->
                    Text(
                        n, Modifier.clip(RoundedCornerShape(12.dp)).background(c.neutralSoft).padding(horizontal = 10.dp, vertical = 4.dp),
                        fontSize = 13.sp,
                    )
                }
            }
            // What the Owner said was already spent: saved with the Trip when it starts.
            t.expenses.forEachIndexed { i, x ->
                if (i == 0) Spacer(Modifier.size(8.dp))
                HorizontalDivider(color = c.border)
                TripItemLine(x, crossed = m.state == "discarded" || m.state == "replaced", modifier = Modifier)
            }
            when (m.state) {
                "open" -> CardActions(
                    hint = "Tap to fix a name", onDiscard = { a.discard(m.id) },
                    saveLabel = "Start trip", onSave = { a.confirmTripStart(m.id) },
                )
                "replaced" -> StatusLine("Replaced by your correction")
                "approved" -> Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusLine(if (t.expenses.isEmpty()) "Trip started ✓" else "Trip started, ${t.expenses.size} saved ✓", good = true)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { a.openTrip(t.name) }) { Text("Open", color = c.accentText, fontWeight = FontWeight.SemiBold) }
                }
                else -> StatusLine("Discarded")
            }
        }
    }
    if (edit) {
        var name by remember { mutableStateOf(t.name) }
        var who by remember { mutableStateOf(t.members.joinToString(", ")) }
        AlertDialog(
            onDismissRequest = { edit = false },
            title = { Text("Fix the trip") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SaypurseField(name, { name = it }, label = "Trip name")
                    SaypurseField(who, { who = it }, label = "Who's coming (besides you)", singleLine = false, maxLines = 3)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val people = who.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
                    if (name.isNotBlank() && people.isNotEmpty()) a.editTripStart(m.id, TripStart(name.trim(), people))
                    edit = false
                }) { Text("Done") }
            },
            dismissButton = { TextButton(onClick = { edit = false }) { Text("Cancel") } },
        )
    }
}

/** Trip Expenses and Trip Payments waiting to be saved. */
@Composable
private fun TripDraftCard(m: MessageRow, items: List<TripItem>, a: ConversationActions, onEdit: (Int) -> Unit) {
    val c = Saypurse.colors
    val open = m.state == "open"
    SaypurseCard(Modifier.fillMaxWidth(), highlight = open, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            if (m.text.isNotBlank()) Text(m.text, color = c.muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 4.dp))
            items.forEachIndexed { i, x ->
                if (i > 0) HorizontalDivider(color = c.border)
                val crossed = m.state == "discarded" || m.state == "replaced"
                TripItemLine(x, crossed, if (open) Modifier.clickable { onEdit(i) } else Modifier.clickable { x.trip?.let(a.openTrip) }, editable = open)
            }
            when (m.state) {
                "open" -> CardActions(hint = "Tap a pencil to fix it", onDiscard = { a.discard(m.id) }, onSave = { a.approveTripDraft(m.id) })
                "approved" -> StatusLine("Saved to ${items.firstOrNull()?.trip ?: "the trip"} ✓", good = true)
                "discarded" -> StatusLine("Discarded")
                "replaced" -> StatusLine("Replaced by your correction")
            }
        }
    }
}

@Composable
private fun TripItemLine(x: TripItem, crossed: Boolean, modifier: Modifier, editable: Boolean = false) {
    val c = Saypurse.colors
    val deco = if (crossed) TextDecoration.LineThrough else null
    val payer = x.paidBy ?: ME
    val sub = if (x.to != null) {
        "${x.trip} · ${if (payer == ME) "You" else payer} → ${if (x.to == ME) "you" else x.to}"
    } else {
        val n = x.split.size.coerceAtLeast(1)
        val each = x.amount / n
        val eachText = if (x.amount % n == 0L) taka(each) else "${taka(each)}–${each + 1}"
        "${x.trip} · ${if (payer == ME) "You paid" else "$payer paid"} · ÷$n, $eachText each"
    }
    Row(
        modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Tile(Tone.ACCENT, size = 40.dp, letter = initial(x.trip))
        Column(Modifier.weight(1f)) {
            Text(
                x.note.ifBlank { if (x.to != null) "Payment" else "Trip expense" },
                fontWeight = FontWeight.SemiBold, fontSize = 16.sp, textDecoration = deco,
            )
            Text(listOf(sub, dayLabel(x.date)).joinToString(" · "), color = c.muted, fontSize = 13.sp, textDecoration = deco)
        }
        Text(taka(x.amount), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textDecoration = deco)
        if (editable) EditMark()
    }
}

@Composable
private fun OwnerBubble(m: MessageRow) {
    val c = Saypurse.colors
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
private fun AgentBubble(m: MessageRow, onRetry: (() -> Unit)? = null) {
    val c = Saypurse.colors
    val error = m.type == "error"
    Surface(
        color = if (error) c.negativeSoft else c.surface,
        contentColor = c.text,
        border = if (error) null else androidx.compose.foundation.BorderStroke(1.dp, c.border),
        shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp),
        modifier = Modifier.widthIn(max = 300.dp),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(m.text, fontSize = 15.sp, lineHeight = 21.sp)
            if (m.type == "error" && m.state == "retry") {
                SecondaryButton("Retry", { onRetry?.invoke() }, enabled = onRetry != null, height = 40.dp, borderColor = c.text.copy(alpha = 0.25f))
            }
        }
    }
}

/** Gemini's free daily requests ran out: say so kindly and point to a DeepSeek key. */
@Composable
private fun LimitCard(m: MessageRow, openSettings: () -> Unit) {
    val c = Saypurse.colors
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    SaypurseCard(Modifier.fillMaxWidth(), highlight = true) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Today's free limit is used up", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(m.text, color = c.muted, fontSize = 14.sp, lineHeight = 20.sp)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(
                    "Get DeepSeek key ↗", { runCatching { uri.openUri(KeyService.DEEPSEEK.url) } },
                    Modifier.weight(1f), height = 44.dp,
                )
                PrimaryButton("Add key", openSettings, Modifier.weight(1f), height = 44.dp, uppercase = false)
            }
        }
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
    val c = Saypurse.colors
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(hint.orEmpty(), Modifier.weight(1f), color = c.muted, fontSize = 12.sp)
        SecondaryButton(discardLabel, onDiscard)
        Spacer(Modifier.size(8.dp))
        PrimaryButton(saveLabel, onSave, enabled = saveEnabled, icon = Icons.Default.Check, height = 44.dp, uppercase = false)
    }
}

@Composable
private fun StatusLine(text: String, good: Boolean = false) {
    val c = Saypurse.colors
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
    onName: (String) -> Unit,
) {
    val c = Saypurse.colors
    val open = m.state == "open"
    val crossed = m.state == "discarded" || m.state == "replaced"
    // Each Person's Entries sit together under their name, where the first of them was said.
    val groups = LinkedHashMap<String, MutableList<Int>>()
    entries.forEachIndexed { i, e ->
        val key = if (e.kind == Kind.PERSON && e.person != null) "p:" + e.person!!.lowercase().trim() else "e:$i"
        groups.getOrPut(key) { mutableListOf() }.add(i)
    }
    SaypurseCard(Modifier.fillMaxWidth(), highlight = open, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            if (m.text.isNotBlank()) {
                Text(m.text, color = c.muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 4.dp))
            }
            groups.values.forEachIndexed { g, indexes ->
                if (g > 0) HorizontalDivider(color = c.border)
                val first = entries[indexes.first()]
                if (first.kind != Kind.PERSON || first.person == null) {
                    EntryLine(first, crossed, editable = open, modifier = if (open) Modifier.clickable { onEdit(indexes.first()) } else Modifier)
                } else {
                    val name = first.person!!
                    // A name already matched to a saved Person ([DraftEntry.heard]) is not new.
                    val isNew = open && first.heard == null && name.lowercase().trim() !in s.knownNames
                    PersonHeader(
                        name, isNew, crossed, editable = open,
                        modifier = when {
                            open -> Modifier.clickable(onClickLabel = "Change name") { onName(name) }
                            m.state == "approved" -> Modifier.clickable { a.openPerson(name) }
                            else -> Modifier
                        },
                    )
                    if (isNew) DidYouMean(closePeople(name, s.peopleNames)) { a.renamePerson(m.id, name, it) }
                    indexes.forEach { i ->
                        EntryLine(
                            entries[i], crossed, editable = open, underPerson = true,
                            modifier = when {
                                open -> Modifier.clickable { onEdit(i) }
                                m.state == "approved" -> Modifier.clickable { a.openPerson(name) }
                                else -> Modifier
                            },
                        )
                    }
                    // What saving this does to their khata, so "you gave" and "has to pay you" read as one thing.
                    if (open) {
                        val after = (s.balances[name.lowercase().trim()] ?: 0L) + indexes.sumOf { i ->
                            val e = entries[i]
                            if (e.direction == Direction.GAVE) e.amount else -e.amount
                        }
                        Text(
                            "After this: " + if (after == 0L) "all settled with $name" else "${describeBalance(after, name)} ${taka(kotlin.math.abs(after))}",
                            color = c.muted, fontSize = 13.sp,
                            modifier = Modifier.padding(start = 52.dp, bottom = 8.dp),
                        )
                    }
                }
            }
            when (m.state) {
                "open" -> CardActions(
                    hint = "Tap a pencil to fix it",
                    onDiscard = { a.discard(m.id) },
                    onSave = { a.approve(m.id) },
                )
                "approved" -> StatusLine("Saved ✓", good = true)
                "discarded" -> StatusLine("Discarded")
                "replaced" -> StatusLine("Replaced by your correction")
            }
        }
    }
}

/** The Person a group of Draft Entries is with, shown once. Tapping it changes the name on all of them. */
@Composable
private fun PersonHeader(name: String, isNew: Boolean, crossed: Boolean, editable: Boolean, modifier: Modifier) {
    val c = Saypurse.colors
    Row(
        modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Tile(Tone.ACCENT, size = 40.dp, letter = initial(name))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                name, Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                textDecoration = if (crossed) TextDecoration.LineThrough else null,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (isNew) NewTag()
        }
        if (editable) EditMark()
    }
}

/** An unfamiliar name is saved as a new Person unless the Owner says it is one of these. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DidYouMean(close: List<String>, use: (String) -> Unit) {
    if (close.isEmpty()) return
    FlowRow(
        Modifier.padding(start = 52.dp, top = 2.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Did you mean", color = Saypurse.colors.muted, fontSize = 13.sp)
        close.forEach { p -> SaypurseChip("Use $p", onClick = { use(p) }) }
    }
}

@Composable
private fun NewTag() {
    val c = Saypurse.colors
    Text(
        "NEW", Modifier.padding(start = 8.dp).clip(RoundedCornerShape(6.dp)).background(c.infoSoft)
            .padding(horizontal = 6.dp, vertical = 1.dp),
        color = c.info, fontSize = 10.sp, fontWeight = FontWeight.Bold,
    )
}

/** The pencil that says a line of an open Draft can be tapped and changed. */
@Composable
private fun EditMark() {
    Icon(Icons.Outlined.Edit, "Change", tint = Saypurse.colors.muted, modifier = Modifier.size(18.dp))
}

/** Fix a Person's name once for every Entry of the Draft that names them: type it, or pick a saved Person. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonNameSheet(name: String, people: List<String>, count: Int, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val c = Saypurse.colors
    var text by remember { mutableStateOf(name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface, titleContentColor = c.text, textContentColor = c.text,
        title = { Text("Who is this?", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (count > 1) Text("Changes the name on all $count entries.", color = c.muted, fontSize = 13.sp)
                SaypurseField(text, { text = it }, label = "Name")
                if (people.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        similarPeople(name, people, max = 6).forEach { p ->
                            SaypurseChip(p, selected = p.equals(text.trim(), true), onClick = { text = p })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }, enabled = text.isNotBlank()) { Text("Done", color = if (text.isNotBlank()) c.accentText else c.muted) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = c.muted) } },
    )
}

/** The answer to a Question: one sentence, the breakdown, and the Entries behind it on tap. */
@Composable
private fun AnswerCard(answer: Answer) {
    val c = Saypurse.colors
    var showAll by remember { mutableStateOf(false) }
    SaypurseCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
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
    val c = Saypurse.colors
    val targets by produceState<Map<Long, SavedEntry>?>(null, m.id, m.state) { value = loadTargets(changes) }
    val open = m.state == "open"
    SaypurseCard(Modifier.fillMaxWidth(), highlight = open, shape = RoundedCornerShape(18.dp)) {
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

/** A Correction to saved Trip Expenses: what each one is now, what it becomes, then Save or Discard. */
@Composable
private fun TripCorrectionCard(
    m: MessageRow,
    changes: List<TripChange>,
    loadTargets: suspend (List<TripChange>) -> Map<Long, TripItem>,
    a: ConversationActions,
) {
    val c = Saypurse.colors
    val targets by produceState<Map<Long, TripItem>?>(null, m.id, m.state) { value = loadTargets(changes) }
    val open = m.state == "open"
    SaypurseCard(Modifier.fillMaxWidth(), highlight = open, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            if (m.text.isNotBlank()) {
                Text(m.text, color = c.muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 4.dp))
            }
            changes.forEachIndexed { i, ch ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp), color = c.border)
                // Once approved the saved one already shows the new values, so only "Becomes" is left to show.
                val before = targets?.get(ch.id)?.takeIf { open || ch.after == null }
                when {
                    targets != null && before == null && open ->
                        Text("That trip expense no longer exists.", color = c.muted, fontSize = 13.sp)
                    ch.after == null -> {
                        Text("DELETE", color = c.negative, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.9.sp)
                        before?.let { TripItemLine(it, crossed = true, modifier = Modifier) }
                    }
                    else -> {
                        before?.let {
                            FieldLabel("Was", Modifier.padding(top = 4.dp))
                            TripItemLine(it, crossed = true, modifier = Modifier)
                        }
                        FieldLabel("Becomes", Modifier.padding(top = 4.dp))
                        TripItemLine(ch.after!!, crossed = false, modifier = Modifier)
                    }
                }
            }
            when (m.state) {
                "open" -> CardActions(hint = null, onDiscard = { a.discard(m.id) }, onSave = { a.approveTripCorrection(m.id) })
                "approved" -> StatusLine("Corrected ✓", good = true)
                else -> StatusLine("Discarded")
            }
        }
    }
}

/** A khata to open, or a merge/rename waiting for the Owner's OK. */
@Composable
private fun ActionCard(m: MessageRow, action: Action?, a: ConversationActions) {
    val c = Saypurse.colors
    if (action == null) return
    SaypurseCard(Modifier.fillMaxWidth(), highlight = m.state == "open" && action.op !in setOf("show_person", "show_trip"), shape = RoundedCornerShape(18.dp)) {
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
                "show_trip" -> Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { a.openTrip(action.person) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Tile(Tone.ACCENT, size = 40.dp, icon = Icons.Outlined.Luggage)
                    Text("Open ${action.person}", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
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
private fun EntryLine(e: DraftEntry, crossed: Boolean, modifier: Modifier, editable: Boolean = false, underPerson: Boolean = false) {
    val c = Saypurse.colors
    val deco = if (crossed) TextDecoration.LineThrough else null
    Row(
        modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            // Under a Person's name the line only says which way the money went.
            underPerson -> Spacer(Modifier.size(width = 40.dp, height = 1.dp))
            e.kind == Kind.EXPENSE -> Tile(Tone.INFO, size = 40.dp, icon = Icons.Outlined.Receipt)
            e.kind == Kind.INCOME -> Tile(Tone.POSITIVE, size = 40.dp, icon = Icons.Outlined.Payments)
            else -> Tile(Tone.ACCENT, size = 40.dp, letter = initial(e.person))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val title = if (underPerson) directionWords(e.direction ?: Direction.GAVE, e.person.orEmpty()) else headline(e)
                Text(title, fontWeight = if (underPerson) FontWeight.Medium else FontWeight.SemiBold, fontSize = if (underPerson) 15.sp else 16.sp, textDecoration = deco)
                if (e.newLabel && e.kind != Kind.PERSON) NewTag()
            }
            val sub = listOf(if (underPerson) "" else kindName(e.kind), dayLabel(e.date), e.note).filter { it.isNotBlank() }.joinToString(" · ")
            Text(sub, color = c.muted, fontSize = 13.sp, textDecoration = deco)
        }
        Text(
            (if (e.kind == Kind.INCOME) "+" else "") + taka(e.amount),
            fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textDecoration = deco,
            color = if (e.kind == Kind.INCOME) c.positive else c.text,
        )
        if (editable) EditMark()
    }
}
