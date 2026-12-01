package app.saypurse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** The AI services the Owner brings a key for, with the exact page where that key is made. */
enum class KeyService(val title: String, val badge: String, val url: String, val steps: String) {
    GEMINI(
        "Gemini", "Free", "https://aistudio.google.com/app/apikey",
        "Sign in with Google, tap Create API key, then Copy it and come back.",
    ),
    DEEPSEEK(
        "DeepSeek", "Low cost", "https://platform.deepseek.com/api_keys",
        "Sign up, add a small balance under Top up, tap Create new API key, then Copy it and come back.",
    ),
    GROQ(
        "Groq", "Free", "https://console.groq.com/keys",
        "Sign in, tap Create API Key, then Copy it and come back.",
    ),
}

/** One key: what it's for, a button to the page that makes it, and a field with Paste. */
@Composable
fun KeyCard(
    service: KeyService,
    purpose: String,
    value: String,
    onChange: (String) -> Unit,
    ok: Boolean = false,
    problem: String? = null,
) {
    val c = Saypurse.colors
    val uri = LocalUriHandler.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    SaypurseCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${service.title} key", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    service.badge.uppercase(),
                    Modifier.clip(RoundedCornerShape(50)).background(c.accentSoft).padding(horizontal = 10.dp, vertical = 4.dp),
                    color = c.accentText, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp,
                )
            }
            Text(purpose, color = c.muted, fontSize = 14.sp, lineHeight = 20.sp)
            SecondaryButton(
                "Get your ${service.title} key ↗", { runCatching { uri.openUri(service.url) } },
                Modifier.fillMaxWidth(), height = 46.dp,
                color = c.accentText, container = c.accentSoft, borderColor = c.accentSoft,
            )
            Text(service.steps, color = c.muted, fontSize = 13.sp, lineHeight = 18.sp)
            SaypurseField(
                value = value, onValueChange = onChange, placeholder = "Paste the key here",
                isError = problem != null,
                visualTransformation = PasswordVisualTransformation(),
                trailing = {
                    TextButton(onClick = {
                        scope.launch {
                            val text = clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)?.text?.toString()?.trim()
                            if (!text.isNullOrEmpty()) onChange(text)
                        }
                    }) { Text("Paste", color = c.accentText, fontWeight = FontWeight.SemiBold) }
                },
            )
            when {
                problem != null -> Text(problem, color = c.negative, fontSize = 13.sp, lineHeight = 18.sp)
                ok -> Text("✓ Key works", color = c.accentText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
