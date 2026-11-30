package app.kori.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.kori.core.Agent
import app.kori.core.ModelConfig
import app.kori.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** First launch: name, keys (DeepSeek checked with one call), then straight into the Conversation. */
@Composable
fun SetupScreen(settings: Settings, onRestore: () -> Unit, onDone: () -> Unit) {
    var name by remember { mutableStateOf(settings.ownerName) }
    var deepseek by remember { mutableStateOf(settings.deepseekKey) }
    var gemini by remember { mutableStateOf(settings.geminiKey) }
    var groq by remember { mutableStateOf(settings.groqKey) }
    var checking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("কড়ি Kori", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Tell me what happened with your money, in Bangla or English. I'll keep it organised.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(name, { name = it }, label = { Text("Your name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        KeyField("DeepSeek API key", deepseek, "Understands what you say. platform.deepseek.com") { deepseek = it }
        KeyField("Gemini API key", gemini, "Hears your voice. aistudio.google.com/app/apikey") { gemini = it }
        KeyField("Groq API key (optional)", groq, "Backup for the mic if Gemini is busy. console.groq.com") { groq = it }

        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        Button(
            enabled = !checking && name.isNotBlank() && deepseek.isNotBlank() && (gemini.isNotBlank() || groq.isNotBlank()),
            onClick = {
                checking = true
                problem = null
                scope.launch {
                    val err = withContext(Dispatchers.IO) {
                        Agent(ModelConfig(deepseek.trim(), settings.baseUrl, settings.model)).check()
                    }
                    checking = false
                    if (err != null) {
                        problem = "DeepSeek key didn't work: $err"
                    } else {
                        settings.ownerName = name
                        settings.deepseekKey = deepseek
                        settings.geminiKey = gemini
                        settings.groqKey = groq
                        onDone()
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (checking) CircularProgressIndicator(Modifier.height(20.dp)) else Text("Start")
        }
        TextButton(onClick = onRestore, modifier = Modifier.fillMaxWidth()) {
            Text("Moving from another phone? Restore a backup")
        }
        Text(
            "Your keys are stored encrypted on this phone only. Your Entries never leave the phone; " +
                "what you say is sent to DeepSeek (and your voice to Gemini/Groq) to understand it.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
fun KeyField(label: String, value: String, help: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        supportingText = { Text(help) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth(),
    )
}
