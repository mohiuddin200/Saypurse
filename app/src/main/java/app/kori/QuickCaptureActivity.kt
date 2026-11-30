package app.kori

import android.Manifest
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.kori.core.DraftEntry
import app.kori.core.Kind
import app.kori.data.MessageRow
import app.kori.data.WavRecorder
import app.kori.ui.KoriTheme
import app.kori.ui.dayLabel
import app.kori.ui.headline
import app.kori.ui.taka
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

/**
 * Quick Capture: opened from the widget or the Quick Settings tile, even on the lock screen.
 * Listens straight away, shows the Draft, saves with one tap. It only ever ADDS Entries:
 * anything that would show or change saved data sends the Owner into the (locked) app instead.
 */
class QuickCaptureActivity : ComponentActivity() {
    private val app get() = application as KoriApp
    private val repo get() = app.repo

    private sealed interface Step {
        data class Listening(val seconds: Int) : Step
        data object Thinking : Step
        data class Result(val heard: String, val reply: MessageRow) : Step
        data object SavedForLater : Step
        data class Message(val text: String) : Step
    }

    private var step by mutableStateOf<Step>(Step.Thinking)
    private var saved by mutableStateOf(false)
    private val recorder = WavRecorder()
    private var file: File? = null
    private var ticker: Job? = null
    /** True while the phone's unlock screen is up on our behalf: don't close then. */
    private var dismissing = false

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listen() else step = Step.Message("Saypurse needs the microphone. Allow it in the app first.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        if (!repo.settings.isSetUp) {
            step = Step.Message("Open Saypurse once to set it up first.")
        } else {
            startListening()
        }
        setContent { KoriTheme { Sheet() } }
    }

    override fun onStop() {
        super.onStop()
        // Leaving mid-recording still keeps what was said: it is processed (or kept Pending).
        if (step is Step.Listening) stopAndSend()
        if (!isChangingConfigurations && !dismissing) finish()
    }

    private fun startListening() {
        val ok = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (ok) listen() else askMic.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun listen() {
        val dir = File(filesDir, "utterances").apply { mkdirs() }
        file = File(dir, "${System.currentTimeMillis()}.wav")
        recorder.start()
        step = Step.Listening(0)
        ticker = lifecycleScope.launch {
            while (true) {
                delay(1000)
                val s = (step as? Step.Listening)?.seconds?.plus(1) ?: break
                step = Step.Listening(s)
                if (s >= 60) { stopAndSend(); break }
            }
        }
    }

    private fun stopAndSend() {
        val f = file ?: return
        file = null
        ticker?.cancel()
        val secs = recorder.stop(f)
        if (secs < 0.6) {
            f.delete()
            step = Step.Message("I didn't catch that.")
            return
        }
        step = Step.Thinking
        app.scope.launch {
            val id = repo.sendVoice(f)
            val (owner, reply) = repo.exchange(id) ?: return@launch
            step = when {
                owner.state == "pending" -> Step.SavedForLater
                reply == null -> Step.Message("Something went wrong. Open Saypurse to see it.")
                else -> Step.Result(owner.text, reply)
            }
        }
    }

    private fun openKori() {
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
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
                .clickable(interactionSource = MutableInteractionSource(), indication = null) {
                    if (step !is Step.Listening && step !is Step.Thinking) finish()
                },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Card(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                modifier = Modifier.fillMaxWidth()
                    .clickable(interactionSource = MutableInteractionSource(), indication = null) {},
            ) {
                Column(Modifier.navigationBarsPadding().padding(20.dp)) {
                    Text("Saypurse", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.size(8.dp))
                    when (val s = step) {
                        is Step.Listening -> Listening(s.seconds)
                        Step.Thinking -> {
                            Text("Thinking…", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.size(12.dp))
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                        is Step.Result -> Result(s)
                        Step.SavedForLater -> Done("No connection. Saved for later: I'll handle it when you're back online.")
                        is Step.Message -> Done(s.text)
                    }
                }
            }
        }
    }

    @Composable
    private fun Listening(seconds: Int) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Listening… ${seconds}s", style = MaterialTheme.typography.titleLarge)
            Text("Say what you spent, earned, gave or got. Tap ■ when done.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.size(16.dp))
            FilledIconButton(
                onClick = { stopAndSend() },
                modifier = Modifier.size(80.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.error),
            ) { Icon(Icons.Default.Stop, "Stop", Modifier.size(40.dp)) }
        }
    }

    @Composable
    private fun Result(r: Step.Result) {
        val m = r.reply
        Text("🎙 ${r.heard}", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.size(8.dp))
        when {
            m.type == "draft" && m.state == "open" -> DraftResult(m)
            m.type == "follow_up" -> {
                Text(m.text, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(12.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { finish() }) { Text("Later") }
                    Button(onClick = { startListening() }) {
                        Icon(Icons.Default.Mic, null)
                        Text(" Answer")
                    }
                }
            }
            m.type in setOf("answer", "action", "correction", "trip_draft", "trip_start") -> {
                Text("That needs Saypurse open.", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(12.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { finish() }) { Text("Close") }
                    Button(onClick = { openKori() }) { Text("Open Saypurse") }
                }
            }
            else -> Done(m.text)
        }
    }

    @Composable
    private fun DraftResult(m: MessageRow) {
        val entries = repo.draftOf(m)
        val knownNames by produceState<Set<String>?>(null) { value = repo.knownNames.first() }
        val unknown = entries.filter { it.kind == Kind.PERSON && !it.confirmedNew && it.heard == null }
            .mapNotNull { it.person }.filter { n -> knownNames?.let { n.lowercase().trim() !in it } == true }

        entries.forEachIndexed { i, e ->
            if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Line(e)
        }
        Spacer(Modifier.size(12.dp))
        when {
            saved -> Text("Saved ✓", style = MaterialTheme.typography.titleMedium)
            unknown.isNotEmpty() -> {
                Text("${unknown.joinToString()} is new to me. Finish this in Saypurse.", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { finish() }) { Text("Later") }
                    Button(onClick = { openKori() }) { Text("Open Saypurse") }
                }
            }
            else -> Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = { app.scope.launch { repo.discard(m.id) }; finish() }) { Text("Discard") }
                Spacer(Modifier.size(8.dp))
                Button(onClick = {
                    app.scope.launch { repo.approve(m.id) }
                    saved = true
                    lifecycleScope.launch { delay(700); finish() }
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
                Text(listOf(dayLabel(e.date), e.note).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
            Text((if (e.kind == Kind.INCOME) "+" else "") + taka(e.amount), style = MaterialTheme.typography.titleMedium)
        }
    }

    @Composable
    private fun Done(text: String) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.size(12.dp))
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = { finish() }) { Text("Close") }
        }
    }
}
