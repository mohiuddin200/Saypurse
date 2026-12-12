package app.saypurse

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.saypurse.core.DraftEntry
import app.saypurse.core.Kind
import app.saypurse.core.closePeople
import app.saypurse.data.MessageRow
import app.saypurse.data.WavRecorder
import app.saypurse.ui.Saypurse
import app.saypurse.ui.SaypurseTheme
import app.saypurse.ui.OrbMode
import app.saypurse.ui.VoiceOrb
import app.saypurse.ui.dayLabel
import app.saypurse.ui.headline
import app.saypurse.ui.taka
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.sin

/**
 * Quick Capture: opened from the widget or the Quick Settings tile, even on the lock screen.
 * A sheet slides up and listens straight away, showing that the voice is coming through; it then shows
 * the Draft and saves with one tap. It only ever ADDS Entries: anything that would show or change
 * saved data sends the Owner into the (locked) app instead.
 *
 * Cancel (or swiping the sheet down, or Back) throws the recording away at once.
 * Leaving any other way mid-recording (Home, screen off, a call) still keeps what was said.
 */
class QuickCaptureActivity : ComponentActivity() {
    private val app get() = application as SaypurseApp
    private val repo get() = app.repo

    private sealed interface Step {
        data object Listening : Step
        data object Thinking : Step
        data class Result(val heard: String, val reply: MessageRow) : Step
        data object SavedForLater : Step
        /** The recording had no speech in it, so nothing was sent. */
        data object NoVoice : Step
        data class Message(val text: String) : Step
    }

    private var step by mutableStateOf<Step>(Step.Listening)
    private var saved by mutableStateOf(false)
    private var seconds by mutableIntStateOf(0)
    /** Muted mid-recording: the timer stops and nothing heard is kept until unmuted. */
    private var muted by mutableStateOf(false)
    /** Set when the sheet should slide away; the activity finishes once it has. */
    private var closing by mutableStateOf(false)
    private val recorder = WavRecorder()
    private var file: File? = null
    private var ticker: Job? = null
    /** The Utterance being worked on, and whether the Owner cancelled it while it was. */
    private var working: Long? = null
    private var cancelledWhileThinking = false
    /** True while the phone's unlock screen is up on our behalf: don't close then. */
    private var dismissing = false

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listen() else step = Step.Message("Saypurse needs the microphone. Allow it in the app first.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        noWindowAnimation(open = true)
        // Draw under the status and navigation bars, so the dimmed backdrop covers the whole screen.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        if (!repo.settings.isSetUp) {
            step = Step.Message("Open Saypurse once to set it up first.")
        } else {
            startListening()
        }
        setContent { SaypurseTheme { Sheet() } }
    }

    override fun onStop() {
        super.onStop()
        // Leaving mid-recording still keeps what was said: it is processed (or kept Pending).
        if (step is Step.Listening) stopAndSend()
        if (!isChangingConfigurations && !dismissing) finish()
    }

    override fun finish() {
        super.finish()
        noWindowAnimation(open = false)
    }

    /** The sheet does its own sliding, so the window itself should just appear and vanish. */
    private fun noWindowAnimation(open: Boolean) {
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(if (open) Activity.OVERRIDE_TRANSITION_OPEN else Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
        }
    }

    private fun startListening() {
        val ok = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (ok) listen() else askMic.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun listen() {
        val dir = File(filesDir, "utterances").apply { mkdirs() }
        file = File(dir, "${System.currentTimeMillis()}.wav")
        recorder.start()
        muted = false
        seconds = 0
        step = Step.Listening
        ticker = lifecycleScope.launch {
            while (true) {
                delay(1000)
                if (step !is Step.Listening) break
                if (muted) continue
                seconds++
                if (seconds >= 90) { stopAndSend(); break }
            }
        }
    }

    /** Stops the mic and writes the recording to [file]; false if there was nothing worth keeping. */
    private fun stopRecording(): Boolean {
        val f = file ?: return false
        ticker?.cancel()
        muted = false
        val secs = recorder.stop(f)
        if (secs < 0.6) {
            f.delete()
            file = null
            return false
        }
        return true
    }

    private fun stopAndSend() {
        if (step !is Step.Listening) return
        if (!stopRecording() || !recorder.heardVoice) {
            // Nobody spoke: sending silence makes speech-to-text invent words, and so a made-up Entry.
            file?.delete()
            file = null
            step = Step.NoVoice
            return
        }
        send()
    }

    private fun send() {
        val f = file ?: return
        file = null
        cancelledWhileThinking = false
        step = Step.Thinking
        app.scope.launch {
            val id = repo.sendVoice(f)
            working = id
            if (cancelledWhileThinking) {
                repo.cancelExchange(id)
                return@launch
            }
            val (owner, reply) = repo.exchange(id) ?: return@launch
            if (cancelledWhileThinking) {
                repo.cancelExchange(id)
                return@launch
            }
            step = when {
                owner.state == "pending" -> Step.SavedForLater
                reply == null -> Step.Message("Something went wrong. Open Saypurse to see it.")
                else -> Step.Result(owner.text, reply)
            }
        }
    }

    /** Mute: stop, get the words ready, unmute and carry on in the same recording. */
    private fun toggleMute() {
        if (step !is Step.Listening) return
        muted = !muted
        recorder.muted = muted
    }

    /** ✕ while listening: stop and throw the recording away, at once. */
    private fun cancelListening() {
        if (step !is Step.Listening) return
        stopRecording()
        file?.delete()
        file = null
        close()
    }

    /** ✕ while it works: let it finish in the background, then throw away whatever it made. */
    private fun cancelThinking() {
        cancelledWhileThinking = true
        close()
    }

    /** Swipe down, Back or a tap outside. */
    private fun dismiss() {
        when (step) {
            Step.Listening -> cancelListening()
            Step.Thinking -> cancelThinking()
            else -> close()
        }
    }

    private fun close() {
        closing = true
    }

    private fun openSaypurse() {
        val km = getSystemService(KeyguardManager::class.java)
        val go = {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
        }
        if (km.isKeyguardLocked) {
            dismissing = true
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = go()
                override fun onDismissCancelled() { dismissing = false }
                override fun onDismissError() { dismissing = false }
            })
        } else go()
    }

    @Composable
    private fun Sheet() {
        val c = Saypurse.colors
        val density = LocalDensity.current
        val shown = remember { Animatable(0f) }
        var drag by remember { mutableFloatStateOf(0f) }
        var sheetHeight by remember { mutableFloatStateOf(1200f) }

        LaunchedEffect(closing) {
            if (!closing) {
                shown.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 320f))
            } else {
                shown.animateTo(0f, tween(220))
                finish()
            }
        }
        BackHandler { dismiss() }

        val dragFraction = (drag / sheetHeight).coerceIn(0f, 1f)
        val scrim = 0.5f * shown.value.coerceIn(0f, 1f) * (1f - dragFraction)

        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrim))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { dismiss() },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .onSizeChanged { sheetHeight = it.height.toFloat() }
                    .graphicsLayer { translationY = (1f - shown.value) * sheetHeight + drag }
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { d -> drag = (drag + d).coerceAtLeast(0f) },
                        onDragStopped = { velocity ->
                            val far = drag > with(density) { 110.dp.toPx() } || velocity > 1800f
                            if (far) dismiss()
                            if (!closing) animate(drag, 0f, animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f)) { v, _ -> drag = v }
                        },
                    ),
            ) {
                Glow(Modifier.fillMaxWidth().height(140.dp))
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                        .background(c.surfaceHigh)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 16.dp)
                        .animateContentSize(spring(dampingRatio = 0.85f, stiffness = 380f)),
                ) {
                    Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(c.border))
                    }
                    // The sheet is a plain Column, not a Surface, so text without its own color would
                    // fall back to black: unreadable on the dark sheet (e.g. an API error message).
                    CompositionLocalProvider(LocalContentColor provides c.text) {
                    AnimatedContent(
                        targetState = step,
                        contentKey = { it::class },
                        transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(120)) },
                        label = "step",
                    ) { s ->
                        Column {
                            when (s) {
                                Step.Listening -> Listening()
                                Step.Thinking -> Thinking()
                                is Step.Result -> Result(s)
                                Step.NoVoice -> NoVoice()
                                Step.SavedForLater -> Done("No connection. Saved for later: I'll handle it when you're back online.")
                                is Step.Message -> Done(s.text)
                            }
                        }
                    }
                    }
                }
            }
        }
    }

    /** The soft light along the top of the sheet: it swells with the voice and drifts while working. */
    @Composable
    private fun Glow(modifier: Modifier) {
        val c = Saypurse.colors
        var now by remember { mutableFloatStateOf(0f) }
        var smooth by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(Unit) {
            while (true) withFrameMillis {
                now = it / 1000f
                smooth += (recorder.level - smooth) * 0.2f
            }
        }
        val base by animateFloatAsState(
            when (step) {
                Step.Listening -> 0.7f
                Step.Thinking -> 0.6f
                else -> 0.25f
            },
            tween(500), label = "glow",
        )
        val colors = listOf(c.accent, Color(0xFF5EE7FF), Color(0xFF7C9CFF))
        Canvas(modifier) {
            val listening = step == Step.Listening
            val strength = (base + if (listening) 0.45f * smooth else 0f).coerceIn(0f, 1f)
            val speed = if (step == Step.Thinking) 1.6f else 0.6f
            colors.forEachIndexed { i, col ->
                val x = size.width * (0.2f + 0.3f * i + 0.12f * sin(now * speed + i * 2.1f))
                val r = size.width * (0.32f + 0.12f * strength + 0.04f * sin(now * 1.3f + i))
                drawCircle(
                    Brush.radialGradient(
                        listOf(col.copy(alpha = 0.9f * strength), col.copy(alpha = 0.35f * strength), col.copy(alpha = 0f)),
                        center = Offset(x, size.height * 1.05f), radius = r,
                    ),
                    radius = r, center = Offset(x, size.height * 1.05f),
                )
            }
        }
    }

    @Composable
    private fun Header(title: String, trailing: String? = null) {
        val c = Saypurse.colors
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = c.accentText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            if (trailing != null) Text(trailing, color = c.muted, fontSize = 13.sp)
        }
    }

    @Composable
    private fun Listening() {
        val c = Saypurse.colors
        RecordingHeader()
        Spacer(Modifier.size(8.dp))
        // No words or text box here on purpose: the mic orb itself shows the voice coming through.
        // Gemini writes the real text afterwards.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RoundAction(Icons.Default.Close, "Cancel", filled = false) { cancelListening() }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                VoiceOrb(OrbMode.LISTENING, level = { recorder.level }, size = 96.dp, onClick = { stopAndSend() })
            }
            RoundAction(
                if (muted) Icons.Default.MicOff else Icons.Default.Mic, if (muted) "Unmute" else "Mute",
                filled = muted,
            ) { toggleMute() }
            Spacer(Modifier.width(12.dp))
            RoundAction(Icons.Default.Check, "Done", filled = true) { stopAndSend() }
        }
    }

    /** A pulsing red dot, "Recording" and the time: the mic is on, plain as day. */
    @Composable
    private fun RecordingHeader() {
        val c = Saypurse.colors
        val pulse = rememberInfiniteTransition(label = "rec")
        val a by pulse.animateFloat(1f, 0.25f, infiniteRepeatable(tween(700), androidx.compose.animation.core.RepeatMode.Reverse), label = "a")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(10.dp).graphicsLayer { alpha = if (muted) 1f else a }.clip(CircleShape)
                    .background(if (muted) c.muted else Color(0xFFFF4D4D)),
            )
            Spacer(Modifier.width(8.dp))
            Text(if (muted) "Muted · tap Unmute when you're ready" else "Recording", color = c.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("%d:%02d".format(seconds / 60, seconds % 60), color = c.muted, fontSize = 13.sp)
        }
    }

    @Composable
    private fun RoundAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, filled: Boolean, onClick: () -> Unit) {
        val c = Saypurse.colors
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(56.dp).clip(CircleShape)
                    .background(if (filled) c.accent else c.neutralSoft)
                    .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, label, tint = if (filled) c.onAccent else c.text, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.size(6.dp))
            Text(label, color = c.muted, fontSize = 12.sp)
        }
    }

    @Composable
    private fun Thinking() {
        Header("Working it out")
        Spacer(Modifier.size(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RoundAction(Icons.Default.Close, "Cancel", filled = false) { cancelThinking() }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                VoiceOrb(OrbMode.THINKING, level = { 0f }, size = 96.dp, onClick = {})
            }
            Spacer(Modifier.width(56.dp))
        }
    }

    @Composable
    private fun Result(r: Step.Result) {
        val c = Saypurse.colors
        val m = r.reply
        Header("Saypurse")
        Spacer(Modifier.size(8.dp))
        if (r.heard.isNotBlank()) {
            Text(
                "“${r.heard}”", color = c.muted, fontSize = 14.sp, lineHeight = 20.sp,
                maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(10.dp))
        }
        when {
            m.type == "draft" && m.state == "open" -> DraftResult(m)
            m.type == "follow_up" -> {
                Text(m.text, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(12.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { close() }) { Text("Later") }
                    Button(onClick = { startListening() }) {
                        Icon(Icons.Default.Mic, null)
                        Text(" Answer")
                    }
                }
            }
            m.type in setOf("answer", "action", "correction", "trip_correction", "trip_draft", "trip_start") -> {
                Text("That needs Saypurse open.", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(12.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { close() }) { Text("Close") }
                    Button(onClick = { openSaypurse() }) { Text("Open Saypurse") }
                }
            }
            else -> Done(m.text, header = false)
        }
    }

    @Composable
    private fun DraftResult(m: MessageRow) {
        val entries = repo.draftOf(m)
        val knownNames by produceState<Set<String>?>(null) { value = repo.knownNames.first() }
        val people by produceState(emptyList<String>()) { value = repo.people.first().map { it.person.name } }
        val unknown = entries.filter { it.kind == Kind.PERSON && it.heard == null }
            .mapNotNull { it.person }.filter { n -> knownNames?.let { n.lowercase().trim() !in it } == true }.distinct()
        // A new name is saved as a new Person. Only one that may be a saved Person misheard needs the full app.
        val unsure = unknown.filter { closePeople(it, people).isNotEmpty() }

        // A long Draft scrolls inside the sheet, so the Save and Discard buttons below always stay on screen.
        val maxList = (LocalConfiguration.current.screenHeightDp * 0.5f).dp
        val scroll = rememberScrollState()
        Box(Modifier.fillMaxWidth().heightIn(max = maxList)) {
            Column(Modifier.fillMaxWidth().verticalScroll(scroll)) {
                entries.forEachIndexed { i, e ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp), color = Saypurse.colors.border)
                    Line(e)
                }
            }
            if (scroll.canScrollForward) {
                // A soft fade at the bottom edge says there is more below.
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(28.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Saypurse.colors.surfaceHigh))),
                )
            }
        }
        if (entries.size > 1) {
            val spent = entries.filter { it.kind == Kind.EXPENSE }.sumOf { it.amount }
            Spacer(Modifier.size(8.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("${entries.size} entries", color = Saypurse.colors.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                if (spent > 0) Text("Spent " + taka(spent), color = Saypurse.colors.muted, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.size(12.dp))
        when {
            saved -> Text("Saved ✓", style = MaterialTheme.typography.titleMedium, color = Saypurse.colors.accentText)
            unsure.isNotEmpty() -> {
                Text(
                    "${unsure.joinToString()} is new to me. Did you mean ${closePeople(unsure.first(), people).first()}? Check it in Saypurse.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { close() }) { Text("Later") }
                    Button(onClick = { openSaypurse() }) { Text("Open Saypurse") }
                }
            }
            else -> Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                if (unknown.isNotEmpty()) {
                    Text("Adds ${unknown.joinToString()} to People", Modifier.weight(1f), color = Saypurse.colors.muted, fontSize = 13.sp)
                }
                TextButton(onClick = { app.scope.launch { repo.discard(m.id) }; close() }) { Text("Discard") }
                Spacer(Modifier.size(8.dp))
                Button(onClick = {
                    app.scope.launch { repo.approve(m.id) }
                    saved = true
                    lifecycleScope.launch { delay(700); close() }
                }) {
                    Icon(Icons.Default.Check, null)
                    Text(" Save")
                }
            }
        }
    }

    @Composable
    private fun Line(e: DraftEntry) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(headline(e), fontWeight = FontWeight.SemiBold)
                Text(
                    listOf(dayLabel(e.date), e.note).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Saypurse.colors.muted,
                )
            }
            Text((if (e.kind == Kind.INCOME) "+" else "") + taka(e.amount), style = MaterialTheme.typography.titleMedium)
        }
    }

    @Composable
    private fun NoVoice() {
        Header("Saypurse")
        Spacer(Modifier.size(8.dp))
        Text("I didn't hear anything", style = MaterialTheme.typography.titleMedium)
        Text("Nothing was sent or saved.", color = Saypurse.colors.muted, fontSize = 14.sp)
        Spacer(Modifier.size(12.dp))
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = { close() }) { Text("Close") }
            Spacer(Modifier.size(8.dp))
            Button(onClick = { startListening() }) {
                Icon(Icons.Default.Mic, null)
                Text(" Try again")
            }
        }
    }

    @Composable
    private fun Done(text: String, header: Boolean = true) {
        if (header) {
            Header("Saypurse")
            Spacer(Modifier.size(8.dp))
        }
        Text(text, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.size(12.dp))
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = { close() }) { Text("Close") }
        }
    }

}
