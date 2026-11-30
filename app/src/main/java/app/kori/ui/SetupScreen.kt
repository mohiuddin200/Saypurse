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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kori.core.Agent
import app.kori.core.ModelConfig
import app.kori.core.checkGeminiKey
import app.kori.core.checkGroqKey
import app.kori.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * First launch: name and keys, each checked before saving, then straight into the Conversation.
 * Gemini alone is enough (free, with a daily limit); DeepSeek is the low-cost upgrade.
 */
@Composable
fun SetupScreen(settings: Settings, onRestore: () -> Unit, onDone: () -> Unit) {
    val c = Kori.colors
    var name by remember { mutableStateOf(settings.ownerName) }
    var deepseek by remember { mutableStateOf(settings.deepseekKey) }
    var gemini by remember { mutableStateOf(settings.geminiKey) }
    var groq by remember { mutableStateOf(settings.groqKey) }
    var showGroq by remember { mutableStateOf(settings.groqKey.isNotBlank()) }
    var checking by remember { mutableStateOf(false) }
    var problems by remember { mutableStateOf<Map<KeyService, String>>(emptyMap()) }
    var working by remember { mutableStateOf<Set<KeyService>>(emptySet()) }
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
            Text(
                "Saypurse uses AI with your own key. A free Gemini key is all you need, and it takes about a minute.",
                color = c.muted, fontSize = 14.sp, lineHeight = 20.sp,
            )
            KeyCard(
                KeyService.GEMINI, "Hears your voice and understands it. Free, with a daily limit.",
                gemini, { gemini = it; problems -= KeyService.GEMINI; working -= KeyService.GEMINI },
                ok = KeyService.GEMINI in working, problem = problems[KeyService.GEMINI],
            )
            KeyCard(
                KeyService.DEEPSEEK,
                "Optional. Understands you better and has no daily limit. Costs very little; you can add it later in Settings.",
                deepseek, { deepseek = it; problems -= KeyService.DEEPSEEK; working -= KeyService.DEEPSEEK },
                ok = KeyService.DEEPSEEK in working, problem = problems[KeyService.DEEPSEEK],
            )
            if (showGroq) {
                KeyCard(
                    KeyService.GROQ, "Optional. A free backup for the mic when Gemini is busy.",
                    groq, { groq = it; problems -= KeyService.GROQ; working -= KeyService.GROQ },
                    ok = KeyService.GROQ in working, problem = problems[KeyService.GROQ],
                )
            } else {
                TextButton(onClick = { showGroq = true }) {
                    Text("+ Add a backup for the mic (optional)", color = c.accentText, fontWeight = FontWeight.SemiBold)
                }
            }

            if (checking) {
                Column(Modifier.fillMaxWidth().height(56.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp), color = c.accent, strokeWidth = 3.dp)
                }
            } else {
                PrimaryButton(
                    "Start",
                    enabled = name.isNotBlank() && (gemini.isNotBlank() || (deepseek.isNotBlank() && groq.isNotBlank())),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        checking = true
                        scope.launch {
                            val found = withContext(Dispatchers.IO) {
                                buildMap {
                                    if (gemini.isNotBlank()) checkGeminiKey(gemini)?.let { put(KeyService.GEMINI, "This key didn't work: $it") }
                                    if (deepseek.isNotBlank()) {
                                        Agent(ModelConfig(deepseek.trim(), settings.baseUrl, settings.model)).check()
                                            ?.let { put(KeyService.DEEPSEEK, "This key didn't work: $it") }
                                    }
                                    if (groq.isNotBlank()) checkGroqKey(groq)?.let { put(KeyService.GROQ, "This key didn't work: $it") }
                                }
                            }
                            checking = false
                            problems = found
                            working = buildSet {
                                if (gemini.isNotBlank()) add(KeyService.GEMINI)
                                if (deepseek.isNotBlank()) add(KeyService.DEEPSEEK)
                                if (groq.isNotBlank()) add(KeyService.GROQ)
                            } - found.keys
                            if (found.isEmpty()) {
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
                    "what you say is sent to Gemini (or DeepSeek, if you add it) to understand it. " +
                    "On Gemini's free tier, Google may use what it receives to improve its products.",
                color = c.muted, fontSize = 12.sp, lineHeight = 18.sp,
            )
        }
    }
}
