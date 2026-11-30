package app.kori

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One row of the Voice Lab: what was meant, what Android heard, and the recorded clip. */
data class Row(
    val prompt: Prompt,
    val ref: String = prompt.ref,
    val android: String = "",
    val wavSeconds: Double = 0.0,
)

/**
 * Phase 0 Voice Lab. For each sentence the Owner taps "Android" (live built-in recognition)
 * and "Record" (a WAV clip that scripts/voice_lab.py later sends to Groq and OpenAI).
 */
class MainActivity : ComponentActivity() {
    private val rows = mutableStateListOf<Row>().apply { addAll(PROMPTS.map { Row(it) }) }
    private var listening by mutableStateOf<Int?>(null)
    private var recording by mutableStateOf<Int?>(null)
    private var status by mutableStateOf("")
    private var recognizer: SpeechRecognizer? = null
    private val recorder = WavRecorder()

    private val labDir by lazy { File(getExternalFilesDir(null), "voice-lab") }

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        status = if (it) "Microphone allowed" else "Microphone permission is needed"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadResults()
        if (!hasMic()) askMic.launch(Manifest.permission.RECORD_AUDIO)
        setContent { MaterialTheme { Screen() } }
    }

    override fun onDestroy() {
        recognizer?.destroy()
        super.onDestroy()
    }

    private fun hasMic() = ContextCompat.checkSelfPermission(
        this, Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    @Composable
    private fun Screen() {
        Scaffold { pad ->
            Column(Modifier.padding(pad).padding(horizontal = 12.dp)) {
                Text("Kori Voice Lab", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Say each line twice: tap Android and speak, then tap Record, speak, tap Stop. " +
                        "Free rows (21–25): say anything, then type what you meant.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Done ${rows.count { it.android.isNotBlank() && it.wavSeconds > 0 }}/${rows.size}  $status",
                    style = MaterialTheme.typography.labelMedium,
                )
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(rows) { i, row -> RowCard(i, row) }
                }
            }
        }
    }

    @Composable
    private fun RowCard(i: Int, row: Row) {
        val busy = listening != null || recording != null
        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Column(Modifier.padding(10.dp)) {
                if (row.prompt.ref.isNotEmpty()) {
                    Text("${row.prompt.id}. ${row.ref}", style = MaterialTheme.typography.titleMedium)
                } else {
                    OutlinedTextField(
                        value = row.ref,
                        onValueChange = { rows[i] = row.copy(ref = it); saveResults() },
                        label = { Text("${row.prompt.id}. What you meant (${row.prompt.lang})") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    "Android: " + row.android.ifBlank { "—" },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !busy, onClick = { listen(i) }) {
                        Text(if (listening == i) "Listening…" else "Android (${row.prompt.lang.take(2)})")
                    }
                    if (recording == i) {
                        Button(onClick = { stopRecording(i) }) { Text("Stop") }
                    } else {
                        OutlinedButton(enabled = !busy, onClick = { startRecording(i) }) {
                            Text(if (row.wavSeconds > 0) "Re-record (%.1fs)".format(row.wavSeconds) else "Record")
                        }
                    }
                }
            }
        }
    }

    private fun listen(i: Int) {
        if (!hasMic()) { askMic.launch(Manifest.permission.RECORD_AUDIO); return }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status = "No speech recognizer on this phone"; return
        }
        val sr = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also { recognizer = it }
        listening = i
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle) {
                val text = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                rows[i] = rows[i].copy(android = text.ifBlank { "(nothing heard)" })
                listening = null
                saveResults()
            }
            override fun onError(error: Int) {
                rows[i] = rows[i].copy(android = "(error $error)")
                listening = null
                saveResults()
            }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        sr.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, rows[i].prompt.lang)
        })
    }

    private fun startRecording(i: Int) {
        if (!hasMic()) { askMic.launch(Manifest.permission.RECORD_AUDIO); return }
        recording = i
        recorder.start()
    }

    private fun stopRecording(i: Int) {
        val secs = recorder.stop(File(labDir, "${rows[i].prompt.id}.wav"))
        rows[i] = rows[i].copy(wavSeconds = secs)
        recording = null
        saveResults()
    }

    private fun saveResults() {
        labDir.mkdirs()
        val arr = JSONArray()
        rows.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.prompt.id); put("ref", r.ref); put("lang", r.prompt.lang)
                put("android", r.android); put("wavSeconds", r.wavSeconds)
            })
        }
        File(labDir, "results.json").writeText(arr.toString(2))
    }

    private fun loadResults() {
        val f = File(labDir, "results.json")
        if (!f.exists()) return
        val arr = runCatching { JSONArray(f.readText()) }.getOrNull() ?: return
        for (k in 0 until arr.length()) {
            val o = arr.getJSONObject(k)
            val i = rows.indexOfFirst { it.prompt.id == o.getString("id") }
            if (i >= 0) rows[i] = rows[i].copy(
                ref = o.optString("ref", rows[i].ref),
                android = o.optString("android"),
                wavSeconds = o.optDouble("wavSeconds", 0.0),
            )
        }
    }
}
