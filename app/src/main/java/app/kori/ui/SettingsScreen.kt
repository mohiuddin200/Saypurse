package app.kori.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import app.kori.core.Kind
import app.kori.data.Settings
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: Settings,
    categories: List<String>,
    sources: List<String>,
    addLabel: (Kind, String) -> Unit,
    removeLabel: (Kind, String) -> Unit,
    /** How many Entries use a Category/Source, asked before deleting it. */
    labelUse: suspend (Kind, String) -> Int,
    lastBackup: String,
    onBackupNow: () -> Unit,
    onRestore: () -> Unit,
    onBack: () -> Unit,
) {
    val c = Kori.colors
    val scope = rememberCoroutineScope()
    var confirmRemove by remember { mutableStateOf<Triple<Kind, String, Int>?>(null) }
    fun askRemove(k: Kind, l: String) {
        scope.launch {
            val n = labelUse(k, l)
            if (n == 0) removeLabel(k, l) else confirmRemove = Triple(k, l, n)
        }
    }
    var name by remember { mutableStateOf(settings.ownerName) }
    var deepseek by remember { mutableStateOf(settings.deepseekKey) }
    var gemini by remember { mutableStateOf(settings.geminiKey) }
    var groq by remember { mutableStateOf(settings.groqKey) }
    var model by remember { mutableStateOf(settings.model) }
    var baseUrl by remember { mutableStateOf(settings.baseUrl) }
    var lock by remember { mutableStateOf(settings.appLock) }

    fun save() {
        settings.ownerName = name
        settings.deepseekKey = deepseek
        settings.geminiKey = gemini
        settings.groqKey = groq
        settings.model = model.ifBlank { "deepseek-chat" }
        settings.baseUrl = baseUrl.ifBlank { "https://api.deepseek.com" }
        settings.appLock = lock
    }

    KoriScreen {
        KoriTopBar(title = "Settings", onBack = { save(); onBack() })
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            KoriField(name, { name = it }, label = "Your name")

            KoriCard(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Tile(Tone.ACCENT, size = 40.dp, icon = Icons.Outlined.Lock)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Lock Saypurse", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Fingerprint or PIN to open Saypurse. The widget and tile still work without it, but can only add.",
                            color = c.muted, fontSize = 13.sp, lineHeight = 18.sp,
                        )
                    }
                    Switch(
                        checked = lock, onCheckedChange = { lock = it },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = c.accent, checkedThumbColor = c.onAccent,
                            uncheckedTrackColor = c.surfaceHigh, uncheckedBorderColor = c.border, uncheckedThumbColor = c.muted,
                        ),
                    )
                }
            }

            Section("AI keys") {
                KeyField("DeepSeek API key", deepseek, "Understands what you say") { deepseek = it }
                KeyField("Gemini API key", gemini, "Hears your voice (first choice)") { gemini = it }
                KeyField("Groq API key", groq, "Hears your voice if Gemini is busy") { groq = it }
                KoriField(model, { model = it }, label = "Model")
                KoriField(baseUrl, { baseUrl = it }, label = "API address")
            }

            LabelEditor("Categories (for Expenses)", categories, { addLabel(Kind.EXPENSE, it) }, { askRemove(Kind.EXPENSE, it) })
            LabelEditor("Sources (for Income)", sources, { addLabel(Kind.INCOME, it) }, { askRemove(Kind.INCOME, it) })

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel("Backup")
                KoriCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Last backup: $lastBackup", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "Saypurse saves a backup to Downloads/Kori every week. Keep a copy somewhere else too, " +
                                "like Google Drive: if the phone is lost, that copy is all there is. Backups hold your entries, " +
                                "people and lists, not your API keys.",
                            color = c.muted, fontSize = 13.sp, lineHeight = 18.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SecondaryButton(
                                "Back up now", onBackupNow, Modifier.weight(1f), height = 46.dp,
                                color = c.accentText, container = c.accentSoft, borderColor = c.accentSoft,
                            )
                            SecondaryButton("Restore…", onRestore, Modifier.weight(1f), height = 46.dp)
                        }
                    }
                }
            }
        }
        BottomAction {
            PrimaryButton("Save", { save(); onBack() }, Modifier.fillMaxWidth())
        }
    }

    confirmRemove?.let { (k, l, n) ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Delete $l?") },
            text = { Text("$n ${if (n == 1) "entry uses" else "entries use"} $l. They will move to Other.") },
            confirmButton = { TextButton(onClick = { removeLabel(k, l); confirmRemove = null }) { Text("Delete", color = c.negative) } },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Cancel", color = c.muted) } },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FieldLabel(title)
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabelEditor(title: String, items: List<String>, add: (String) -> Unit, remove: (String) -> Unit) {
    val c = Kori.colors
    var adding by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FieldLabel(title)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { l ->
                KoriChip(
                    l, onClick = {},
                    trailing = if (l == "Other") null else {
                        {
                            IconButton(onClick = { remove(l) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Close, "Remove $l", tint = c.muted, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            KoriField(adding, { adding = it }, Modifier.weight(1f), placeholder = "Add new…")
            Spacer(Modifier.size(8.dp))
            SecondaryButton("Add", { add(adding); adding = "" }, enabled = adding.isNotBlank(), height = 52.dp)
        }
    }
}
