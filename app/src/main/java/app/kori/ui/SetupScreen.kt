package app.kori.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kori.core.Agent
import app.kori.core.ModelConfig
import app.kori.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** First launch: name, keys (DeepSeek checked with one call), then straight into the Conversation. */
@Composable
fun SetupScreen(settings: Settings, onRestore: () -> Unit, onDone: () -> Unit) {
    val c = Kori.colors
    var name by remember { mutableStateOf(settings.ownerName) }
    var deepseek by remember { mutableStateOf(settings.deepseekKey) }
    var gemini by remember { mutableStateOf(settings.geminiKey) }
    var groq by remember { mutableStateOf(settings.groqKey) }
    var checking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    KoriScreen {
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().navigationBarsPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            BrandMark(tile = 48.dp, nameSize = 32)
            Text(
                "Tell me what happened with your money, in Bangla or English. I'll keep it organised.",
                color = c.muted, fontSize = 16.sp, lineHeight = 23.sp,
            )
            Spacer(Modifier.height(4.dp))
            KoriField(name, { name = it }, label = "Your name *")
            KeyField("DeepSeek API key *", deepseek, "Understands what you say. platform.deepseek.com") { deepseek = it }
            KeyField("Gemini API key", gemini, "Hears your voice. aistudio.google.com/app/apikey") { gemini = it }
            KeyField("Groq API key (optional)", groq, "Backup for the mic if Gemini is busy. console.groq.com") { groq = it }

            problem?.let { Text(it, color = c.negative, fontSize = 14.sp) }

            if (checking) {
                Column(Modifier.fillMaxWidth().height(56.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp), color = c.accent, strokeWidth = 3.dp)
                }
            } else {
                PrimaryButton(
                    "Start",
                    enabled = name.isNotBlank() && deepseek.isNotBlank() && (gemini.isNotBlank() || groq.isNotBlank()),
                    modifier = Modifier.fillMaxWidth(),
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
                )
            }
            TextButton(onClick = onRestore, modifier = Modifier.fillMaxWidth()) {
                Text("Moving from another phone? Restore a backup", color = c.accentText, fontWeight = FontWeight.SemiBold)
            }
            Text(
                "Your keys are stored encrypted on this phone only. Your Entries never leave the phone; " +
                    "what you say is sent to DeepSeek (and your voice to Gemini/Groq) to understand it.",
                color = c.muted, fontSize = 12.sp, lineHeight = 18.sp,
            )
        }
    }
}

@Composable
fun KeyField(label: String, value: String, help: String, onChange: (String) -> Unit) {
    KoriField(
        value = value, onValueChange = onChange, label = label, help = help,
        visualTransformation = PasswordVisualTransformation(),
    )
}
