package app.kori.ui

import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import app.kori.capture.SaypurseWidget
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
    onDeleteAll: () -> Unit,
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
    var widgetTotals by remember { mutableStateOf(settings.widgetTotals) }
    val context = LocalContext.current
    var confirmDeleteAll by remember { mutableStateOf(false) }

    fun refreshWidget() {
        (context.applicationContext as app.kori.KoriApp).scope.launch { SaypurseWidget.refresh(context) }
    }

    // Each change is written as it happens, so leaving Settings any way (system back, home,
    // closing the app) keeps it. save() stays for the Save button and the back arrow.
    fun save() {
        settings.ownerName = name
        settings.deepseekKey = deepseek
        settings.geminiKey = gemini
        settings.groqKey = groq
        settings.model = model.ifBlank { "deepseek-chat" }
        settings.baseUrl = baseUrl.ifBlank { "https://api.deepseek.com" }
        settings.appLock = lock
        settings.widgetTotals = widgetTotals
        refreshWidget()
    }

    KoriScreen {
        KoriTopBar(title = "Settings", onBack = { save(); onBack() })
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            KoriField(name, { name = it; settings.ownerName = it }, label = "Your name")

            ToggleCard(
                Icons.Outlined.Lock, "Lock Saypurse",
                "Fingerprint or PIN to open Saypurse. The widget and tile still work without it, but can only add.",
                lock, { lock = it; settings.appLock = it; refreshWidget() },
            )
            ToggleCard(
                Icons.Outlined.Widgets, "Show this month on the widget",
                if (lock) "Hidden while Saypurse is locked. Turn off Lock Saypurse to show your spending " +
                    "and latest Entries on the home-screen widget."
                else "The large home-screen widget shows what you spent this month and your latest Entries. " +
                    "Anyone who sees your home or lock screen sees it too.",
                widgetTotals && !lock, { widgetTotals = it; settings.widgetTotals = it; refreshWidget() },
                enabled = !lock,
            )

            Section("AI keys") {
                Text(
                    if (deepseek.isBlank()) "Free mode: Gemini hears and understands you, up to its daily limit. " +
                        "Add a DeepSeek key to remove the limit; it costs very little."
                    else "DeepSeek understands what you say; Gemini (or Groq) hears your voice.",
                    color = c.muted, fontSize = 14.sp, lineHeight = 20.sp,
                )
                KeyCard(KeyService.GEMINI, "Hears your voice. Without DeepSeek, it understands you too. Free, with a daily limit.", gemini, { gemini = it; settings.geminiKey = it })
                KeyCard(KeyService.DEEPSEEK, "Understands what you say, with no daily limit. Costs very little.", deepseek, { deepseek = it; settings.deepseekKey = it })
                KeyCard(KeyService.GROQ, "Optional. A free backup for the mic when Gemini is busy.", groq, { groq = it; settings.groqKey = it })
                KoriField(model, { model = it; settings.model = it.ifBlank { "deepseek-chat" } }, label = "DeepSeek model")
                KoriField(baseUrl, { baseUrl = it; settings.baseUrl = it.ifBlank { "https://api.deepseek.com" } }, label = "DeepSeek API address")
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

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel("Start over")
                KoriCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Deletes every entry, person, trip and the whole conversation from this phone. " +
                                "Your name, API keys and backup files stay.",
                            color = c.muted, fontSize = 13.sp, lineHeight = 18.sp,
                        )
                        SecondaryButton(
                            "Delete all data", { confirmDeleteAll = true }, Modifier.fillMaxWidth(), height = 46.dp,
                            color = c.negative, container = c.negativeSoft, borderColor = c.negativeSoft,
                        )
                    }
                }
            }
        }
        BottomAction {
            PrimaryButton("Save", { save(); onBack() }, Modifier.fillMaxWidth())
        }
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("Delete all data?") },
            text = {
                Text(
                    "Every entry, person, trip and the whole conversation will be deleted from this phone. " +
                        "This can't be undone. If you might want it back, tap Back up now first.",
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDeleteAll = false; save(); onDeleteAll() }) {
                    Text("Delete everything", color = c.negative, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text("Cancel", color = c.muted) } },
        )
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

@Composable
private fun ToggleCard(
    icon: ImageVector, title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true,
) {
    val c = Kori.colors
    KoriCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Tile(Tone.ACCENT, size = 40.dp, icon = icon)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(body, color = c.muted, fontSize = 13.sp, lineHeight = 18.sp)
            }
            Switch(
                checked = checked, onCheckedChange = onChange, enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = c.accent, checkedThumbColor = c.onAccent,
                    uncheckedTrackColor = c.surfaceHigh, uncheckedBorderColor = c.border, uncheckedThumbColor = c.muted,
                ),
            )
        }
    }
}
